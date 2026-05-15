package org.simplemodeling.textus.semanticintegration

import org.goldenport.cncf.action.ActionCall
import org.goldenport.cncf.context.ExecutionContext
import org.goldenport.record.Record
import org.scalatest.funsuite.AnyFunSuite

class ComponentFactorySpec extends AnyFunSuite {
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
