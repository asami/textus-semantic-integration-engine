package org.simplemodeling.textus.semanticintegration.runtime

import java.nio.charset.StandardCharsets
import java.security.MessageDigest

import io.circe.Json
import io.circe.parser.parse
import org.goldenport.Consequence
import org.simplemodeling.textus.semanticintegration.runtime.spi.{
  ProviderDatasetInventory,
  ProviderInvocation,
  RdfConcept,
  RdfDataset,
  RdfRelation,
  VectorDataset,
  VectorDocument
}

/*
 * @since   Jul. 21, 2026
 * @version Jul. 21, 2026
 * @author  ASAMI, Tomoharu
 */
final case class FederatedDocument(
  id: String,
  sourceId: String,
  title: Option[String],
  uri: Option[String],
  content: String,
  mediaType: Option[String],
  metadata: Option[String],
  evidenceIds: Vector[String]
)

final case class FederatedAssertion(
  id: String,
  subject: String,
  predicate: String,
  objectValue: String,
  objectType: Option[String],
  metadata: Option[String],
  evidenceIds: Vector[String]
)

final case class FederatedEvidence(
  id: String,
  uri: String,
  sourceVersion: Option[String],
  observedAt: Option[String],
  freshness: Option[String]
)

final case class FederationDatasetReplacement(
  datasetId: String,
  sourceId: String,
  generation: String,
  documents: Vector[FederatedDocument],
  assertions: Vector[FederatedAssertion],
  evidence: Vector[FederatedEvidence]
)

final case class FederationDatasetResult(
  datasetId: String,
  sourceId: String,
  generation: Option[String],
  state: String,
  documentCount: Int,
  assertionCount: Int,
  evidenceCount: Int,
  rdfStatus: String,
  vectorStatus: String,
  failedProviders: Vector[String],
  detail: Option[String]
)

final class KnowledgeFederationRuntime(runtime: SemanticIntegrationRuntime) {
  private final case class DatasetManifest(
    sourceid: String,
    generation: String,
    contentdigest: String,
    documentcount: Int,
    assertioncount: Int,
    evidencecount: Int,
    rdfrecordids: Vector[String],
    vectorrecordids: Vector[String]
  )

  private final case class DatasetObservation(
    rdf: Consequence[ProviderDatasetInventory],
    vector: Consequence[ProviderDatasetInventory],
    manifest: Option[DatasetManifest],
    failedproviders: Vector[String],
    detail: Option[String]
  )

  def replaceDataset(
    invocation: ProviderInvocation,
    replacement: FederationDatasetReplacement
  ): Consequence[FederationDatasetResult] = this.synchronized {
    for {
      validated <- _validate_replacement(replacement)
      manifest = _manifest(validated)
      _ <- _validate_existing_generation(invocation, validated.datasetId, manifest)
      metadata = _manifest_json(manifest)
      rdfdataset = _rdf_dataset(validated).copy(metadata = Some(metadata))
      vectordataset = _vector_dataset(validated).copy(metadata = Some(metadata))
      lifecycle <- ProviderDatasetLifecycle.replace(
        runtime,
        invocation,
        rdfdataset,
        vectordataset
      )
      result = FederationDatasetResult(
        validated.datasetId,
        validated.sourceId,
        Some(validated.generation),
        lifecycle.state,
        validated.documents.size,
        validated.assertions.size,
        validated.evidence.size,
        _lifecycle_status(lifecycle, "rdf"),
        _lifecycle_status(lifecycle, "vector"),
        lifecycle.failedProviders,
        _lifecycle_detail(lifecycle)
      )
    } yield result
  }

  def removeDataset(
    invocation: ProviderInvocation,
    datasetid: String,
    sourceid: String
  ): Consequence[FederationDatasetResult] = this.synchronized {
    for {
      identity <- _validate_identity(datasetid, sourceid)
      observed <- _observe(invocation, identity._1)
      result <- observed.manifest match {
        case None if observed.failedproviders.nonEmpty =>
          Consequence.success(_unavailable(identity._1, identity._2, observed))
        case None => Consequence.success(_absent(identity._1, identity._2))
        case Some(manifest) if manifest.sourceid != identity._2 =>
          Consequence.stateInvalid(s"Federation dataset source ownership mismatch: dataset=${identity._1}")
        case Some(manifest) =>
          ProviderDatasetLifecycle.remove(runtime, invocation, identity._1).map { lifecycle =>
            FederationDatasetResult(
              identity._1,
              identity._2,
              Some(manifest.generation),
              lifecycle.state,
              manifest.documentcount,
              manifest.assertioncount,
              manifest.evidencecount,
              _lifecycle_status(lifecycle, "rdf"),
              _lifecycle_status(lifecycle, "vector"),
              lifecycle.failedProviders,
              _lifecycle_detail(lifecycle)
            )
          }
      }
    } yield result
  }

  def inspectDataset(
    invocation: ProviderInvocation,
    datasetid: String,
    sourceid: String
  ): Consequence[FederationDatasetResult] = this.synchronized {
    for {
      identity <- _validate_identity(datasetid, sourceid)
      observed <- _observe(invocation, identity._1)
      result <- observed.manifest match {
        case None if observed.failedproviders.nonEmpty =>
          Consequence.success(_unavailable(identity._1, identity._2, observed))
        case None => Consequence.success(_absent(identity._1, identity._2))
        case Some(manifest) if manifest.sourceid != identity._2 =>
          Consequence.stateInvalid(
            s"Federation dataset source ownership mismatch: dataset=${identity._1}"
          )
        case Some(manifest) => Consequence.success(_inspection_result(identity._1, manifest, observed))
      }
    } yield result
  }

  private def _validate_replacement(
    replacement: FederationDatasetReplacement
  ): Consequence[FederationDatasetReplacement] =
    for {
      identity <- _validate_identity(replacement.datasetId, replacement.sourceId)
      generation <- _required("generation", replacement.generation)
      _ <- _unique_ids("document", replacement.documents.map(_.id))
      _ <- _unique_ids("assertion", replacement.assertions.map(_.id))
      _ <- _unique_ids("evidence", replacement.evidence.map(_.id))
      _ <- _validate_documents(identity._2, replacement.documents)
      _ <- _validate_assertions(replacement.assertions)
      _ <- _validate_evidence(replacement.evidence)
      _ <- _validate_evidence_references(replacement)
      _ <- _validate_metadata(replacement)
    } yield replacement.copy(
      datasetId = identity._1,
      sourceId = identity._2,
      generation = generation
    )

  private def _validate_identity(
    datasetid: String,
    sourceid: String
  ): Consequence[(String, String)] =
    for {
      dataset <- _required("datasetId", datasetid)
      source <- _required("sourceId", sourceid)
    } yield dataset -> source

  private def _required(name: String, value: String): Consequence[String] = {
    val normalized = value.trim
    if (normalized.isEmpty)
      Consequence.stateInvalid(s"Federation $name must not be empty")
    else
      Consequence.success(normalized)
  }

  private def _unique_ids(kind: String, ids: Vector[String]): Consequence[Unit] = {
    val normalized = ids.map(_.trim)
    val duplicate = normalized.groupBy(identity).collectFirst {
      case (id, values) if id.isEmpty || values.size > 1 => id
    }
    duplicate match {
      case Some("") => Consequence.stateInvalid(s"Federation $kind ID must not be empty")
      case Some(id) => Consequence.stateInvalid(s"Duplicate federation $kind ID: $id")
      case None => Consequence.unit
    }
  }

  private def _validate_documents(
    sourceid: String,
    documents: Vector[FederatedDocument]
  ): Consequence[Unit] = {
    val invalid = documents.collectFirst {
      case document if document.sourceId.trim != sourceid =>
        s"Federation document source mismatch: document=${document.id}"
      case document if document.content.trim.isEmpty =>
        s"Federation document content must not be empty: document=${document.id}"
    }
    invalid.fold(Consequence.unit)(x => Consequence.stateInvalid(x))
  }

  private def _validate_assertions(
    assertions: Vector[FederatedAssertion]
  ): Consequence[Unit] = {
    val invalid = assertions.collectFirst {
      case assertion if assertion.subject.trim.isEmpty =>
        s"Federation assertion subject must not be empty: assertion=${assertion.id}"
      case assertion if assertion.predicate.trim.isEmpty =>
        s"Federation assertion predicate must not be empty: assertion=${assertion.id}"
      case assertion if assertion.objectValue.trim.isEmpty =>
        s"Federation assertion object must not be empty: assertion=${assertion.id}"
      case assertion if !Set("iri", "literal").contains(assertion.objectType.getOrElse("iri").trim.toLowerCase) =>
        s"Unsupported federation assertion object type: assertion=${assertion.id}, objectType=${assertion.objectType.get}"
    }
    invalid.fold(Consequence.unit)(x => Consequence.stateInvalid(x))
  }

  private def _validate_evidence(
    evidence: Vector[FederatedEvidence]
  ): Consequence[Unit] =
    evidence.find(_.uri.trim.isEmpty).fold(Consequence.unit) { item =>
      Consequence.stateInvalid(s"Federation evidence URI must not be empty: evidence=${item.id}")
    }

  private def _validate_evidence_references(
    replacement: FederationDatasetReplacement
  ): Consequence[Unit] = {
    val evidenceids = replacement.evidence.map(_.id.trim).toSet
    val references =
      replacement.documents.flatMap(_.evidenceIds) ++
        replacement.assertions.flatMap(_.evidenceIds)
    references.map(_.trim).find(x => x.isEmpty || !evidenceids.contains(x)) match {
      case Some(id) => Consequence.stateInvalid(
        s"Unknown federation evidence reference: $id"
      )
      case None => Consequence.unit
    }
  }

  private def _validate_metadata(
    replacement: FederationDatasetReplacement
  ): Consequence[Unit] = {
    val values =
      replacement.documents.flatMap(_.metadata) ++
        replacement.assertions.flatMap(_.metadata)
    values.find(x => parse(x).isLeft) match {
      case Some(_) => Consequence.stateInvalid("Federation metadata must be valid JSON")
      case None => Consequence.unit
    }
  }

  private def _validate_existing_generation(
    invocation: ProviderInvocation,
    datasetid: String,
    requested: DatasetManifest
  ): Consequence[Unit] =
    _observe(invocation, datasetid).flatMap(_.manifest match {
      case Some(observed) if observed.sourceid != requested.sourceid =>
        Consequence.stateInvalid(
          s"Federation dataset source ownership mismatch: dataset=$datasetid"
        )
      case Some(observed)
          if observed.generation == requested.generation &&
            observed.contentdigest != requested.contentdigest =>
        Consequence.stateInvalid(
          s"Federation generation content mismatch: dataset=$datasetid, generation=${requested.generation}"
        )
      case _ => Consequence.unit
    })

  private def _rdf_dataset(replacement: FederationDatasetReplacement): RdfDataset = {
    val evidencebyid = replacement.evidence.map(x => x.id -> x).toMap
    val concepts = replacement.assertions
      .groupBy(_.subject)
      .toVector
      .sortBy(_._1)
      .map { case (subject, assertions) =>
        RdfConcept(
          subject,
          subject,
          Some(assertions.map(x => s"${x.predicate} ${x.objectValue}").mkString("; ")),
          None,
          Some(_assertion_metadata(replacement.generation, assertions, evidencebyid))
        )
      }
    val relations = replacement.assertions.map { assertion =>
      RdfRelation(
        assertion.subject,
        assertion.predicate,
        assertion.objectValue,
        Some(_metadata(
          replacement.generation,
          assertion.metadata,
          assertion.evidenceIds,
          evidencebyid,
          Vector(
            "assertionId" -> Json.fromString(assertion.id),
            "objectType" -> assertion.objectType.fold(Json.Null)(Json.fromString)
          )
        )),
        assertion.objectType.getOrElse("iri").trim.toLowerCase
      )
    }
    RdfDataset(replacement.datasetId, concepts, relations)
  }

  private def _vector_dataset(
    replacement: FederationDatasetReplacement
  ): VectorDataset = {
    val evidencebyid = replacement.evidence.map(x => x.id -> x).toMap
    VectorDataset(
      replacement.datasetId,
      replacement.documents.map { document =>
        VectorDocument(
          document.id,
          document.title,
          document.uri,
          document.content,
          Some(_metadata(
            replacement.generation,
            document.metadata,
            document.evidenceIds,
            evidencebyid,
            Vector(
              "mediaType" -> document.mediaType.fold(Json.Null)(Json.fromString)
            )
          )),
          Some(document.sourceId)
        )
      }
    )
  }

  private def _assertion_metadata(
    generation: String,
    assertions: Vector[FederatedAssertion],
    evidencebyid: Map[String, FederatedEvidence]
  ): String = {
    val evidenceids = assertions.flatMap(_.evidenceIds).distinct.sorted
    Json.obj(
      "generation" -> Json.fromString(generation),
      "assertionIds" -> Json.arr(assertions.map(x => Json.fromString(x.id))*),
      "evidenceIds" -> Json.arr(evidenceids.map(Json.fromString)*),
      "evidence" -> Json.arr(evidenceids.flatMap(evidencebyid.get).map(_evidence_json)*)
    ).noSpaces
  }

  private def _metadata(
    generation: String,
    metadata: Option[String],
    evidenceids: Vector[String],
    evidencebyid: Map[String, FederatedEvidence],
    attributes: Vector[(String, Json)]
  ): String = {
    val normalizedids = evidenceids.distinct.sorted
    val federation = Json.obj((Vector(
      "generation" -> Json.fromString(generation),
      "evidenceIds" -> Json.arr(normalizedids.map(Json.fromString)*),
      "evidence" -> Json.arr(normalizedids.flatMap(evidencebyid.get).map(_evidence_json)*)
    ) ++ attributes)*)
    Json.obj(
      "federation" -> federation,
      "domain" -> metadata.flatMap(x => parse(x).toOption).getOrElse(Json.Null)
    ).noSpaces
  }

  private def _evidence_json(evidence: FederatedEvidence): Json =
    Json.obj(
      "id" -> Json.fromString(evidence.id),
      "uri" -> Json.fromString(evidence.uri),
      "sourceVersion" -> evidence.sourceVersion.fold(Json.Null)(Json.fromString),
      "observedAt" -> evidence.observedAt.fold(Json.Null)(Json.fromString),
      "freshness" -> evidence.freshness.fold(Json.Null)(Json.fromString)
    )

  private def _manifest(replacement: FederationDatasetReplacement): DatasetManifest = {
    val contentdigest = _sha256(_replacement_json(replacement).noSpaces)
    DatasetManifest(
      replacement.sourceId,
      replacement.generation,
      contentdigest,
      replacement.documents.size,
      replacement.assertions.size,
      replacement.evidence.size,
      replacement.assertions.map(_.subject).distinct.sorted,
      replacement.documents.map(_.id).distinct.sorted
    )
  }

  private def _manifest_json(manifest: DatasetManifest): String =
    Json.obj(
      "schema" -> Json.fromInt(1),
      "sourceId" -> Json.fromString(manifest.sourceid),
      "generation" -> Json.fromString(manifest.generation),
      "contentDigest" -> Json.fromString(manifest.contentdigest),
      "documentCount" -> Json.fromInt(manifest.documentcount),
      "assertionCount" -> Json.fromInt(manifest.assertioncount),
      "evidenceCount" -> Json.fromInt(manifest.evidencecount),
      "rdfRecordIds" -> Json.arr(manifest.rdfrecordids.map(Json.fromString)*),
      "vectorRecordIds" -> Json.arr(manifest.vectorrecordids.map(Json.fromString)*)
    ).noSpaces

  private def _parse_manifest(metadata: String): Consequence[DatasetManifest] =
    parse(metadata) match {
      case Left(error) =>
        Consequence.stateInvalid(s"Federation dataset manifest is invalid: ${error.getMessage}")
      case Right(json) =>
        val cursor = json.hcursor
        cursor.get[Int]("schema") match {
          case Left(error) =>
            Consequence.stateInvalid(s"Federation dataset manifest is invalid: ${error.getMessage}")
          case Right(1) =>
            val result = for {
              sourceid <- cursor.get[String]("sourceId")
              generation <- cursor.get[String]("generation")
              contentdigest <- cursor.get[String]("contentDigest")
              documentcount <- cursor.get[Int]("documentCount")
              assertioncount <- cursor.get[Int]("assertionCount")
              evidencecount <- cursor.get[Int]("evidenceCount")
              rdfrecordids <- cursor.get[Vector[String]]("rdfRecordIds")
              vectorrecordids <- cursor.get[Vector[String]]("vectorRecordIds")
            } yield DatasetManifest(
              sourceid,
              generation,
              contentdigest,
              documentcount,
              assertioncount,
              evidencecount,
              rdfrecordids.distinct.sorted,
              vectorrecordids.distinct.sorted
            )
            result.fold(
              error => Consequence.stateInvalid(s"Federation dataset manifest is invalid: ${error.getMessage}"),
              Consequence.success
            )
          case Right(schema) =>
            Consequence.stateInvalid(s"Federation dataset manifest schema is unsupported: $schema")
        }
    }

  private def _observe(
    invocation: ProviderInvocation,
    datasetid: String
  ): Consequence[DatasetObservation] = {
    val rdf = runtime.inspectRdfDataset(invocation, datasetid)
    val vector = runtime.inspectVectorDataset(invocation, datasetid)
    val successful = Vector(rdf.toOption, vector.toOption).flatten
    val metadata = successful.flatMap(_.metadata).distinct
    val hasrecords = successful.exists(x => x.recordIds.nonEmpty || x.recordCount > 0)
    val failedproviders = Vector(
      Option.when(!rdf.isSuccess)("rdf"),
      Option.when(!vector.isSuccess)("vector")
    ).flatten
    metadata match {
      case Vector() if hasrecords =>
        Consequence.stateInvalid(s"Dataset is not owned by KnowledgeFederation: dataset=$datasetid")
      case Vector() =>
        Consequence.success(DatasetObservation(
          rdf,
          vector,
          None,
          failedproviders,
          _inspection_detail(rdf, vector)
        ))
      case Vector(value) =>
        _parse_manifest(value).map(x => DatasetObservation(
          rdf,
          vector,
          Some(x),
          failedproviders,
          _inspection_detail(rdf, vector)
        ))
      case _ =>
        Consequence.stateInvalid(s"Federation provider manifests disagree: dataset=$datasetid")
    }
  }

  private def _inspection_result(
    datasetid: String,
    manifest: DatasetManifest,
    observed: DatasetObservation
  ): FederationDatasetResult = {
    val expectedmetadata = _manifest_json(manifest)
    val rdfready = _inventory_matches(observed.rdf, manifest.rdfrecordids, expectedmetadata)
    val vectorready = _inventory_matches(observed.vector, manifest.vectorrecordids, expectedmetadata)
    val failedproviders = Vector(
      Option.when(!rdfready)("rdf"),
      Option.when(!vectorready)("vector")
    ).flatten
    val state =
      if (failedproviders.isEmpty) ProviderDatasetLifecycle.COMPLETE
      else if (!observed.rdf.isSuccess && !observed.vector.isSuccess) "unavailable"
      else ProviderDatasetLifecycle.DEGRADED
    FederationDatasetResult(
      datasetid,
      manifest.sourceid,
      Some(manifest.generation),
      state,
      manifest.documentcount,
      manifest.assertioncount,
      manifest.evidencecount,
      _inspection_status(observed.rdf, rdfready),
      _inspection_status(observed.vector, vectorready),
      failedproviders,
      _inspection_mismatch_detail(observed, rdfready, vectorready)
    )
  }

  private def _inventory_matches(
    result: Consequence[ProviderDatasetInventory],
    expectedids: Vector[String],
    expectedmetadata: String
  ): Boolean =
    result.toOption.exists(x =>
      x.recordIds.distinct.sorted == expectedids.distinct.sorted &&
        x.metadata.contains(expectedmetadata)
    )

  private def _inspection_status(
    result: Consequence[ProviderDatasetInventory],
    ready: Boolean
  ): String =
    if (ready) "ready" else if (result.isSuccess) "degraded" else "unavailable"

  private def _inspection_mismatch_detail(
    observed: DatasetObservation,
    rdfready: Boolean,
    vectorready: Boolean
  ): Option[String] = {
    val detail = Vector(
      Option.when(observed.rdf.isSuccess && !rdfready)("rdf inventory does not match manifest"),
      Option.when(observed.vector.isSuccess && !vectorready)("vector inventory does not match manifest"),
      observed.detail
    ).flatten
    Option.when(detail.nonEmpty)(detail.mkString("; "))
  }

  private def _inspection_detail(
    rdf: Consequence[ProviderDatasetInventory],
    vector: Consequence[ProviderDatasetInventory]
  ): Option[String] = {
    val failures = Vector(
      Option.when(!rdf.isSuccess)(s"rdf=${rdf.display}"),
      Option.when(!vector.isSuccess)(s"vector=${vector.display}")
    ).flatten
    Option.when(failures.nonEmpty)(failures.mkString("; "))
  }

  private def _lifecycle_detail(
    lifecycle: ProviderDatasetLifecycleResult
  ): Option[String] = {
    val failures = Vector(
      lifecycle.rdf.error.map(x => s"rdf=$x"),
      lifecycle.vector.error.map(x => s"vector=$x")
    ).flatten
    Option.when(failures.nonEmpty)(failures.mkString("; "))
  }

  private def _lifecycle_status(
    lifecycle: ProviderDatasetLifecycleResult,
    providerkind: String
  ): String =
    if (lifecycle.failedProviders.contains(providerkind)) "degraded" else "ready"

  private def _replacement_json(replacement: FederationDatasetReplacement): Json =
    Json.obj(
      "datasetId" -> Json.fromString(replacement.datasetId),
      "sourceId" -> Json.fromString(replacement.sourceId),
      "generation" -> Json.fromString(replacement.generation),
      "documents" -> Json.arr(replacement.documents.sortBy(_.id).map { document =>
        Json.obj(
          "id" -> Json.fromString(document.id),
          "sourceId" -> Json.fromString(document.sourceId),
          "title" -> document.title.fold(Json.Null)(Json.fromString),
          "uri" -> document.uri.fold(Json.Null)(Json.fromString),
          "content" -> Json.fromString(document.content),
          "mediaType" -> document.mediaType.fold(Json.Null)(Json.fromString),
          "metadata" -> document.metadata.flatMap(x => parse(x).toOption).getOrElse(Json.Null),
          "evidenceIds" -> Json.arr(document.evidenceIds.distinct.sorted.map(Json.fromString)*)
        )
      }*),
      "assertions" -> Json.arr(replacement.assertions.sortBy(_.id).map { assertion =>
        Json.obj(
          "id" -> Json.fromString(assertion.id),
          "subject" -> Json.fromString(assertion.subject),
          "predicate" -> Json.fromString(assertion.predicate),
          "objectValue" -> Json.fromString(assertion.objectValue),
          "objectType" -> assertion.objectType.fold(Json.Null)(Json.fromString),
          "metadata" -> assertion.metadata.flatMap(x => parse(x).toOption).getOrElse(Json.Null),
          "evidenceIds" -> Json.arr(assertion.evidenceIds.distinct.sorted.map(Json.fromString)*)
        )
      }*),
      "evidence" -> Json.arr(replacement.evidence.sortBy(_.id).map { evidence =>
        _evidence_json(evidence)
      }*)
    )

  private def _sha256(value: String): String =
    MessageDigest.getInstance("SHA-256")
      .digest(value.getBytes(StandardCharsets.UTF_8))
      .map(x => f"${x & 0xff}%02x")
      .mkString

  private def _unavailable(
    datasetid: String,
    sourceid: String,
    observed: DatasetObservation
  ): FederationDatasetResult =
    FederationDatasetResult(
      datasetid,
      sourceid,
      None,
      "unavailable",
      0,
      0,
      0,
      _inspection_status(observed.rdf, ready = false),
      _inspection_status(observed.vector, ready = false),
      observed.failedproviders,
      observed.detail
    )

  private def _absent(datasetid: String, sourceid: String): FederationDatasetResult =
    FederationDatasetResult(
      datasetid,
      sourceid,
      None,
      "absent",
      0,
      0,
      0,
      "absent",
      "absent",
      Vector.empty,
      None
    )
}
