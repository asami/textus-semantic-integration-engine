package org.simplemodeling.textus.semanticintegration

import org.goldenport.cncf.context.ExecutionContext
import org.goldenport.cncf.knowledge.{KnowledgeFrameKind, KnowledgeWorkingSet}
import org.scalatest.GivenWhenThen
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import org.simplemodeling.textus.semanticintegration.runtime.{
  KnowledgeProjection,
  SemanticIntegrationRuntime,
  SemanticRuntimeConfig,
  SemanticSource
}
import org.simplemodeling.textus.semanticintegration.runtime.spi.{
  ProviderAuthenticationScheme,
  SemanticChunkingPolicy,
  SemanticIndexingCapacityPolicy,
  SemanticProviderCapacityPolicy
}

/*
 * @since   May. 15, 2026
 *  version May. 18, 2026
 * @version Jul. 16, 2026
 * @author  ASAMI, Tomoharu
 */
final class SemanticIntegrationRuntimeSpec
  extends AnyWordSpec
  with Matchers
  with GivenWhenThen {

  "Semantic integration runtime" should {
    "bind provider configuration" which {
      "loads provider selection from explicit standalone properties" in {
        Given("explicit RDF, Vector, endpoint, dataset, collection, and timeout properties")
        val properties = Map(
          "textus.sie.rdf-db" -> "fuseki",
          "textus.sie.vector-db" -> "chroma",
          "textus.sie.fuseki.endpoint" -> "http://127.0.0.1:19030",
          "textus.sie.fuseki.dataset" -> "testds",
          "textus.sie.chroma.endpoint" -> "http://127.0.0.1:18081",
          "textus.sie.chroma.collection" -> "testcollection",
          "textus.sie.fuseki.authentication.scheme" -> "bearer",
          "textus.sie.fuseki.authentication.credential-reference" ->
            "config-key/textus.sie.provider-secret.fuseki",
          "textus.sie.chroma.authentication.scheme" -> "api-key",
          "textus.sie.chroma.authentication.credential-reference" ->
            "config-key/textus.sie.provider-secret.chroma",
          "textus.sie.provider.timeout-seconds" -> "1",
          "textus.sie.retrieval.default-limit" -> "7",
          "textus.sie.retrieval.maximum-limit" -> "25",
          "textus.sie.chunking.default-size" -> "400",
          "textus.sie.chunking.default-overlap" -> "40",
          "textus.sie.chunking.maximum-size" -> "1000",
          "textus.sie.chunking.maximum-overlap" -> "200",
          "textus.sie.indexing.maximum-document-characters" -> "20000",
          "textus.sie.indexing.maximum-chunks-per-document" -> "200",
          "textus.sie.indexing.maximum-documents-per-dataset" -> "20",
          "textus.sie.indexing.maximum-chunks-per-dataset" -> "2000",
          "textus.sie.indexing.maximum-provider-documents" -> "200",
          "textus.sie.indexing.maximum-provider-chunks" -> "20000",
          "textus.sie.rebuild.batch-size" -> "25",
          "textus.sie.rebuild.maximum-concurrent-jobs" -> "2",
          "textus.sie.embedding.protocol-version" -> "textus.sie.embedding.v1",
          "textus.sie.embedding.model" -> "provider/model-v1",
          "textus.sie.embedding.dimensions" -> "768",
          "textus.sie.embedding.request-batch-size" -> "64",
          "textus.sie.embedding.timeout-seconds" -> "20"
        )

        When("runtime configuration is loaded")
        val config = SemanticRuntimeConfig.load(properties)

        Then("every provider selection value reaches the typed configuration")
        config.rdfDb shouldBe "fuseki"
        config.vectorDb shouldBe "chroma"
        config.fusekiEndpoint shouldBe "http://127.0.0.1:19030"
        config.fusekiDataset shouldBe "testds"
        config.chromaEndpoint shouldBe "http://127.0.0.1:18081"
        config.chromaCollection shouldBe "testcollection"
        config.timeoutSeconds shouldBe 1
        config.retrievalDefaultLimit shouldBe 7
        config.retrievalMaximumLimit shouldBe 25
        config.chunkingDefaultSize shouldBe 400
        config.chunkingDefaultOverlap shouldBe 40
        config.chunkingMaximumSize shouldBe 1000
        config.chunkingMaximumOverlap shouldBe 200
        config.indexingMaximumDocumentCharacters shouldBe 20000
        config.indexingMaximumChunksPerDocument shouldBe 200
        config.indexingMaximumDocumentsPerDataset shouldBe 20
        config.indexingMaximumChunksPerDataset shouldBe 2000
        config.indexingMaximumProviderDocuments shouldBe 200
        config.indexingMaximumProviderChunks shouldBe 20000
        config.rebuildBatchSize shouldBe 25
        config.rebuildMaximumConcurrentJobs shouldBe 2
        config.embeddingProtocolVersion shouldBe "textus.sie.embedding.v1"
        config.embeddingModel shouldBe "provider/model-v1"
        config.embeddingDimensions shouldBe 768
        config.embeddingRequestBatchSize shouldBe 64
        config.embeddingTimeoutSeconds shouldBe 20
        config.fusekiAuthentication.map(_.scheme) shouldBe Some(
          ProviderAuthenticationScheme.Bearer
        )
        config.chromaAuthentication.map(_.scheme) shouldBe Some(
          ProviderAuthenticationScheme.ApiKey
        )
        config.toDescriptor.fusekiAuthentication shouldBe config.fusekiAuthentication
        config.toDescriptor.chromaAuthentication shouldBe config.chromaAuthentication
      }

      "rejects incomplete and unsupported authentication metadata without reflecting values" in {
        Given("an authentication scheme without its credential reference")
        val incompleteproperties = Map(
          "textus.sie.fuseki.authentication.scheme" -> "private-scheme"
        )

        When("runtime authentication configuration is loaded")
        val incomplete = the[IllegalArgumentException] thrownBy
          SemanticRuntimeConfig.load(incompleteproperties)

        Then("the incomplete binding fails without reflecting the submitted scheme")
        incomplete.getMessage should include("fuseki authentication configuration is invalid")
        incomplete.getMessage should not include "private-scheme"

        Given("an unsupported scheme paired with an opaque credential reference")
        val unsupportedproperties = incompleteproperties + (
          "textus.sie.fuseki.authentication.credential-reference" ->
            "config-key/textus.sie.provider-secret.fuseki"
        )

        When("the unsupported pair is loaded")
        val unsupported = the[IllegalArgumentException] thrownBy
          SemanticRuntimeConfig.load(unsupportedproperties)

        Then("the rejected binding reflects neither scheme nor credential reference")
        unsupported.getMessage should not include "private-scheme"
        unsupported.getMessage should not include "provider-secret"
      }

      "rejects retrieval limits that cannot form a bounded policy" in {
        Given("a default retrieval limit above the configured maximum")
        val properties = Map(
          "textus.sie.retrieval.default-limit" -> "11",
          "textus.sie.retrieval.maximum-limit" -> "10"
        )

        When("standalone runtime configuration is loaded")
        val failure = the[IllegalArgumentException] thrownBy
          SemanticRuntimeConfig.load(properties)

        Then("the invalid relationship fails before runtime construction")
        failure.getMessage should include("defaultLimit must be less than or equal to maximumLimit")
      }

      "rejects chunking defaults that cannot make forward progress" in {
        Given("a default overlap equal to the default chunk size")
        val properties = Map(
          "textus.sie.chunking.default-size" -> "800",
          "textus.sie.chunking.default-overlap" -> "800"
        )

        When("standalone runtime configuration is loaded")
        val failure = the[IllegalArgumentException] thrownBy
          SemanticRuntimeConfig.load(properties)

        Then("the invalid chunking policy fails before runtime construction")
        failure.getMessage should include("overlap must be less than chunkSize")
      }

      "rejects incompatible embedding configuration" in {
        Given("an unsupported embedding protocol and excessive dimensions")
        val properties = Map(
          "textus.sie.embedding.protocol-version" -> "textus.sie.embedding.v2",
          "textus.sie.embedding.dimensions" -> "65537"
        )

        When("standalone runtime configuration is loaded")
        val failure = the[IllegalArgumentException] thrownBy
          SemanticRuntimeConfig.load(properties)

        Then("the incompatible contract fails before provider construction")
        failure.getMessage should include("protocolVersion")
        failure.getMessage should include("dimensions")
      }
    }

    "provide provider-independent retrieval" which {
      "registers source content, indexes chunks, and searches semantic text" in {
        Given("the default in-memory RDF and Vector providers")
        val runtime = SemanticIntegrationRuntime.create()
        runtime.registerSource(SemanticSource(
          sourceId = "sm",
          title = Some("SimpleModeling"),
          uri = None,
          content = "SimpleModeling provides semantic knowledge grounded retrieval for AI workflows.",
          mediaType = Some("text/plain"),
          metadata = None
        )).toOption shouldBe Some("registered")

        When("the source is indexed and searched")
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
        val query = runtime.query("semantic retrieval", None, Some(5))
        val status = runtime.status(Some("summary"))

        Then("the indexed result and provider diagnostics remain observable")
        indexed.map(_.chunkCount).toOption shouldBe Some(1)
        query.map(_.results.map(_.sourceId)).toOption shouldBe Some(Vector("sm"))
        status.overall shouldBe "healthy"
        status.graph shouldBe "in-memory-rdf"
        status.vector shouldBe "in-memory-vector"
        status.embedding shouldBe "lexical"
        status.detail.get should include("sources=1, chunks=1")
      }

      "uses RDF DB SPI as the primary explanation path" in {
        Given("a default semantic integration runtime")
        val runtime = SemanticIntegrationRuntime.create()

        When("an entity explanation is requested")
        val explanation = runtime.explain("Component", "SemanticIntegrationEngine", Some(5))

        Then("RDF evidence is returned through the provider-neutral chunk contract")
        explanation.map(_.map(_.sourceId)).toOption shouldBe Some(Vector("in-memory-rdf"))
        explanation.toOption.flatMap(_.headOption).map(_.text).getOrElse("") should
          include("SemanticIntegrationEngine")
      }

      "enriches Vector query results with RDF results when capacity remains" in {
        import org.simplemodeling.textus.semanticintegration.runtime.spi.{
          InMemoryRdfDbProvider,
          InMemoryVectorDbProvider,
          RdfConcept,
          SemanticProviderSet
        }

        Given("an RDF concept and an empty Vector provider")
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

        When("semantic retrieval leaves room for graph enrichment")
        val result = runtime.query("semantic retrieval", None, Some(5))

        Then("the RDF concept appears in both semantic and typed RDF results")
        result.map(_.results.map(_.sourceId)).toOption shouldBe Some(Vector("in-memory-rdf"))
        result.toOption.flatMap(_.results.headOption).map(_.text).getOrElse("") should
          include("Semantic Integration Engine")
        result.map(_.rdfResults.map(_.id)).toOption shouldBe Some(Vector("concept:sie"))
      }

      "caps provider results with the standalone retrieval policy" in {
        import org.simplemodeling.textus.semanticintegration.runtime.spi.{
          InMemoryRdfDbProvider,
          InMemoryVectorDbProvider,
          RdfConcept
        }

        Given("three RDF concepts and a standalone maximum of two results")
        val concepts = (1 to 3).toVector.map { index =>
          RdfConcept(
            id = s"concept:$index",
            label = s"Semantic Concept $index",
            description = Some("bounded semantic retrieval"),
            entityType = Some("Concept"),
            metadata = None
          )
        }
        val runtime = new SemanticIntegrationRuntime(
          new InMemoryRdfDbProvider(concepts),
          new InMemoryVectorDbProvider(),
          retrievalpolicy = SemanticRuntimeConfig(
            retrievalDefaultLimit = 1,
            retrievalMaximumLimit = 2
          ).retrievalPolicy.TAKE
        )

        When("a request exceeds the configured maximum")
        val result = runtime.query("semantic", None, Some(50)).TAKE

        Then("provider enrichment and the aggregate result remain capped")
        result.rdfResults.size shouldBe 2
        result.results.size shouldBe 2
      }

      "rejects invalid index and rebuild chunking before provider work" in {
        Given("an in-memory runtime with bounded standalone chunking")
        val runtime = SemanticIntegrationRuntime.create(SemanticRuntimeConfig(
          chunkingDefaultSize = 100,
          chunkingDefaultOverlap = 20,
          chunkingMaximumSize = 256,
          chunkingMaximumOverlap = 64
        ))
        runtime.registerSource(SemanticSource(
          sourceId = "bounded-source",
          title = None,
          uri = None,
          content = List.fill(40)("semantic").mkString(" "),
          mediaType = Some("text/plain"),
          metadata = None
        )).TAKE

        When("index size exceeds the maximum and rebuild overlap prevents progress")
        val indexresult = runtime.indexDocument(
          "bounded-source",
          None,
          None,
          None,
          None,
          Some(257),
          Some(20),
          None
        )
        val rebuildresult = runtime.rebuild(None, Some(100), Some(100))

        Then("index fails and rebuild reports that no job started")
        indexresult.isSuccess shouldBe false
        rebuildresult.jobId shouldBe "semantic-index-not-started"
        rebuildresult.status shouldBe "invalid"
        rebuildresult.processedCount shouldBe 0
        runtime.status(Some("summary")).detail.get should include("chunks=0")
      }

      "rejects document and referenced-source chunk-count capacity before mutation" in {
        import org.simplemodeling.textus.semanticintegration.runtime.spi.{
          InMemoryRdfDbProvider,
          InMemoryVectorDbProvider,
          VectorDataset,
          VectorDocument
        }

        Given("an in-memory runtime with small standalone indexing capacity")
        val runtime = new SemanticIntegrationRuntime(
          new InMemoryRdfDbProvider(),
          new InMemoryVectorDbProvider(),
          chunkingpolicy = SemanticChunkingPolicy.create(80, 79, 80, 79).TAKE,
          indexingcapacitypolicy = SemanticIndexingCapacityPolicy.create(100, 10).TAKE
        )
        runtime.registerSource(SemanticSource(
          sourceId = "capacity-source",
          title = None,
          uri = None,
          content = "x" * 11,
          mediaType = Some("text/plain"),
          metadata = None
        )).TAKE

        When("inline content exceeds size and a registered source exceeds chunk count")
        val documentexcess = runtime.indexDocument(
          "inline-source", None, None, None, Some("x" * 101), None, None, None
        )
        val chunkexcess = runtime.indexDocument(
          "capacity-source", None, None, None, None, None, None, None
        )
        val datasetexcess = runtime.replaceVectorDataset(VectorDataset(
          "capacity-dataset",
          Vector(VectorDocument("capacity-document", None, None, "x" * 11, None))
        ))

        Then("neither request mutates the Vector provider")
        documentexcess.isSuccess shouldBe false
        chunkexcess.isSuccess shouldBe false
        datasetexcess.isSuccess shouldBe false
        runtime.status(Some("summary")).detail.get should include("chunks=0, datasets=0")
      }

      "rejects projected aggregate provider capacity before index replace and rebuild mutation" in {
        import org.simplemodeling.textus.semanticintegration.runtime.spi.{
          InMemoryRdfDbProvider,
          InMemoryVectorDbProvider,
          VectorDataset,
          VectorDocument
        }

        Given("an in-memory runtime with two provider documents and ten chunks of capacity")
        val runtime = new SemanticIntegrationRuntime(
          new InMemoryRdfDbProvider(),
          new InMemoryVectorDbProvider(),
          chunkingpolicy = SemanticChunkingPolicy.create(80, 0, 80, 79).TAKE,
          indexingcapacitypolicy = SemanticIndexingCapacityPolicy.create(100, 20).TAKE,
          providercapacitypolicy = SemanticProviderCapacityPolicy.create(2, 10, 2, 10).TAKE
        )
        (1 to 3).foreach { index =>
          runtime.registerSource(SemanticSource(
            s"aggregate-source-$index",
            None,
            None,
            "x" * 10,
            Some("text/plain"),
            None
          )).TAKE
        }

        When("two documents are indexed and a third would exceed provider documents")
        val first = runtime.indexDocument(
          "aggregate-source-1", None, None, None, None, None, None, None
        )
        val second = runtime.indexDocument(
          "aggregate-source-2", None, None, None, None, None, None, None
        )
        val third = runtime.indexDocument(
          "aggregate-source-3", None, None, None, None, None, None, None
        )

        Then("only the two admitted documents are retained")
        first.isSuccess shouldBe true
        second.isSuccess shouldBe true
        third.isSuccess shouldBe false
        runtime.status(Some("summary")).detail.get should include("documents=2")

        When("a dataset replacement would add another provider document")
        val datasetexcess = runtime.replaceVectorDataset(VectorDataset(
          "aggregate-dataset",
          Vector(VectorDocument("aggregate-document", None, None, "x", None))
        ))

        Then("the entire dataset mutation is rejected")
        datasetexcess.isSuccess shouldBe false
        runtime.status(Some("summary")).detail.get should include("datasets=0")

        When("rebuild chunking would project more than ten provider chunks")
        val rebuild = runtime.rebuild(Some("aggregate-source-1"), Some(80), Some(79))

        Then("rebuild remains atomic and leaves the previous chunks available")
        rebuild.status shouldBe "invalid"
        rebuild.processedCount shouldBe 0
        runtime.status(Some("summary")).detail.get should include("chunks=2")
      }

      "materializes query results without provider-specific payloads" in {
        import org.simplemodeling.textus.semanticintegration.runtime.spi.{
          InMemoryRdfDbProvider,
          InMemoryVectorDbProvider,
          RdfConcept,
          SemanticProviderSet
        }

        Given("one provider-neutral semantic query result")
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

        When("the result is projected into CNCF knowledge")
        val materialized = KnowledgeProjection.query("semantic retrieval", query)(
          using ExecutionContext.create()
        )
        val workingset = KnowledgeWorkingSet
          .load(materialized.snapshot)(using ExecutionContext.create())
          .TAKE

        Then("the KnowledgeFrame and working-set counts are valid")
        materialized.snapshot.frames.head.kind shouldBe KnowledgeFrameKind.RetrievalResult
        workingset.counts.nodeCount should be >= 1
        workingset.counts.factCount should be >= 1
        workingset.counts.relationshipCount should be >= 0
      }
    }

    "preserve provider availability" which {
      "reports unavailable when both configured providers are unavailable" in {
        import org.simplemodeling.textus.semanticintegration.runtime.spi.{
          ChromaVectorDbConfig,
          ChromaVectorDbProvider,
          FusekiRdfDbConfig,
          FusekiRdfDbProvider,
          SemanticProviderSet
        }

        Given("unreachable Fuseki and Chroma provider endpoints")
        val runtime = SemanticIntegrationRuntime.create(SemanticProviderSet(
          new FusekiRdfDbProvider(FusekiRdfDbConfig(
            endpoint = "http://127.0.0.1:1",
            timeoutSeconds = 1
          )),
          new ChromaVectorDbProvider(ChromaVectorDbConfig(
            endpoint = "http://127.0.0.1:1",
            timeoutSeconds = 1
          ))
        ))

        When("aggregate status is requested")
        val status = runtime.status(Some("summary"))

        Then("the runtime remains responsive and identifies both unavailable providers")
        status.overall shouldBe "unavailable"
        status.graph shouldBe "fuseki"
        status.vector shouldBe "chroma"
        status.detail.get should include("unavailable")
      }

      "returns Vector results while the RDF provider is unavailable" in {
        import org.simplemodeling.textus.semanticintegration.runtime.spi.{
          FusekiRdfDbConfig,
          FusekiRdfDbProvider,
          InMemoryVectorDbProvider,
          SemanticProviderSet
        }

        Given("an unreachable RDF provider and an indexed in-memory Vector source")
        val runtime = SemanticIntegrationRuntime.create(SemanticProviderSet(
          new FusekiRdfDbProvider(FusekiRdfDbConfig(
            endpoint = "http://127.0.0.1:1",
            timeoutSeconds = 1
          )),
          new InMemoryVectorDbProvider()
        ))
        runtime.registerSource(SemanticSource(
          sourceId = "vector-source",
          title = Some("Semantic retrieval"),
          uri = None,
          content = "semantic retrieval remains available",
          mediaType = None,
          metadata = None
        )).TAKE
        runtime.indexDocument("vector-source", None, None, None, None, None, None, None).TAKE

        When("query and explanation cross both provider boundaries")
        val query = runtime.query("semantic retrieval", None, Some(5)).TAKE
        val explanation = runtime.explain("Component", "semantic", Some(5)).TAKE

        Then("Vector evidence is returned without fabricated RDF evidence")
        query.results.map(_.sourceId) should contain("vector-source")
        query.rdfResults shouldBe empty
        explanation.map(_.sourceId) should contain("vector-source")
      }

      "returns RDF results while the Vector provider is unavailable" in {
        import org.simplemodeling.textus.semanticintegration.runtime.spi.{
          ChromaVectorDbConfig,
          ChromaVectorDbProvider,
          InMemoryRdfDbProvider,
          RdfConcept,
          SemanticProviderSet
        }

        Given("an RDF concept and an unreachable Vector provider")
        val runtime = SemanticIntegrationRuntime.create(SemanticProviderSet(
          new InMemoryRdfDbProvider(Vector(RdfConcept(
            id = "component:semantic",
            label = "Semantic Component",
            description = Some("semantic retrieval remains available"),
            entityType = Some("Component"),
            metadata = None
          ))),
          new ChromaVectorDbProvider(ChromaVectorDbConfig(
            endpoint = "http://127.0.0.1:1",
            timeoutSeconds = 1
          ))
        ))

        When("query and explanation cross both provider boundaries")
        val query = runtime.query("semantic component", None, Some(5)).TAKE
        val explanation = runtime.explain("Component", "component:semantic", Some(5)).TAKE

        Then("RDF evidence is returned without requiring Vector availability")
        query.rdfResults.map(_.id) should contain("component:semantic")
        query.results.map(_.sourceId) should contain("in-memory-rdf")
        explanation.map(_.sourceId) should contain("in-memory-rdf")
      }
    }

    "surface provider mutation failures" which {
      "returns an error when the selected Vector provider cannot register sources" in {
        import org.simplemodeling.textus.semanticintegration.runtime.spi.{
          ChromaVectorDbConfig,
          ChromaVectorDbProvider,
          InMemoryRdfDbProvider,
          SemanticProviderSet
        }

        Given("an unreachable Vector provider")
        val runtime = SemanticIntegrationRuntime.create(SemanticProviderSet(
          new InMemoryRdfDbProvider(),
          new ChromaVectorDbProvider(ChromaVectorDbConfig(
            endpoint = "http://127.0.0.1:1",
            timeoutSeconds = 1
          ))
        ))

        When("a source registration is requested")
        val result = runtime.registerSource(SemanticSource(
          sourceId = "sm",
          title = None,
          uri = None,
          content = "content",
          mediaType = None,
          metadata = None
        ))

        Then("the provider failure remains in the declared consequence channel")
        result.isSuccess shouldBe false
      }
    }
  }
}
