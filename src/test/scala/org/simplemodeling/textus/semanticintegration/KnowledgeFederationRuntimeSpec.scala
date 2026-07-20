package org.simplemodeling.textus.semanticintegration

import java.time.{Duration, Instant}

import org.goldenport.Consequence
import org.goldenport.cncf.context.ExecutionContext
import org.scalatest.GivenWhenThen
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import org.simplemodeling.textus.semanticintegration.runtime.{
  FederatedDocument,
  FederatedEvidence,
  FederationDatasetReplacement,
  KnowledgeFederationRuntime,
  SemanticIntegrationRuntime
}
import org.simplemodeling.textus.semanticintegration.runtime.spi.{
  InMemoryRdfDbProvider,
  InMemoryVectorDbProvider,
  ProviderExecutionControl,
  ProviderInvocation,
  SemanticProviderSet
}

/*
 * @since   Jul. 21, 2026
 * @version Jul. 21, 2026
 * @author  ASAMI, Tomoharu
 */
class KnowledgeFederationRuntimeSpec
    extends AnyWordSpec
    with GivenWhenThen
    with Matchers {
  "KnowledgeFederation runtime" should {
    "recover source ownership and generation from provider manifests" in {
      Given("one provider runtime with a completed source-owned generation")
      val rdf = new InMemoryRdfDbProvider()
      val vector = new InMemoryVectorDbProvider()
      val runtime = SemanticIntegrationRuntime.create(SemanticProviderSet(rdf, vector))
      val invocation = _invocation()
      val first = new KnowledgeFederationRuntime(runtime)
      val replacement = _replacement("generation-1", "provider-neutral federation")
      first.replaceDataset(invocation, replacement).TAKE.state shouldBe "complete"

      When("a fresh federation wrapper inspects the same persistent provider state")
      val restarted = new KnowledgeFederationRuntime(runtime)
      val inspected = restarted.inspectDataset(
        invocation,
        replacement.datasetId,
        replacement.sourceId
      ).TAKE

      Then("the manifest restores ownership, generation, and expected counts")
      inspected.state shouldBe "complete"
      inspected.generation shouldBe Some("generation-1")
      inspected.documentCount shouldBe 1
      inspected.evidenceCount shouldBe 1
    }

    "report provider inventory loss instead of stale complete state" in {
      Given("a completed federation dataset whose Vector projection is removed externally")
      val rdf = new InMemoryRdfDbProvider()
      val vector = new InMemoryVectorDbProvider()
      val runtime = SemanticIntegrationRuntime.create(SemanticProviderSet(rdf, vector))
      val invocation = _invocation()
      val federation = new KnowledgeFederationRuntime(runtime)
      val replacement = _replacement("generation-1", "inventory consistency")
      federation.replaceDataset(invocation, replacement).TAKE.state shouldBe "complete"
      vector.removeDataset(replacement.datasetId).TAKE.status shouldBe "removed"

      When("the federation dataset is inspected")
      val inspected = federation.inspectDataset(
        invocation,
        replacement.datasetId,
        replacement.sourceId
      ).TAKE

      Then("the missing projection is degraded and identified")
      inspected.state shouldBe "degraded"
      inspected.rdfStatus shouldBe "ready"
      inspected.vectorStatus shouldBe "degraded"
      inspected.failedProviders should contain("vector")
      inspected.detail should not be empty
      inspected.detail.get should include("vector inventory does not match manifest")
    }

    "reject reused generation content after a federation wrapper restart" in {
      Given("a persisted generation and a fresh federation wrapper")
      val providers = SemanticProviderSet(
        new InMemoryRdfDbProvider(),
        new InMemoryVectorDbProvider()
      )
      val runtime = SemanticIntegrationRuntime.create(providers)
      val invocation = _invocation()
      new KnowledgeFederationRuntime(runtime)
        .replaceDataset(invocation, _replacement("generation-1", "original content"))
        .TAKE
      val restarted = new KnowledgeFederationRuntime(runtime)

      When("the same generation token is reused for different logical content")
      val rejected = restarted.replaceDataset(
        invocation,
        _replacement("generation-1", "changed content")
      )

      Then("validation fails before either provider is mutated")
      rejected.toOption shouldBe None
      providers.vectorDb.inspectDataset("urn:test:federation:runtime").TAKE.metadata should not be empty
      providers.rdfDb.inspectDataset("urn:test:federation:runtime").TAKE.metadata should not be empty
    }
  }

  private def _replacement(
    generation: String,
    content: String
  ): FederationDatasetReplacement =
    FederationDatasetReplacement(
      datasetId = "urn:test:federation:runtime",
      sourceId = "runtime-documentation",
      generation = generation,
      documents = Vector(FederatedDocument(
        id = "document-1",
        sourceId = "runtime-documentation",
        title = Some("Runtime Documentation"),
        uri = Some("https://example.com/runtime"),
        content = content,
        mediaType = Some("text/plain"),
        metadata = Some("{\"kind\":\"documentation\"}"),
        evidenceIds = Vector("evidence-1")
      )),
      assertions = Vector.empty,
      evidence = Vector(FederatedEvidence(
        id = "evidence-1",
        uri = "https://example.com/runtime",
        sourceVersion = Some("1"),
        observedAt = Some("2026-07-21T00:00:00Z"),
        freshness = Some("current")
      ))
    )

  private def _invocation(): ProviderInvocation =
    ProviderInvocation(
      new ProviderExecutionControl {
        def currentInstant: Instant = Instant.parse("2026-07-21T00:00:00Z")

        def awaitDelay(duration: Duration): Consequence[Unit] = Consequence.unit
      },
      ExecutionContext.create()
    )
}
