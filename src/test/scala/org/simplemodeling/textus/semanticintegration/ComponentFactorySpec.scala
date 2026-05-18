package org.simplemodeling.textus.semanticintegration

import org.goldenport.cncf.action.ActionCall
import org.goldenport.cncf.context.ExecutionContext
import org.goldenport.record.Record
import org.goldenport.protocol.operation.OperationResponse
import io.circe.parser.parse
import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers

/*
 * @since   May. 18, 2026
 * @version May. 18, 2026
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
}
