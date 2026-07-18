package org.simplemodeling.textus.semanticintegration.runtime

import java.net.URI
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import scala.util.Try

import io.circe.Json
import io.circe.parser.parse
import org.goldenport.Consequence
import org.goldenport.cncf.context.ExecutionContext
import org.simplemodeling.textus.scraper.api.TextusScraperApi
import org.simplemodeling.textus.scraper.datatype.ScrapeUrl
import org.simplemodeling.textus.scraper.value.{FetchPageRequest, FetchPageResult}
import org.simplemodeling.textus.semanticintegration.runtime.spi.{
  ProviderInvocation,
  VectorDataset,
  VectorDocument
}

/*
 * @since   Jul. 14, 2026
 * @version Jul. 16, 2026
 * @author  ASAMI, Tomoharu
 */
final case class HtmlSiteIndexConfig(
  siteJsonldUrl: String,
  datasetId: String = "urn:textus:sie:html-site",
  pageLimit: Int = 100,
  timeoutSeconds: Int = 10
)

object HtmlSiteIndexer {
  def index(
    runtime: SemanticIntegrationRuntime,
    config: HtmlSiteIndexConfig,
    executioncontext: ExecutionContext,
    scraper: TextusScraperApi
  ): Consequence[JobResult] =
    _index(runtime, config, executioncontext, None, None, scraper)

  private[semanticintegration] def index_controlled(
    runtime: SemanticIntegrationRuntime,
    config: HtmlSiteIndexConfig,
    invocation: ProviderInvocation,
    scraper: TextusScraperApi
  ): Consequence[JobResult] =
    _index(
      runtime,
      config,
      invocation.executioncontext,
      Some(invocation),
      Some(invocation.executioncontext),
      scraper
    )

  private def _index(
    runtime: SemanticIntegrationRuntime,
    config: HtmlSiteIndexConfig,
    executioncontext: ExecutionContext,
    invocation: Option[ProviderInvocation],
    httpexecutioncontext: Option[ExecutionContext],
    scraper: TextusScraperApi
  ): Consequence[JobResult] =
    for {
      manifesturi <- _manifest_uri(config.siteJsonldUrl)
      manifest <- _fetch(manifesturi, config.timeoutSeconds, httpexecutioncontext)
      pageuris <- _page_uris(manifesturi, manifest, config.pageLimit)
      documents <- _documents(pageuris, config, executioncontext, scraper)
      dataset = VectorDataset(config.datasetId, documents)
      mutation <- invocation match {
        case Some(x) => runtime.replaceVectorDataset(x, dataset)
        case None => runtime.replaceVectorDataset(dataset)
      }
      inventory <- invocation match {
        case Some(x) => runtime.inspectVectorDataset(x, config.datasetId)
        case None => runtime.inspectVectorDataset(config.datasetId)
      }
      _ <- _verify_inventory(documents, inventory.recordIds, inventory.recordCount)
    } yield JobResult(
      _job_id(executioncontext),
      mutation.error.map(x => s"degraded:$x").getOrElse("indexed"),
      inventory.recordCount
    )

  private def _manifest_uri(value: String): Consequence[URI] =
    Try(URI.create(value.trim)).toOption match {
      case Some(uri) if _is_http(uri) => Consequence.success(uri)
      case _ => Consequence.failure(s"HTML site manifest must be an absolute HTTP(S) URI: $value")
    }

  private def _page_uris(
    manifesturi: URI,
    value: String,
    pagelimit: Int
  ): Consequence[Vector[URI]] =
    parse(value) match {
      case Left(error) => Consequence.failure(s"Invalid site JSON-LD at $manifesturi: ${error.message}")
      case Right(json) =>
        json.hcursor.downField("@graph").as[Vector[Json]] match {
          case Left(error) => Consequence.failure(s"site JSON-LD has no @graph array at $manifesturi: ${error.message}")
          case Right(nodes) =>
            val uris = nodes.flatMap(_.hcursor.get[String]("@id").toOption)
              .flatMap(x => Try(manifesturi.resolve(x)).toOption)
              .flatMap(x => Try(_without_fragment(x)).toOption)
              .filter(_is_html_page(manifesturi, _))
              .distinct
              .take(pagelimit.max(0).min(HtmlSiteIndexer.MAXIMUM_PAGE_LIMIT))
            Consequence.success(uris)
        }
    }

  private def _documents(
    pageuris: Vector[URI],
    config: HtmlSiteIndexConfig,
    executioncontext: ExecutionContext,
    scraper: TextusScraperApi
  ): Consequence[Vector[VectorDocument]] =
    _sequence(pageuris.map { pageuri =>
      given ExecutionContext = executioncontext
      scraper.fetchPage(FetchPageRequest(ScrapeUrl(pageuri.toString)))
        .map(_document(pageuri, _, config.siteJsonldUrl))
    }).map(_.filter(_.content.nonEmpty))

  private def _document(
    pageuri: URI,
    page: FetchPageResult,
    sitejsonldurl: String
  ): VectorDocument = {
    val content = page.text.map(_.value.trim).getOrElse("")
    VectorDocument(
      documentId = s"html-${_sha256(pageuri.toString)}",
      title = page.title.map(_.value.trim).filter(_.nonEmpty),
      uri = Some(pageuri.toString),
      content = content,
      metadata = Some(s"source=html-site;site_jsonld=$sitejsonldurl")
    )
  }

  private def _is_html_page(manifesturi: URI, pageuri: URI): Boolean =
    _is_http(pageuri) &&
      pageuri.getScheme == manifesturi.getScheme &&
      pageuri.getAuthority == manifesturi.getAuthority &&
      Option(pageuri.getPath).exists(_.toLowerCase.endsWith(".html"))

  private def _is_http(uri: URI): Boolean =
    uri.isAbsolute && Set("http", "https").contains(Option(uri.getScheme).getOrElse("").toLowerCase)

  private def _without_fragment(uri: URI): URI =
    new URI(uri.getScheme, uri.getAuthority, uri.getPath, uri.getQuery, null)

  private def _fetch(
    uri: URI,
    timeoutseconds: Int,
    executioncontext: Option[ExecutionContext]
  ): Consequence[String] =
    SemanticHttp.get(
      uri.toString,
      timeoutseconds = timeoutseconds,
      executioncontext = executioncontext
    )
      .flatMap(_.requireSuccess(uri.toString))

  private def _sequence[A](values: Vector[Consequence[A]]): Consequence[Vector[A]] =
    values.foldLeft(Consequence.success(Vector.empty[A])) { (z, consequence) =>
      for {
        xs <- z
        x <- consequence
      } yield xs :+ x
    }

  private def _sha256(value: String): String =
    MessageDigest.getInstance("SHA-256")
      .digest(value.getBytes(StandardCharsets.UTF_8))
      .map(x => f"${x & 0xff}%02x")
      .mkString

  private def _verify_inventory(
    documents: Vector[VectorDocument],
    observedids: Vector[String],
    observedcount: Int
  ): Consequence[Unit] = {
    val expectedids = documents.map(_.documentId).distinct.sorted
    val actualids = observedids.sorted
    if (actualids == expectedids && observedcount == expectedids.size)
      Consequence.success(())
    else
      Consequence.stateInvalid(
        s"HTML site Vector inventory mismatch: expected=${expectedids.size},ids=${actualids.size},count=$observedcount"
      )
  }

  private def _job_id(executioncontext: ExecutionContext): String =
    s"index-html-site-${executioncontext.idGeneration.opaqueId("html-site-index")}"

  val MAXIMUM_PAGE_LIMIT = 1000
}
