package org.simplemodeling.textus.semanticintegration

import java.net.URI

import org.goldenport.Consequence
import org.goldenport.cncf.context.ExecutionContext
import org.goldenport.cncf.knowledge.{KnowledgeSourceRef, KnowledgeWorkingSet}
import org.scalatest.GivenWhenThen
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import org.simplemodeling.textus.semanticintegration.runtime.{
  BokComponentCapability,
  BokComponentDependency,
  BokComponentEvidence,
  BokComponentFreshness,
  BokComponentKnowledgeProjection,
  BokComponentProfile,
  BokComponentProvenance,
  BokComponentProviderProjection,
  BokComponentProviderPublisher,
  BokComponentReferences,
  BokComponentRuntimeCompatibility,
  IndexDocumentResult,
  JobResult,
  SemanticChunk,
  SemanticIntegrationRuntime
}
import org.simplemodeling.textus.semanticintegration.runtime.spi.{
  InMemoryRdfDbProvider,
  InMemoryVectorDbProvider,
  ProviderMutationResult,
  ProviderStatus,
  SemanticIndexingParameters,
  SemanticProviderCapacityParameters,
  SemanticRebuildExecutionParameters,
  VectorDataset,
  VectorDbProvider
}

/*
 * @since   Jul. 14, 2026
 * @version Jul. 16, 2026
 * @author  ASAMI, Tomoharu
 */
class BokComponentKnowledgeSpec
    extends AnyWordSpec
    with GivenWhenThen
    with Matchers {
  "BoK component knowledge projection" should {
    "materialize structured reusable component knowledge" which {
      "preserves component structure, compatibility, evidence, and provenance" in {
        Given("an enriched CAR profile with versions, capabilities, dependencies, and artifacts")
        val sourceref = KnowledgeSourceRef("bok-site", "knowledgehub", Some("https://example.com/knowledgehub/"))
        val profile = _profile("textus-account", "Account component", "signup")

        When("the normalized profile is materialized")
        val knowledge = BokComponentKnowledgeProjection.materialize(
          Vector(profile),
          sourceref,
          URI.create("https://example.com/knowledgehub/")
        )
        val workingset = KnowledgeWorkingSet
          .load(knowledge.snapshot)(using ExecutionContext.create())
          .TAKE

        Then("the snapshot is valid and exposes every reusable component structure")
        workingset.counts.nodeCount shouldBe 5
        knowledge.snapshot.nodes.map(_.category.print).toSet should contain allOf (
          "component",
          "component-version",
          "component-capability",
          "component-artifact"
        )
        knowledge.snapshot.relationships.map(_.kind.print).toSet should contain allOf (
          "has-version",
          "provides-capability",
          "depends-on",
          "has-artifact"
        )
        knowledge.snapshot.facts.flatMap(_.predicate).toSet should contain allOf (
          "runtime.minimum",
          "runtime.tested",
          "release.latest"
        )
        knowledge.snapshot.evidence.map(_.source.uri).flatten should contain (
          "https://example.com/knowledgehub/metadata/projects/textus-account/metadata.json"
        )
        knowledge.snapshot.provenance.head.attributes.values("source_value") shouldBe "knowledgehub"
        val componentprovenance = knowledge.snapshot.provenance.find(_.origin == "cozy-bok-component-metadata").get
        componentprovenance.attributes.values("source_repository") shouldBe "textus-account"
        componentprovenance.attributes.values("source_path") shouldBe "."
        componentprovenance.attributes.values("source_commit") shouldBe "0123456789abcdef"
        componentprovenance.attributes.values("manifest_uri") should endWith("metadata/cncf/knowledge-source.json")
      }
    }
  }

  "BoK component provider publisher" should {
    "own one replaceable provider dataset" which {
      "replaces idempotently, removes stale records, and supports explicit removal" in {
        Given("in-memory RDF and Vector providers and one component dataset")
        val rdf = new InMemoryRdfDbProvider()
        val vector = new InMemoryVectorDbProvider()
        val runtime = new SemanticIntegrationRuntime(rdf, vector)
        val sourceref = KnowledgeSourceRef("bok-site", "knowledgehub", None)
        val datasetid = BokComponentProviderProjection.datasetId(sourceref)
        val account = _profile("textus-account", "Account component", "signup")
        val firstknowledge = BokComponentKnowledgeProjection.materialize(
          Vector(account),
          sourceref,
          URI.create("https://example.com/knowledgehub/")
        )

        When("the same dataset is published twice")
        val first = BokComponentProviderPublisher.replace(runtime, datasetid, Vector(account), firstknowledge).TAKE
        val second = BokComponentProviderPublisher.replace(runtime, datasetid, Vector(account), firstknowledge).TAKE

        Then("replacement is idempotent and both providers expose one current component")
        first.rdf.status shouldBe "replaced"
        second.vector.status shouldBe "replaced"
        first.providerPublicationState shouldBe "complete"
        rdf.searchConcepts("signup", 20).TAKE.count(_.label == "signup") shouldBe 1
        vector.search("signup", Some(datasetid), Some(20)).TAKE.map(_.documentId) shouldBe Vector("bok-component-car-textus-account")
        rdf.status(Some("counts")).detail.get should include("datasets=1")
        vector.status(Some("counts")).detail.get should include("datasets=1")

        When("the source dataset is refreshed with a replacement component")
        val runtimeprofile = _profile("textus-runtime", "Runtime component", "execute")
        val replacement = BokComponentKnowledgeProjection.materialize(
          Vector(runtimeprofile),
          sourceref,
          URI.create("https://example.com/knowledgehub/")
        )
        BokComponentProviderPublisher.replace(runtime, datasetid, Vector(runtimeprofile), replacement).TAKE

        Then("stale component records disappear and replacement records are searchable")
        rdf.searchConcepts("signup", 20).TAKE shouldBe empty
        vector.search("signup", Some(datasetid), Some(20)).TAKE shouldBe empty
        rdf.searchConcepts("execute", 20).TAKE.map(_.label) should contain("execute")
        vector.search("execute", Some(datasetid), Some(20)).TAKE.map(_.documentId) shouldBe Vector("bok-component-car-textus-runtime")

        When("the owned dataset is removed")
        val removed = BokComponentProviderPublisher.remove(runtime, datasetid).TAKE

        Then("both providers report removal and retain no source-owned records")
        removed.rdf.status shouldBe "removed"
        removed.vector.status shouldBe "removed"
        rdf.searchConcepts("execute", 20).TAKE shouldBe empty
        vector.search("execute", Some(datasetid), Some(20)).TAKE shouldBe empty
      }

      "returns degraded provider state and supports idempotent retry after one provider fails" in {
        Given("a ready RDF provider and a Vector provider that fails the first replace and remove")
        val rdf = new InMemoryRdfDbProvider()
        val vector = new FailOnceVectorDbProvider(new InMemoryVectorDbProvider())
        val runtime = new SemanticIntegrationRuntime(rdf, vector)
        val sourceref = KnowledgeSourceRef("bok-site", "knowledgehub", None)
        val datasetid = BokComponentProviderProjection.datasetId(sourceref)
        val profile = _profile("textus-account", "Account component", "signup")
        val knowledge = BokComponentKnowledgeProjection.materialize(
          Vector(profile),
          sourceref,
          URI.create("https://example.com/knowledgehub/")
        )

        When("publication is attempted and then retried with the same source generation")
        val first = BokComponentProviderPublisher.replace(runtime, datasetid, Vector(profile), knowledge).TAKE
        val retry = BokComponentProviderPublisher.replace(runtime, datasetid, Vector(profile), knowledge).TAKE

        Then("retry completes one source-owned generation without duplicating RDF or Vector data")
        first.providerPublicationState shouldBe "degraded"
        first.rdf.status shouldBe "replaced"
        first.vector.status shouldBe "failed"
        first.vector.error.get should include("simulated vector replace failure")
        retry.providerPublicationState shouldBe "complete"
        rdf.searchConcepts("signup", 20).TAKE.count(_.label == "signup") shouldBe 1
        vector.search("signup", Some(datasetid), Some(20)).TAKE.map(_.documentId) shouldBe
          Vector("bok-component-car-textus-account")

        When("the recovered dataset is rebuilt and cleanup also requires one retry")
        runtime.rebuild(Some(datasetid), Some(120), Some(0))
        val firstremove = BokComponentProviderPublisher.remove(runtime, datasetid).TAKE
        val retryremove = BokComponentProviderPublisher.remove(runtime, datasetid).TAKE
        runtime.rebuild(None, Some(120), Some(0))

        Then("rebuild preserves one generation and completed cleanup cannot resurrect it")
        firstremove.providerPublicationState shouldBe "degraded"
        firstremove.rdf.status shouldBe "removed"
        firstremove.vector.status shouldBe "failed"
        retryremove.providerPublicationState shouldBe "complete"
        rdf.searchConcepts("signup", 20).TAKE shouldBe empty
        vector.search("signup", Some(datasetid), Some(20)).TAKE shouldBe empty
      }

      "keeps a CAR and SAR with the same name distinct" in {
        Given("existence-only CAR and SAR profiles with one shared catalog identity")
        val car = _profile("nict-knowledgehub", "NICT KnowledgeHub CAR", "knowledge")
        val sar = car.copy(kind = "sar", title = "NICT KnowledgeHub SAR")
        val sourceref = KnowledgeSourceRef("bok-site", "knowledgehub", None)
        val datasetid = BokComponentProviderProjection.datasetId(sourceref)

        When("both profiles are projected for RDF and Vector providers")
        val knowledge = BokComponentKnowledgeProjection.materialize(
          Vector(car, sar),
          sourceref,
          URI.create("https://example.com/knowledgehub/")
        )
        val documents = BokComponentProviderProjection.vectorDataset(datasetid, Vector(car, sar)).documents

        Then("kind participates in every provider-facing component identity")
        knowledge.snapshot.nodes.filter(_.category.print == "component").map(_.id.print) should contain allOf (
          "bok-component-car-nict-knowledgehub",
          "bok-component-sar-nict-knowledgehub"
        )
        documents.map(_.documentId) shouldBe Vector(
          "bok-component-car-nict-knowledgehub",
          "bok-component-sar-nict-knowledgehub"
        )
        documents.map(_.documentId).distinct should have size 2
      }

      "resolve dependency identities without collapsing same-name component kinds" in {
        Given("same-name CAR and SAR profiles plus explicit and ambiguous dependencies")
        val car = _profile("shared-component", "Shared CAR", "car-operation")
        val sar = car.copy(kind = "sar", title = "Shared SAR")
        val consumer = _profile("consumer", "Consumer CAR", "consume").copy(
          dependencies = Vector(
            BokComponentDependency("shared-component", None, Some("car")),
            BokComponentDependency("shared-component", None, None),
            BokComponentDependency("missing-component", None, Some("sar"))
          )
        )
        val sourceref = KnowledgeSourceRef("bok-site", "knowledgehub", None)

        When("the dependency graph is materialized")
        val knowledge = BokComponentKnowledgeProjection.materialize(
          Vector(car, sar, consumer),
          sourceref,
          URI.create("https://example.com/knowledgehub/")
        )
        val nodeids = knowledge.snapshot.nodes.map(_.id).toSet
        val dependencies = knowledge.snapshot.relationships.filter(_.kind.print == "depends-on")

        Then("explicit kinds remain exact, ambiguous kinds remain generic, and every target has a node")
        dependencies.map(_.targetNodeId.print).toSet should contain allOf (
          "bok-component-car-shared-component",
          "bok-component-component-shared-component",
          "bok-component-sar-missing-component"
        )
        dependencies.map(_.targetNodeId).forall(nodeids.contains) shouldBe true
      }
    }
  }

  private final class FailOnceVectorDbProvider(delegate: VectorDbProvider)
      extends VectorDbProvider {
    private var _replace_failures = 1
    private var _remove_failures = 1

    override def name: String = delegate.name

    override def status(detail: Option[String]): ProviderStatus =
      delegate.status(detail)

    override def registerSource(
      source: org.simplemodeling.textus.semanticintegration.runtime.SemanticSource
    ): Consequence[String] =
      delegate.registerSource(source)

    override def indexDocument(
      sourceid: String,
      documentid: Option[String],
      title: Option[String],
      uri: Option[String],
      content: Option[String],
      chunksize: Option[Int],
      overlap: Option[Int],
      metadata: Option[String]
    ): Consequence[IndexDocumentResult] =
      delegate.indexDocument(sourceid, documentid, title, uri, content, chunksize, overlap, metadata)

    override def replaceDataset(dataset: VectorDataset): Consequence[ProviderMutationResult] = synchronized {
      if (_replace_failures > 0) {
        _replace_failures -= 1
        Consequence.failure("simulated vector replace failure")
      } else {
        delegate.replaceDataset(dataset)
      }
    }

    private[semanticintegration] override def replaceDataset(
      dataset: VectorDataset,
      indexing: SemanticIndexingParameters,
      providercapacity: SemanticProviderCapacityParameters
    ): Consequence[ProviderMutationResult] = synchronized {
      if (_replace_failures > 0) {
        _replace_failures -= 1
        Consequence.failure("simulated vector replace failure")
      } else {
        delegate.replaceDataset(dataset, indexing, providercapacity)
      }
    }

    override def removeDataset(datasetid: String): Consequence[ProviderMutationResult] = synchronized {
      if (_remove_failures > 0) {
        _remove_failures -= 1
        Consequence.failure("simulated vector remove failure")
      } else {
        delegate.removeDataset(datasetid)
      }
    }

    override def search(
      text: String,
      sourceid: Option[String],
      limit: Option[Int]
    ): Consequence[Vector[SemanticChunk]] =
      delegate.search(text, sourceid, limit)

    override def rebuild(
      sourceid: Option[String],
      chunksize: Option[Int],
      overlap: Option[Int]
    ): JobResult =
      delegate.rebuild(sourceid, chunksize, overlap)

    private[semanticintegration] override def rebuild(
      sourceid: Option[String],
      indexing: SemanticIndexingParameters,
      providercapacity: SemanticProviderCapacityParameters,
      rebuildexecution: SemanticRebuildExecutionParameters
    ): JobResult =
      delegate.rebuild(sourceid, indexing, providercapacity, rebuildexecution)
  }

  private def _profile(
    name: String,
    title: String,
    capabilityname: String
  ): BokComponentProfile = {
    val base = s"https://example.com/knowledgehub/metadata"
    val project = URI.create(s"$base/projects/$name/metadata.json")
    val artifact = URI.create(s"https://example.com/repository/car/$name/0.2.0/$name-0.2.0.car")
    BokComponentProfile(
      name = name,
      title = title,
      summary = Some(s"Reusable $title"),
      description = Some(s"Provides $capabilityname capability."),
      kind = "car",
      organization = Some("org.textus"),
      versions = Vector("0.2.0"),
      latestRelease = Some("0.2.0"),
      runtimeCompatibility = Some(BokComponentRuntimeCompatibility(
        minimum = Some("0.5.1-SNAPSHOT"),
        maximum = None,
        excluded = Vector.empty,
        tested = Vector("0.5.1-SNAPSHOT")
      )),
      capabilities = Vector(BokComponentCapability(
        name = capabilityname,
        service = Some(title.split(" ").head),
        operation = Some(capabilityname),
        description = Some(s"Execute $capabilityname")
      )),
      dependencies = Vector(BokComponentDependency("textus-core", Some("0.1.0"), Some("car"))),
      references = BokComponentReferences(
        catalog = URI.create(s"$base/catalog/projects/$name.json"),
        project = project,
        repositoryArtifact = Some(URI.create(s"$base/artifacts/repository/$name.json")),
        releaseHistory = Some(URI.create(s"$base/releases/$name.json")),
        artifacts = Vector(artifact),
        documentation = None,
        source = None,
        bok = Some(URI.create("https://example.com/knowledgehub/"))
      ),
      freshness = BokComponentFreshness(
        projectVersion = Some("0.2.0"),
        latestRelease = Some("0.2.0"),
        sourceCommit = Some("0123456789abcdef"),
        publishedAt = Some("2026-07-14T10:00:00Z"),
        releaseCurrent = Some(true)
      ),
      evidence = Vector(BokComponentEvidence("component-project-metadata", project)),
      provenance = BokComponentProvenance(
        sourceRef = KnowledgeSourceRef("bok-site", "knowledgehub", None),
        sourceRepository = Some(name),
        sourcePath = Some("."),
        sourceCommit = Some("0123456789abcdef"),
        manifestUri = URI.create(s"$base/cncf/knowledge-source.json")
      ),
      warnings = Vector.empty
    )
  }
}
