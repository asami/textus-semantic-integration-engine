package org.simplemodeling.textus.semanticintegration

import org.scalatest.funspec.AnyFunSpec
import org.scalatest.matchers.should.Matchers
import org.simplemodeling.textus.semanticintegration.runtime.SemanticSource
import org.simplemodeling.textus.semanticintegration.runtime.spi.{
  InMemoryRdfDbProvider,
  InMemoryVectorDbProvider,
  RdfConcept,
  SemanticProviderDescriptor,
  SemanticProviderFactory
}

/*
 * @since   May. 15, 2026
 * @version May. 15, 2026
 * @author  ASAMI, Tomoharu
 */
class SemanticProviderSpec extends AnyFunSpec with Matchers {
  describe("InMemoryVectorDbProvider") {
    it("registers sources, indexes chunks, searches, rebuilds, and reports health") {
      val provider = new InMemoryVectorDbProvider()

      provider.registerSource(SemanticSource(
        sourceId = "sm",
        title = Some("SimpleModeling"),
        uri = None,
        content = "SimpleModeling provides semantic knowledge grounded retrieval for AI workflows.",
        mediaType = Some("text/plain"),
        metadata = None
      )).toOption shouldBe Some("registered")

      provider.indexDocument(
        sourceid = "sm",
        documentid = Some("doc-sm"),
        title = None,
        uri = None,
        content = None,
        chunksize = Some(120),
        overlap = Some(0),
        metadata = None
      ).map(_.chunkCount).toOption shouldBe Some(1)

      provider.search("semantic retrieval", None, Some(5)).map(_.sourceId) shouldBe Vector("sm")
      provider.rebuild(None, Some(120), Some(0)).processedCount shouldBe 1
      provider.status(Some("summary")).detail.get should include("sources=1, chunks=1")
    }
  }

  describe("InMemoryRdfDbProvider") {
    it("searches concepts, explains entities, and reports health") {
      val provider = new InMemoryRdfDbProvider(Vector(RdfConcept(
        id = "concept:sie",
        label = "Semantic Integration Engine",
        description = Some("Knowledge-grounded retrieval component"),
        entityType = Some("Component"),
        metadata = Some("source=test")
      )))

      provider.status(Some("summary")).readiness shouldBe "ready"
      provider.searchConcepts("semantic retrieval", 5).map(_.id) shouldBe Vector("concept:sie")
      val explanation = provider.explainEntity("Component", "concept:sie", 5)
      explanation.map(_.sourceId) shouldBe Vector("in-memory-rdf")
      explanation.head.text should include("Semantic Integration Engine")
    }

    it("does not explain an unrelated concept only because the type matches") {
      val provider = new InMemoryRdfDbProvider(Vector(RdfConcept(
        id = "concept:sie",
        label = "Semantic Integration Engine",
        description = Some("Knowledge-grounded retrieval component"),
        entityType = Some("Component"),
        metadata = Some("source=test")
      )))

      val explanation = provider.explainEntity("Component", "missing", 5)

      explanation.map(_.id) shouldBe Vector("rdf-Component-missing")
      explanation.head.text shouldBe "Component missing"
    }
  }

  describe("SemanticProviderFactory") {
    it("selects in-memory, Fuseki, and Chroma provider boundaries") {
      val memory = SemanticProviderFactory.create(SemanticProviderDescriptor(
        rdfDb = "in-memory",
        vectorDb = "in-memory"
      ))
      memory.map(_.rdfDb.name).toOption shouldBe Some("in-memory-rdf")
      memory.map(_.vectorDb.name).toOption shouldBe Some("in-memory-vector")

      val external = SemanticProviderFactory.create(SemanticProviderDescriptor(
        rdfDb = "fuseki",
        vectorDb = "chroma"
      ))
      external.map(_.rdfDb.name).toOption shouldBe Some("fuseki")
      external.map(_.vectorDb.name).toOption shouldBe Some("chroma")
    }
  }
}
