package org.simplemodeling.textus.semanticintegration.runtime.spi

import java.time.Instant
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

import org.goldenport.Consequence
import io.circe.{Json, JsonObject}
import io.circe.parser.parse
import org.simplemodeling.textus.semanticintegration.runtime.{
  IndexDocumentResult,
  JobResult,
  SemanticHttp,
  SemanticChunk,
  SemanticSource
}

/*
 * @since   May. 15, 2026
 *  version May. 20, 2026
 * @version Jul. 15, 2026
 * @author  ASAMI, Tomoharu
 */
final case class FusekiRdfDbConfig(
  endpoint: String = "http://127.0.0.1:9030",
  dataset: String = "ds",
  timeoutSeconds: Int = 5,
  resiliencePolicy: ProviderResiliencePolicy = ProviderResiliencePolicy.default
) {
  def effectiveResiliencePolicy: ProviderResiliencePolicy =
    resiliencePolicy.withTimeoutSeconds(timeoutSeconds).TAKE
}

final class FusekiRdfDbProvider(config: FusekiRdfDbConfig) extends RdfDbProvider {
  override val name: String = "fuseki"

  override def status(detail: Option[String]): ProviderStatus =
    _http_get(_dataset_url) match {
      case Consequence.Success(_) =>
        ProviderStatus(
          name = name,
          kind = "rdf",
          readiness = ProviderStatus.READY,
          detail = Some(s"endpoint=${config.endpoint}, dataset=${config.dataset}")
        )
      case Consequence.Failure(conclusion) =>
        ProviderStatus(
          name = name,
          kind = "rdf",
          readiness = ProviderStatus.UNAVAILABLE,
          detail = Some(s"endpoint=${config.endpoint}, dataset=${config.dataset}"),
          error = Some(conclusion.display)
        )
    }

  override def searchConcepts(
    text: String,
    limit: Int
  ): Consequence[Vector[RdfConcept]] = {
    val sparql =
      s"""SELECT ?s ?label ?description ?type WHERE {
         |  {
         |    ?s ?p ?o .
         |    OPTIONAL { ?s <http://www.w3.org/2000/01/rdf-schema#label> ?label . }
         |    OPTIONAL { ?s <http://www.w3.org/2000/01/rdf-schema#comment> ?description . }
         |    OPTIONAL { ?s a ?type . }
         |  } UNION {
         |    GRAPH ?graph {
         |      ?s ?p ?o .
         |      OPTIONAL { ?s <http://www.w3.org/2000/01/rdf-schema#label> ?label . }
         |      OPTIONAL { ?s <http://www.w3.org/2000/01/rdf-schema#comment> ?description . }
         |      OPTIONAL { ?s a ?type . }
         |    }
         |  }
         |  FILTER(CONTAINS(LCASE(CONCAT(STR(?s), " ", STR(?label), " ", STR(?description))), LCASE("${_sparql_string(text)}")))
         |} LIMIT ${limit.max(0)}""".stripMargin
    _sparql(sparql).map { json =>
      _bindings(json).zipWithIndex.map { case (binding, index) =>
        RdfConcept(
          id = _binding_value(binding, "s").getOrElse(s"concept-$index"),
          label = _binding_value(binding, "label").getOrElse(_binding_value(binding, "s").getOrElse(s"concept-$index")),
          description = _binding_value(binding, "description"),
          entityType = _binding_value(binding, "type"),
          metadata = Some(s"provider=fuseki;dataset=${config.dataset}")
        )
      }
    }
  }

  override def publishConcept(concept: RdfConcept): Consequence[String] = {
    val triples = _concept_triples(concept)
    _http_post(
      _update_url,
      "update=" + URLEncoder.encode(s"INSERT DATA { $triples }", StandardCharsets.UTF_8),
      "application/x-www-form-urlencoded",
      "application/json"
    ).map(_ => "published")
  }

  override def replaceDataset(dataset: RdfDataset): Consequence[ProviderMutationResult] = {
    val graph = _dataset_iri(dataset.datasetId)
    val triples = (
      dataset.concepts.flatMap(_concept_triples_vector) ++
        dataset.relations.map(_relation_triple)
    ).mkString(" ")
    val delete = s"DELETE WHERE { GRAPH <$graph> { ?s ?p ?o . } }"
    val update =
      if (triples.isEmpty)
        delete
      else
        s"$delete; INSERT DATA { GRAPH <$graph> { $triples } }"
    _update(update).map(_ => ProviderMutationResult(
      dataset.datasetId,
      "replaced",
      dataset.concepts.size + dataset.relations.size
    ))
  }

  override def removeDataset(datasetid: String): Consequence[ProviderMutationResult] =
    _update(s"DELETE WHERE { GRAPH <${_dataset_iri(datasetid)}> { ?s ?p ?o . } }")
      .map(_ => ProviderMutationResult(datasetid, "removed", 0))

  override def explainEntity(
    entitytype: String,
    id: String,
    limit: Int
  ): Consequence[Vector[SemanticChunk]] = {
    val sparql =
      s"""SELECT ?p ?o WHERE {
         |  { <${_iri(id)}> ?p ?o . }
         |  UNION
         |  { GRAPH ?graph { <${_iri(id)}> ?p ?o . } }
         |} LIMIT ${limit.max(0)}""".stripMargin
    _sparql(sparql).map { json =>
      _bindings(json).zipWithIndex.map { case (binding, index) =>
        val predicate = _binding_value(binding, "p").getOrElse("predicate")
        val obj = _binding_value(binding, "o").getOrElse("")
        SemanticChunk(
          id = s"fuseki-$entitytype-${_chunk_id(id)}-$index",
          documentId = s"rdf-$entitytype",
          sourceId = name,
          text = s"$id $predicate $obj",
          score = Some(1.0),
          metadata = Some(s"provider=fuseki;dataset=${config.dataset};predicate=$predicate")
        )
      }
    }
  }

  private def _dataset_url: String =
    s"${config.endpoint.stripSuffix("/")}/${config.dataset}"

  private def _query_url: String =
    s"${_dataset_url}/query"

  private def _update_url: String =
    s"${_dataset_url}/update"

  private def _sparql(query: String): Consequence[Json] = {
    val body = "query=" + URLEncoder.encode(query, StandardCharsets.UTF_8)
    _http_post(
      _query_url,
      body,
      "application/x-www-form-urlencoded",
      "application/sparql-results+json"
    ).flatMap { raw =>
      parse(raw) match {
        case Right(json) => Consequence.success(json)
        case Left(error) => Consequence.failure(error.getMessage)
      }
    }
  }

  private def _update(update: String): Consequence[String] =
    _http_post(
      _update_url,
      "update=" + URLEncoder.encode(update, StandardCharsets.UTF_8),
      "application/x-www-form-urlencoded",
      "application/json"
    )

  private def _bindings(json: Json): Vector[JsonObject] =
    json.hcursor.downField("results").downField("bindings").focus
      .flatMap(_.asArray)
      .toVector
      .flatten
      .flatMap(_.asObject)

  private def _binding_value(
    binding: JsonObject,
    name: String
  ): Option[String] =
    binding(name)
      .flatMap(_.hcursor.downField("value").focus)
      .flatMap(_.asString)
      .filter(_.nonEmpty)

  private def _sparql_string(value: String): String =
    value
      .replace("\\", "\\\\")
      .replace("\"", "\\\"")
      .replace("\n", "\\n")
      .replace("\r", "\\r")
      .replace("\t", "\\t")
      .replace("\b", "\\b")
      .replace("\f", "\\f")

  private def _concept_triples(concept: RdfConcept): String =
    _concept_triples_vector(concept).mkString(" ")

  private def _concept_triples_vector(concept: RdfConcept): Vector[String] = {
    val subject = s"<${_iri(concept.id)}>"
    val label = s"""$subject <http://www.w3.org/2000/01/rdf-schema#label> "${_sparql_string(concept.label)}" ."""
    val description = concept.description.toVector.map(x =>
      s"""$subject <http://www.w3.org/2000/01/rdf-schema#comment> "${_sparql_string(x)}" ."""
    )
    val entitytype = concept.entityType.toVector.map(x =>
      s"""$subject a <${_iri(x)}> ."""
    )
    val metadata = concept.metadata.toVector.map(x =>
      s"""$subject <urn:textus:sie:metadata> "${_sparql_string(x)}" ."""
    )
    Vector(label) ++ description ++ entitytype ++ metadata
  }

  private def _relation_triple(relation: RdfRelation): String =
    s"<${_iri(relation.subject)}> <${_iri(relation.predicate)}> <${_iri(relation.target)}> ."

  private def _dataset_iri(datasetid: String): String =
    if (datasetid.startsWith("http://") || datasetid.startsWith("https://") || datasetid.startsWith("urn:"))
      _iri(datasetid)
    else
      s"urn:textus:sie:dataset:${_chunk_id(datasetid)}"

  private def _iri(value: String): String =
    value.replace("<", "").replace(">", "")

  private def _chunk_id(value: String): String =
    value.toLowerCase.replaceAll("[^a-z0-9]+", "-").stripPrefix("-").stripSuffix("-")

  private def _http_get(url: String): Consequence[String] =
    SemanticHttp.get(url, timeoutseconds = config.timeoutSeconds)
      .flatMap(_.requireSuccess(url))

  private def _http_post(
    url: String,
    body: String,
    contenttype: String,
    accept: String
  ): Consequence[String] =
    SemanticHttp.post(
      url,
      body,
      Map("Content-Type" -> contenttype, "Accept" -> accept),
      config.timeoutSeconds
    ).flatMap(_.requireSuccess(url))
}

final case class ChromaVectorDbConfig(
  endpoint: String = "http://127.0.0.1:8081",
  collection: String = "simplemodeling",
  timeoutSeconds: Int = 5,
  resiliencePolicy: ProviderResiliencePolicy = ProviderResiliencePolicy.default
) {
  def effectiveResiliencePolicy: ProviderResiliencePolicy =
    resiliencePolicy.withTimeoutSeconds(timeoutSeconds).TAKE
}

final class ChromaVectorDbProvider(config: ChromaVectorDbConfig) extends VectorDbProvider {
  override val name: String = "chroma"

  override def status(detail: Option[String]): ProviderStatus =
    _http_get(s"${config.endpoint.stripSuffix("/")}/api/v1/heartbeat") match {
      case Consequence.Success(_) =>
        ProviderStatus(
          name = name,
          kind = "vector",
          readiness = ProviderStatus.READY,
          detail = Some(s"endpoint=${config.endpoint}, collection=${config.collection}")
        )
      case Consequence.Failure(conclusion) =>
        ProviderStatus(
          name = name,
          kind = "vector",
          readiness = ProviderStatus.UNAVAILABLE,
          detail = Some(s"endpoint=${config.endpoint}, collection=${config.collection}"),
          error = Some(conclusion.display)
        )
    }

  override def registerSource(source: SemanticSource): Consequence[String] =
    _post_json(
      "sources",
      Json.obj(
        "sourceId" -> Json.fromString(source.sourceId),
        "title" -> source.title.map(Json.fromString).getOrElse(Json.Null),
        "uri" -> source.uri.map(Json.fromString).getOrElse(Json.Null),
        "content" -> Json.fromString(source.content),
        "mediaType" -> source.mediaType.map(Json.fromString).getOrElse(Json.Null),
        "metadata" -> source.metadata.map(Json.fromString).getOrElse(Json.Null)
      )
    ).map(_ => "registered")

  override def indexDocument(
    sourceid: String,
    documentid: Option[String],
    title: Option[String],
    uri: Option[String],
    content: Option[String],
    chunksize: Option[Int],
    overlap: Option[Int],
    metadata: Option[String]
  ): Consequence[IndexDocumentResult] =
    _post_json(
      "documents",
      Json.obj(
        "sourceId" -> Json.fromString(sourceid),
        "documentId" -> documentid.map(Json.fromString).getOrElse(Json.Null),
        "title" -> title.map(Json.fromString).getOrElse(Json.Null),
        "uri" -> uri.map(Json.fromString).getOrElse(Json.Null),
        "content" -> content.map(Json.fromString).getOrElse(Json.Null),
        "chunkSize" -> chunksize.map(Json.fromInt).getOrElse(Json.Null),
        "overlap" -> overlap.map(Json.fromInt).getOrElse(Json.Null),
        "metadata" -> metadata.map(Json.fromString).getOrElse(Json.Null)
      )
    ).map { json =>
      val cursor = json.hcursor
      IndexDocumentResult(
        documentId = cursor.downField("documentId").as[String].getOrElse(documentid.getOrElse(sourceid)),
        chunkCount = cursor.downField("chunkCount").as[Int].getOrElse(0),
        status = cursor.downField("status").as[String].getOrElse("indexed")
      )
    }

  override def replaceDataset(dataset: VectorDataset): Consequence[ProviderMutationResult] =
    _post_json(
      "datasets/replace",
      Json.obj(
        "datasetId" -> Json.fromString(dataset.datasetId),
        "documents" -> Json.fromValues(dataset.documents.map { document =>
          Json.obj(
            "documentId" -> Json.fromString(document.documentId),
            "title" -> document.title.map(Json.fromString).getOrElse(Json.Null),
            "uri" -> document.uri.map(Json.fromString).getOrElse(Json.Null),
            "content" -> Json.fromString(document.content),
            "metadata" -> document.metadata.map(Json.fromString).getOrElse(Json.Null)
          )
        })
      )
    ).map { json =>
      ProviderMutationResult(
        dataset.datasetId,
        json.hcursor.downField("status").as[String].getOrElse("replaced"),
        json.hcursor.downField("recordCount").as[Int].getOrElse(dataset.documents.size)
      )
    }

  override def removeDataset(datasetid: String): Consequence[ProviderMutationResult] =
    _post_json(
      "datasets/remove",
      Json.obj("datasetId" -> Json.fromString(datasetid))
    ).map { json =>
      ProviderMutationResult(
        datasetid,
        json.hcursor.downField("status").as[String].getOrElse("removed"),
        json.hcursor.downField("recordCount").as[Int].getOrElse(0)
      )
    }

  override def search(
    text: String,
    sourceid: Option[String],
    limit: Option[Int]
  ): Consequence[Vector[SemanticChunk]] =
    _post_json(
      "query",
      Json.obj(
        "text" -> Json.fromString(text),
        "sourceId" -> sourceid.map(Json.fromString).getOrElse(Json.Null),
        "limit" -> limit.map(Json.fromInt).getOrElse(Json.Null)
      )
    ).map(_chunks)

  override def rebuild(
    sourceid: Option[String],
    chunksize: Option[Int],
    overlap: Option[Int]
  ): JobResult =
    _post_json(
      "rebuild",
      Json.obj(
        "sourceId" -> sourceid.map(Json.fromString).getOrElse(Json.Null),
        "chunkSize" -> chunksize.map(Json.fromInt).getOrElse(Json.Null),
        "overlap" -> overlap.map(Json.fromInt).getOrElse(Json.Null)
      )
    ) match {
      case Consequence.Success(json) =>
        val cursor = json.hcursor
        JobResult(
          cursor.downField("jobId").as[String].getOrElse(s"chroma-${Instant.now().toEpochMilli}"),
          cursor.downField("status").as[String].getOrElse("accepted"),
          cursor.downField("processedCount").as[Int].getOrElse(0)
        )
      case _ =>
        JobResult(s"chroma-${Instant.now().toEpochMilli}", "unavailable", 0)
    }

  private def _post_json(
    path: String,
    json: Json
  ): Consequence[Json] =
    _http_post(
      s"${config.endpoint.stripSuffix("/")}/api/v1/collections/${config.collection}/$path",
      json.noSpaces,
      "application/json",
      "application/json"
    ).flatMap { raw =>
      parse(raw) match {
        case Right(value) => Consequence.success(value)
        case Left(error) => Consequence.failure(error.getMessage)
      }
    }

  private def _chunks(json: Json): Vector[SemanticChunk] =
    json.hcursor.downField("results").focus
      .flatMap(_.asArray)
      .toVector
      .flatten
      .zipWithIndex
      .map { case (item, index) =>
        val cursor = item.hcursor
        SemanticChunk(
          id = cursor.downField("id").as[String].getOrElse(s"chroma-$index"),
          documentId = cursor.downField("documentId").as[String].getOrElse(config.collection),
          sourceId = cursor.downField("sourceId").as[String].getOrElse(name),
          text = cursor.downField("text").as[String].getOrElse(""),
          score = cursor.downField("score").as[Double].toOption,
          metadata = cursor.downField("metadata").as[String].toOption
        )
      }

  private def _http_get(url: String): Consequence[String] =
    SemanticHttp.get(url, timeoutseconds = config.timeoutSeconds)
      .flatMap(_.requireSuccess(url))

  private def _http_post(
    url: String,
    body: String,
    contenttype: String,
    accept: String
  ): Consequence[String] =
    SemanticHttp.post(
      url,
      body,
      Map("Content-Type" -> contenttype, "Accept" -> accept),
      config.timeoutSeconds
    ).flatMap(_.requireSuccess(url))
}

final case class SemanticProviderDescriptor(
  rdfDb: String = "in-memory",
  vectorDb: String = "in-memory",
  fusekiEndpoint: String = "http://127.0.0.1:9030",
  fusekiDataset: String = "ds",
  chromaEndpoint: String = "http://127.0.0.1:8081",
  chromaCollection: String = "simplemodeling",
  timeoutSeconds: Int = 5,
  resiliencePolicy: ProviderResiliencePolicy = ProviderResiliencePolicy.default
) {
  def effectiveResiliencePolicy: ProviderResiliencePolicy =
    resiliencePolicy.withTimeoutSeconds(timeoutSeconds).TAKE
}

final case class SemanticProviderSet(
  rdfDb: RdfDbProvider,
  vectorDb: VectorDbProvider
)

object SemanticProviderFactory {
  def create(descriptor: SemanticProviderDescriptor): Consequence[SemanticProviderSet] =
    for {
      rdf <- _rdf_provider(descriptor)
      vector <- _vector_provider(descriptor)
    } yield SemanticProviderSet(rdf, vector)

  def inMemory(): SemanticProviderSet =
    SemanticProviderSet(new InMemoryRdfDbProvider(), new InMemoryVectorDbProvider())

  private def _rdf_provider(descriptor: SemanticProviderDescriptor): Consequence[RdfDbProvider] =
    _normalize(descriptor.rdfDb) match {
      case "in-memory" | "memory" | "in-memory-rdf" =>
        Consequence.success(new InMemoryRdfDbProvider())
      case "fuseki" =>
        Consequence.success(new FusekiRdfDbProvider(FusekiRdfDbConfig(
          endpoint = descriptor.fusekiEndpoint,
          dataset = descriptor.fusekiDataset,
          timeoutSeconds = descriptor.timeoutSeconds,
          resiliencePolicy = descriptor.effectiveResiliencePolicy
        )))
      case other =>
        Consequence.failure(s"Unknown RDF DB provider: $other")
    }

  private def _vector_provider(descriptor: SemanticProviderDescriptor): Consequence[VectorDbProvider] =
    _normalize(descriptor.vectorDb) match {
      case "in-memory" | "memory" | "in-memory-vector" =>
        Consequence.success(new InMemoryVectorDbProvider())
      case "chroma" =>
        Consequence.success(new ChromaVectorDbProvider(ChromaVectorDbConfig(
          endpoint = descriptor.chromaEndpoint,
          collection = descriptor.chromaCollection,
          timeoutSeconds = descriptor.timeoutSeconds,
          resiliencePolicy = descriptor.effectiveResiliencePolicy
        )))
      case other =>
        Consequence.failure(s"Unknown Vector DB provider: $other")
    }

  private def _normalize(p: String): String =
    p.trim.toLowerCase
}
