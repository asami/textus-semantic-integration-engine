package org.simplemodeling.textus.semanticintegration

import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets
import com.sun.net.httpserver.{HttpExchange, HttpHandler, HttpServer}

import org.scalatest.GivenWhenThen
import org.scalatest.wordspec.AnyWordSpec
import org.goldenport.cncf.context.ExecutionContext
import org.goldenport.cncf.resource.{InMemoryTextusUrnResourceProvider, ResourceAccessTestProfile}
import org.goldenport.Consequence
import org.simplemodeling.textus.scraper.datatype.{ScrapedText, ScrapedTitle}
import org.simplemodeling.textus.scraper.value.{FetchPageRequest, FetchPageResult}
import org.simplemodeling.textus.semanticintegration.runtime.{
  BokKnowledgeSourceReader,
  HtmlSiteIndexConfig,
  HtmlSiteIndexer,
  SemanticIntegrationRuntime
}
import org.simplemodeling.textus.semanticintegration.runtime.spi.{
  InMemoryRdfDbProvider,
  InMemoryVectorDbProvider
}

/*
 * @since   Jul. 14, 2026
 * @version Jul. 16, 2026
 * @author  ASAMI, Tomoharu
 */
class HtmlSiteIndexerSpec extends AnyWordSpec with GivenWhenThen with SieSpecVocabulary {
  "HTML site indexer" should {
    "remain an explicit provider-backed ingestion command" which {
      "indexes same-origin HTML pages without following external or non-HTML resources" in {
        Given("a site JSON-LD manifest containing two local pages and unrelated resources")
        var pagefetches = 0
        val server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/", new HttpHandler {
          override def handle(exchange: HttpExchange): Unit = {
            val endpoint = s"http://127.0.0.1:${server.getAddress.getPort}"
            exchange.getRequestURI.getPath match {
              case "/site.jsonld" =>
                _send(exchange, 200,
                  s"""{"@graph":[{"@id":"$endpoint/one.html#summary"},{"@id":"$endpoint/one.html#details"},{"@id":"$endpoint/two.html"},{"@id":"$endpoint/data.json"},{"@id":"https://outside.example/ignored.html"}]}""")
              case "/one.html" =>
                pagefetches += 1
                _send(exchange, 200, "<html><head><title>Runtime</title></head><body><article>Semantic runtime execution.</article></body></html>")
              case "/two.html" =>
                pagefetches += 1
                _send(exchange, 200, "<html><head><title>Provider</title></head><body><main>Vector provider contract.</main></body></html>")
              case _ => _send(exchange, 404, "missing")
            }
          }
        })
        server.start()
        val endpoint = s"http://127.0.0.1:${server.getAddress.getPort}"
        val datasetid = "urn:test:html-site"
        val runtime = new SemanticIntegrationRuntime(
          new InMemoryRdfDbProvider(),
          new InMemoryVectorDbProvider()
        )
        val scraper = new TextusScraperApiStub {
          override def fetchPage(request: FetchPageRequest)(using ExecutionContext): Consequence[FetchPageResult] = {
            pagefetches += 1
            val (title, text) =
              if (request.url.value.endsWith("/one.html"))
                "Runtime" -> "Semantic runtime execution."
              else
                "Provider" -> "Vector provider contract."
            Consequence.success(FetchPageResult(
              Some(request.url),
              Some(200),
              Some(ScrapedTitle(title)),
              Some(ScrapedText(text)),
              None,
              Vector.empty
            ))
          }
        }

        try {
          When("the optional HTML indexing command is invoked explicitly")
          val result = HtmlSiteIndexer.index(runtime, HtmlSiteIndexConfig(
            siteJsonldUrl = s"$endpoint/site.jsonld",
            datasetId = datasetid,
            pageLimit = 10,
            timeoutSeconds = 2
          ), ExecutionContext.create(), scraper).TAKE
          val query = runtime.query("semantic runtime", Some(datasetid), Some(10)).TAKE

          Then("only distinct local HTML documents replace the source-owned Vector dataset")
          result.status shouldBe "indexed"
          result.processedCount shouldBe 2
          pagefetches shouldBe 2
          query.results.map(_.documentId).distinct should have size 1
          query.results.head.text should include("Semantic runtime execution")
        } finally {
          server.stop(0)
        }
      }

      "does not run during default BoK metadata ingestion" in {
        Given("an in-memory BoK metadata contract with a rendered glossary path")
        val profile = ResourceAccessTestProfile(
          textusUrnProviders = Vector(
            InMemoryTextusUrnResourceProvider("bok", Map(
              "test/metadata/cncf/knowledge-source.json" ->
                """{"schemaVersion":"cncf.knowledge-source.v1","kind":"bok-site","id":"test","label":"Test","sourceRef":{"kind":"bok-site","value":"test","uri":"https://example.test/"},"resources":[{"kind":"glossary-terms","href":"metadata/glossary/terms.json","mediaType":"application/json"}]}""",
              "test/metadata/glossary/terms.json" ->
                """{"terms":[{"id":"architecture:runtime","slug":"runtime","title":"Runtime","source_path":"glossary/runtime.dox","public_path":"glossary/runtime.html","definition_html":"<p>Runtime definition.</p>"}]}"""
            ))
          )
        )
        val context = ExecutionContext.withResourceAccessTestProfile(ExecutionContext.create(), profile)

        When("the default BoK metadata reader ingests the logical source")
        val read = BokKnowledgeSourceReader.read(context, "urn:textus:bok:test").TAKE

        Then("only declared metadata is read and rendered HTML indexing remains dormant")
        read.terms.map(_.id) shouldBe Vector("architecture:runtime")
      }
    }
  }

  private def _send(exchange: HttpExchange, status: Int, body: String): Unit = {
    val bytes = body.getBytes(StandardCharsets.UTF_8)
    exchange.getResponseHeaders.add("Content-Type", "text/plain; charset=utf-8")
    exchange.sendResponseHeaders(status, bytes.length)
    val out = exchange.getResponseBody
    try {
      out.write(bytes)
    } finally {
      out.close()
    }
  }
}
