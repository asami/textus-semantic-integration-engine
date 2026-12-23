package org.simplemodeling.textus.semanticintegration

import java.net.InetSocketAddress
import java.net.URLDecoder
import com.sun.net.httpserver.{HttpExchange, HttpHandler, HttpServer}

import org.scalatest.GivenWhenThen
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import org.simplemodeling.textus.semanticintegration.runtime.spi.{
  ChromaVectorDbConfig,
  ChromaVectorDbProvider,
  FusekiRdfDbConfig,
  FusekiRdfDbProvider,
  RdfConcept,
  RdfDataset,
  RdfRelation,
  VectorDataset,
  VectorDocument
}

/*
 * @since   Jul. 14, 2026
 * @version Jul. 21, 2026
 * @author  ASAMI, Tomoharu
 */
class ProviderDatasetLifecycleSpec
    extends AnyWordSpec
    with GivenWhenThen
    with Matchers {
  "Fuseki RDF dataset lifecycle" should {
    "replace and remove one owned named graph" in {
      Given("an HTTP-shaped Fuseki update endpoint")
      var updatebodies = Vector.empty[String]
      var querybodies = Vector.empty[String]
      val server = _server { exchange =>
        exchange.getRequestURI.getPath match {
          case "/ds/update" =>
            updatebodies = updatebodies :+ _request_body(exchange)
            _send(exchange, 200, "{}")
          case "/ds/query" =>
            querybodies = querybodies :+ _request_body(exchange)
            _send(exchange, 200, """{"results":{"bindings":[]}}""")
          case _ =>
            _send(exchange, 404, "not found")
        }
      }
      try ProviderHttpTestSupport.loopback(Vector(server.endpoint), Vector("GET", "POST")) { context =>
        val invocation = ProviderHttpTestSupport.invocation(context)
        val provider = new FusekiRdfDbProvider(FusekiRdfDbConfig(endpoint = server.endpoint, dataset = "ds"))
        val dataset = RdfDataset(
          datasetId = "urn:textus:sie:documentation:runtime",
          concepts = Vector(
            RdfConcept(
              "urn:textus:sie:knowledge:textus-account",
              "Textus Account",
              Some("Reusable account component\nwith a quoted \"contract\"\tand stable behavior."),
              Some("urn:textus:sie:type:component"),
              Some("kind=car")
            )
          ),
          relations = Vector(
            RdfRelation(
              "urn:textus:sie:knowledge:textus-account",
              "urn:textus:sie:relationship:provides-capability",
              "urn:textus:sie:knowledge:signup"
            ),
            RdfRelation(
              "urn:textus:sie:knowledge:textus-account",
              "urn:textus:sie:predicate:definition",
              "Reusable <account> definition with a quoted \"contract\".",
              objectType = "literal"
            )
          )
        )

        When("the named graph is replaced and then removed")
        val replaced = provider.replaceDataset(invocation, dataset).TAKE
        provider.searchConcepts(invocation, "account", 5).TAKE
        provider.explainEntity(invocation, "component", "urn:textus:sie:knowledge:textus-account", 5).TAKE
        val removed = provider.removeDataset(invocation, dataset.datasetId).TAKE

        Then("both mutations are observable and use source-scoped SPARQL updates")
        replaced.status shouldBe "replaced"
        replaced.recordCount shouldBe 3
        removed.status shouldBe "removed"
        updatebodies should have size 2
        updatebodies.head should include("DELETE+WHERE")
        updatebodies.head should include("INSERT+DATA")
        updatebodies.head should include("provides-capability")
        val decodedupdate = URLDecoder.decode(updatebodies.head, "UTF-8")
        decodedupdate should include("Reusable account component\\nwith a quoted \\\"contract\\\"\\tand stable behavior.")
        decodedupdate should include("\"Reusable <account> definition with a quoted \\\"contract\\\".\"")
        decodedupdate should not include "<Reusable <account> definition"
        decodedupdate should not include "component\nwith"
        updatebodies.last should include("DELETE+WHERE")
        updatebodies.last should not include "INSERT+DATA"
        querybodies should have size 2
        querybodies.foreach(_ should include("GRAPH"))
      } finally {
        server.close()
      }
    }
  }

  "Chroma vector dataset lifecycle" should {
    "replace, rebuild, and remove one owned document set" in {
      Given("HTTP-shaped Chroma dataset mutation endpoints")
      var replacebody = ""
      var rebuildbody = ""
      var removebody = ""
      val server = _server { exchange =>
        exchange.getRequestURI.getPath match {
          case "/api/v1/collections/simplemodeling/datasets/replace" =>
            replacebody = _request_body(exchange)
            _send(exchange, 200, EmbeddingSpecSupport.compatibleResponse(
              """{"status":"replaced","recordCount":1}"""
            ))
          case "/api/v1/collections/simplemodeling/datasets/remove" =>
            removebody = _request_body(exchange)
            _send(exchange, 200, """{"status":"removed","recordCount":1}""")
          case "/api/v1/collections/simplemodeling/rebuild" =>
            rebuildbody = _request_body(exchange)
            _send(exchange, 200, EmbeddingSpecSupport.compatibleResponse(
              """{"jobId":"rebuild-source","status":"rebuilt","processedCount":1}"""
            ))
          case _ =>
            _send(exchange, 404, "not found")
        }
      }
      try ProviderHttpTestSupport.loopback(Vector(server.endpoint), Vector("GET", "POST")) { context =>
        val invocation = ProviderHttpTestSupport.invocation(context)
        val provider = new ChromaVectorDbProvider(ChromaVectorDbConfig(
          endpoint = server.endpoint,
          collection = "simplemodeling"
        ))
        val dataset = VectorDataset(
          datasetId = "urn:textus:sie:documentation:runtime",
          metadata = Some("{\"generation\":\"1\"}"),
          documents = Vector(VectorDocument(
            documentId = "documentation-runtime",
            sourceId = Some("catalog-source"),
            title = Some("Textus Account"),
            uri = Some("https://example.com/components/textus-account"),
            content = "Reusable account signup capability",
            metadata = Some("kind=car")
          ))
        )

        When("the document set is replaced, rebuilt by source identity, and removed")
        val replaced = provider.replaceDataset(invocation, dataset).TAKE
        val rebuilt = provider.rebuild(invocation, Some(dataset.datasetId), Some(120), Some(0))
        val removed = provider.removeDataset(invocation, dataset.datasetId).TAKE

        Then("every provider operation retains the same source ownership identity")
        replaced.status shouldBe "replaced"
        replaced.recordCount shouldBe 1
        rebuilt.jobId shouldBe "rebuild-source"
        rebuilt.status shouldBe "rebuilt"
        removed.status shouldBe "removed"
        removed.recordCount shouldBe 1
        replacebody should include("\"datasetId\":\"urn:textus:sie:documentation:runtime\"")
        replacebody should include("\"documentId\":\"documentation-runtime\"")
        replacebody should include("\"sourceId\":\"catalog-source\"")
        replacebody should include("\"metadata\":\"{\\\"generation\\\":\\\"1\\\"}\"")
        rebuildbody should include("\"sourceId\":\"urn:textus:sie:documentation:runtime\"")
        rebuildbody should include("\"chunkSize\":120")
        rebuildbody should include("\"overlap\":0")
        removebody should include("\"datasetId\":\"urn:textus:sie:documentation:runtime\"")
      } finally {
        server.close()
      }
    }
  }

  private def _request_body(exchange: HttpExchange): String =
    new String(exchange.getRequestBody.readAllBytes(), "UTF-8")

  private final case class TestServer(server: HttpServer) {
    def endpoint: String =
      s"http://127.0.0.1:${server.getAddress.getPort}"

    def close(): Unit =
      server.stop(0)
  }

  private def _server(handler: HttpExchange => Unit): TestServer = {
    val server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0)
    server.createContext("/", new HttpHandler {
      override def handle(exchange: HttpExchange): Unit =
        handler(exchange)
    })
    server.start()
    TestServer(server)
  }

  private def _send(
    exchange: HttpExchange,
    status: Int,
    body: String
  ): Unit = {
    val bytes = body.getBytes("UTF-8")
    exchange.getResponseHeaders.add("Content-Type", "application/json")
    exchange.sendResponseHeaders(status, bytes.length)
    val out = exchange.getResponseBody
    try {
      out.write(bytes)
    } finally {
      out.close()
    }
  }
}
