package org.simplemodeling.textus.semanticintegration

import java.time.{Duration, Instant}
import scala.collection.mutable.ArrayBuffer
import org.goldenport.Consequence
import org.goldenport.cncf.context.ExecutionContext
import org.goldenport.cncf.log.{LogBackend, LogBackendHolder, StructuredLogEvent}
import org.goldenport.cncf.metrics.ComponentMetricsRegistry
import org.scalatest.GivenWhenThen
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import org.simplemodeling.textus.semanticintegration.runtime.{
  SemanticHttpResponse,
  SemanticIntegrationRuntime,
  SemanticSource
}
import org.simplemodeling.textus.semanticintegration.runtime.spi.{
  ChromaVectorDbConfig,
  ChromaVectorDbProvider,
  FusekiRdfDbConfig,
  FusekiRdfDbProvider,
  InMemoryRdfDbProvider,
  InMemoryVectorDbProvider,
  ProviderExecutionControl,
  ProviderHttpMethod,
  ProviderHttpRequest,
  ProviderHttpTransport,
  ProviderInvocation,
  ProviderResiliencePolicy,
  RdfConcept,
  RdfDataset,
  VectorDataset
}

/*
 * @since   Jul. 15, 2026
 * @version Jul. 16, 2026
 * @author  ASAMI, Tomoharu
 */
final class SemanticIntegrationRuntimeInvocationSpec
  extends AnyWordSpec
  with Matchers
  with GivenWhenThen {

  "Semantic integration runtime" should {
    "propagate one provider invocation across SPI boundaries" which {
      "preserves CNCF context for read write rebuild and status operations" in {
        Given("Fuseki and Chroma adapters with recording transports")
        val policy = ProviderResiliencePolicy.create(7, 0, 100, 100, 3, 1000).TAKE
        val rdftransport = new RecordingTransport(Vector(
          SemanticHttpResponse(200, _rdf_query_response),
          SemanticHttpResponse(200, "{}"),
          SemanticHttpResponse(200, "{}")
        ))
        val vectortransport = new RecordingTransport(Vector(
          SemanticHttpResponse(200, EmbeddingSpecSupport.compatibleResponse("""{"results":[]}""")),
          SemanticHttpResponse(200, EmbeddingSpecSupport.compatibleResponse(
            """{"status":"replaced","recordCount":0}"""
          )),
          SemanticHttpResponse(200, EmbeddingSpecSupport.compatibleResponse(
            """{"status":"accepted","processedCount":0}"""
          )),
          SemanticHttpResponse(200, EmbeddingSpecSupport.compatibleHeartbeat())
        ))
        val runtime = new SemanticIntegrationRuntime(
          new FusekiRdfDbProvider(
            FusekiRdfDbConfig(timeoutSeconds = 7, resiliencePolicy = policy),
            rdftransport
          ),
          new ChromaVectorDbProvider(
            ChromaVectorDbConfig(timeoutSeconds = 7, resiliencePolicy = policy),
            vectortransport
          )
        )
        val control = new DeterministicControl(Instant.parse("2026-07-28T09:00:00Z"))
        val context = ExecutionContext.withFrameworkCallTreeEnabled(
          ExecutionContext.create(),
          enabled = true
        )
        val invocation = ProviderInvocation(control, context)

        When("runtime operations cross both provider boundaries")
        val query = runtime.query(invocation, "semantic", None, Some(3)).TAKE
        runtime.replaceRdfDataset(invocation, RdfDataset("rdf-source", Vector.empty, Vector.empty)).TAKE
        runtime.replaceVectorDataset(invocation, VectorDataset("vector-source", Vector.empty)).TAKE
        val rebuild = runtime.rebuild(invocation, None, None, None)
        val status = runtime.status(invocation, Some("provider-detail"))

        Then("the semantic result and provider status remain observable")
        query.rdfResults.map(_.label) shouldBe Vector("Semantic Integration Engine")
        rebuild.jobId should fullyMatch regex "chroma-[0-9a-f]{32}"
        status.overall shouldBe "healthy"

        Then("every provider attempt retains the same CNCF context and timeout")
        val requests = rdftransport.requests ++ vectortransport.requests
        requests.forall(_.executioncontext eq context) shouldBe true
        requests.map(_.timeoutseconds).distinct shouldBe Vector(7)
        rdftransport.requests.map(_.method) shouldBe Vector(
          ProviderHttpMethod.Post,
          ProviderHttpMethod.Post,
          ProviderHttpMethod.Get
        )
        vectortransport.requests.map(_.method) shouldBe Vector(
          ProviderHttpMethod.Post,
          ProviderHttpMethod.Post,
          ProviderHttpMethod.Post,
          ProviderHttpMethod.Get
        )
        control.delays shouldBe empty

        And("the retrieval span contains both provider attempts and effective result metadata")
        val calltree = context.observability.callTreeContext.build()
          .getOrElse(fail("calltree missing"))
          .toRecord
          .print
        calltree should include ("semantic-retrieval")
        calltree should include ("operation=query")
        calltree should include ("retrieval_outcome=complete")
        calltree should include ("rdf_outcome=success")
        calltree should include ("rdf_result_count=1")
        calltree should include ("vector_outcome=success")
        calltree should include ("provider=fuseki")
        calltree should include ("provider=chroma")
      }

      "reports partial retrieval without exposing query or provider response data" in {
        Given("a successful RDF provider and one failing Chroma attempt")
        val querytext = "confidential-query-material"
        val responsebody = "provider-sensitive-response"
        val rdfprovider = new InMemoryRdfDbProvider(Vector(RdfConcept(
          id = "confidential-entity",
          label = "Confidential Query Material",
          description = Some("curated retrieval evidence"),
          entityType = Some("Component"),
          metadata = None
        )))
        val vectortransport = new RecordingTransport(Vector(
          SemanticHttpResponse(503, responsebody)
        ))
        val policy = ProviderResiliencePolicy.create(7, 0, 100, 100, 3, 1000).TAKE
        val runtime = new SemanticIntegrationRuntime(
          rdfprovider,
          new ChromaVectorDbProvider(
            ChromaVectorDbConfig(timeoutSeconds = 7, resiliencePolicy = policy),
            vectortransport
          )
        )
        val control = new DeterministicControl(Instant.parse("2026-07-28T09:00:00Z"))
        val context = ExecutionContext.withFrameworkCallTreeEnabled(
          ExecutionContext.create(),
          enabled = true
        )
        SemanticObservabilitySpecSupport.exclusive {
          val backend = new StructuredMemoryBackend
          ComponentMetricsRegistry.shared.clear()
          LogBackendHolder.install(backend)

          try {
            When("query continues through RDF after the Vector provider failure")
            val result = runtime.query(
              ProviderInvocation(control, context),
              querytext,
              None,
              Some(3)
            ).TAKE

            Then("the successful partial result and both provider outcomes are correlated")
            result.rdfResults.map(_.id) shouldBe Vector("confidential-entity")
            val calltree = context.observability.callTreeContext.build()
              .getOrElse(fail("calltree missing"))
              .toRecord
              .print
            calltree should include ("retrieval_outcome=partial")
            calltree should include ("rdf_outcome=success")
            calltree should include ("vector_outcome=failure")
            calltree should include ("provider=chroma")
            calltree should not include querytext
            calltree should not include responsebody

            And("the partial outcome is exported as a bounded metric and safe structured event")
            val metrics = ComponentMetricsRegistry.shared.snapshot()
            val retrieval = metrics.find(x =>
              x.name == "semantic.retrieval.request" &&
                x.labels.get("outcome").contains("partial")
            )
              .getOrElse(fail("retrieval metric missing"))
            retrieval.labels.get("outcome") shouldBe Some("partial")
            retrieval.labels.get("rdf_outcome") shouldBe Some("success")
            retrieval.labels.get("vector_outcome") shouldBe Some("failure")
            val events = backend.events.filter(x =>
              x.message.contains("semantic.retrieval.completed") &&
                x.attributes.print.contains("outcome=partial")
            )
            events should have size 1
            val eventtext = events.head.attributes.print
            eventtext should include ("outcome=partial")
            eventtext should not include querytext
            eventtext should not include responsebody
            eventtext should not include "confidential-entity"
          } finally {
            ComponentMetricsRegistry.shared.clear()
            LogBackendHolder.reset()
          }
        }
      }

      "correlates RDF query and explanation without exposing semantic identifiers" in {
        Given("in-memory providers and one private RDF concept")
        val querytext = "private-term"
        val filteredquery = "filtered-private-content"
        val sourceid = "private-source-identity"
        val entityid = "private-entity"
        val entitytype = "PrivateEntityType"
        val vectorprovider = new InMemoryVectorDbProvider()
        val runtime = new SemanticIntegrationRuntime(
          new InMemoryRdfDbProvider(Vector(RdfConcept(
            id = entityid,
            label = "Private Term",
            description = Some("curated definition"),
            entityType = Some(entitytype),
            metadata = None
          ))),
          vectorprovider
        )
        runtime.registerSource(SemanticSource(
          sourceId = sourceid,
          title = None,
          uri = None,
          content = filteredquery,
          mediaType = Some("text/plain"),
          metadata = None
        )).TAKE
        runtime.indexDocument(sourceid, None, None, None, None, None, None, None).TAKE
        val control = new DeterministicControl(Instant.parse("2026-07-28T09:00:00Z"))
        val context = ExecutionContext.withFrameworkCallTreeEnabled(
          ExecutionContext.create(),
          enabled = true
        )
        val invocation = ProviderInvocation(control, context)

        When("filtered query, RDF query, and entity explanation use the controlled path")
        val filteredresult = runtime.query(
          invocation,
          filteredquery,
          Some(sourceid),
          Some(1)
        ).TAKE
        val rdfresult = runtime.queryRdf(invocation, querytext, Some(1)).TAKE
        val explanation = runtime.explain(invocation, entitytype, entityid, Some(1)).TAKE

        Then("all operation kinds expose only effective outcome metadata")
        filteredresult.results.map(_.sourceId) shouldBe Vector(sourceid)
        rdfresult.map(_.id) shouldBe Vector(entityid)
        explanation.map(_.sourceId) shouldBe Vector("in-memory-rdf")
        val calltree = context.observability.callTreeContext.build()
          .getOrElse(fail("calltree missing"))
          .toRecord
          .print
        calltree should include ("operation=query-rdf")
        calltree should include ("operation=explain")
        calltree should include ("source_scope=filtered")
        calltree should include ("retrieval_outcome=complete")
        calltree should include ("rdf_result_count=1")
        calltree should include ("vector_outcome=skipped")
        calltree should not include querytext
        calltree should not include filteredquery
        calltree should not include sourceid
        calltree should not include entitytype
        calltree should not include entityid
      }

      "reports unavailable when every applicable provider fails" in {
        Given("Fuseki and Chroma transports returning distinct sensitive failures")
        val querytext = "unavailable-private-query"
        val rdfresponse = "private-rdf-response"
        val vectorresponse = "private-vector-response"
        val policy = ProviderResiliencePolicy.create(7, 0, 100, 100, 3, 1000).TAKE
        val runtime = new SemanticIntegrationRuntime(
          new FusekiRdfDbProvider(
            FusekiRdfDbConfig(timeoutSeconds = 7, resiliencePolicy = policy),
            new RecordingTransport(Vector(SemanticHttpResponse(503, rdfresponse)))
          ),
          new ChromaVectorDbProvider(
            ChromaVectorDbConfig(timeoutSeconds = 7, resiliencePolicy = policy),
            new RecordingTransport(Vector(SemanticHttpResponse(503, vectorresponse)))
          )
        )
        val control = new DeterministicControl(Instant.parse("2026-07-28T09:00:00Z"))
        val context = ExecutionContext.withFrameworkCallTreeEnabled(
          ExecutionContext.create(),
          enabled = true
        )

        When("semantic query exhausts both provider paths")
        val result = runtime.query(
          ProviderInvocation(control, context),
          querytext,
          None,
          Some(3)
        )

        Then("the failure is correlated as unavailable without diagnostic payloads")
        result.isSuccess shouldBe false
        val calltree = context.observability.callTreeContext.build()
          .getOrElse(fail("calltree missing"))
          .toRecord
          .print
        calltree should include ("retrieval_outcome=unavailable")
        calltree should include ("rdf_outcome=failure")
        calltree should include ("vector_outcome=failure")
        calltree should include ("result_count=0")
        calltree should include ("outcome=failure")
        calltree should not include querytext
        calltree should not include rdfresponse
        calltree should not include vectorresponse
      }
    }
  }

  private val _rdf_query_response =
    """{"results":{"bindings":[{"s":{"value":"urn:textus:sie"},"label":{"value":"Semantic Integration Engine"}}]}}"""

  private final class RecordingTransport(initial: Vector[SemanticHttpResponse])
    extends ProviderHttpTransport {
    private var _remaining = initial
    private val _requests = ArrayBuffer.empty[ProviderHttpRequest]

    def execute(request: ProviderHttpRequest): Consequence[SemanticHttpResponse] = {
      _requests += request
      _remaining.headOption match {
        case Some(response) =>
          _remaining = _remaining.tail
          Consequence.success(response)
        case None =>
          Consequence.stateInvalid("No recorded provider HTTP response remains")
      }
    }

    def requests: Vector[ProviderHttpRequest] = _requests.toVector
  }

  private final class DeterministicControl(start: Instant) extends ProviderExecutionControl {
    private var _now = start
    private val _delays = ArrayBuffer.empty[Duration]

    def currentInstant: Instant = _now

    def awaitDelay(duration: Duration): Consequence[Unit] = {
      _delays += duration
      _now = _now.plus(duration)
      Consequence.unit
    }

    def delays: Vector[Duration] = _delays.toVector
  }

  private final class StructuredMemoryBackend extends LogBackend {
    private val _events = ArrayBuffer.empty[StructuredLogEvent]

    def events: Vector[StructuredLogEvent] = _events.synchronized {
      _events.toVector
    }

    override def logStructured(event: StructuredLogEvent): Unit = _events.synchronized {
      _events += event
    }

    def writeLine(line: String): Unit = {
      val _ = line
    }
  }
}
