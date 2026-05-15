package org.simplemodeling.textus.semanticintegration

import org.scalatest.funspec.AnyFunSpec
import org.scalatest.matchers.should.Matchers
import org.simplemodeling.textus.semanticintegration.runtime.{SemanticIntegrationRuntime, SemanticSource}

/*
 * @since   May. 15, 2026
 * @version May. 15, 2026
 * @author  ASAMI, Tomoharu
 */
class SemanticIntegrationRuntimeSpec extends AnyFunSpec with Matchers {
  describe("SemanticIntegrationRuntime") {
    it("registers source content, indexes chunks, and searches semantic text") {
      val runtime = SemanticIntegrationRuntime.create()
      runtime.registerSource(SemanticSource(
        sourceId = "sm",
        title = Some("SimpleModeling"),
        uri = None,
        content = "SimpleModeling provides semantic knowledge grounded retrieval for AI workflows.",
        mediaType = Some("text/plain"),
        metadata = None
      )).toOption shouldBe Some("registered")

      val indexed = runtime.indexDocument(
        sourceid = "sm",
        documentid = Some("doc-sm"),
        title = None,
        uri = None,
        content = None,
        chunksize = Some(120),
        overlap = Some(0),
        metadata = None
      )

      indexed.map(_.chunkCount).toOption shouldBe Some(1)
      runtime.query("semantic retrieval", None, Some(5)).map(_.sourceId) shouldBe Vector("sm")
      val status = runtime.status(Some("summary"))
      status.overall shouldBe "healthy"
      status.graph shouldBe "in-memory-rdf"
      status.vector shouldBe "in-memory-vector"
      status.embedding shouldBe "lexical"
      status.detail.get should include("sources=1, chunks=1")
    }

    it("uses RDF DB SPI as the primary explain path") {
      val runtime = SemanticIntegrationRuntime.create()

      val explanation = runtime.explain("Component", "SemanticIntegrationEngine", Some(5))

      explanation.map(_.sourceId) shouldBe Vector("in-memory-rdf")
      explanation.head.text should include("SemanticIntegrationEngine")
    }

    it("uses RDF DB SPI to enrich query results when vector results leave room") {
      import org.simplemodeling.textus.semanticintegration.runtime.spi.{
        InMemoryRdfDbProvider,
        InMemoryVectorDbProvider,
        RdfConcept,
        SemanticProviderSet
      }

      val runtime = SemanticIntegrationRuntime.create(SemanticProviderSet(
        new InMemoryRdfDbProvider(Vector(RdfConcept(
          id = "concept:sie",
          label = "Semantic Integration Engine",
          description = Some("semantic retrieval provider component"),
          entityType = Some("Component"),
          metadata = None
        ))),
        new InMemoryVectorDbProvider()
      ))

      val result = runtime.query("semantic retrieval", None, Some(5))

      result.map(_.sourceId) shouldBe Vector("in-memory-rdf")
      result.head.text should include("Semantic Integration Engine")
    }

    it("reports degraded status when configured providers are unavailable") {
      import org.simplemodeling.textus.semanticintegration.runtime.spi.{
        ChromaVectorDbConfig,
        ChromaVectorDbProvider,
        FusekiRdfDbConfig,
        FusekiRdfDbProvider,
        SemanticProviderSet
      }

      val runtime = SemanticIntegrationRuntime.create(SemanticProviderSet(
        new FusekiRdfDbProvider(FusekiRdfDbConfig()),
        new ChromaVectorDbProvider(ChromaVectorDbConfig())
      ))

      val status = runtime.status(Some("summary"))
      status.overall shouldBe "degraded"
      status.graph shouldBe "fuseki"
      status.vector shouldBe "chroma"
      status.detail.get should include("unavailable")
    }

    it("returns an error when the selected vector provider cannot register sources") {
      import org.simplemodeling.textus.semanticintegration.runtime.spi.{
        ChromaVectorDbConfig,
        ChromaVectorDbProvider,
        InMemoryRdfDbProvider,
        SemanticProviderSet
      }

      val runtime = SemanticIntegrationRuntime.create(SemanticProviderSet(
        new InMemoryRdfDbProvider(),
        new ChromaVectorDbProvider(ChromaVectorDbConfig())
      ))

      runtime.registerSource(SemanticSource(
        sourceId = "sm",
        title = None,
        uri = None,
        content = "content",
        mediaType = None,
        metadata = None
      )).isSuccess shouldBe false
    }
  }
}
