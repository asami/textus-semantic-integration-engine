package org.simplemodeling.textus.semanticintegration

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

/*
 * @since   May. 15, 2026
 *  version May. 18, 2026
 * @version Jul. 15, 2026
 * @author  ASAMI, Tomoharu
 */
final class SemanticIntegrationRuntimeSpec
  extends AnyWordSpec
  with Matchers
  with GivenWhenThen {

  "Semantic integration runtime" should {
    "bind provider configuration" which {
      "loads provider selection from system properties" in {
        Given("explicit RDF, Vector, endpoint, dataset, collection, and timeout properties")
        val keys = Vector(
          "textus.sie.rdf-db",
          "textus.sie.vector-db",
          "textus.sie.fuseki.endpoint",
          "textus.sie.fuseki.dataset",
          "textus.sie.chroma.endpoint",
          "textus.sie.chroma.collection",
          "textus.sie.provider.timeout-seconds"
        )
        val previous = keys.map(x => x -> sys.props.get(x)).toMap
        try {
          sys.props.update("textus.sie.rdf-db", "fuseki")
          sys.props.update("textus.sie.vector-db", "chroma")
          sys.props.update("textus.sie.fuseki.endpoint", "http://127.0.0.1:19030")
          sys.props.update("textus.sie.fuseki.dataset", "testds")
          sys.props.update("textus.sie.chroma.endpoint", "http://127.0.0.1:18081")
          sys.props.update("textus.sie.chroma.collection", "testcollection")
          sys.props.update("textus.sie.provider.timeout-seconds", "1")

          When("runtime configuration is loaded")
          val config = SemanticRuntimeConfig.load()

          Then("every provider selection value reaches the typed configuration")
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
        val materialized = KnowledgeProjection.query("semantic retrieval", query)
        val workingset = KnowledgeWorkingSet.load(materialized.snapshot).TAKE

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
