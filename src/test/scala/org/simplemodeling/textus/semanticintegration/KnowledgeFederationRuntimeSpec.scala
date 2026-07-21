package org.simplemodeling.textus.semanticintegration

import java.time.{Duration, Instant}

import org.goldenport.Consequence
import org.goldenport.cncf.context.ExecutionContext
import org.scalatest.GivenWhenThen
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import org.simplemodeling.textus.semanticintegration.runtime.{
  FederatedAssertion,
  FederatedDocument,
  FederatedEvidence,
  FederationDatasetReplacement,
  IndexDocumentResult,
  JobResult,
  KnowledgeFederationRuntime,
  SemanticIntegrationRuntime
}
import org.simplemodeling.textus.semanticintegration.runtime.spi.{
  InMemoryRdfDbProvider,
  InMemoryVectorDbProvider,
  ProviderDatasetInventory,
  ProviderExecutionControl,
  ProviderInvocation,
  ProviderMutationResult,
  ProviderStatus,
  SemanticIndexingParameters,
  SemanticProviderCapacityParameters,
  SemanticRebuildExecutionParameters,
  SemanticProviderSet,
  VectorDataset,
  VectorDbProvider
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

    "reject assertion object types outside the provider-neutral contract" in {
      Given("an assertion whose object type is neither an IRI nor a literal")
      val providers = SemanticProviderSet(
        new InMemoryRdfDbProvider(),
        new InMemoryVectorDbProvider()
      )
      val federation = new KnowledgeFederationRuntime(
        SemanticIntegrationRuntime.create(providers)
      )
      val valid = _workflow_replacement()
      val replacement = valid.copy(
        assertions = valid.assertions.map(_.copy(objectType = Some("html")))
      )

      When("the invalid generation is submitted")
      val rejected = federation.replaceDataset(_invocation(), replacement)

      Then("validation fails before provider mutation")
      rejected.toOption shouldBe None
      providers.rdfDb.inspectDataset(replacement.datasetId).TAKE.recordCount shouldBe 0
      providers.vectorDb.inspectDataset(replacement.datasetId).TAKE.recordCount shouldBe 0
    }

    "complete an idempotent retry after one provider fails" in {
      Given("a Vector provider that rejects the first complete replacement")
      val rdf = new InMemoryRdfDbProvider()
      val vector = new FailOnceVectorDbProvider(new InMemoryVectorDbProvider())
      val runtime = SemanticIntegrationRuntime.create(SemanticProviderSet(rdf, vector))
      val invocation = _invocation()
      val federation = new KnowledgeFederationRuntime(runtime)
      val replacement = _replacement("generation-1", "retryable federation content")

      When("the same complete generation is retried after degraded publication")
      val degraded = federation.replaceDataset(invocation, replacement).TAKE
      val completed = federation.replaceDataset(invocation, replacement).TAKE
      val repeated = federation.replaceDataset(invocation, replacement).TAKE

      Then("the retry converges without duplicate logical records")
      degraded.state shouldBe "degraded"
      degraded.failedProviders should contain("vector")
      degraded.vectorStatus shouldBe "degraded"
      completed.state shouldBe "complete"
      completed.rdfStatus shouldBe "ready"
      completed.vectorStatus shouldBe "ready"
      repeated.state shouldBe "complete"
      vector.inspectDataset(replacement.datasetId).TAKE.recordIds shouldBe Vector("document-1")
      rdf.inspectDataset(replacement.datasetId).TAKE.recordIds shouldBe Vector.empty
    }

    "remove stale provider material without rebuild resurrection" in {
      Given("one complete generic documentation generation")
      val providers = SemanticProviderSet(
        new InMemoryRdfDbProvider(),
        new InMemoryVectorDbProvider()
      )
      val runtime = SemanticIntegrationRuntime.create(providers)
      val invocation = _invocation()
      val federation = new KnowledgeFederationRuntime(runtime)
      val replacement = _replacement("generation-1", "stale federation phrase")
      federation.replaceDataset(invocation, replacement).TAKE.state shouldBe "complete"

      When("the owned dataset is removed and a scoped rebuild is requested")
      federation.removeDataset(
        invocation,
        replacement.datasetId,
        replacement.sourceId
      ).TAKE.state shouldBe "complete"
      val rebuilt = runtime.rebuild(Some(replacement.sourceId), Some(120), Some(0))
      val queried = runtime.query(
        "stale federation phrase",
        Some(replacement.sourceId),
        Some(5)
      ).TAKE

      Then("removed dataset content cannot be recreated by the rebuild")
      rebuilt.status shouldBe "rebuilt"
      rebuilt.processedCount shouldBe 0
      queried.results shouldBe empty
      federation.inspectDataset(
        invocation,
        replacement.datasetId,
        replacement.sourceId
      ).TAKE.state shouldBe "absent"
    }

    "run the complete generic retrieval workflow without BoK domain types" in {
      Given("a non-BoK architecture document, assertion, and attributable evidence")
      val runtime = SemanticIntegrationRuntime.create(SemanticProviderSet(
        new InMemoryRdfDbProvider(),
        new InMemoryVectorDbProvider()
      ))
      val invocation = _invocation()
      val federation = new KnowledgeFederationRuntime(runtime)
      val replacement = _workflow_replacement()

      When("the generation is published, queried, explained, rebuilt, and observed")
      val published = federation.replaceDataset(invocation, replacement).TAKE
      val queried = runtime.query(
        "provider neutral architecture",
        Some(replacement.sourceId),
        Some(5)
      ).TAKE
      val explained = runtime.explain(
        "architecture",
        "urn:example:federation-engine",
        Some(5)
      ).TAKE
      val rebuilt = runtime.rebuild(Some(replacement.sourceId), Some(120), Some(0))
      val status = runtime.status(Some("fixture"))

      Then("every generic operation preserves evidence, freshness, score, and readiness")
      published.state shouldBe "complete"
      queried.results should have size 1
      queried.results.head.sourceId shouldBe replacement.sourceId
      queried.results.head.score should not be empty
      queried.results.head.metadata.get should include("2026-07-21T00:00:00Z")
      queried.results.head.metadata.get should include("current")
      explained.map(_.sourceId) should contain("in-memory-rdf")
      explained.flatMap(_.metadata).mkString should include("https://example.com/federation")
      rebuilt.status shouldBe "rebuilt"
      status.overall shouldBe "healthy"
      runtime.query(
        "provider neutral architecture",
        Some(replacement.sourceId),
        Some(5)
      ).TAKE.results should have size 1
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

  private def _workflow_replacement(): FederationDatasetReplacement =
    FederationDatasetReplacement(
      datasetId = "urn:test:federation:workflow",
      sourceId = "architecture-documentation",
      generation = "generation-1",
      documents = Vector(FederatedDocument(
        id = "architecture-document",
        sourceId = "architecture-documentation",
        title = Some("Federation Architecture"),
        uri = Some("https://example.com/federation"),
        content = "Provider neutral architecture preserves attributable knowledge evidence.",
        mediaType = Some("text/plain"),
        metadata = Some("{\"audience\":\"developer\"}"),
        evidenceIds = Vector("architecture-evidence")
      )),
      assertions = Vector(FederatedAssertion(
        id = "architecture-assertion",
        subject = "urn:example:federation-engine",
        predicate = "urn:example:preserves",
        objectValue = "urn:example:evidence",
        objectType = Some("iri"),
        metadata = Some("{\"confidence\":\"curated\"}"),
        evidenceIds = Vector("architecture-evidence")
      )),
      evidence = Vector(FederatedEvidence(
        id = "architecture-evidence",
        uri = "https://example.com/federation",
        sourceVersion = Some("1"),
        observedAt = Some("2026-07-21T00:00:00Z"),
        freshness = Some("current")
      ))
    )

  private final class FailOnceVectorDbProvider(delegate: VectorDbProvider)
      extends VectorDbProvider {
    private var _replace_failures = 1

    def name: String = delegate.name

    def status(detail: Option[String]): ProviderStatus = delegate.status(detail)

    def registerSource(
      source: org.simplemodeling.textus.semanticintegration.runtime.SemanticSource
    ): Consequence[String] = delegate.registerSource(source)

    def indexDocument(
      sourceid: String,
      documentid: Option[String],
      title: Option[String],
      uri: Option[String],
      content: Option[String],
      chunksize: Option[Int],
      overlap: Option[Int],
      metadata: Option[String]
    ): Consequence[IndexDocumentResult] =
      delegate.indexDocument(
        sourceid,
        documentid,
        title,
        uri,
        content,
        chunksize,
        overlap,
        metadata
      )

    def replaceDataset(dataset: VectorDataset): Consequence[ProviderMutationResult] =
      _replace(dataset, delegate.replaceDataset(dataset))

    private[semanticintegration] override def replaceDataset(
      dataset: VectorDataset,
      indexing: SemanticIndexingParameters,
      providercapacity: SemanticProviderCapacityParameters
    ): Consequence[ProviderMutationResult] =
      _replace(dataset, delegate.replaceDataset(dataset, indexing, providercapacity))

    def removeDataset(datasetid: String): Consequence[ProviderMutationResult] =
      delegate.removeDataset(datasetid)

    override def inspectDataset(datasetid: String): Consequence[ProviderDatasetInventory] =
      delegate.inspectDataset(datasetid)

    def search(
      text: String,
      sourceid: Option[String],
      limit: Option[Int]
    ): Consequence[Vector[org.simplemodeling.textus.semanticintegration.runtime.SemanticChunk]] =
      delegate.search(text, sourceid, limit)

    def rebuild(
      sourceid: Option[String],
      chunksize: Option[Int],
      overlap: Option[Int]
    ): JobResult = delegate.rebuild(sourceid, chunksize, overlap)

    private[semanticintegration] override def rebuild(
      sourceid: Option[String],
      indexing: SemanticIndexingParameters,
      providercapacity: SemanticProviderCapacityParameters,
      rebuildexecution: SemanticRebuildExecutionParameters
    ): JobResult =
      delegate.rebuild(sourceid, indexing, providercapacity, rebuildexecution)

    private def _replace(
      dataset: VectorDataset,
      result: => Consequence[ProviderMutationResult]
    ): Consequence[ProviderMutationResult] = synchronized {
      if (_replace_failures > 0) {
        _replace_failures -= 1
        Consequence.failure(s"simulated Vector replacement failure: ${dataset.datasetId}")
      } else {
        result
      }
    }
  }
}
