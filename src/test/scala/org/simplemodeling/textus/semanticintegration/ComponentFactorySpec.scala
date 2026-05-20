package org.simplemodeling.textus.semanticintegration

import java.net.InetSocketAddress
import com.sun.net.httpserver.{HttpExchange, HttpHandler, HttpServer}

import org.goldenport.cncf.action.ActionCall
import org.goldenport.cncf.context.ExecutionContext
import org.goldenport.record.Record
import org.goldenport.protocol.operation.OperationResponse
import io.circe.parser.parse
import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers

/*
 * @since   May. 18, 2026
 * @version May. 20, 2026
 * @author  ASAMI, Tomoharu
 */
class ComponentFactorySpec extends AnyFunSuite with Matchers {
  test("ComponentFactory exposes a primary factory") {
    val factory = new impl.ComponentFactory()
    assert(factory.primaryFactory != null)
  }

  test("ComponentFactory exposes separate semantic retrieval and MCP services") {
    val factory = new impl.ComponentFactory()
    assert(factory.SemanticRetrieval != null)
    assert(factory.Mcp != null)
    assert(factory.KnowledgeStoreAdmin != null)
    assert(factory.InformationImport != null)
  }

  test("ComponentFactory wires MCP tool calls to handwritten runtime-backed actions") {
    import SemanticIntegrationEngineComponent.McpService.*

    val factory = new impl.ComponentFactory()
    val action = McpToolCallRequest.unsafeForTest(null, Record.dataAuto(
      "name" -> "sie.status",
      "arguments" -> """{"detail":"summary"}"""
    ))
    val core = ActionCall.Core(action, null.asInstanceOf[ExecutionContext], None, None)

    val call = factory.Mcp.createCallToolActionCall(core, action)

    assert(call.getClass.getName.contains("McpCallToolActionCallImpl"))
  }

  test("MCP query can return a KnowledgeFrame without registering KnowledgeSpace") {
    import SemanticIntegrationEngineComponent.McpService.*

    val factory = new impl.ComponentFactory()
    val component = SemanticIntegrationEngineComponent()
    val action = McpToolCallRequest.unsafeForTest(null, Record.dataAuto(
      "name" -> "sie.query",
      "arguments" -> """{"text":"semantic retrieval","includeKnowledgeFrame":true,"registerKnowledgeSpace":false}"""
    ))
    val core = ActionCall.Core(action, ExecutionContext.create(), Some(component), None)

    val response = factory.Mcp.createCallToolActionCall(core, action).execute().toOption.get
    val record = response.asInstanceOf[OperationResponse.RecordResponse].record
    val content = record.getString("content").getOrElse("")
    val json = parse(content).toOption.get

    json.hcursor.get[String]("knowledgeSpaceState") shouldBe Right("frame_only")
    json.hcursor.get[String]("knowledgeFrame").isRight shouldBe true
    component.knowledgeSpace.counts.frameCount shouldBe 0
  }

  test("MCP status reports KnowledgeSpace state and counts") {
    import SemanticIntegrationEngineComponent.McpService.*

    val factory = new impl.ComponentFactory()
    val component = SemanticIntegrationEngineComponent()
    val action = McpToolCallRequest.unsafeForTest(null, Record.dataAuto(
      "name" -> "sie.status",
      "arguments" -> """{"detail":"summary"}"""
    ))
    val core = ActionCall.Core(action, ExecutionContext.create(), Some(component), None)

    val response = factory.Mcp.createCallToolActionCall(core, action).execute().toOption.get
    val record = response.asInstanceOf[OperationResponse.RecordResponse].record
    val content = record.getString("content").getOrElse("")
    val json = parse(content).toOption.get

    json.hcursor.get[String]("knowledgeSpaceState").isRight shouldBe true
    json.hcursor.downField("knowledgeCounts").get[Int]("nodeCount").isRight shouldBe true
  }

  test("component operation definitions include MCP operations") {
    val component = SemanticIntegrationEngineComponent()
    val names = component.operationDefinitions.map(_.name).toSet
    assert(names.contains("initialize"))
    assert(names.contains("listTools"))
    assert(names.contains("callTool"))
  }

  test("component operation definitions include knowledge store admin commands") {
    val component = SemanticIntegrationEngineComponent()
    val names = component.operationDefinitions.map(_.name).toSet
    assert(names.contains("initializeFuseki"))
    assert(names.contains("initializeChroma"))
    assert(names.contains("rebuildChroma"))
  }

  test("component operation definitions include InformationImport paper flow") {
    val component = SemanticIntegrationEngineComponent()
    val names = component.operationDefinitions.map(_.name).toSet
    assert(names.contains("runPaperFlow"))
  }

  test("InformationImport runPaperFlow publishes paper information without registering KnowledgeSpace when disabled") {
    import SemanticIntegrationEngineComponent.InformationImportService.*

    val factory = new impl.ComponentFactory()
    val component = SemanticIntegrationEngineComponent()
    val action = PaperFlowRequest.unsafeForTest(null, Record.dataAuto(
      "title" -> "Knowledge Import Paper",
      "authors" -> "Alice Example",
      "publicationIdentity" -> "https://example.test/papers/knowledge-import",
      "abstract" -> "Knowledge import connects InformationSpace to KnowledgeSpace.",
      "keywords" -> "KnowledgeSpace, InformationSpace",
      "resolveValue" -> "KnowledgeSpace",
      "registerKnowledgeSpace" -> false
    ))
    val core = ActionCall.Core(action, ExecutionContext.create(), Some(component), None)

    val response = factory.InformationImport.createRunPaperFlowActionCall(core, action).execute().toOption.get
    val record = response.asInstanceOf[OperationResponse.RecordResponse].record

    record.getString("recordState") shouldBe Some("confirmed")
    record.getString("itemState") shouldBe Some("published")
    record.getString("publicationState") shouldBe Some("published")
    record.getInt("selectedCandidateCount") shouldBe Some(0)
    record.getString("knowledgeSpaceState") shouldBe Some("frame_only")
    component.informationSpace.counts.itemCount shouldBe 1
    component.informationSpace.counts.publicationStatusCount shouldBe 1
    component.knowledgeSpace.counts.frameCount shouldBe 0
  }

  test("InformationImport runPaperFlow stores published KnowledgeSpace snapshot by default") {
    import SemanticIntegrationEngineComponent.InformationImportService.*

    val factory = new impl.ComponentFactory()
    val component = SemanticIntegrationEngineComponent()
    val action = PaperFlowRequest.unsafeForTest(null, Record.dataAuto(
      "title" -> "Knowledge Import Paper",
      "authors" -> "Alice Example",
      "publicationIdentity" -> "https://example.test/papers/knowledge-import",
      "abstract" -> "Knowledge import connects InformationSpace to KnowledgeSpace.",
      "keywords" -> "KnowledgeSpace, InformationSpace"
    ))
    val core = ActionCall.Core(action, ExecutionContext.create(), Some(component), None)

    val response = factory.InformationImport.createRunPaperFlowActionCall(core, action).execute().toOption.get
    val record = response.asInstanceOf[OperationResponse.RecordResponse].record

    record.getString("itemState") shouldBe Some("published")
    record.getString("knowledgeSpaceState") shouldBe Some("ready")
    record.getString("knowledgeFrameId").isDefined shouldBe true
    component.knowledgeSpace.counts.frameCount shouldBe 1
    component.knowledgeSpace.counts.nodeCount shouldBe 1
  }

  test("KnowledgeStoreAdmin initializeChroma performs source registration and indexing") {
    import SemanticIntegrationEngineComponent.KnowledgeStoreAdminService.*

    var sourceposts = 0
    var documentposts = 0
    val server = _server { exchange =>
      exchange.getRequestURI.getPath match {
        case path if path.endsWith("/sources") =>
          sourceposts += 1
          _send(exchange, 200, """{"status":"registered","sourceId":"ks14"}""")
        case path if path.endsWith("/documents") =>
          documentposts += 1
          _send(exchange, 200, """{"documentId":"ks14","chunkCount":1,"status":"indexed"}""")
        case path if path.endsWith("/heartbeat") =>
          _send(exchange, 200, """{"status":"ok"}""")
        case path if path.endsWith("/site.jsonld") =>
          _send(exchange, 200, """{"@id":"https://example.test/ks14","name":"KS14"}""")
        case _ =>
          _send(exchange, 404, """{"error":"not found"}""")
      }
    }
    try {
      val factory = new impl.ComponentFactory()
      val action = ChromaInitializationRequest.unsafeForTest(null, Record.dataAuto(
        "endpoint" -> server.endpoint,
        "collection" -> "testcollection",
        "sourceKind" -> "ks14",
        "sourceUrl" -> s"${server.endpoint}/site.jsonld",
        "chunkSize" -> 120,
        "overlap" -> 0
      ))
      val core = ActionCall.Core(action, ExecutionContext.create(), Some(SemanticIntegrationEngineComponent()), None)

      val response = factory.KnowledgeStoreAdmin.createInitializeChromaActionCall(core, action).execute().toOption.get
      val record = response.asInstanceOf[OperationResponse.RecordResponse].record

      sourceposts shouldBe 1
      documentposts shouldBe 1
      record.getString("jobId").getOrElse("") should include("initialize-chroma")
      record.getString("status").getOrElse("") should include("indexed")
      record.getString("status").getOrElse("") should include("endpoint=" + server.endpoint)
      record.getInt("processedCount").getOrElse(0) should be >= 1
    } finally {
      server.close()
    }
  }

  test("KnowledgeStoreAdmin initializeChroma fails explicit sourceUrl fetch failures") {
    import SemanticIntegrationEngineComponent.KnowledgeStoreAdminService.*

    val factory = new impl.ComponentFactory()
    val action = ChromaInitializationRequest.unsafeForTest(null, Record.dataAuto(
      "sourceKind" -> "ks14",
      "sourceUrl" -> "http://127.0.0.1:1/missing"
    ))
    val core = ActionCall.Core(action, ExecutionContext.create(), Some(SemanticIntegrationEngineComponent()), None)

    factory.KnowledgeStoreAdmin.createInitializeChromaActionCall(core, action).execute().toOption shouldBe None
  }

  test("KnowledgeStoreAdmin initializeFuseki loads an empty dataset through the Graph Store protocol") {
    import SemanticIntegrationEngineComponent.KnowledgeStoreAdminService.*

    var posted = 0
    val server = _server { exchange =>
      exchange.getRequestURI.getPath match {
        case "/ds/query" =>
          _send(exchange, 200, """{"results":{"bindings":[{"c":{"value":"0"}}]}}""")
        case "/ds/data" =>
          posted += 1
          _send(exchange, 200, """{"status":"loaded"}""")
        case _ =>
          _send(exchange, 200, """{"dataset":"ds"}""")
      }
    }
    try {
      val factory = new impl.ComponentFactory()
      val action = FusekiInitializationRequest.unsafeForTest(null, Record.dataAuto(
        "endpoint" -> server.endpoint,
        "dataset" -> "ds",
        "siteJsonldUrl" -> "http://127.0.0.1:1/missing",
        "skipIfNotEmpty" -> "false"
      ))
      val core = ActionCall.Core(action, ExecutionContext.create(), Some(SemanticIntegrationEngineComponent()), None)

      val response = factory.KnowledgeStoreAdmin.createInitializeFusekiActionCall(core, action).execute().toOption.get
      val record = response.asInstanceOf[OperationResponse.RecordResponse].record

      posted shouldBe 1
      record.getString("jobId").getOrElse("") should include("initialize-fuseki")
      record.getString("status").getOrElse("") should include("loaded")
    } finally {
      server.close()
    }
  }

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
