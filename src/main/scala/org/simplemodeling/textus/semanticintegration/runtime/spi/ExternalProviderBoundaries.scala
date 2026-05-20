package org.simplemodeling.textus.semanticintegration.runtime.spi

import java.time.Instant
import java.time.Duration
import java.net.URI
import java.net.URLEncoder
import java.net.http.{HttpClient, HttpRequest, HttpResponse}
import java.nio.charset.StandardCharsets

import org.goldenport.Consequence
import io.circe.{Json, JsonObject}
import io.circe.parser.parse
import org.simplemodeling.textus.semanticintegration.runtime.{
  IndexDocumentResult,
  JobResult,
  SemanticChunk,
  SemanticSource
}

/*
 * @since   May. 15, 2026
 * @version May. 20, 2026
 * @author  ASAMI, Tomoharu
 */
final case class FusekiRdfDbConfig(
  endpoint: String = "http://127.0.0.1:9030",
  dataset: String = "ds",
  timeoutSeconds: Int = 5
)

final class FusekiRdfDbProvider(config: FusekiRdfDbConfig) extends RdfDbProvider {
  override val name: String = "fuseki"

  override def status(detail: Option[String]): ProviderStatus =
    _http_get(_dataset_url) match {
      case Right(_) =>
        ProviderStatus(
          name = name,
          kind = "rdf",
          readiness = ProviderStatus.READY,
          detail = Some(s"endpoint=${config.endpoint}, dataset=${config.dataset}")
        )
      case Left(error) =>
        ProviderStatus(
          name = name,
          kind = "rdf",
          readiness = ProviderStatus.UNAVAILABLE,
          detail = Some(s"endpoint=${config.endpoint}, dataset=${config.dataset}"),
          error = Some(error)
        )
    }

  override def searchConcepts(
    text: String,
    limit: Int
  ): Consequence[Vector[RdfConcept]] = {
    val sparql =
      s"""SELECT ?s ?label ?description ?type WHERE {
         |  ?s ?p ?o .
         |  OPTIONAL { ?s <http://www.w3.org/2000/01/rdf-schema#label> ?label . }
         |  OPTIONAL { ?s <http://www.w3.org/2000/01/rdf-schema#comment> ?description . }
         |  OPTIONAL { ?s a ?type . }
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

  override def explainEntity(
    entitytype: String,
    id: String,
    limit: Int
  ): Consequence[Vector[SemanticChunk]] = {
    val sparql =
      s"""SELECT ?p ?o WHERE {
         |  <${_iri(id)}> ?p ?o .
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
    value.replace("\\", "\\\\").replace("\"", "\\\"")

  private def _concept_triples(concept: RdfConcept): String = {
    val subject = s"<${_iri(concept.id)}>"
    val label = s"""$subject <http://www.w3.org/2000/01/rdf-schema#label> "${_sparql_string(concept.label)}" ."""
    val description = concept.description.toVector.map(x =>
      s"""$subject <http://www.w3.org/2000/01/rdf-schema#comment> "${_sparql_string(x)}" ."""
    )
    val entitytype = concept.entityType.toVector.map(x =>
      s"""$subject a <${_iri(x)}> ."""
    )
    (Vector(label) ++ description ++ entitytype).mkString(" ")
  }

  private def _iri(value: String): String =
    value.replace("<", "").replace(">", "")

  private def _chunk_id(value: String): String =
    value.toLowerCase.replaceAll("[^a-z0-9]+", "-").stripPrefix("-").stripSuffix("-")

  private def _http_get(url: String): Either[String, String] =
    ExternalProviderHttp.get(url, config.timeoutSeconds)

  private def _http_post(
    url: String,
    body: String,
    contenttype: String,
    accept: String
  ): Consequence[String] =
    ExternalProviderHttp.post(url, body, contenttype, accept, config.timeoutSeconds)
}

final case class ChromaVectorDbConfig(
  endpoint: String = "http://127.0.0.1:8081",
  collection: String = "simplemodeling",
  timeoutSeconds: Int = 5
)

final class ChromaVectorDbProvider(config: ChromaVectorDbConfig) extends VectorDbProvider {
  override val name: String = "chroma"

  override def status(detail: Option[String]): ProviderStatus =
    _http_get(s"${config.endpoint.stripSuffix("/")}/api/v1/heartbeat") match {
      case Right(_) =>
        ProviderStatus(
          name = name,
          kind = "vector",
          readiness = ProviderStatus.READY,
          detail = Some(s"endpoint=${config.endpoint}, collection=${config.collection}")
        )
      case Left(error) =>
        ProviderStatus(
          name = name,
          kind = "vector",
          readiness = ProviderStatus.UNAVAILABLE,
          detail = Some(s"endpoint=${config.endpoint}, collection=${config.collection}"),
          error = Some(error)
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

  private def _http_get(url: String): Either[String, String] =
    ExternalProviderHttp.get(url, config.timeoutSeconds)

  private def _http_post(
    url: String,
    body: String,
    contenttype: String,
    accept: String
  ): Consequence[String] =
    ExternalProviderHttp.post(url, body, contenttype, accept, config.timeoutSeconds)
}

private object ExternalProviderHttp {
  private val _client = HttpClient.newHttpClient()

  def get(
    url: String,
    timeoutseconds: Int
  ): Either[String, String] =
    try {
      val request = HttpRequest.newBuilder(URI.create(url))
        .version(HttpClient.Version.HTTP_1_1)
        .timeout(_timeout(timeoutseconds))
        .GET()
        .build()
      val response = _client.send(request, HttpResponse.BodyHandlers.ofString())
      if (response.statusCode() >= 200 && response.statusCode() < 300)
        Right(response.body())
      else
        Left(s"HTTP ${response.statusCode()}")
    } catch {
      case e: Exception => Left(e.getMessage)
    }

  def post(
    url: String,
    body: String,
    contenttype: String,
    accept: String,
    timeoutseconds: Int
  ): Consequence[String] =
    try {
      val request = HttpRequest.newBuilder(URI.create(url))
        .version(HttpClient.Version.HTTP_1_1)
        .timeout(_timeout(timeoutseconds))
        .header("Content-Type", contenttype)
        .header("Accept", accept)
        .POST(HttpRequest.BodyPublishers.ofString(body))
        .build()
      val response = _client.send(request, HttpResponse.BodyHandlers.ofString())
      if (response.statusCode() >= 200 && response.statusCode() < 300)
        Consequence.success(response.body())
      else
        Consequence.failure(s"HTTP ${response.statusCode()}: ${response.body()}")
    } catch {
      case e: Exception => Consequence.failure(e.getMessage)
    }

  private def _timeout(timeoutseconds: Int): Duration =
    Duration.ofSeconds(timeoutseconds.max(1).toLong)
}

final case class SemanticProviderDescriptor(
  rdfDb: String = "in-memory",
  vectorDb: String = "in-memory",
  fusekiEndpoint: String = "http://127.0.0.1:9030",
  fusekiDataset: String = "ds",
  chromaEndpoint: String = "http://127.0.0.1:8081",
  chromaCollection: String = "simplemodeling",
  timeoutSeconds: Int = 5
)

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
          timeoutSeconds = descriptor.timeoutSeconds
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
          timeoutSeconds = descriptor.timeoutSeconds
        )))
      case other =>
        Consequence.failure(s"Unknown Vector DB provider: $other")
    }

  private def _normalize(p: String): String =
    p.trim.toLowerCase
}
