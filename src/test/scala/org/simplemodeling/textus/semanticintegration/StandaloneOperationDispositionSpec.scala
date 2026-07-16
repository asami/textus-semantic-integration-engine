package org.simplemodeling.textus.semanticintegration

import org.scalatest.GivenWhenThen
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import org.simplemodeling.textus.semanticintegration.impl
import org.simplemodeling.textus.semanticintegration.SemanticIntegrationEngineComponent.{
  KnowledgeStoreAdminService,
  SemanticRetrievalService
}

/*
 * @since   Jul. 16, 2026
 * @version Jul. 16, 2026
 * @author  ASAMI, Tomoharu
 */
final class StandaloneOperationDispositionSpec
    extends AnyWordSpec
    with GivenWhenThen
    with Matchers {
  "Standalone SIE operation disposition" should {
    "retain every mapped CAR and administration target without legacy aliases" in {
      Given("the generated CAR operation surface and handwritten MCP-ready policy")
      val retrievalnames = SemanticRetrievalService.operations.operations.toVector.map(_.name).toSet
      val component = new impl.ComponentFactory().createUninitializedComponent()
      val retrievaloutputs = component.operationDefinitions.map(x =>
        x.name -> x.outputType
      ).toMap
      val administrationnames = KnowledgeStoreAdminService.operations.operations.toVector.map(_.name).toSet
      val mcpreadynames = component.mcpReadyOperations

      When("the approved standalone-operation mapping is evaluated")
      val retainedretrievaloperations = Set(
        "query",
        "explain",
        "status",
        "rebuild",
        "getRebuildStatus",
        "cancelRebuild",
        "retryRebuild"
      )
      val retainedadministrationoperations = Set(
        "initializeFuseki",
        "initializeChroma",
        "rebuildChroma",
        "indexHtmlSite"
      )
      val removedaliases = Set("explainConcept", "getNeighbors")
      val removedresponsenames = Set("QueryResult", "RagResult", "Concept", "Passage")

      Then("all current targets remain in their declared service boundaries")
      retrievalnames should contain allElementsOf retainedretrievaloperations
      administrationnames should contain allElementsOf retainedadministrationoperations
      retrievalnames.intersect(removedaliases) shouldBe empty
      administrationnames.intersect(removedaliases) shouldBe empty

      And("the current retrieval response replaces every standalone response shape")
      retrievaloutputs.get("query") shouldBe Some("SemanticQueryResponse")
      retrievaloutputs.get("explain") shouldBe Some("SemanticQueryResponse")
      retrievaloutputs.values.toSet.intersect(removedresponsenames) shouldBe empty

      And("only current knowledge reads remain MCP-ready")
      mcpreadynames should contain("SemanticRetrieval.query")
      mcpreadynames should contain("SemanticRetrieval.explain")
      mcpreadynames.exists(name => removedaliases.exists(name.endsWith)) shouldBe false
      mcpreadynames.exists(_.startsWith("KnowledgeStoreAdmin.")) shouldBe false
    }
  }
}
