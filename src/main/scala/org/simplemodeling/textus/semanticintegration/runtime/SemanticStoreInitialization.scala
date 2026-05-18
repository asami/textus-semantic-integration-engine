package org.simplemodeling.textus.semanticintegration.runtime

import java.net.URI
import java.net.URLEncoder
import java.net.http.{HttpClient, HttpRequest, HttpResponse}
import java.nio.charset.StandardCharsets
import java.time.Duration
import java.time.Instant

import org.goldenport.Consequence

/*
 * @since   May. 18, 2026
 * @version May. 18, 2026
 * @author  ASAMI, Tomoharu
 */
final case class FusekiInitializationConfig(
  endpoint: String = "http://127.0.0.1:9030",
  dataset: String = "ds",
  siteJsonldUrl: String = "https://www.simplemodeling.org/site.jsonld",
  ontologyBaseUrl: Option[String] = None,
  ontologyPaths: Vector[String] = Vector.empty,
  skipIfNotEmpty: Boolean = true,
  timeoutSeconds: Int = 10
)

object FusekiStoreInitializer {
  private val _fallback_site_jsonld =
    """{
      |  "@context": {
      |    "rdfs": "http://www.w3.org/2000/01/rdf-schema#",
      |    "label": "rdfs:label",
      |    "comment": "rdfs:comment",
      |    "type": "@type"
      |  },
      |  "@id": "https://www.simplemodeling.org/knowledge/textus-sie",
      |  "type": "https://www.simplemodeling.org/ontology/Component",
      |  "label": "Semantic Integration Engine",
      |  "comment": "Semantic retrieval provider for RDF and vector knowledge."
      |}""".stripMargin

  def initialize(config: FusekiInitializationConfig): Consequence[JobResult] =
    for {
      current <- _count(config)
      result <- if (config.skipIfNotEmpty && current > 0)
        Consequence.success(JobResult(_job_id("initialize-fuseki"), s"skipped:triples=$current", current))
      else
        _load(config)
    } yield result

  private def _load(config: FusekiInitializationConfig): Consequence[JobResult] =
    for {
      site <- _fetch_or_fallback(config.siteJsonldUrl, config.timeoutSeconds, _fallback_site_jsonld)
      _ <- _post_data(config, site, "application/ld+json")
      loadedttl = _load_ttls(config)
      count <- _count_or_default(config, 1)
    } yield JobResult(
      _job_id("initialize-fuseki"),
      s"loaded:jsonld=1,ttl=$loadedttl,triples=$count",
      count
    )

  private def _load_ttls(config: FusekiInitializationConfig): Int =
    config.ontologyPaths.flatMap { path =>
      val url = config.ontologyBaseUrl match {
        case Some(base) if !path.startsWith("http://") && !path.startsWith("https://") =>
          s"${base.stripSuffix("/")}/${path.stripPrefix("/")}"
        case _ => path
      }
      _fetch(url, config.timeoutSeconds).toOption.flatMap { body =>
        _post_data(config, body, "text/turtle").toOption.map(_ => 1)
      }
    }.sum

  private def _fetch_or_fallback(
    url: String,
    timeoutseconds: Int,
    fallback: String
  ): Consequence[String] =
    _fetch(url, timeoutseconds) match {
      case Consequence.Success(value) => Consequence.success(value)
      case _ => Consequence.success(fallback)
    }

  private def _count_or_default(
    config: FusekiInitializationConfig,
    defaultvalue: Int
  ): Consequence[Int] =
    _count(config) match {
      case Consequence.Success(value) => Consequence.success(value)
      case _ => Consequence.success(defaultvalue)
    }

  private def _count(config: FusekiInitializationConfig): Consequence[Int] = {
    val query = "SELECT (COUNT(*) AS ?c) WHERE { ?s ?p ?o }"
    val body = "query=" + URLEncoder.encode(query, StandardCharsets.UTF_8)
    _post(
      s"${_dataset_url(config)}/query",
      body,
      "application/x-www-form-urlencoded",
      "application/sparql-results+json",
      config.timeoutSeconds
    ).map(_extract_count)
  }

  private def _post_data(
    config: FusekiInitializationConfig,
    body: String,
    contenttype: String
  ): Consequence[String] =
    _post(
      s"${_dataset_url(config)}/data",
      body,
      contenttype,
      "application/json",
      config.timeoutSeconds
    )

  private def _dataset_url(config: FusekiInitializationConfig): String =
    s"${config.endpoint.stripSuffix("/")}/${config.dataset}"

  private def _extract_count(value: String): Int =
    """"value"\s*:\s*"([0-9]+)"""".r.findFirstMatchIn(value)
      .flatMap(x => scala.util.Try(x.group(1).toInt).toOption)
      .getOrElse(0)

  private def _fetch(url: String, timeoutseconds: Int): Consequence[String] =
    try {
      val request = HttpRequest.newBuilder(URI.create(url))
        .timeout(_timeout(timeoutseconds))
        .GET()
        .build()
      val response = _client.send(request, HttpResponse.BodyHandlers.ofString())
      if (response.statusCode() >= 200 && response.statusCode() < 300)
        Consequence.success(response.body())
      else
        Consequence.failure(s"HTTP ${response.statusCode()} while fetching $url")
    } catch {
      case e: Exception => Consequence.failure(e.getMessage)
    }

  private def _post(
    url: String,
    body: String,
    contenttype: String,
    accept: String,
    timeoutseconds: Int
  ): Consequence[String] =
    try {
      val request = HttpRequest.newBuilder(URI.create(url))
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

  private def _job_id(prefix: String): String =
    s"$prefix-${Instant.now().toEpochMilli}"

  private val _client = HttpClient.newHttpClient()
}
