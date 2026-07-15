package org.simplemodeling.textus.semanticintegration.runtime

import java.net.{URI, URLEncoder}
import java.nio.charset.StandardCharsets
import scala.util.Try

import io.circe.Json
import io.circe.parser.parse
import org.goldenport.Consequence
import org.goldenport.cncf.context.ExecutionContext

/*
 * @since   May. 18, 2026
 * @version Jul. 16, 2026
 * @author  ASAMI, Tomoharu
 */
final case class FusekiInitializationConfig(
  endpoint: String = "http://127.0.0.1:9030",
  dataset: String = "ds",
  datasetId: String = "urn:textus:sie:simplemodeling-site",
  siteJsonldUrl: String = "https://www.simplemodeling.org/site.jsonld",
  ontologyBaseUrl: Option[String] = None,
  ontologyPaths: Vector[String] = Vector.empty,
  skipIfNotEmpty: Boolean = true,
  timeoutSeconds: Int = 10
)

object FusekiStoreInitializer {
  def initialize(
    config: FusekiInitializationConfig,
    executioncontext: ExecutionContext
  ): Consequence[JobResult] =
    for {
      datasetiri <- _dataset_iri(config.datasetId)
      current <- _count(config, datasetiri, executioncontext)
      result <- if (config.skipIfNotEmpty && current > 0)
        Consequence.success(JobResult(
          _job_id("initialize-fuseki", executioncontext),
          s"skipped:datasetId=${config.datasetId},triples=$current",
          current
        ))
      else
        _load(config, datasetiri, executioncontext)
    } yield result

  private def _load(
    config: FusekiInitializationConfig,
    datasetiri: String,
    executioncontext: ExecutionContext
  ): Consequence[JobResult] =
    for {
      site <- _fetch(config.siteJsonldUrl, config.timeoutSeconds, executioncontext)
      ttls <- _fetch_ttls(config, executioncontext)
      _ <- _clear(config, datasetiri, executioncontext)
      _ <- _post_data(config, datasetiri, site, "application/ld+json", executioncontext)
      loadedttl <- _post_ttls(config, datasetiri, ttls, executioncontext)
      count <- _count(config, datasetiri, executioncontext)
    } yield JobResult(
      _job_id("initialize-fuseki", executioncontext),
      s"replaced:datasetId=${config.datasetId},jsonld=1,ttl=$loadedttl,triples=$count",
      count
    )

  private def _fetch_ttls(
    config: FusekiInitializationConfig,
    executioncontext: ExecutionContext
  ): Consequence[Vector[String]] =
    config.ontologyPaths.foldLeft(Consequence.success(Vector.empty[String])) { (z, path) =>
      val url = config.ontologyBaseUrl match {
        case Some(base) if !path.startsWith("http://") && !path.startsWith("https://") =>
          s"${base.stripSuffix("/")}/${path.stripPrefix("/")}"
        case _ => path
      }
      for {
        bodies <- z
        body <- _fetch(url, config.timeoutSeconds, executioncontext)
      } yield bodies :+ body
    }

  private def _post_ttls(
    config: FusekiInitializationConfig,
    datasetiri: String,
    bodies: Vector[String],
    executioncontext: ExecutionContext
  ): Consequence[Int] =
    bodies.foldLeft(Consequence.success(0)) { (z, body) =>
      for {
        count <- z
        _ <- _post_data(config, datasetiri, body, "text/turtle", executioncontext)
      } yield count + 1
    }

  private def _clear(
    config: FusekiInitializationConfig,
    datasetiri: String,
    executioncontext: ExecutionContext
  ): Consequence[String] = {
    val update = s"DELETE WHERE { GRAPH <$datasetiri> { ?s ?p ?o . } }"
    _post(
      s"${_dataset_url(config)}/update",
      "update=" + URLEncoder.encode(update, StandardCharsets.UTF_8),
      "application/x-www-form-urlencoded",
      "application/json",
      config.timeoutSeconds,
      executioncontext
    )
  }

  private def _count(
    config: FusekiInitializationConfig,
    datasetiri: String,
    executioncontext: ExecutionContext
  ): Consequence[Int] = {
    val query = s"SELECT (COUNT(*) AS ?c) WHERE { GRAPH <$datasetiri> { ?s ?p ?o } }"
    val body = "query=" + URLEncoder.encode(query, StandardCharsets.UTF_8)
    _post(
      s"${_dataset_url(config)}/query",
      body,
      "application/x-www-form-urlencoded",
      "application/sparql-results+json",
      config.timeoutSeconds,
      executioncontext
    ).flatMap(_extract_count)
  }

  private def _post_data(
    config: FusekiInitializationConfig,
    datasetiri: String,
    body: String,
    contenttype: String,
    executioncontext: ExecutionContext
  ): Consequence[String] =
    _post(
      s"${_dataset_url(config)}/data?graph=${URLEncoder.encode(datasetiri, StandardCharsets.UTF_8)}",
      body,
      contenttype,
      "application/json",
      config.timeoutSeconds,
      executioncontext
    )

  private def _dataset_url(config: FusekiInitializationConfig): String =
    s"${config.endpoint.stripSuffix("/")}/${config.dataset}"

  private def _extract_count(value: String): Consequence[Int] =
    parse(value) match {
      case Left(error) =>
        Consequence.protocolInvalid(s"Invalid Fuseki count response: ${error.message}")
      case Right(json) =>
        val count = json.hcursor
          .downField("results")
          .downField("bindings")
          .as[Vector[Json]]
          .toOption
          .flatMap(_.headOption)
          .flatMap(_.hcursor.downField("c").get[String]("value").toOption)
          .flatMap(_.toIntOption)
        count match {
          case Some(x) if x >= 0 => Consequence.success(x)
          case _ => Consequence.protocolInvalid("Fuseki count response has no non-negative c binding")
        }
    }

  private def _dataset_iri(value: String): Consequence[String] =
    Try(URI.create(value.trim)).toOption match {
      case Some(uri) if uri.isAbsolute && Set("http", "https", "urn").contains(uri.getScheme.toLowerCase) =>
        Consequence.success(uri.toString.replace("<", "").replace(">", ""))
      case _ => Consequence.stateInvalid("Fuseki logical dataset ID must be an absolute HTTP(S) or URN IRI")
    }

  private def _fetch(
    url: String,
    timeoutseconds: Int,
    executioncontext: ExecutionContext
  ): Consequence[String] =
    SemanticHttp.get(
      url,
      timeoutseconds = timeoutseconds,
      executioncontext = Some(executioncontext)
    )
      .flatMap(_.requireSuccess(url))

  private def _post(
    url: String,
    body: String,
    contenttype: String,
    accept: String,
    timeoutseconds: Int,
    executioncontext: ExecutionContext
  ): Consequence[String] =
    SemanticHttp.post(
      url,
      body,
      Map("Content-Type" -> contenttype, "Accept" -> accept),
      timeoutseconds,
      Some(executioncontext)
    ).flatMap(_.requireSuccess(url))

  private def _job_id(prefix: String, executioncontext: ExecutionContext): String =
    s"$prefix-${executioncontext.idGeneration.opaqueId(prefix)}"
}
