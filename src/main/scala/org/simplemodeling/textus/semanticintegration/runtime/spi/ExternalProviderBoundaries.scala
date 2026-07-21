package org.simplemodeling.textus.semanticintegration.runtime.spi

import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicLong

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
 * @version Jul. 21, 2026
 * @author  ASAMI, Tomoharu
 */
final case class FusekiRdfDbConfig(
  endpoint: String = "http://127.0.0.1:9030",
  dataset: String = "ds",
  timeoutSeconds: Int = 5,
  resiliencePolicy: ProviderResiliencePolicy = ProviderResiliencePolicy.default,
  endpointSecurityPolicy: ProviderEndpointSecurityPolicy = ProviderEndpointSecurityPolicy.default,
  authentication: Option[ProviderAuthentication] = None
) {
  def effectiveResiliencePolicy: ProviderResiliencePolicy =
    resiliencePolicy.withTimeoutSeconds(timeoutSeconds).TAKE

  def validatedEndpoint: Consequence[ProviderEndpoint] =
    endpointSecurityPolicy.validate(endpoint, "Fuseki")
}

final class FusekiRdfDbProvider private[semanticintegration] (
  config: FusekiRdfDbConfig,
  transport: ProviderHttpTransport
) extends RdfDbProvider {
  def this(config: FusekiRdfDbConfig) =
    this(config, ProviderHttpTransport.default)

  private val _http_executor =
    new ProviderHttpExecutor("fuseki", config.effectiveResiliencePolicy, transport)
  private val _endpoint = config.validatedEndpoint.TAKE

  override val name: String = "fuseki"

  override def status(detail: Option[String]): ProviderStatus =
    _status(None, detail)

  private[semanticintegration] override def status(
    invocation: ProviderInvocation,
    detail: Option[String]
  ): ProviderStatus =
    _status(Some(invocation), detail)

  private def _status(
    invocation: Option[ProviderInvocation],
    detail: Option[String]
  ): ProviderStatus = {
    val providerdetail = s"endpoint=${_endpoint.origin}, dataset=${config.dataset}"
    invocation match {
      case Some(x) =>
        _http_executor.healthStatusResolving(
          x.control,
          x.executioncontext,
          _dataset_url,
          name,
          "rdf",
          providerdetail,
          () => _authentication_headers(invocation, _dataset_url)
        )
      case None =>
        ProviderAvailability.directStatus(
          name,
          "rdf",
          providerdetail,
          _http_get(None, _dataset_url)
        )
    }
  }

  override def searchConcepts(
    text: String,
    limit: Int
  ): Consequence[Vector[RdfConcept]] =
    _search_concepts(None, text, limit)

  private[semanticintegration] override def searchConcepts(
    invocation: ProviderInvocation,
    text: String,
    limit: Int
  ): Consequence[Vector[RdfConcept]] =
    _search_concepts(Some(invocation), text, limit)

  private def _search_concepts(
    invocation: Option[ProviderInvocation],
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
    _sparql(invocation, sparql).map { json =>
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

  override def publishConcept(concept: RdfConcept): Consequence[String] =
    _publish_concept(None, concept)

  private[semanticintegration] override def publishConcept(
    invocation: ProviderInvocation,
    concept: RdfConcept
  ): Consequence[String] =
    _publish_concept(Some(invocation), concept)

  private def _publish_concept(
    invocation: Option[ProviderInvocation],
    concept: RdfConcept
  ): Consequence[String] = {
    val triples = _concept_triples(concept)
    _http_post(
      invocation,
      _update_url,
      "update=" + URLEncoder.encode(s"INSERT DATA { $triples }", StandardCharsets.UTF_8),
      "application/x-www-form-urlencoded",
      "application/json"
    ).map(_ => "published")
  }

  override def replaceDataset(dataset: RdfDataset): Consequence[ProviderMutationResult] =
    _replace_dataset(None, dataset)

  private[semanticintegration] override def replaceDataset(
    invocation: ProviderInvocation,
    dataset: RdfDataset
  ): Consequence[ProviderMutationResult] =
    _replace_dataset(Some(invocation), dataset)

  private def _replace_dataset(
    invocation: Option[ProviderInvocation],
    dataset: RdfDataset
  ): Consequence[ProviderMutationResult] = {
    val graph = _dataset_iri(dataset.datasetId)
    val triples = (
      dataset.concepts.flatMap(_concept_triples_vector) ++
        dataset.relations.map(_relation_triple) ++
        dataset.metadata.toVector.map(_dataset_metadata_triple(dataset.datasetId, _))
    ).mkString(" ")
    val delete = s"DELETE WHERE { GRAPH <$graph> { ?s ?p ?o . } }"
    val update =
      if (triples.isEmpty)
        delete
      else
        s"$delete; INSERT DATA { GRAPH <$graph> { $triples } }"
    _update(invocation, update).map(_ => ProviderMutationResult(
      dataset.datasetId,
      "replaced",
      dataset.concepts.size + dataset.relations.size
    ))
  }

  override def removeDataset(datasetid: String): Consequence[ProviderMutationResult] =
    _remove_dataset(None, datasetid)

  private[semanticintegration] override def removeDataset(
    invocation: ProviderInvocation,
    datasetid: String
  ): Consequence[ProviderMutationResult] =
    _remove_dataset(Some(invocation), datasetid)

  private def _remove_dataset(
    invocation: Option[ProviderInvocation],
    datasetid: String
  ): Consequence[ProviderMutationResult] =
    _update(invocation, s"DELETE WHERE { GRAPH <${_dataset_iri(datasetid)}> { ?s ?p ?o . } }")
      .map(_ => ProviderMutationResult(datasetid, "removed", 0))

  override def inspectDataset(datasetid: String): Consequence[ProviderDatasetInventory] =
    _inspect_dataset(None, datasetid)

  private[semanticintegration] override def inspectDataset(
    invocation: ProviderInvocation,
    datasetid: String
  ): Consequence[ProviderDatasetInventory] =
    _inspect_dataset(Some(invocation), datasetid)

  private def _inspect_dataset(
    invocation: Option[ProviderInvocation],
    datasetid: String
  ): Consequence[ProviderDatasetInventory] = {
    val graph = _dataset_iri(datasetid)
    val manifest = _dataset_manifest_iri(datasetid)
    val sparql =
      s"SELECT DISTINCT ?id ?metadata WHERE { GRAPH <$graph> { " +
        s"{ ?id ?p ?o . FILTER (?id != <$manifest>) } UNION " +
        s"{ <$manifest> <urn:textus:sie:dataset-metadata> ?metadata . } " +
        "} } ORDER BY ?id"
    _sparql(invocation, sparql).map { json =>
      val bindings = _bindings(json)
      val recordids = bindings.flatMap(_binding_value(_, "id")).distinct.sorted
      val metadata = bindings.flatMap(_binding_value(_, "metadata")).headOption
      ProviderDatasetInventory(datasetid, recordids, recordids.size, metadata)
    }
  }

  override def explainEntity(
    entitytype: String,
    id: String,
    limit: Int
  ): Consequence[Vector[SemanticChunk]] =
    _explain_entity(None, entitytype, id, limit)

  private[semanticintegration] override def explainEntity(
    invocation: ProviderInvocation,
    entitytype: String,
    id: String,
    limit: Int
  ): Consequence[Vector[SemanticChunk]] =
    _explain_entity(Some(invocation), entitytype, id, limit)

  private def _explain_entity(
    invocation: Option[ProviderInvocation],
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
    _sparql(invocation, sparql).map { json =>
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
    s"${_endpoint.baseUrl}/${config.dataset}"

  private def _query_url: String =
    s"${_dataset_url}/query"

  private def _update_url: String =
    s"${_dataset_url}/update"

  private def _sparql(
    invocation: Option[ProviderInvocation],
    query: String
  ): Consequence[Json] = {
    val body = "query=" + URLEncoder.encode(query, StandardCharsets.UTF_8)
    _http_post(
      invocation,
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

  private def _update(
    invocation: Option[ProviderInvocation],
    update: String
  ): Consequence[String] =
    _http_post(
      invocation,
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

  private def _relation_triple(relation: RdfRelation): String = {
    val target =
      if (relation.objectType == "literal")
        s"\"${_sparql_string(relation.target)}\""
      else
        s"<${_iri(relation.target)}>"
    s"<${_iri(relation.subject)}> <${_iri(relation.predicate)}> $target ."
  }

  private def _dataset_metadata_triple(datasetid: String, metadata: String): String =
    s"<${_dataset_manifest_iri(datasetid)}> <urn:textus:sie:dataset-metadata> \"${_sparql_string(metadata)}\" ."

  private def _dataset_manifest_iri(datasetid: String): String =
    s"${_dataset_iri(datasetid)}:manifest"

  private def _dataset_iri(datasetid: String): String =
    if (datasetid.startsWith("http://") || datasetid.startsWith("https://") || datasetid.startsWith("urn:"))
      _iri(datasetid)
    else
      s"urn:textus:sie:dataset:${_chunk_id(datasetid)}"

  private def _iri(value: String): String =
    value.replace("<", "").replace(">", "")

  private def _chunk_id(value: String): String =
    value.toLowerCase.replaceAll("[^a-z0-9]+", "-").stripPrefix("-").stripSuffix("-")

  private def _http_get(
    invocation: Option[ProviderInvocation],
    url: String
  ): Consequence[String] =
    invocation match {
      case Some(x) =>
        _http_executor.getResolving(
          x.control,
          x.executioncontext,
          url,
          () => _authentication_headers(invocation, url)
        )
      case None =>
        _authentication_headers(invocation, url).flatMap { headers =>
          SemanticHttp.get(url, headers, config.timeoutSeconds)
            .flatMap(_.requireSuccess(url))
        }
    }

  private def _http_post(
    invocation: Option[ProviderInvocation],
    url: String,
    body: String,
    contenttype: String,
    accept: String
  ): Consequence[String] = {
    val baseheaders = Map("Content-Type" -> contenttype, "Accept" -> accept)
    invocation match {
      case Some(x) =>
        _http_executor.postResolving(
          x.control,
          x.executioncontext,
          url,
          body,
          () => _authentication_headers(invocation, url).map(baseheaders ++ _)
        )
      case None =>
        _authentication_headers(invocation, url).flatMap { authenticationheaders =>
          val headers = baseheaders ++ authenticationheaders
          SemanticHttp.post(url, body, headers, config.timeoutSeconds)
            .flatMap(_.requireSuccess(url))
        }
    }
  }

  private def _authentication_headers(
    invocation: Option[ProviderInvocation],
    url: String
  ): Consequence[Map[String, String]] =
    ProviderAuthenticationHeaders.forRequest(
      config.authentication,
      _endpoint,
      url,
      name,
      invocation
    )
}

final case class ChromaVectorDbConfig(
  endpoint: String = "http://127.0.0.1:8081",
  collection: String = "simplemodeling",
  timeoutSeconds: Int = 5,
  resiliencePolicy: ProviderResiliencePolicy = ProviderResiliencePolicy.default,
  endpointSecurityPolicy: ProviderEndpointSecurityPolicy = ProviderEndpointSecurityPolicy.default,
  authentication: Option[ProviderAuthentication] = None,
  embeddingPolicy: SemanticEmbeddingPolicy = SemanticEmbeddingPolicy.default
) {
  def effectiveResiliencePolicy: ProviderResiliencePolicy =
    resiliencePolicy.withTimeoutSeconds(timeoutSeconds).TAKE

  def validatedEndpoint: Consequence[ProviderEndpoint] =
    endpointSecurityPolicy.validate(endpoint, "Chroma")
}

final class ChromaVectorDbProvider private[semanticintegration] (
  config: ChromaVectorDbConfig,
  transport: ProviderHttpTransport
) extends VectorDbProvider {
  def this(config: ChromaVectorDbConfig) =
    this(config, ProviderHttpTransport.default)

  private val _http_executor =
    new ProviderHttpExecutor("chroma", config.effectiveResiliencePolicy, transport)
  private val _rebuild_sequence = new AtomicLong(0L)
  private val _rebuild_gate = new SemanticRebuildExecutionGate()
  private val _endpoint = config.validatedEndpoint.TAKE

  override val name: String = "chroma"

  override def status(detail: Option[String]): ProviderStatus =
    _status(None, detail)

  private[semanticintegration] override def status(
    invocation: ProviderInvocation,
    detail: Option[String]
  ): ProviderStatus =
    _status(Some(invocation), detail)

  private def _status(
    invocation: Option[ProviderInvocation],
    detail: Option[String]
  ): ProviderStatus =
    _embedding_parameters(invocation) match {
      case Consequence.Success(embedding) =>
        _status(invocation, detail, embedding)
      case Consequence.Failure(conclusion) =>
        ProviderStatus(
          name,
          "vector",
          ProviderStatus.UNAVAILABLE,
          error = Some(conclusion.display)
        )
    }

  private def _status(
    invocation: Option[ProviderInvocation],
    detail: Option[String],
    embedding: SemanticEmbeddingParameters
  ): ProviderStatus = {
    val url = s"${_endpoint.baseUrl}/api/v1/heartbeat"
    val providerdetail =
      s"endpoint=${_endpoint.origin}, collection=${config.collection}, " +
        s"embeddingProtocol=${embedding.protocolVersion}, " +
        s"embeddingModel=${embedding.model}, embeddingDimensions=${embedding.dimensions}"
    invocation match {
      case Some(x) =>
        _http_executor.healthStatusResolving(
          x.control,
          x.executioncontext,
          url,
          name,
          "vector",
          providerdetail,
          () => _authentication_headers(invocation, url),
          _validate_embedding_capabilities(_, embedding)
        )
      case None =>
        ProviderAvailability.directStatus(
          name,
          "vector",
          providerdetail,
          _http_get(None, url).flatMap { body =>
            _validate_embedding_capabilities(body, embedding).map(_ => body)
          }
        )
    }
  }

  override def registerSource(source: SemanticSource): Consequence[String] =
    _register_source(None, source)

  private[semanticintegration] override def registerSource(
    invocation: ProviderInvocation,
    source: SemanticSource
  ): Consequence[String] =
    _register_source(Some(invocation), source)

  private def _register_source(
    invocation: Option[ProviderInvocation],
    source: SemanticSource
  ): Consequence[String] =
    _post_json(
      invocation,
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
    _index_document(
      None,
      sourceid,
      documentid,
      title,
      uri,
      content,
      chunksize,
      overlap,
      metadata
    )

  private[semanticintegration] override def indexDocument(
    invocation: ProviderInvocation,
    sourceid: String,
    documentid: Option[String],
    title: Option[String],
    uri: Option[String],
    content: Option[String],
    chunksize: Option[Int],
    overlap: Option[Int],
    metadata: Option[String]
  ): Consequence[IndexDocumentResult] =
    _index_document(
      Some(invocation),
      sourceid,
      documentid,
      title,
      uri,
      content,
      chunksize,
      overlap,
      metadata
    )

  private[semanticintegration] override def indexDocument(
    sourceid: String,
    documentid: Option[String],
    title: Option[String],
    uri: Option[String],
    content: Option[String],
    indexing: SemanticIndexingParameters,
    metadata: Option[String]
  ): Consequence[IndexDocumentResult] =
    _index_document(
      None,
      sourceid,
      documentid,
      title,
      uri,
      content,
      Some(indexing.chunkSize),
      Some(indexing.overlap),
      metadata,
      Some(indexing)
    )

  private[semanticintegration] override def indexDocument(
    sourceid: String,
    documentid: Option[String],
    title: Option[String],
    uri: Option[String],
    content: Option[String],
    indexing: SemanticIndexingParameters,
    providercapacity: SemanticProviderCapacityParameters,
    metadata: Option[String]
  ): Consequence[IndexDocumentResult] =
    _index_document(
      None,
      sourceid,
      documentid,
      title,
      uri,
      content,
      Some(indexing.chunkSize),
      Some(indexing.overlap),
      metadata,
      Some(indexing),
      Some(providercapacity)
    )

  private[semanticintegration] override def indexDocument(
    invocation: ProviderInvocation,
    sourceid: String,
    documentid: Option[String],
    title: Option[String],
    uri: Option[String],
    content: Option[String],
    indexing: SemanticIndexingParameters,
    providercapacity: SemanticProviderCapacityParameters,
    metadata: Option[String]
  ): Consequence[IndexDocumentResult] =
    _index_document(
      Some(invocation),
      sourceid,
      documentid,
      title,
      uri,
      content,
      Some(indexing.chunkSize),
      Some(indexing.overlap),
      metadata,
      Some(indexing),
      Some(providercapacity)
    )

  private[semanticintegration] override def indexDocument(
    invocation: ProviderInvocation,
    sourceid: String,
    documentid: Option[String],
    title: Option[String],
    uri: Option[String],
    content: Option[String],
    indexing: SemanticIndexingParameters,
    metadata: Option[String]
  ): Consequence[IndexDocumentResult] =
    _index_document(
      Some(invocation),
      sourceid,
      documentid,
      title,
      uri,
      content,
      Some(indexing.chunkSize),
      Some(indexing.overlap),
      metadata,
      Some(indexing)
    )

  private def _index_document(
    invocation: Option[ProviderInvocation],
    sourceid: String,
    documentid: Option[String],
    title: Option[String],
    uri: Option[String],
    content: Option[String],
    chunksize: Option[Int],
    overlap: Option[Int],
    metadata: Option[String],
    indexing: Option[SemanticIndexingParameters] = None,
    providercapacity: Option[SemanticProviderCapacityParameters] = None
  ): Consequence[IndexDocumentResult] =
    content.fold(Consequence.success(()))(text =>
      indexing.fold(Consequence.success(()))(_.validateContent(text))
    ).flatMap { _ =>
      _post_embedding_json(
        invocation,
        "documents",
        Json.obj(
          "sourceId" -> Json.fromString(sourceid),
          "documentId" -> documentid.map(Json.fromString).getOrElse(Json.Null),
          "title" -> title.map(Json.fromString).getOrElse(Json.Null),
          "uri" -> uri.map(Json.fromString).getOrElse(Json.Null),
          "content" -> content.map(Json.fromString).getOrElse(Json.Null),
          "chunkSize" -> chunksize.map(Json.fromInt).getOrElse(Json.Null),
          "overlap" -> overlap.map(Json.fromInt).getOrElse(Json.Null),
          "maximumDocumentCharacters" -> indexing
            .map(x => Json.fromInt(x.maximumDocumentCharacters))
            .getOrElse(Json.Null),
          "maximumChunksPerDocument" -> indexing
            .map(x => Json.fromInt(x.maximumChunksPerDocument))
            .getOrElse(Json.Null),
          "maximumDocumentsPerDataset" -> providercapacity
            .map(x => Json.fromInt(x.maximumDocumentsPerDataset))
            .getOrElse(Json.Null),
          "maximumChunksPerDataset" -> providercapacity
            .map(x => Json.fromInt(x.maximumChunksPerDataset))
            .getOrElse(Json.Null),
          "maximumProviderDocuments" -> providercapacity
            .map(x => Json.fromInt(x.maximumProviderDocuments))
            .getOrElse(Json.Null),
          "maximumProviderChunks" -> providercapacity
            .map(x => Json.fromInt(x.maximumProviderChunks))
            .getOrElse(Json.Null),
          "metadata" -> metadata.map(Json.fromString).getOrElse(Json.Null)
        )
      ).map { json =>
        val cursor = json.hcursor
        val result = IndexDocumentResult(
          documentId = cursor.downField("documentId").as[String].getOrElse(documentid.getOrElse(sourceid)),
          chunkCount = cursor.downField("chunkCount").as[Int].getOrElse(0),
          status = cursor.downField("status").as[String].getOrElse("indexed")
        )
        val validation = for {
          _ <- indexing.fold(Consequence.success(()))(_.validateChunkCount(result.chunkCount))
          _ <- _validate_provider_counts(json, providercapacity)
        } yield ()
        (result, validation)
      }.flatMap { case (result, validation) => validation.map(_ => result) }
    }

  override def replaceDataset(dataset: VectorDataset): Consequence[ProviderMutationResult] =
    _replace_dataset(None, dataset)

  private[semanticintegration] override def replaceDataset(
    invocation: ProviderInvocation,
    dataset: VectorDataset
  ): Consequence[ProviderMutationResult] =
    _replace_dataset(Some(invocation), dataset)

  private[semanticintegration] override def replaceDataset(
    dataset: VectorDataset,
    indexing: SemanticIndexingParameters
  ): Consequence[ProviderMutationResult] =
    _replace_dataset(None, dataset, Some(indexing))

  private[semanticintegration] override def replaceDataset(
    invocation: ProviderInvocation,
    dataset: VectorDataset,
    indexing: SemanticIndexingParameters
  ): Consequence[ProviderMutationResult] =
    _replace_dataset(Some(invocation), dataset, Some(indexing))

  private[semanticintegration] override def replaceDataset(
    dataset: VectorDataset,
    indexing: SemanticIndexingParameters,
    providercapacity: SemanticProviderCapacityParameters
  ): Consequence[ProviderMutationResult] =
    _replace_dataset(None, dataset, Some(indexing), Some(providercapacity))

  private[semanticintegration] override def replaceDataset(
    invocation: ProviderInvocation,
    dataset: VectorDataset,
    indexing: SemanticIndexingParameters,
    providercapacity: SemanticProviderCapacityParameters
  ): Consequence[ProviderMutationResult] =
    _replace_dataset(
      Some(invocation),
      dataset,
      Some(indexing),
      Some(providercapacity)
    )

  private def _replace_dataset(
    invocation: Option[ProviderInvocation],
    dataset: VectorDataset,
    indexing: Option[SemanticIndexingParameters] = None,
    providercapacity: Option[SemanticProviderCapacityParameters] = None
  ): Consequence[ProviderMutationResult] =
    dataset.documents.foldLeft(Consequence.success(())) { (z, document) =>
      z.flatMap(_ => indexing.fold(Consequence.success(()))(_.validateContent(document.content)))
    }.flatMap(_ => _validate_dataset_capacity(dataset, indexing, providercapacity)).flatMap { _ =>
      _post_embedding_json(
        invocation,
        "datasets/replace",
        Json.obj(
          "datasetId" -> Json.fromString(dataset.datasetId),
          "metadata" -> dataset.metadata.map(Json.fromString).getOrElse(Json.Null),
          "chunkSize" -> indexing.map(x => Json.fromInt(x.chunkSize)).getOrElse(Json.Null),
          "overlap" -> indexing.map(x => Json.fromInt(x.overlap)).getOrElse(Json.Null),
          "maximumDocumentCharacters" -> indexing
            .map(x => Json.fromInt(x.maximumDocumentCharacters))
            .getOrElse(Json.Null),
          "maximumChunksPerDocument" -> indexing
            .map(x => Json.fromInt(x.maximumChunksPerDocument))
            .getOrElse(Json.Null),
          "maximumDocumentsPerDataset" -> providercapacity
            .map(x => Json.fromInt(x.maximumDocumentsPerDataset))
            .getOrElse(Json.Null),
          "maximumChunksPerDataset" -> providercapacity
            .map(x => Json.fromInt(x.maximumChunksPerDataset))
            .getOrElse(Json.Null),
          "maximumProviderDocuments" -> providercapacity
            .map(x => Json.fromInt(x.maximumProviderDocuments))
            .getOrElse(Json.Null),
          "maximumProviderChunks" -> providercapacity
            .map(x => Json.fromInt(x.maximumProviderChunks))
            .getOrElse(Json.Null),
          "documents" -> Json.fromValues(dataset.documents.map { document =>
            Json.obj(
              "documentId" -> Json.fromString(document.documentId),
              "sourceId" -> document.sourceId.map(Json.fromString).getOrElse(Json.Null),
              "title" -> document.title.map(Json.fromString).getOrElse(Json.Null),
              "uri" -> document.uri.map(Json.fromString).getOrElse(Json.Null),
              "content" -> Json.fromString(document.content),
              "metadata" -> document.metadata.map(Json.fromString).getOrElse(Json.Null)
            )
          })
        )
      ).flatMap { json =>
        val result = ProviderMutationResult(
          dataset.datasetId,
          json.hcursor.downField("status").as[String].getOrElse("replaced"),
          json.hcursor.downField("recordCount").as[Int].getOrElse(dataset.documents.size)
        )
        _validate_provider_counts(json, providercapacity).map(_ => result)
      }
    }

  override def removeDataset(datasetid: String): Consequence[ProviderMutationResult] =
    _remove_dataset(None, datasetid)

  private[semanticintegration] override def removeDataset(
    invocation: ProviderInvocation,
    datasetid: String
  ): Consequence[ProviderMutationResult] =
    _remove_dataset(Some(invocation), datasetid)

  private def _remove_dataset(
    invocation: Option[ProviderInvocation],
    datasetid: String
  ): Consequence[ProviderMutationResult] =
    _post_json(
      invocation,
      "datasets/remove",
      Json.obj("datasetId" -> Json.fromString(datasetid))
    ).map { json =>
      ProviderMutationResult(
        datasetid,
        json.hcursor.downField("status").as[String].getOrElse("removed"),
        json.hcursor.downField("recordCount").as[Int].getOrElse(0)
      )
    }

  override def inspectDataset(datasetid: String): Consequence[ProviderDatasetInventory] =
    _inspect_dataset(None, datasetid)

  private[semanticintegration] override def inspectDataset(
    invocation: ProviderInvocation,
    datasetid: String
  ): Consequence[ProviderDatasetInventory] =
    _inspect_dataset(Some(invocation), datasetid)

  private def _inspect_dataset(
    invocation: Option[ProviderInvocation],
    datasetid: String
  ): Consequence[ProviderDatasetInventory] =
    _post_json(
      invocation,
      "datasets/inspect",
      Json.obj("datasetId" -> Json.fromString(datasetid))
    ).flatMap { json =>
      val cursor = json.hcursor
      cursor.downField("datasetId").as[String] match {
        case Right(responseid) if responseid == datasetid =>
          cursor.downField("documentIds").as[Vector[String]] match {
            case Right(documentids) => Consequence.success(ProviderDatasetInventory(
              datasetid,
              documentids.distinct.sorted,
              cursor.downField("recordCount").as[Int].getOrElse(0),
              cursor.downField("metadata").as[Option[String]].getOrElse(None)
            ))
            case Left(error) => Consequence.operationInvalid(
              s"Chroma dataset inspection document IDs are invalid: ${error.getMessage}"
            )
          }
        case Right(_) => Consequence.operationInvalid(
          "Chroma dataset inspection returned another dataset identity"
        )
        case Left(error) => Consequence.operationInvalid(
          s"Chroma dataset inspection identity is invalid: ${error.getMessage}"
        )
      }
    }

  override def search(
    text: String,
    sourceid: Option[String],
    limit: Option[Int]
  ): Consequence[Vector[SemanticChunk]] =
    _search(None, text, sourceid, limit)

  private[semanticintegration] override def search(
    invocation: ProviderInvocation,
    text: String,
    sourceid: Option[String],
    limit: Option[Int]
  ): Consequence[Vector[SemanticChunk]] =
    _search(Some(invocation), text, sourceid, limit)

  private def _search(
    invocation: Option[ProviderInvocation],
    text: String,
    sourceid: Option[String],
    limit: Option[Int]
  ): Consequence[Vector[SemanticChunk]] =
    _post_embedding_json(
      invocation,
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
    _rebuild(None, sourceid, chunksize, overlap)

  private[semanticintegration] override def rebuild(
    invocation: ProviderInvocation,
    sourceid: Option[String],
    chunksize: Option[Int],
    overlap: Option[Int]
  ): JobResult =
    _rebuild(Some(invocation), sourceid, chunksize, overlap)

  private[semanticintegration] override def rebuild(
    sourceid: Option[String],
    indexing: SemanticIndexingParameters,
    providercapacity: SemanticProviderCapacityParameters
  ): JobResult =
    _rebuild(
      None,
      sourceid,
      Some(indexing.chunkSize),
      Some(indexing.overlap),
      Some(indexing),
      Some(providercapacity)
    )

  private[semanticintegration] override def rebuild(
    invocation: ProviderInvocation,
    sourceid: Option[String],
    indexing: SemanticIndexingParameters,
    providercapacity: SemanticProviderCapacityParameters
  ): JobResult =
    _rebuild(
      Some(invocation),
      sourceid,
      Some(indexing.chunkSize),
      Some(indexing.overlap),
      Some(indexing),
      Some(providercapacity)
    )

  private[semanticintegration] override def rebuild(
    sourceid: Option[String],
    indexing: SemanticIndexingParameters,
    providercapacity: SemanticProviderCapacityParameters,
    rebuildexecution: SemanticRebuildExecutionParameters
  ): JobResult = {
    val jobid = _rebuild_job_id(None)
    _rebuild_gate.execute(jobid, rebuildexecution) {
      _rebuild(
        None,
        sourceid,
        Some(indexing.chunkSize),
        Some(indexing.overlap),
        Some(indexing),
        Some(providercapacity),
        Some(rebuildexecution),
        Some(jobid)
      )
    }
  }

  private[semanticintegration] override def rebuild(
    invocation: ProviderInvocation,
    sourceid: Option[String],
    indexing: SemanticIndexingParameters,
    providercapacity: SemanticProviderCapacityParameters,
    rebuildexecution: SemanticRebuildExecutionParameters
  ): JobResult = {
    val jobid = _rebuild_job_id(Some(invocation))
    _rebuild_gate.execute(jobid, rebuildexecution) {
      _rebuild(
        Some(invocation),
        sourceid,
        Some(indexing.chunkSize),
        Some(indexing.overlap),
        Some(indexing),
        Some(providercapacity),
        Some(rebuildexecution),
        Some(jobid)
      )
    }
  }

  private def _rebuild(
    invocation: Option[ProviderInvocation],
    sourceid: Option[String],
    chunksize: Option[Int],
    overlap: Option[Int],
    indexing: Option[SemanticIndexingParameters] = None,
    providercapacity: Option[SemanticProviderCapacityParameters] = None,
    rebuildexecution: Option[SemanticRebuildExecutionParameters] = None,
    fallbackjobid: Option[String] = None
  ): JobResult =
    _embedding_parameters(invocation) match {
      case Consequence.Success(embedding) => _post_embedding_json(
        invocation,
        "rebuild",
        Json.obj(
          "sourceId" -> sourceid.map(Json.fromString).getOrElse(Json.Null),
          "chunkSize" -> chunksize.map(Json.fromInt).getOrElse(Json.Null),
          "overlap" -> overlap.map(Json.fromInt).getOrElse(Json.Null),
          "maximumDocumentCharacters" -> indexing
            .map(x => Json.fromInt(x.maximumDocumentCharacters))
            .getOrElse(Json.Null),
          "maximumChunksPerDocument" -> indexing
            .map(x => Json.fromInt(x.maximumChunksPerDocument))
            .getOrElse(Json.Null),
          "maximumDocumentsPerDataset" -> providercapacity
            .map(x => Json.fromInt(x.maximumDocumentsPerDataset))
            .getOrElse(Json.Null),
          "maximumChunksPerDataset" -> providercapacity
            .map(x => Json.fromInt(x.maximumChunksPerDataset))
            .getOrElse(Json.Null),
          "maximumProviderDocuments" -> providercapacity
            .map(x => Json.fromInt(x.maximumProviderDocuments))
            .getOrElse(Json.Null),
          "maximumProviderChunks" -> providercapacity
            .map(x => Json.fromInt(x.maximumProviderChunks))
            .getOrElse(Json.Null),
          "batchSize" -> rebuildexecution
            .map(x => Json.fromInt(x.batchSize))
            .getOrElse(Json.Null),
          "maximumConcurrentJobs" -> rebuildexecution
            .map(x => Json.fromInt(x.maximumConcurrentJobs))
            .getOrElse(Json.Null)
        ),
        embedding
      ) match {
        case Consequence.Success(json) =>
          val cursor = json.hcursor
          val result = JobResult(
            cursor.downField("jobId").as[String].getOrElse(
              fallbackjobid.getOrElse(_rebuild_job_id(invocation))
            ),
            cursor.downField("status").as[String].getOrElse("accepted"),
            cursor.downField("processedCount").as[Int].getOrElse(0)
          )
          _validate_provider_counts(json, providercapacity) match {
            case Consequence.Success(_) => result
            case Consequence.Failure(_) => JobResult(result.jobId, "invalid", 0)
          }
        case Consequence.Failure(_) =>
          JobResult(fallbackjobid.getOrElse(_rebuild_job_id(invocation)), "unavailable", 0)
      }
      case Consequence.Failure(_) =>
        JobResult(fallbackjobid.getOrElse(_rebuild_job_id(invocation)), "invalid", 0)
    }

  override def getRebuildStatus(jobid: String): JobResult =
    _rebuild_job_operation(None, "rebuild/status", jobid, jobid)

  private[semanticintegration] override def getRebuildStatus(
    invocation: ProviderInvocation,
    jobid: String
  ): JobResult =
    _rebuild_job_operation(Some(invocation), "rebuild/status", jobid, jobid)

  override def cancelRebuild(jobid: String): JobResult =
    _rebuild_job_operation(None, "rebuild/cancel", jobid, jobid)

  private[semanticintegration] override def cancelRebuild(
    invocation: ProviderInvocation,
    jobid: String
  ): JobResult =
    _rebuild_job_operation(Some(invocation), "rebuild/cancel", jobid, jobid)

  override def retryRebuild(jobid: String): JobResult =
    _rebuild_job_operation(None, "rebuild/retry", jobid, _rebuild_job_id(None))

  private[semanticintegration] override def retryRebuild(
    invocation: ProviderInvocation,
    jobid: String
  ): JobResult =
    _rebuild_job_operation(
      Some(invocation),
      "rebuild/retry",
      jobid,
      _rebuild_job_id(Some(invocation))
    )

  private def _rebuild_job_operation(
    invocation: Option[ProviderInvocation],
    path: String,
    jobid: String,
    fallbackjobid: String
  ): JobResult =
    _post_json(
      invocation,
      path,
      Json.obj("jobId" -> Json.fromString(jobid))
    ) match {
      case Consequence.Success(json) =>
        val cursor = json.hcursor
        JobResult(
          cursor.downField("jobId").as[String].getOrElse(fallbackjobid),
          cursor.downField("status").as[String].getOrElse("unknown"),
          cursor.downField("processedCount").as[Int].getOrElse(0)
        )
      case Consequence.Failure(_) =>
        JobResult(fallbackjobid, "unavailable", 0)
    }

  private def _validate_dataset_capacity(
    dataset: VectorDataset,
    indexing: Option[SemanticIndexingParameters],
    providercapacity: Option[SemanticProviderCapacityParameters]
  ): Consequence[Unit] =
    (indexing, providercapacity) match {
      case (Some(indexingparameters), Some(providerparameters)) =>
        val chunks = dataset.documents.foldLeft(0L) { (z, document) =>
          z + indexingparameters.estimatedChunkCount(document.content).toLong
        }.min(Int.MaxValue.toLong).toInt
        providerparameters.validateDataset(dataset.documents.size, chunks)
      case _ => Consequence.success(())
    }

  private def _validate_provider_counts(
    json: Json,
    providercapacity: Option[SemanticProviderCapacityParameters]
  ): Consequence[Unit] =
    providercapacity.fold(Consequence.success(())) { parameters =>
      val cursor = json.hcursor
      val documents = cursor.downField("providerDocumentCount").as[Int].toOption
      val chunks = cursor.downField("providerChunkCount").as[Int].toOption
      if (documents.isEmpty && chunks.isEmpty)
        Consequence.success(())
      else
        parameters.validateProvider(documents.getOrElse(0), chunks.getOrElse(0))
    }

  private def _post_json(
    invocation: Option[ProviderInvocation],
    path: String,
    json: Json
  ): Consequence[Json] =
    _http_post(
      invocation,
      s"${_endpoint.baseUrl}/api/v1/collections/${config.collection}/$path",
      json.noSpaces,
      "application/json",
      "application/json"
    ).flatMap { raw =>
      parse(raw) match {
        case Right(value) => Consequence.success(value)
        case Left(error) => Consequence.failure(error.getMessage)
      }
    }

  private def _post_embedding_json(
    invocation: Option[ProviderInvocation],
    path: String,
    json: Json
  ): Consequence[Json] =
    _embedding_parameters(invocation).flatMap { embedding =>
      _post_embedding_json(invocation, path, json, embedding)
    }

  private def _post_embedding_json(
    invocation: Option[ProviderInvocation],
    path: String,
    json: Json,
    embedding: SemanticEmbeddingParameters
  ): Consequence[Json] =
    _post_json(
      invocation,
      path,
      json.deepMerge(Json.obj("embedding" -> _embedding_json(embedding)))
    ).flatMap(_validate_embedding_response(_, embedding))

  private def _embedding_parameters(
    invocation: Option[ProviderInvocation]
  ): Consequence[SemanticEmbeddingParameters] =
    invocation match {
      case Some(x) => x.control.resolveEmbedding(config.embeddingPolicy)
      case None => Consequence.success(config.embeddingPolicy.parameters)
    }

  private def _embedding_json(embedding: SemanticEmbeddingParameters): Json =
    Json.obj(
      "protocolVersion" -> Json.fromString(embedding.protocolVersion),
      "model" -> Json.fromString(embedding.model),
      "dimensions" -> Json.fromInt(embedding.dimensions),
      "requestBatchSize" -> Json.fromInt(embedding.requestBatchSize),
      "timeoutSeconds" -> Json.fromInt(embedding.timeoutSeconds)
    )

  private def _validate_embedding_response(
    json: Json,
    expected: SemanticEmbeddingParameters
  ): Consequence[Json] = {
    val cursor = json.hcursor.downField("embedding")
    val compatible =
      cursor.get[String]("protocolVersion").toOption.contains(expected.protocolVersion) &&
        cursor.get[String]("model").toOption.contains(expected.model) &&
        cursor.get[Int]("dimensions").toOption.contains(expected.dimensions) &&
        cursor.get[Int]("requestBatchSize").toOption.contains(expected.requestBatchSize) &&
        cursor.get[Int]("timeoutSeconds").toOption.contains(expected.timeoutSeconds)
    if (compatible)
      Consequence.success(json)
    else
      Consequence.operationInvalid(
        "Chroma embedding provider is incompatible with the requested contract"
      )
  }

  private def _validate_embedding_capabilities(
    body: String,
    expected: SemanticEmbeddingParameters
  ): Consequence[Unit] =
    parse(body) match {
      case Right(json) =>
        val cursor = json.hcursor.downField("embedding")
        val compatible =
          cursor.get[String]("protocolVersion").toOption.contains(expected.protocolVersion) &&
            cursor.get[String]("model").toOption.contains(expected.model) &&
            cursor.get[Int]("dimensions").toOption.contains(expected.dimensions) &&
            cursor.get[Int]("maximumBatchSize").toOption.exists(_ >= expected.requestBatchSize) &&
            cursor.get[Int]("maximumTimeoutSeconds").toOption.exists(_ >= expected.timeoutSeconds)
        if (compatible)
          Consequence.success(())
        else
          Consequence.operationInvalid(
            "Chroma embedding provider heartbeat is incompatible with the requested contract"
          )
      case Left(_) =>
        Consequence.operationInvalid(
          "Chroma embedding provider heartbeat is not valid JSON"
        )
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

  private def _rebuild_job_id(invocation: Option[ProviderInvocation]): String =
    invocation
      .map(x => s"chroma-${x.executioncontext.idGeneration.opaqueId("chroma-rebuild")}")
      .getOrElse(s"chroma-legacy-${_rebuild_sequence.incrementAndGet()}")

  private def _http_get(
    invocation: Option[ProviderInvocation],
    url: String
  ): Consequence[String] =
    invocation match {
      case Some(x) =>
        _http_executor.getResolving(
          x.control,
          x.executioncontext,
          url,
          () => _authentication_headers(invocation, url)
        )
      case None =>
        _authentication_headers(invocation, url).flatMap { headers =>
          SemanticHttp.get(url, headers, config.timeoutSeconds)
            .flatMap(_.requireSuccess(url))
        }
    }

  private def _http_post(
    invocation: Option[ProviderInvocation],
    url: String,
    body: String,
    contenttype: String,
    accept: String
  ): Consequence[String] = {
    val baseheaders = Map("Content-Type" -> contenttype, "Accept" -> accept)
    invocation match {
      case Some(x) =>
        _http_executor.postResolving(
          x.control,
          x.executioncontext,
          url,
          body,
          () => _authentication_headers(invocation, url).map(baseheaders ++ _)
        )
      case None =>
        _authentication_headers(invocation, url).flatMap { authenticationheaders =>
          val headers = baseheaders ++ authenticationheaders
          SemanticHttp.post(url, body, headers, config.timeoutSeconds)
            .flatMap(_.requireSuccess(url))
        }
    }
  }

  private def _authentication_headers(
    invocation: Option[ProviderInvocation],
    url: String
  ): Consequence[Map[String, String]] =
    ProviderAuthenticationHeaders.forRequest(
      config.authentication,
      _endpoint,
      url,
      name,
      invocation
    )
}

final case class SemanticProviderDescriptor(
  rdfDb: String = "in-memory",
  vectorDb: String = "in-memory",
  fusekiEndpoint: String = "http://127.0.0.1:9030",
  fusekiDataset: String = "ds",
  chromaEndpoint: String = "http://127.0.0.1:8081",
  chromaCollection: String = "simplemodeling",
  timeoutSeconds: Int = 5,
  resiliencePolicy: ProviderResiliencePolicy = ProviderResiliencePolicy.default,
  endpointSecurityPolicy: ProviderEndpointSecurityPolicy = ProviderEndpointSecurityPolicy.default,
  fusekiAuthentication: Option[ProviderAuthentication] = None,
  chromaAuthentication: Option[ProviderAuthentication] = None,
  embeddingPolicy: SemanticEmbeddingPolicy = SemanticEmbeddingPolicy.default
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
        val config = FusekiRdfDbConfig(
          endpoint = descriptor.fusekiEndpoint,
          dataset = descriptor.fusekiDataset,
          timeoutSeconds = descriptor.timeoutSeconds,
          resiliencePolicy = descriptor.effectiveResiliencePolicy,
          endpointSecurityPolicy = descriptor.endpointSecurityPolicy,
          authentication = descriptor.fusekiAuthentication
        )
        config.validatedEndpoint.map(_ => new FusekiRdfDbProvider(config): RdfDbProvider)
      case other =>
        Consequence.failure(s"Unknown RDF DB provider: $other")
    }

  private def _vector_provider(descriptor: SemanticProviderDescriptor): Consequence[VectorDbProvider] =
    _normalize(descriptor.vectorDb) match {
      case "in-memory" | "memory" | "in-memory-vector" =>
        Consequence.success(new InMemoryVectorDbProvider())
      case "chroma" =>
        val config = ChromaVectorDbConfig(
          endpoint = descriptor.chromaEndpoint,
          collection = descriptor.chromaCollection,
          timeoutSeconds = descriptor.timeoutSeconds,
          resiliencePolicy = descriptor.effectiveResiliencePolicy,
          endpointSecurityPolicy = descriptor.endpointSecurityPolicy,
          authentication = descriptor.chromaAuthentication,
          embeddingPolicy = descriptor.embeddingPolicy
        )
        config.validatedEndpoint.map(_ => new ChromaVectorDbProvider(config): VectorDbProvider)
      case other =>
        Consequence.failure(s"Unknown Vector DB provider: $other")
    }

  private def _normalize(p: String): String =
    p.trim.toLowerCase
}
