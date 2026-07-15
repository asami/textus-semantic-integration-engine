package org.simplemodeling.textus.semanticintegration

import java.net.InetSocketAddress
import com.sun.net.httpserver.{HttpExchange, HttpHandler, HttpServer}

import org.scalatest.funspec.AnyFunSpec
import org.scalatest.matchers.should.Matchers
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
class SemanticProviderSpec extends AnyFunSpec with Matchers {
  describe("InMemoryVectorDbProvider") {
    it("registers sources, indexes chunks, searches, rebuilds, and reports health") {
      val provider = new InMemoryVectorDbProvider()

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

      provider.search("semantic retrieval", None, Some(5)).map(_.map(_.sourceId)).toOption shouldBe Some(Vector("sm"))
      provider.rebuild(None, Some(120), Some(0)).processedCount shouldBe 1
      provider.status(Some("summary")).detail.get should include("sources=1, chunks=1")
    }
  }

  describe("InMemoryRdfDbProvider") {
    it("searches concepts, explains entities, and reports health") {
      val provider = new InMemoryRdfDbProvider(Vector(RdfConcept(
        id = "concept:sie",
        label = "Semantic Integration Engine",
        description = Some("Knowledge-grounded retrieval component"),
        entityType = Some("Component"),
        metadata = Some("source=test")
      )))

      provider.status(Some("summary")).readiness shouldBe "ready"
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
      explanation.map(_.map(_.sourceId)).toOption shouldBe Some(Vector("in-memory-rdf"))
      explanation.toOption.flatMap(_.headOption).map(_.text).getOrElse("") should include("Semantic Integration Engine")
    }

    it("does not explain an unrelated concept only because the type matches") {
      val provider = new InMemoryRdfDbProvider(Vector(RdfConcept(
        id = "concept:sie",
        label = "Semantic Integration Engine",
        description = Some("Knowledge-grounded retrieval component"),
        entityType = Some("Component"),
        metadata = Some("source=test")
      )))

      val explanation = provider.explainEntity("Component", "missing", 5)

      explanation.map(_.map(_.id)).toOption shouldBe Some(Vector("rdf-Component-missing"))
      explanation.toOption.flatMap(_.headOption).map(_.text) shouldBe Some("Component missing")
    }
  }

  describe("SemanticProviderFactory") {
    it("selects in-memory, Fuseki, and Chroma provider boundaries") {
      val memory = SemanticProviderFactory.create(SemanticProviderDescriptor(
        rdfDb = "in-memory",
        vectorDb = "in-memory"
      ))
      memory.map(_.rdfDb.name).toOption shouldBe Some("in-memory-rdf")
      memory.map(_.vectorDb.name).toOption shouldBe Some("in-memory-vector")

      val external = SemanticProviderFactory.create(SemanticProviderDescriptor(
        rdfDb = "fuseki",
        vectorDb = "chroma"
      ))
      external.map(_.rdfDb.name).toOption shouldBe Some("fuseki")
      external.map(_.vectorDb.name).toOption shouldBe Some("chroma")
    }
  }

  describe("FusekiRdfDbProvider") {
    it("uses HTTP SPARQL endpoints for concept search and entity explanation") {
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
      try {
        val provider = new FusekiRdfDbProvider(FusekiRdfDbConfig(endpoint = server.endpoint, dataset = "ds"))

        provider.status(Some("summary")).readiness shouldBe "ready"
        provider.searchConcepts("semantic", 3).map(_.map(_.label)).toOption shouldBe Some(Vector("Semantic Integration Engine"))
        provider.publishConcept(RdfConcept("https://example.com/paper/1", "Knowledge Import", Some("paper"), Some("Paper"), None)).toOption shouldBe Some("published")
        updatebody should include ("INSERT+DATA")
        updatebody should include ("Knowledge+Import")
        provider.explainEntity("Component", "https://example.com/concept/sie", 3).map(_.headOption.map(_.sourceId)).toOption shouldBe Some(Some("fuseki"))
      } finally {
        server.close()
      }
    }
  }

  describe("ChromaVectorDbProvider") {
    it("uses HTTP vector endpoints for source registration indexing search and rebuild") {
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
            _send(exchange, 200, """{"status":"ok"}""")
          case "/api/v1/collections/simplemodeling/sources" =>
            sourcebody = _request_body(exchange)
            _send(exchange, 200, """{"status":"registered"}""")
          case "/api/v1/collections/simplemodeling/documents" =>
            documentbody = _request_body(exchange)
            _send(exchange, 200, s"""{"documentId":"doc-sm","chunkCount":$documentchunkcount,"status":"indexed","providerDocumentCount":$providerdocumentcount,"providerChunkCount":$providerchunkcount}""")
          case "/api/v1/collections/simplemodeling/query" =>
            _send(exchange, 200,
              """{"results":[{"id":"chunk-1","documentId":"doc-sm","sourceId":"sm","text":"semantic retrieval chunk","score":0.9,"metadata":"provider=chroma"}]}"""
            )
          case "/api/v1/collections/simplemodeling/datasets/replace" =>
            datasetbody = _request_body(exchange)
            _send(exchange, 200, s"""{"status":"replaced","recordCount":1,"providerDocumentCount":$providerdocumentcount,"providerChunkCount":$providerchunkcount}""")
          case "/api/v1/collections/simplemodeling/rebuild" =>
            rebuildbody = _request_body(exchange)
            _send(exchange, 200, s"""{"jobId":"job-1","status":"accepted","processedCount":1,"providerDocumentCount":$providerdocumentcount,"providerChunkCount":$providerchunkcount}""")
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
      try {
        val provider = new ChromaVectorDbProvider(ChromaVectorDbConfig(endpoint = server.endpoint, collection = "simplemodeling"))

        provider.status(Some("summary")).readiness shouldBe "ready"
        provider.registerSource(SemanticSource("sm", None, None, "content", None, None)).toOption shouldBe Some("registered")
        sourcebody should include (""""content":"content"""")
        provider.indexDocument("sm", Some("doc-sm"), None, None, Some("content"), Some(120), Some(0), None).map(_.chunkCount).toOption shouldBe Some(1)
        val indexing = SemanticIndexingParameters(120, 0, 1000, 1)
        provider.indexDocument(
          "sm", Some("doc-sm"), None, None, Some("content"), indexing, None
        ).map(_.chunkCount).toOption shouldBe Some(1)
        documentbody should include("\"maximumDocumentCharacters\":1000")
        documentbody should include("\"maximumChunksPerDocument\":1")
        documentchunkcount = 2
        provider.indexDocument(
          "sm", Some("doc-sm"), None, None, Some("content"), indexing, None
        ).isSuccess shouldBe false
        documentchunkcount = 1
        val providercapacity = SemanticProviderCapacityParameters(2, 10, 3, 20)
        provider.indexDocument(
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
        provider.search("semantic", None, Some(1)).map(_.map(_.id)).toOption shouldBe Some(Vector("chunk-1"))
        provider.rebuild(
          None,
          indexing,
          providercapacity,
          SemanticRebuildExecutionParameters(7, 2)
        ).processedCount shouldBe 1
        rebuildbody should include("\"maximumProviderDocuments\":3")
        rebuildbody should include("\"batchSize\":7")
        rebuildbody should include("\"maximumConcurrentJobs\":2")
        provider.getRebuildStatus("job-1").status shouldBe "running"
        provider.cancelRebuild("job-1").status shouldBe "cancelled"
        provider.retryRebuild("job-1").jobId shouldBe "job-2"
        rebuildstatusbody should include("\"jobId\":\"job-1\"")
        rebuildcancelbody should include("\"jobId\":\"job-1\"")
        rebuildretrybody should include("\"jobId\":\"job-1\"")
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
