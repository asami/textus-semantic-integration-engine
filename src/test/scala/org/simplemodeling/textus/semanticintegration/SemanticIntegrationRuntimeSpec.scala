package org.simplemodeling.textus.semanticintegration

import org.scalatest.funspec.AnyFunSpec
import org.scalatest.matchers.should.Matchers
import org.goldenport.cncf.knowledge.{KnowledgeFrameKind, KnowledgeWorkingSet}
import org.simplemodeling.textus.semanticintegration.runtime.{KnowledgeProjection, SemanticIntegrationRuntime, SemanticRuntimeConfig, SemanticSource}

/*
 * @since   May. 15, 2026
 * @version May. 18, 2026
 * @author  ASAMI, Tomoharu
 */
class SemanticIntegrationRuntimeSpec extends AnyFunSpec with Matchers {
  describe("SemanticIntegrationRuntime") {
    it("loads provider selection from system properties") {
      val keys = Vector(
        "textus.sie.rdf-db",
        "textus.sie.vector-db",
        "textus.sie.fuseki.endpoint",
        "textus.sie.fuseki.dataset",
        "textus.sie.chroma.endpoint",
        "textus.sie.chroma.collection",
        "textus.sie.provider.timeout-seconds"
      )
      val previous = keys.map(k => k -> sys.props.get(k)).toMap
      try {
        sys.props.update("textus.sie.rdf-db", "fuseki")
        sys.props.update("textus.sie.vector-db", "chroma")
        sys.props.update("textus.sie.fuseki.endpoint", "http://127.0.0.1:19030")
        sys.props.update("textus.sie.fuseki.dataset", "testds")
        sys.props.update("textus.sie.chroma.endpoint", "http://127.0.0.1:18081")
        sys.props.update("textus.sie.chroma.collection", "testcollection")
        sys.props.update("textus.sie.provider.timeout-seconds", "1")

        val config = SemanticRuntimeConfig.load()

        config.rdfDb shouldBe "fuseki"
        config.vectorDb shouldBe "chroma"
        config.fusekiEndpoint shouldBe "http://127.0.0.1:19030"
        config.fusekiDataset shouldBe "testds"
        config.chromaEndpoint shouldBe "http://127.0.0.1:18081"
        config.chromaCollection shouldBe "testcollection"
        config.timeoutSeconds shouldBe 1
      } finally {
        previous.foreach {
          case (key, Some(value)) => sys.props.update(key, value)
          case (key, None) => sys.props.remove(key)
        }
      }
    }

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
      runtime.query("semantic retrieval", None, Some(5)).map(_.results.map(_.sourceId)).toOption shouldBe Some(Vector("sm"))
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

      explanation.map(_.map(_.sourceId)).toOption shouldBe Some(Vector("in-memory-rdf"))
      explanation.toOption.flatMap(_.headOption).map(_.text).getOrElse("") should include("SemanticIntegrationEngine")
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

      result.map(_.results.map(_.sourceId)).toOption shouldBe Some(Vector("in-memory-rdf"))
      result.toOption.flatMap(_.results.headOption).map(_.text).getOrElse("") should include("Semantic Integration Engine")
      result.map(_.rdfResults.map(_.id)).toOption shouldBe Some(Vector("concept:sie"))
    }

    it("materializes query results as a CNCF KnowledgeFrame without requiring provider-specific payloads") {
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

      val query = runtime.query("semantic retrieval", None, Some(5)).TAKE
      val materialized = KnowledgeProjection.query("semantic retrieval", query)
      val workingset = KnowledgeWorkingSet.load(materialized.snapshot).TAKE

      materialized.snapshot.frames.head.kind shouldBe KnowledgeFrameKind.RetrievalResult
      workingset.counts.nodeCount should be >= 1
      workingset.counts.factCount should be >= 1
      workingset.counts.relationshipCount should be >= 0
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
        new FusekiRdfDbProvider(FusekiRdfDbConfig(endpoint = "http://127.0.0.1:1", timeoutSeconds = 1)),
        new ChromaVectorDbProvider(ChromaVectorDbConfig(endpoint = "http://127.0.0.1:1", timeoutSeconds = 1))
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
        new ChromaVectorDbProvider(ChromaVectorDbConfig(endpoint = "http://127.0.0.1:1", timeoutSeconds = 1))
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
