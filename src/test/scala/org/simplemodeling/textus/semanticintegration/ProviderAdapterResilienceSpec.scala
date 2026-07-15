package org.simplemodeling.textus.semanticintegration

import java.time.{Duration, Instant}
import java.net.InetSocketAddress
import scala.collection.mutable.ArrayBuffer
import com.sun.net.httpserver.{HttpExchange, HttpHandler, HttpServer}
import org.goldenport.Consequence
import org.goldenport.cncf.context.ExecutionContext
import org.scalatest.GivenWhenThen
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import org.simplemodeling.textus.semanticintegration.runtime.SemanticHttpResponse
import org.simplemodeling.textus.semanticintegration.runtime.spi.{
  ChromaVectorDbConfig,
  ChromaVectorDbProvider,
  FusekiRdfDbConfig,
  FusekiRdfDbProvider,
  InMemoryVectorDbProvider,
  ProviderAvailabilityTracker,
  ProviderCircuitSnapshot,
  ProviderCircuitState,
  ProviderCircuitTransition,
  ProviderExecutionControl,
  ProviderExecutionObservation,
  ProviderExecutionOutcome,
  ProviderHttpRequest,
  ProviderHttpTransport,
  ProviderInvocation,
  ProviderResiliencePolicy
}

/*
 * @since   Jul. 15, 2026
 * @version Jul. 16, 2026
 * @author  ASAMI, Tomoharu
 */
final class ProviderAdapterResilienceSpec
  extends AnyWordSpec
  with Matchers
  with GivenWhenThen {

  "Provider adapters" should {
    "expose deterministic availability transitions" which {
      "reports degraded, unavailable, recovered, and ready with circuit diagnostics" in {
        Given("a Fuseki health boundary that fails twice and then recovers")
        val policy = ProviderResiliencePolicy.create(4, 0, 100, 100, 2, 1000).TAKE
        val transport = new RecordingTransport(Vector(
          SemanticHttpResponse(503, "first outage"),
          SemanticHttpResponse(503, "second outage"),
          SemanticHttpResponse(200, "ready"),
          SemanticHttpResponse(200, "ready")
        ))
        val provider = new FusekiRdfDbProvider(
          FusekiRdfDbConfig(timeoutSeconds = 4, resiliencePolicy = policy),
          transport
        )
        val control = new DeterministicControl(Instant.parse("2026-07-28T09:00:00Z"))
        val invocation = ProviderInvocation(control, ExecutionContext.create())

        When("health is observed across failure, open rejection, and recovery")
        val degraded = provider.status(invocation, Some("summary"))
        val unavailable = provider.status(invocation, Some("summary"))
        val rejected = provider.status(invocation, Some("summary"))
        control.advanceBy(Duration.ofSeconds(1))
        val recovered = provider.status(invocation, Some("summary"))
        val ready = provider.status(invocation, Some("summary"))

        Then("each transition is explicit and open state performs no HTTP work")
        Vector(
          degraded.readiness,
          unavailable.readiness,
          rejected.readiness,
          recovered.readiness,
          ready.readiness
        ) shouldBe Vector("degraded", "unavailable", "unavailable", "recovered", "ready")
        degraded.summary should include("transition=ready->degraded")
        degraded.summary should include("circuit=closed,failures=1,revision=1")
        unavailable.summary should include("transition=degraded->unavailable")
        unavailable.summary should include("circuit=open,failures=2,revision=2")
        unavailable.summary should include("retryAt=2026-07-28T09:00:01Z")
        recovered.summary should include("transition=unavailable->recovered")
        ready.summary should include("circuit=closed,failures=0")
        transport.requests.size shouldBe 4
      }

      "retains recovery from a retrieval call until health observes it" in {
        Given("a Fuseki query circuit that opens and recovers before health is read")
        val policy = ProviderResiliencePolicy.create(4, 0, 100, 100, 1, 1000).TAKE
        val transport = new RecordingTransport(Vector(
          SemanticHttpResponse(503, "query outage"),
          SemanticHttpResponse(200, """{"results":{"bindings":[]}}"""),
          SemanticHttpResponse(200, "ready"),
          SemanticHttpResponse(200, "ready")
        ))
        val provider = new FusekiRdfDbProvider(
          FusekiRdfDbConfig(timeoutSeconds = 4, resiliencePolicy = policy),
          transport
        )
        val control = new DeterministicControl(Instant.parse("2026-07-28T09:00:00Z"))
        val invocation = ProviderInvocation(control, ExecutionContext.create())
        provider.searchConcepts(invocation, "semantic", 3).isSuccess shouldBe false
        control.advanceBy(Duration.ofSeconds(1))

        When("a query performs the successful half-open probe before status")
        provider.searchConcepts(invocation, "semantic", 3).TAKE shouldBe empty
        val recovered = provider.status(invocation, Some("summary"))
        val ready = provider.status(invocation, Some("summary"))

        Then("the recovery is reported exactly once and then settles to ready")
        recovered.readiness shouldBe "recovered"
        recovered.transition shouldBe Some("unavailable->recovered")
        ready.readiness shouldBe "ready"
        transport.requests.size shouldBe 4
      }

      "ignores an older concurrent failure observation after recovery" in {
        Given("a tracker receiving completion observations out of circuit revision order")
        val tracker = new ProviderAvailabilityTracker
        val initial = ProviderCircuitSnapshot(ProviderCircuitState.Closed, 0, None, 0)
        val degraded = ProviderCircuitSnapshot(ProviderCircuitState.Closed, 1, None, 1)
        val recoveredcircuit = ProviderCircuitSnapshot(ProviderCircuitState.Closed, 0, None, 2)

        When("recovery revision two arrives before delayed failure revision one")
        tracker.observe(ProviderExecutionObservation(
          ProviderExecutionOutcome.Reachable,
          ProviderCircuitTransition(degraded, recoveredcircuit),
          None
        ))
        tracker.observe(ProviderExecutionObservation(
          ProviderExecutionOutcome.Failed,
          ProviderCircuitTransition(initial, degraded),
          Some("stale failure")
        ))
        val recovered = tracker.status("fuseki", "rdf", "test")
        val ready = tracker.status("fuseki", "rdf", "test")

        Then("the stale failure cannot overwrite the newer recovered state")
        recovered.readiness shouldBe "recovered"
        recovered.error shouldBe None
        ready.readiness shouldBe "ready"
      }
    }

    "own independent execution-aware circuits" which {
      "keeps Chroma available while the Fuseki circuit is open" in {
        Given("independent Fuseki and Chroma transports with one-failure circuits")
        val policy = ProviderResiliencePolicy.create(4, 0, 100, 100, 1, 1000).TAKE
        val rdftransport = new RecordingTransport(Vector(
          SemanticHttpResponse(503, "rdf unavailable"),
          SemanticHttpResponse(200, """{"results":{"bindings":[]}}""")
        ))
        val vectortransport = new RecordingTransport(Vector(
          SemanticHttpResponse(200, EmbeddingSpecSupport.compatibleResponse("""{"results":[]}"""))
        ))
        val rdf = new FusekiRdfDbProvider(
          FusekiRdfDbConfig(timeoutSeconds = 4, resiliencePolicy = policy),
          rdftransport
        )
        val vector = new ChromaVectorDbProvider(
          ChromaVectorDbConfig(timeoutSeconds = 4, resiliencePolicy = policy),
          vectortransport
        )
        val control = new DeterministicControl(Instant.parse("2026-07-28T09:00:00Z"))
        val context = ExecutionContext.create()
        val invocation = ProviderInvocation(control, context)

        When("Fuseki opens and Chroma receives an execution-aware query")
        rdf.searchConcepts(invocation, "semantic", 3).isSuccess shouldBe false
        rdf.searchConcepts(invocation, "semantic", 3).isSuccess shouldBe false
        val vectorresult = vector.search(invocation, "semantic", None, Some(3))

        Then("Fuseki rejects without transport work and Chroma remains independent")
        rdftransport.requests.size shouldBe 1
        vectorresult.TAKE shouldBe empty
        vectortransport.requests.size shouldBe 1
        (rdftransport.requests ++ vectortransport.requests)
          .forall(_.executioncontext eq context) shouldBe true
        (rdftransport.requests ++ vectortransport.requests)
          .map(_.timeoutseconds) shouldBe Vector(4, 4)

        When("the caller-owned clock reaches the Fuseki probe deadline")
        control.advanceBy(Duration.ofSeconds(1))
        val recovered = rdf.searchConcepts(invocation, "semantic", 3)

        Then("Fuseki performs one successful half-open probe")
        recovered.TAKE shouldBe empty
        rdftransport.requests.size shouldBe 2
      }
    }

    "apply bounded retry through the concrete Chroma adapter" which {
      "preserves context timeout and policy-derived delay" in {
        Given("a transient Chroma response followed by a successful query")
        val policy = ProviderResiliencePolicy.create(6, 1, 125, 125, 3, 1000).TAKE
        val transport = new RecordingTransport(Vector(
          SemanticHttpResponse(503, "vector unavailable"),
          SemanticHttpResponse(200, EmbeddingSpecSupport.compatibleResponse("""{"results":[]}"""))
        ))
        val provider = new ChromaVectorDbProvider(
          ChromaVectorDbConfig(timeoutSeconds = 6, resiliencePolicy = policy),
          transport
        )
        val control = new DeterministicControl(Instant.parse("2026-07-28T09:00:00Z"))
        val context = ExecutionContext.create()

        When("an execution-aware vector query is performed")
        val result = provider.search(
          ProviderInvocation(control, context),
          "semantic",
          None,
          Some(3)
        )

        Then("the concrete adapter retries with the same bounded execution inputs")
        result.TAKE shouldBe empty
        transport.requests.size shouldBe 2
        transport.requests.forall(_.executioncontext eq context) shouldBe true
        transport.requests.map(_.timeoutseconds) shouldBe Vector(6, 6)
        control.delays shouldBe Vector(Duration.ofMillis(125))
      }
    }

    "keep provider-generated identifiers unique and execution-controlled" which {
      "uses CNCF ID generation and preserves uniqueness on the compatibility path" in {
        Given("one provider invocation and one in-memory provider")
        val control = new DeterministicControl(Instant.parse("2026-07-28T09:00:00Z"))
        val invocation = ProviderInvocation(control, ExecutionContext.create())
        val provider = new InMemoryVectorDbProvider()

        When("both execution-aware and compatibility rebuild paths create repeated results")
        val controlled = Vector(
          provider.rebuild(invocation, None, None, None).jobId,
          provider.rebuild(invocation, None, None, None).jobId
        )
        val compatible = Vector(
          provider.rebuild(None, None, None).jobId,
          provider.rebuild(None, None, None).jobId
        )

        Then("controlled IDs use CNCF entropy and compatibility IDs remain collision-free")
        controlled.distinct.size shouldBe 2
        controlled.foreach(_ should fullyMatch regex "semantic-index-[0-9a-f]{32}")
        compatible shouldBe Vector(
          "semantic-index-legacy-1",
          "semantic-index-legacy-2"
        )
      }

      "keeps Chroma fallback IDs unique when a legacy response omits jobId" in {
        Given("a Chroma-compatible rebuild endpoint returning no job identifier")
        val server = _server { exchange =>
          _send(exchange, 200, EmbeddingSpecSupport.compatibleResponse(
            """{"status":"accepted","processedCount":0}"""
          ))
        }
        val provider = new ChromaVectorDbProvider(ChromaVectorDbConfig(
          endpoint = server.endpoint,
          collection = "simplemodeling"
        ))

        try {
          When("two compatibility rebuild calls use the fallback generator")
          val jobids = Vector(
            provider.rebuild(None, None, None).jobId,
            provider.rebuild(None, None, None).jobId
          )

          Then("the provider-local sequence prevents collisions")
          jobids shouldBe Vector("chroma-legacy-1", "chroma-legacy-2")
        } finally {
          server.close()
        }
      }
    }
  }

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

    def advanceBy(duration: Duration): Unit =
      _now = _now.plus(duration)
  }

  private final case class TestServer(server: HttpServer) {
    def endpoint: String =
      s"http://127.0.0.1:${server.getAddress.getPort}"

    def close(): Unit =
      server.stop(0)
  }

  private def _server(handler: HttpExchange => Unit): TestServer = {
    val server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0)
    server.createContext("/", new HttpHandler {
      def handle(exchange: HttpExchange): Unit =
        handler(exchange)
    })
    server.start()
    TestServer(server)
  }

  private def _send(
    exchange: HttpExchange,
    status: Int,
    body: String
  ): Unit = {
    val bytes = body.getBytes("UTF-8")
    exchange.getResponseHeaders.add("Content-Type", "application/json")
    exchange.sendResponseHeaders(status, bytes.length)
    val out = exchange.getResponseBody
    try {
      out.write(bytes)
    } finally {
      out.close()
    }
  }
}
