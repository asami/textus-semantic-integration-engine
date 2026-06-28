package org.simplemodeling.textus.semanticintegration

import org.goldenport.cncf.information.{
  InformationAuthorityResolutionRequest,
  Information,
  InformationId,
  InformationPublicationRequest,
  InformationPublicationState
}
import org.goldenport.record.Record
import org.scalatest.funspec.AnyFunSpec
import org.scalatest.matchers.should.Matchers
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
 * @version Jun. 28, 2026
 * @author  ASAMI, Tomoharu
 */
final class InformationKnowledgeEngineProviderSpec extends AnyFunSpec with Matchers {
  describe("InformationKnowledgeEngineProvider") {
    it("resolves authority candidates through the RDF provider") {
      val provider = new InformationKnowledgeEngineProvider(_runtime())
      val information = _paper_information()

      val result = provider.resolveAuthority(
        InformationAuthorityResolutionRequest(information, "authors[0]", "Alice", limit = 5)
      ).TAKE

      result.candidates.map(_.label) should contain ("Alice Example")
      val candidate = result.candidates.head
      candidate.binding.rdfSubject.map(_.value) shouldBe Some("person:alice")
      candidate.binding.knowledgeNodeId.map(_.print) should not be candidate.binding.rdfSubject.map(_.value)
    }

    it("publishes paper information to vector providers and materializes KnowledgeSpace snapshot") {
      val runtime = _runtime()
      val provider = new InformationKnowledgeEngineProvider(runtime)
      val information = _paper_information()

      val result = provider.publishInformation(InformationPublicationRequest(information)).TAKE

      result.status.state shouldBe InformationPublicationState.Published
      result.status.knowledgeFrameId should not be empty
      result.snapshot.map(_.frames.size) shouldBe Some(1)
      runtime.query("knowledge import", None, Some(5)).TAKE.results.map(_.sourceId) should contain (s"information-${information.id.print}")
      runtime.queryRdf("knowledge import", Some(5)).TAKE.map(_.label) should contain ("Knowledge Import")
    }

    it("materializes information without publishing raw provider payloads") {
      val provider = new InformationKnowledgeEngineProvider(_runtime())

      val snapshot = provider.materializeInformation(_paper_information()).TAKE

      snapshot.nodes.map(_.presentation.defaultLabel) should contain (Some("Knowledge Import"))
      snapshot.facts.map(_.value) should contain (Some("Knowledge Import"))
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
    Information(
      id = InformationId("paper-1"),
      domain = "paper",
      rawData = Record.data(
        "title" -> "Knowledge Import",
        "authors" -> "Alice Example",
        "publicationIdentity" -> "doi:10.0000/example",
        "venue" -> "CNCF Notes",
        "abstract" -> "Knowledge import connects InformationSpace to KnowledgeSpace."
      ),
      workingData = Record.data(
        "title" -> "Knowledge Import",
        "authors" -> "Alice Example",
        "publicationIdentity" -> "doi:10.0000/example",
        "venue" -> "CNCF Notes",
        "abstract" -> "Knowledge import connects InformationSpace to KnowledgeSpace."
      )
    )
}
