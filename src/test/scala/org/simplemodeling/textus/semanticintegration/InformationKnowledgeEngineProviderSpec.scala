package org.simplemodeling.textus.semanticintegration

import java.time.Instant

import org.goldenport.cncf.context.ExecutionContext
import org.goldenport.cncf.information.{
  InformationAuthorityResolutionRequest,
  InformationPublicationRequest
}
import org.goldenport.cncf.information.entity.Information
import org.goldenport.cncf.information.value.{InformationLifecycleState, InformationPublicationState}
import org.goldenport.record.Record
import org.scalatest.GivenWhenThen
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import org.goldenport.datatype.Identifier
import org.simplemodeling.model.datatype.{EntityCollectionId, EntityId, EntityRevision}
import org.simplemodeling.model.statemachine.{Aliveness, PostStatus}
import org.simplemodeling.model.value.LifecycleAttributes
import org.simplemodeling.textus.semanticintegration.runtime.{
  InformationKnowledgeEngineProvider,
  SemanticIntegrationRuntime
}
import org.simplemodeling.textus.semanticintegration.runtime.spi.{
  InMemoryRdfDbProvider,
  InMemoryVectorDbProvider,
  RdfConcept,
  SemanticProviderSet
}

/*
 * @since   May. 20, 2026
 *  version Jul. 30, 2026
 * @version Sep.  5, 2026
 * @author  ASAMI, Tomoharu
 */
final class InformationKnowledgeEngineProviderSpec
  extends AnyWordSpec
  with Matchers
  with GivenWhenThen {

  "InformationKnowledgeEngineProvider" should {
    "resolve authority candidates through the RDF provider" in {
      Given("a provider with one RDF authority concept")
      val provider = new InformationKnowledgeEngineProvider(
        _runtime(),
        ExecutionContext.create()
      )
      val information = _paper_information()

      When("authority resolution searches the RDF provider")
      val result = provider.resolveAuthority(
        InformationAuthorityResolutionRequest(information, "authors[0]", "Alice", limit = 5)
      ).TAKE

      Then("the candidate retains distinct RDF and Knowledge identities")
      result.candidates.map(_.candidateLabel) should contain ("Alice Example")
      val candidate = result.candidates.head
      candidate.binding.rdfSubject.map(_.value) shouldBe Some("person:alice")
      candidate.binding.knowledgeNodeId.map(_.print) should not be candidate.binding.rdfSubject.map(_.value)
    }

    "publish paper information and materialize a KnowledgeSpace snapshot" in {
      Given("a provider with caller-owned CNCF execution time")
      val runtime = _runtime()
      val context = ExecutionContext.create()
      val provider = new InformationKnowledgeEngineProvider(runtime, context)
      val information = _paper_information()
      val before = context.clock.instant()

      When("paper information is published")
      val result = provider.publishInformation(InformationPublicationRequest(information)).TAKE
      val after = context.clock.instant()

      Then("RDF, Vector, and Knowledge projections are published together")
      result.status.state shouldBe InformationPublicationState.published
      result.status.publishedAt.exists(x => !x.isBefore(before) && !x.isAfter(after)) shouldBe true
      result.status.knowledgeFrameId should not be empty
      result.snapshot.map(_.frames.size) shouldBe Some(1)
      runtime.query("knowledge import", None, Some(5)).TAKE.results.map(_.sourceId) should contain (s"information-${information.id.print}")
      runtime.queryRdf("knowledge import", Some(5)).TAKE.map(_.label) should contain ("Knowledge Import")
    }

    "materialize information without publishing raw provider payloads" in {
      Given("paper information and a caller-owned CNCF execution context")
      val provider = new InformationKnowledgeEngineProvider(
        _runtime(),
        ExecutionContext.create()
      )

      When("the information is projected without provider publication")
      val snapshot = provider.materializeInformation(_paper_information()).TAKE

      Then("the snapshot contains semantic values and CNCF provenance only")
      snapshot.nodes.map(_.presentation.defaultLabel) should contain (Some("Knowledge Import"))
      snapshot.nodes.map(_.presentation.defaultLabel) should not contain Some("Raw Provider Payload")
      snapshot.facts.map(_.value) should contain (Some("Knowledge Import"))
      snapshot.facts.map(_.value) should not contain Some("Raw Provider Payload")
      snapshot.frames.head.origin.provider shouldBe Some("cncf-information")
    }
  }

  private def _runtime(): SemanticIntegrationRuntime =
    SemanticIntegrationRuntime.create(SemanticProviderSet(
      new InMemoryRdfDbProvider(Vector(RdfConcept(
        id = "person:alice",
        label = "Alice Example",
        description = Some("paper author authority record"),
        entityType = Some("Person"),
        metadata = Some("authority=fixture")
      ))),
      new InMemoryVectorDbProvider()
    ))

  private def _paper_information(): Information =
    {
      val updatedat = Instant.parse("2026-07-16T00:00:00Z")
      Information.Builder()
        .withId(EntityId(
        major = "textus",
        minor = "semantic_integration",
        collection = EntityCollectionId("textus", "semantic_integration", "information"),
        timestamp = Some(Instant.parse("2026-07-16T00:00:00Z")),
        entropy = Some("paper_1")
        ))
        .withRevision(EntityRevision.INITIAL)
        .withLifecycleAttributes(LifecycleAttributes(
          updatedat,
          updatedat,
          Identifier("system"),
          Identifier("system"),
          PostStatus.default,
          Aliveness.default
        ))
        .withDomain("paper")
        .withRawData(Record.data(
        "title" -> "Raw Provider Payload",
        "authors" -> "Alice Example",
        "publicationIdentity" -> "doi:10.0000/example",
        "venue" -> "CNCF Notes",
        "abstract" -> "Knowledge import connects InformationSpace to KnowledgeSpace."
        ))
        .withWorkingData(Record.data(
        "title" -> "Knowledge Import",
        "authors" -> "Alice Example",
        "publicationIdentity" -> "doi:10.0000/example",
        "venue" -> "CNCF Notes",
        "abstract" -> "Knowledge import connects InformationSpace to KnowledgeSpace."
        ))
        .withState(InformationLifecycleState.imported)
        .buildC()
        .TAKE
    }
}
