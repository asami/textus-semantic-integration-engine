package org.simplemodeling.textus.semanticintegration

import org.goldenport.Consequence
import org.scalatest.GivenWhenThen
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import org.simplemodeling.textus.semanticintegration.runtime.{
  ProviderDatasetLifecycle,
  SemanticChunk,
  SemanticIntegrationRuntime
}
import org.simplemodeling.textus.semanticintegration.runtime.spi.{
  InMemoryRdfDbProvider,
  InMemoryVectorDbProvider,
  ProviderMutationResult,
  ProviderStatus,
  RdfConcept,
  RdfDbProvider,
  RdfDataset,
  VectorDataset
}

/*
 * @since   Jul. 15, 2026
 * @version Jul. 16, 2026
 * @author  ASAMI, Tomoharu
 */
final class ProviderDatasetLifecycleCoordinationSpec
  extends AnyWordSpec
  with Matchers
  with GivenWhenThen {

  "Provider dataset lifecycle" should {
    "enforce source ownership before mutation" which {
      "rejects mismatched RDF and Vector dataset identities without writing either provider" in {
        Given("empty in-memory providers and two different source-owned dataset IDs")
        val rdf = new InMemoryRdfDbProvider()
        val vector = new InMemoryVectorDbProvider()
        val runtime = new SemanticIntegrationRuntime(rdf, vector)

        When("coordinated replacement receives mismatched identities")
        val result = ProviderDatasetLifecycle.replace(
          runtime,
          RdfDataset("urn:test:rdf-source", Vector.empty, Vector.empty),
          VectorDataset("urn:test:vector-source", Vector.empty)
        )

        Then("validation fails before either provider owns a dataset")
        result.isSuccess shouldBe false
        result.display should include("dataset IDs must match")
        rdf.status(Some("counts")).detail.get should include("datasets=0")
        vector.status(Some("counts")).detail.get should include("datasets=0")
      }

      "reports a provider result whose dataset identity differs from the request" in {
        Given("matching request identities and an RDF provider returning another dataset ID")
        val rdf = new MismatchedRdfDbProvider(new InMemoryRdfDbProvider())
        val vector = new InMemoryVectorDbProvider()
        val runtime = new SemanticIntegrationRuntime(rdf, vector)
        val datasetid = "urn:test:source"

        When("coordinated replacement captures both provider results")
        val result = ProviderDatasetLifecycle.replace(
          runtime,
          RdfDataset(datasetid, Vector.empty, Vector.empty),
          VectorDataset(datasetid, Vector.empty)
        ).TAKE

        Then("the mismatched provider is degraded without hiding the valid Vector result")
        result.state shouldBe "degraded"
        result.failedProviders shouldBe Vector("rdf")
        result.rdf.datasetId shouldBe datasetid
        result.rdf.status shouldBe "failed"
        result.rdf.error.get should include("actual=urn:test:other-source")
        result.vector.status shouldBe "replaced"
      }
    }
  }

  private final class MismatchedRdfDbProvider(delegate: RdfDbProvider)
    extends RdfDbProvider {
    def name: String = delegate.name

    def status(detail: Option[String]): ProviderStatus =
      delegate.status(detail)

    def publishConcept(concept: RdfConcept): Consequence[String] =
      delegate.publishConcept(concept)

    def replaceDataset(dataset: RdfDataset): Consequence[ProviderMutationResult] =
      delegate.replaceDataset(dataset).map(_.copy(datasetId = "urn:test:other-source"))

    def removeDataset(datasetid: String): Consequence[ProviderMutationResult] =
      delegate.removeDataset(datasetid)

    def searchConcepts(text: String, limit: Int): Consequence[Vector[RdfConcept]] =
      delegate.searchConcepts(text, limit)

    def explainEntity(
      entitytype: String,
      id: String,
      limit: Int
    ): Consequence[Vector[SemanticChunk]] =
      delegate.explainEntity(entitytype, id, limit)
  }
}
