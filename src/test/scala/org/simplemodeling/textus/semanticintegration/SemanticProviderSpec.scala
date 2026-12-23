package org.simplemodeling.textus.semanticintegration

import java.net.InetSocketAddress
import com.sun.net.httpserver.{HttpExchange, HttpHandler, HttpServer}

import org.scalatest.GivenWhenThen
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import org.simplemodeling.textus.semanticintegration.runtime.SemanticSource
import org.simplemodeling.textus.semanticintegration.runtime.spi.{
  ChromaVectorDbConfig,
  ChromaVectorDbProvider,
  FusekiRdfDbConfig,
  FusekiRdfDbProvider,
  InMemoryRdfDbProvider,
  InMemoryVectorDbProvider,
  RdfConcept,
  SemanticProviderDescriptor,
  SemanticProviderFactory,
  SemanticIndexingParameters,
  SemanticProviderCapacityParameters,
  SemanticRebuildExecutionParameters,
  VectorDataset,
  VectorDocument
}

/*
 * @since   May. 15, 2026
 * @version Jul. 16, 2026
 * @author  ASAMI, Tomoharu
 */
class SemanticProviderSpec
  extends AnyWordSpec
  with Matchers
  with GivenWhenThen {

  "InMemoryVectorDbProvider" should {
    "register sources, index chunks, search, rebuild, and report health" in {
      Given("an empty in-memory Vector provider")
      val provider = new InMemoryVectorDbProvider()

      When("one source is registered, indexed, searched, and rebuilt")
      provider.registerSource(SemanticSource(
        sourceId = "sm",
        title = Some("SimpleModeling"),
        uri = None,
        content = "SimpleModeling provides semantic knowledge grounded retrieval for AI workflows.",
        mediaType = Some("text/plain"),
        metadata = None
      )).toOption shouldBe Some("registered")

      provider.indexDocument(
        sourceid = "sm",
        documentid = Some("doc-sm"),
        title = None,
        uri = None,
        content = None,
        chunksize = Some(120),
        overlap = Some(0),
        metadata = None
      ).map(_.chunkCount).toOption shouldBe Some(1)

      Then("the indexed source is searchable and provider state remains observable")
      provider.search("semantic retrieval", None, Some(5)).map(_.map(_.sourceId)).toOption shouldBe Some(Vector("sm"))
      provider.rebuild(None, Some(120), Some(0)).processedCount shouldBe 1
      provider.status(Some("summary")).detail.get should include("sources=1, chunks=1")
    }
  }

  "InMemoryRdfDbProvider" should {
    "search concepts, explain entities, and report health" in {
      Given("an in-memory RDF provider containing one component concept")
      val provider = new InMemoryRdfDbProvider(Vector(RdfConcept(
        id = "concept:sie",
        label = "Semantic Integration Engine",
        description = Some("Knowledge-grounded retrieval component"),
        entityType = Some("Component"),
        metadata = Some("source=test")
      )))

      When("the provider is queried and receives another concept")
      val readiness = provider.status(Some("summary")).readiness
      provider.searchConcepts("semantic retrieval", 5).map(_.map(_.id)).toOption shouldBe Some(Vector("concept:sie"))
      provider.publishConcept(RdfConcept(
        id = "concept:paper",
        label = "Knowledge Import Paper",
        description = Some("paper publication"),
        entityType = Some("Paper"),
        metadata = Some("source=test")
      )).toOption shouldBe Some("published")
      provider.searchConcepts("knowledge import", 5).map(_.map(_.id)).toOption.getOrElse(Vector.empty) should contain ("concept:paper")
      val explanation = provider.explainEntity("Component", "concept:sie", 5)

      Then("health, search, publication, and explanation remain deterministic")
      readiness shouldBe "ready"
      explanation.map(_.map(_.sourceId)).toOption shouldBe Some(Vector("in-memory-rdf"))
      explanation.toOption.flatMap(_.headOption).map(_.text).getOrElse("") should include("Semantic Integration Engine")
    }

    "not explain an unrelated concept only because the type matches" in {
      Given("an RDF component whose identity differs from the requested identity")
      val provider = new InMemoryRdfDbProvider(Vector(RdfConcept(
        id = "concept:sie",
        label = "Semantic Integration Engine",
        description = Some("Knowledge-grounded retrieval component"),
        entityType = Some("Component"),
        metadata = Some("source=test")
      )))

      When("the missing identity is explained with the same component type")
      val explanation = provider.explainEntity("Component", "missing", 5)

      Then("the fallback remains generic and does not copy the unrelated concept")
      explanation.map(_.map(_.id)).toOption shouldBe Some(Vector("rdf-Component-missing"))
      explanation.toOption.flatMap(_.headOption).map(_.text) shouldBe Some("Component missing")
    }
  }

  "SemanticProviderFactory" should {
    "select in-memory, Fuseki, and Chroma provider boundaries" in {
      Given("in-memory and external provider descriptors")
      val memory = SemanticProviderFactory.create(SemanticProviderDescriptor(
        rdfDb = "in-memory",
        vectorDb = "in-memory"
      ))
      val external = SemanticProviderFactory.create(SemanticProviderDescriptor(
        rdfDb = "fuseki",
        vectorDb = "chroma"
      ))
      When("both descriptors are resolved")
      val names = Vector(
        memory.map(_.rdfDb.name).toOption,
        memory.map(_.vectorDb.name).toOption,
        external.map(_.rdfDb.name).toOption,
        external.map(_.vectorDb.name).toOption
      )

      Then("each SPI boundary selects its declared implementation")
      names shouldBe Vector(
        Some("in-memory-rdf"),
        Some("in-memory-vector"),
        Some("fuseki"),
        Some("chroma")
      )
    }
  }

  "FusekiRdfDbProvider" should {
    "use HTTP SPARQL endpoints for concept search and entity explanation" in {
      Given("a Fuseki-shaped HTTP endpoint")
      var updatebody = ""
      val server = _server { exchange =>
        exchange.getRequestURI.getPath match {
          case "/ds" =>
            _send(exchange, 200, """{"dataset":"ds"}""")
          case "/ds/query" =>
            _send(exchange, 200,
              """{"results":{"bindings":[{"s":{"value":"https://example.com/concept/sie"},"label":{"value":"Semantic Integration Engine"},"description":{"value":"semantic retrieval provider"},"type":{"value":"Component"},"p":{"value":"http://example.com/predicate"},"o":{"value":"object value"}}]}}"""
            )
          case "/ds/update" =>
            updatebody = _request_body(exchange)
            _send(exchange, 200, """{"status":"published"}""")
          case _ =>
            _send(exchange, 404, "not found")
        }
      }
      try ProviderHttpTestSupport.loopback(Vector(server.endpoint), Vector("GET", "POST")) { context =>
        val invocation = ProviderHttpTestSupport.invocation(context)
        val provider = new FusekiRdfDbProvider(FusekiRdfDbConfig(endpoint = server.endpoint, dataset = "ds"))

        When("health, query, publication, and explanation cross the adapter")
        provider.status(invocation, Some("summary")).readiness shouldBe "ready"
        provider.searchConcepts(invocation, "semantic", 3).map(_.map(_.label)).toOption shouldBe Some(Vector("Semantic Integration Engine"))
        provider.publishConcept(invocation, RdfConcept("https://example.com/paper/1", "Knowledge Import", Some("paper"), Some("Paper"), None)).toOption shouldBe Some("published")

        Then("the expected SPARQL update and provider identity are preserved")
        updatebody should include ("INSERT+DATA")
        updatebody should include ("Knowledge+Import")
        provider.explainEntity(invocation, "Component", "https://example.com/concept/sie", 3).map(_.headOption.map(_.sourceId)).toOption shouldBe Some(Some("fuseki"))
      } finally {
        server.close()
      }
    }
  }

  "ChromaVectorDbProvider" should {
    "use HTTP vector endpoints for source registration, indexing, search, and rebuild" in {
      Given("a Chroma-shaped endpoint implementing the bounded embedding contract")
      var sourcebody = ""
      var documentbody = ""
      var documentchunkcount = 1
      var providerdocumentcount = 1
      var providerchunkcount = 1
      var datasetbody = ""
      var rebuildbody = ""
      var rebuildstatusbody = ""
      var rebuildcancelbody = ""
      var rebuildretrybody = ""
      val server = _server { exchange =>
        exchange.getRequestURI.getPath match {
          case "/api/v1/heartbeat" =>
            _send(exchange, 200, EmbeddingSpecSupport.compatibleHeartbeat())
          case "/api/v1/collections/simplemodeling/sources" =>
            sourcebody = _request_body(exchange)
            _send(exchange, 200, """{"status":"registered"}""")
          case "/api/v1/collections/simplemodeling/documents" =>
            documentbody = _request_body(exchange)
            _send(exchange, 200, EmbeddingSpecSupport.compatibleResponse(
              s"""{"documentId":"doc-sm","chunkCount":$documentchunkcount,"status":"indexed","providerDocumentCount":$providerdocumentcount,"providerChunkCount":$providerchunkcount}"""
            ))
          case "/api/v1/collections/simplemodeling/query" =>
            _send(exchange, 200,
              EmbeddingSpecSupport.compatibleResponse(
                """{"results":[{"id":"chunk-1","documentId":"doc-sm","sourceId":"sm","text":"semantic retrieval chunk","score":0.9,"metadata":"provider=chroma"}]}"""
              )
            )
          case "/api/v1/collections/simplemodeling/datasets/replace" =>
            datasetbody = _request_body(exchange)
            _send(exchange, 200, EmbeddingSpecSupport.compatibleResponse(
              s"""{"status":"replaced","recordCount":1,"providerDocumentCount":$providerdocumentcount,"providerChunkCount":$providerchunkcount}"""
            ))
          case "/api/v1/collections/simplemodeling/rebuild" =>
            rebuildbody = _request_body(exchange)
            _send(exchange, 200, EmbeddingSpecSupport.compatibleResponse(
              s"""{"jobId":"job-1","status":"accepted","processedCount":1,"providerDocumentCount":$providerdocumentcount,"providerChunkCount":$providerchunkcount}"""
            ))
          case "/api/v1/collections/simplemodeling/rebuild/status" =>
            rebuildstatusbody = _request_body(exchange)
            _send(exchange, 200, """{"jobId":"job-1","status":"running","processedCount":1}""")
          case "/api/v1/collections/simplemodeling/rebuild/cancel" =>
            rebuildcancelbody = _request_body(exchange)
            _send(exchange, 200, """{"jobId":"job-1","status":"cancelled","processedCount":1}""")
          case "/api/v1/collections/simplemodeling/rebuild/retry" =>
            rebuildretrybody = _request_body(exchange)
            _send(exchange, 200, """{"jobId":"job-2","status":"accepted","processedCount":0}""")
          case _ =>
            _send(exchange, 404, "not found")
        }
      }
      try ProviderHttpTestSupport.loopback(Vector(server.endpoint), Vector("GET", "POST")) { context =>
        val invocation = ProviderHttpTestSupport.invocation(context)
        val provider = new ChromaVectorDbProvider(ChromaVectorDbConfig(endpoint = server.endpoint, collection = "simplemodeling"))

        When("the complete provider operation family is invoked")
        provider.status(invocation, Some("summary")).readiness shouldBe "ready"
        provider.registerSource(invocation, SemanticSource("sm", None, None, "content", None, None)).toOption shouldBe Some("registered")
        sourcebody should include (""""content":"content"""")
        provider.indexDocument(invocation, "sm", Some("doc-sm"), None, None, Some("content"), Some(120), Some(0), None).map(_.chunkCount).toOption shouldBe Some(1)
        val indexing = SemanticIndexingParameters(120, 0, 1000, 1)
        provider.indexDocument(
          invocation,
          "sm", Some("doc-sm"), None, None, Some("content"), indexing, None
        ).map(_.chunkCount).toOption shouldBe Some(1)
        documentbody should include("\"maximumDocumentCharacters\":1000")
        documentbody should include("\"maximumChunksPerDocument\":1")
        documentbody should include("\"protocolVersion\":\"textus.sie.embedding.v1\"")
        documentbody should include("\"model\":\"deterministic-sha256-v1\"")
        documentbody should include("\"dimensions\":128")
        documentbody should include("\"requestBatchSize\":128")
        documentbody should include("\"timeoutSeconds\":30")
        documentchunkcount = 2
        provider.indexDocument(
          invocation,
          "sm", Some("doc-sm"), None, None, Some("content"), indexing, None
        ).isSuccess shouldBe false
        documentchunkcount = 1
        val providercapacity = SemanticProviderCapacityParameters(2, 10, 3, 20)
        provider.indexDocument(
          invocation,
          "sm",
          Some("doc-sm"),
          None,
          None,
          Some("content"),
          indexing,
          providercapacity,
          None
        ).isSuccess shouldBe true
        documentbody should include("\"maximumDocumentsPerDataset\":2")
        documentbody should include("\"maximumProviderChunks\":20")
        providerdocumentcount = 4
        provider.indexDocument(
          invocation,
          "sm",
          Some("doc-sm"),
          None,
          None,
          Some("content"),
          indexing,
          providercapacity,
          None
        ).isSuccess shouldBe false
        providerdocumentcount = 1
        provider.replaceDataset(
          invocation,
          VectorDataset(
            "dataset-sm",
            Vector(VectorDocument("doc-sm", None, None, "content", None))
          ),
          indexing,
          providercapacity
        ).isSuccess shouldBe true
        datasetbody should include("\"maximumDocumentCharacters\":1000")
        datasetbody should include("\"maximumChunksPerDocument\":1")
        datasetbody should include("\"maximumChunksPerDataset\":10")
        provider.search(invocation, "semantic", None, Some(1)).map(_.map(_.id)).toOption shouldBe Some(Vector("chunk-1"))
        provider.rebuild(
          invocation,
          None,
          indexing,
          providercapacity,
          SemanticRebuildExecutionParameters(7, 2)
        ).processedCount shouldBe 1
        rebuildbody should include("\"maximumProviderDocuments\":3")
        rebuildbody should include("\"maximumDocumentCharacters\":1000")
        rebuildbody should include("\"maximumChunksPerDocument\":1")
        rebuildbody should include("\"batchSize\":7")
        rebuildbody should include("\"maximumConcurrentJobs\":2")
        provider.getRebuildStatus(invocation, "job-1").status shouldBe "running"
        provider.cancelRebuild(invocation, "job-1").status shouldBe "cancelled"
        provider.retryRebuild(invocation, "job-1").jobId shouldBe "job-2"

        Then("bounded request fields and lifecycle identities reach each endpoint")
        rebuildstatusbody should include("\"jobId\":\"job-1\"")
        rebuildcancelbody should include("\"jobId\":\"job-1\"")
        rebuildretrybody should include("\"jobId\":\"job-1\"")
      } finally {
        server.close()
      }
    }

    "fail an embedding response whose provider identity is incompatible" in {
      Given("a provider response which echoes another embedding model")
      val server = _server { exchange =>
        _send(exchange, 200, EmbeddingSpecSupport.compatibleResponse(
          """{"results":[]}""",
          model = "another-model"
        ))
      }
      try ProviderHttpTestSupport.loopback(Vector(server.endpoint), Vector("GET", "POST")) { context =>
        val invocation = ProviderHttpTestSupport.invocation(context)
        val provider = new ChromaVectorDbProvider(ChromaVectorDbConfig(
          endpoint = server.endpoint,
          collection = "simplemodeling"
        ))

        When("semantic search validates the provider response")
        val result = provider.search(invocation, "semantic", None, Some(1))

        Then("the incompatible result fails closed")
        result.isSuccess shouldBe false
        result.display should include("embedding")
      } finally {
        server.close()
      }
    }

    "report degraded when a reachable provider advertises incompatible heartbeat capabilities" in {
      Given("a healthy HTTP endpoint whose embedding batch maximum is too small")
      val server = _server { exchange =>
        _send(exchange, 200, EmbeddingSpecSupport.compatibleHeartbeat(
          maximumbatchsize = 64
        ))
      }
      try ProviderHttpTestSupport.loopback(Vector(server.endpoint), Vector("GET", "POST")) { context =>
        val invocation = ProviderHttpTestSupport.invocation(context)
        val provider = new ChromaVectorDbProvider(ChromaVectorDbConfig(
          endpoint = server.endpoint,
          collection = "simplemodeling"
        ))

        When("provider readiness validates the advertised capability")
        val status = provider.status(invocation, None)

        Then("the provider is not reported ready for an incompatible contract")
        status.readiness shouldBe "degraded"
        status.error.getOrElse("") should include("heartbeat is incompatible")
      } finally {
        server.close()
      }
    }
  }

  private def _request_body(exchange: HttpExchange): String =
    new String(exchange.getRequestBody.readAllBytes(), "UTF-8")

  private final case class TestServer(
    server: HttpServer
  ) {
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
