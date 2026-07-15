package org.simplemodeling.textus.semanticintegration

import java.time.{Duration, Instant}
import scala.collection.mutable.ArrayBuffer
import org.goldenport.Consequence
import org.goldenport.cncf.context.ExecutionContext
import org.scalatest.GivenWhenThen
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import org.simplemodeling.textus.semanticintegration.runtime.{
  SemanticHttpResponse,
  SemanticIntegrationRuntime
}
import org.simplemodeling.textus.semanticintegration.runtime.spi.{
  ChromaVectorDbConfig,
  ChromaVectorDbProvider,
  FusekiRdfDbConfig,
  FusekiRdfDbProvider,
  ProviderExecutionControl,
  ProviderHttpMethod,
  ProviderHttpRequest,
  ProviderHttpTransport,
  ProviderInvocation,
  ProviderResiliencePolicy,
  RdfDataset,
  VectorDataset
}

/*
 * @since   Jul. 15, 2026
 * @version Jul. 15, 2026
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
          SemanticHttpResponse(200, """{"results":[]}"""),
          SemanticHttpResponse(200, """{"status":"replaced","recordCount":0}"""),
          SemanticHttpResponse(200, """{"status":"accepted","processedCount":0}"""),
          SemanticHttpResponse(200, "{}")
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
        val context = ExecutionContext.create()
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
}
