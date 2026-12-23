package org.simplemodeling.textus.semanticintegration

import java.net.{InetSocketAddress, URLDecoder}
import com.sun.net.httpserver.{HttpExchange, HttpHandler, HttpServer}

import org.scalatest.GivenWhenThen
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import org.simplemodeling.textus.semanticintegration.runtime.{
  ProviderDatasetMigration,
  ProviderDatasetMigrationPlan,
  SemanticIntegrationRuntime
}
import org.simplemodeling.textus.semanticintegration.runtime.spi.{
  ChromaVectorDbConfig,
  ChromaVectorDbProvider,
  FusekiRdfDbConfig,
  FusekiRdfDbProvider,
  InMemoryRdfDbProvider,
  InMemoryVectorDbProvider,
  RdfConcept,
  RdfDataset,
  VectorDataset,
  VectorDocument
}

/*
 * @since   Jul. 16, 2026
 * @version Jul. 16, 2026
 * @author  ASAMI, Tomoharu
 */
final class ProviderDatasetMigrationSpec
    extends AnyWordSpec
    with GivenWhenThen
    with Matchers {
  "Provider dataset migration" should {
    "rebuild and verify one stable source identity" which {
      "remains idempotent across repeated in-memory rebuilds" in {
        Given("normalized RDF and Vector data derived from one canonical HTML source")
        val rdf = new InMemoryRdfDbProvider()
        val vector = new InMemoryVectorDbProvider()
        val runtime = new SemanticIntegrationRuntime(rdf, vector)
        val plan = _plan()

        When("the same migration plan is rebuilt and verified twice")
        val first = ProviderDatasetMigration.rebuildAndVerify(runtime, plan).TAKE
        val second = ProviderDatasetMigration.rebuildAndVerify(runtime, plan).TAKE

        Then("both providers retain one verified source generation")
        first.isVerified shouldBe true
        second.isVerified shouldBe true
        second.datasetId shouldBe DATASET_ID
        second.observedRdfConceptIds should contain(RDF_CONCEPT_ID)
        second.observedVectorDocumentIds shouldBe Vector(VECTOR_DOCUMENT_ID)
        rdf.status(Some("counts")).detail.get should include("datasets=1")
        vector.status(Some("counts")).detail.get should include("datasets=1")
      }

      "rejects an inconsistent plan before either provider mutation" in {
        Given("a plan whose Vector dataset uses another ownership identity")
        val rdf = new InMemoryRdfDbProvider()
        val vector = new InMemoryVectorDbProvider()
        val runtime = new SemanticIntegrationRuntime(rdf, vector)
        val plan = _plan().copy(
          vectorDataset = _plan().vectorDataset.copy(datasetId = "urn:textus:sie:other")
        )

        When("migration validates the coordinated source identity")
        val result = ProviderDatasetMigration.rebuildAndVerify(runtime, plan)

        Then("validation fails and both provider stores remain empty")
        result.isSuccess shouldBe false
        rdf.status(Some("counts")).detail.get should include("datasets=0")
        vector.status(Some("counts")).detail.get should include("datasets=0")
      }

      "reports a missing provider identity after replacement" in {
        Given("HTTP-shaped providers whose Vector read-back omits the expected document")
        val servers = _provider_servers(Vector.empty)
        try ProviderHttpTestSupport.loopback(
          Vector(servers.rdfEndpoint, servers.vectorEndpoint), Vector("GET", "POST")
        ) { context =>
          val invocation = ProviderHttpTestSupport.invocation(context)
          val runtime = _external_runtime(servers)

          When("the normalized generation is replaced and read back")
          val result = ProviderDatasetMigration.rebuildAndVerify(runtime, _plan(), invocation).TAKE

          Then("publication is preserved but verification fails explicitly")
          result.publication.isComplete shouldBe true
          result.state shouldBe "verification-failed"
          result.missingVectorDocumentIds shouldBe Vector(VECTOR_DOCUMENT_ID)
        } finally {
          servers.close()
        }
      }

      "preserves one dataset ID across Fuseki and a staged Chroma collection" in {
        Given("HTTP-shaped Fuseki and Chroma targets with representative read-back evidence")
        val servers = _provider_servers(Vector(VECTOR_DOCUMENT_ID))
        try ProviderHttpTestSupport.loopback(
          Vector(servers.rdfEndpoint, servers.vectorEndpoint), Vector("GET", "POST")
        ) { context =>
          val invocation = ProviderHttpTestSupport.invocation(context)
          val runtime = _external_runtime(servers)

          When("the canonical source is rebuilt and verified through both provider SPIs")
          val result = ProviderDatasetMigration.rebuildAndVerify(runtime, _plan(), invocation).TAKE

          Then("the named graph, exact inventories, and staged collection agree")
          result.isVerified shouldBe true
          val rdfupdate = URLDecoder.decode(servers.rdfUpdateBody, "UTF-8")
          val rdfquery = URLDecoder.decode(servers.rdfQueryBody, "UTF-8")
          rdfupdate should include(s"GRAPH <$DATASET_ID>")
          rdfquery should include(s"GRAPH <$DATASET_ID>")
          servers.vectorReplacePath shouldBe "/api/v1/collections/simplemodeling-v2/datasets/replace"
          servers.vectorReplaceBody should include(s"\"datasetId\":\"$DATASET_ID\"")
          servers.vectorReplaceBody should include(s"\"documentId\":\"$VECTOR_DOCUMENT_ID\"")
          servers.vectorInspectBody shouldBe s"""{"datasetId":"$DATASET_ID"}"""
        } finally {
          servers.close()
        }
      }
    }
  }

  private def _plan(): ProviderDatasetMigrationPlan =
    ProviderDatasetMigrationPlan(
      datasetId = DATASET_ID,
      rdfDataset = RdfDataset(
        DATASET_ID,
        Vector(RdfConcept(
          RDF_CONCEPT_ID,
          "Migration Marker",
          Some("Representative canonical source concept"),
          Some("urn:textus:sie:type:page"),
          None
        )),
        Vector.empty
      ),
      vectorDataset = VectorDataset(
        DATASET_ID,
        Vector(VectorDocument(
          VECTOR_DOCUMENT_ID,
          Some("Migration Marker"),
          Some("https://www.simplemodeling.org/migration-marker.html"),
          "Migration marker from the canonical source",
          None
        ))
      ),
      expectedRdfConceptIds = Vector(RDF_CONCEPT_ID),
      expectedVectorDocumentIds = Vector(VECTOR_DOCUMENT_ID)
    )

  private def _external_runtime(servers: ProviderServers): SemanticIntegrationRuntime =
    new SemanticIntegrationRuntime(
      new FusekiRdfDbProvider(FusekiRdfDbConfig(
        endpoint = servers.rdfEndpoint,
        dataset = "ds"
      )),
      new ChromaVectorDbProvider(ChromaVectorDbConfig(
        endpoint = servers.vectorEndpoint,
        collection = "simplemodeling-v2"
      ))
    )

  private def _provider_servers(vectordocumentids: Vector[String]): ProviderServers = {
    val servers = ProviderServers(_server(), _server())
    servers.rdf.createContext("/", new HttpHandler {
      override def handle(exchange: HttpExchange): Unit =
        exchange.getRequestURI.getPath match {
          case "/ds/update" =>
            servers.rdfUpdateBody = _request_body(exchange)
            _send(exchange, 200, "{}")
          case "/ds/query" =>
            servers.rdfQueryBody = _request_body(exchange)
            _send(exchange, 200,
              s"""{"results":{"bindings":[{"id":{"value":"$RDF_CONCEPT_ID"}}]}}"""
            )
          case _ => _send(exchange, 404, "not found")
        }
    })
    servers.vector.createContext("/", new HttpHandler {
      override def handle(exchange: HttpExchange): Unit = {
        val path = exchange.getRequestURI.getPath
        path match {
          case "/api/v1/collections/simplemodeling-v2/datasets/replace" =>
            servers.vectorReplacePath = path
            servers.vectorReplaceBody = _request_body(exchange)
            _send(exchange, 200, EmbeddingSpecSupport.compatibleResponse(
              """{"status":"replaced","recordCount":1}"""
            ))
          case "/api/v1/collections/simplemodeling-v2/datasets/inspect" =>
            servers.vectorInspectBody = _request_body(exchange)
            val ids = vectordocumentids.map(x => s"\"$x\"").mkString("[", ",", "]")
            _send(exchange, 200,
              s"""{"datasetId":"$DATASET_ID","documentIds":$ids,"recordCount":${vectordocumentids.size}}"""
            )
          case _ => _send(exchange, 404, "not found")
        }
      }
    })
    servers.start()
    servers
  }

  private def _server(): HttpServer =
    HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0)

  private def _request_body(exchange: HttpExchange): String =
    new String(exchange.getRequestBody.readAllBytes(), "UTF-8")

  private def _send(exchange: HttpExchange, status: Int, body: String): Unit = {
    val bytes = body.getBytes("UTF-8")
    exchange.sendResponseHeaders(status, bytes.length)
    exchange.getResponseBody.write(bytes)
    exchange.close()
  }

  private final case class ProviderServers(rdf: HttpServer, vector: HttpServer) {
    var rdfUpdateBody = ""
    var rdfQueryBody = ""
    var vectorReplacePath = ""
    var vectorReplaceBody = ""
    var vectorInspectBody = ""

    def rdfEndpoint: String =
      s"http://127.0.0.1:${rdf.getAddress.getPort}"

    def vectorEndpoint: String =
      s"http://127.0.0.1:${vector.getAddress.getPort}"

    def start(): Unit = {
      rdf.start()
      vector.start()
    }

    def close(): Unit = {
      rdf.stop(0)
      vector.stop(0)
    }
  }

  private val DATASET_ID = "urn:textus:sie:html-site"
  private val RDF_CONCEPT_ID = "urn:textus:sie:migration:page:migration-marker"
  private val VECTOR_DOCUMENT_ID = "https://www.simplemodeling.org/migration-marker.html"
}
