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
import org.simplemodeling.textus.semanticintegration.runtime.SemanticHttpResponse
import org.simplemodeling.textus.semanticintegration.runtime.spi.{
  ProviderExecutionControl,
  ProviderHttpExecutor,
  ProviderHttpMethod,
  ProviderHttpRequest,
  ProviderHttpTransport,
  ProviderResiliencePolicy
}

/*
 * @since   Jul. 15, 2026
 * @version Jul. 16, 2026
 * @author  ASAMI, Tomoharu
 */
final class ProviderHttpExecutorSpec
  extends AnyWordSpec
  with Matchers
  with GivenWhenThen {

  "Provider HTTP executor" should {
    "bind resilience to CNCF execution context" which {
      "preserves context and timeout across a deterministic transient retry" in {
        Given("one provider transport returning service unavailable and then success")
        val policy = ProviderResiliencePolicy.create(7, 1, 125, 125, 3, 1000).TAKE
        val transport = new RecordingTransport(Vector(
          SemanticHttpResponse(503, "busy"),
          SemanticHttpResponse(200, "ready")
        ))
        val executor = new ProviderHttpExecutor("test-provider", policy, transport)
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
            When("the provider GET is executed")
            val result = executor.get(
              control,
              context,
              "https://provider.example/confidential-query?token=url-secret",
              Map(
                "Accept" -> "application/json",
                "Authorization" -> "Bearer header-secret"
              )
            )

            Then("both attempts use the ActionCall context and bounded per-attempt timeout")
            result.TAKE shouldBe "ready"
            transport.requests.map(_.method) shouldBe Vector(
              ProviderHttpMethod.Get,
              ProviderHttpMethod.Get
            )
            transport.requests.map(_.timeoutseconds) shouldBe Vector(7, 7)
            transport.requests.forall(_.executioncontext eq context) shouldBe true
            control.delays shouldBe Vector(Duration.ofMillis(125))

            And("CallTree correlates the retry without provider payload or credential data")
            val calltree = context.observability.callTreeContext.build()
              .getOrElse(fail("calltree missing"))
              .toRecord
              .print
            calltree should include ("provider-http")
            calltree should include ("calltree_kind=provider-http")
            calltree should include ("provider=test-provider")
            calltree should include ("method=GET")
            calltree should include ("attempt=1")
            calltree should include ("attempt=2")
            calltree should include ("failure_disposition=transient")
            calltree should include ("attempt_count=2")
            calltree should include ("retry_count=1")
            calltree should include ("circuit_before=closed")
            calltree should include ("circuit_after=closed")
            calltree should include ("provider_outcome=reachable")
            calltree should not include "confidential-query"
            calltree should not include "url-secret"
            calltree should not include "header-secret"
            calltree should not include "busy"

            And("bounded metrics and structured events retain only safe retry labels")
            val metrics = ComponentMetricsRegistry.shared.snapshot()
            val providermetrics = metrics.filter(_.labels.get("provider").contains("test-provider"))
            providermetrics.filter(_.name == "semantic.provider.attempt").map(_.count).sum shouldBe 2L
            providermetrics.filter(_.name == "semantic.provider.retry").map(_.count).sum shouldBe 1L
            providermetrics.filter(_.name == "semantic.provider.request").map(_.durationCount).sum shouldBe 1L
            providermetrics.filter(_.name == "semantic.provider.availability").map(_.count).sum shouldBe 1L
            val events = backend.events.filter(x =>
              x.message.contains("semantic.provider.completed") &&
                x.attributes.print.contains("provider=test-provider")
            )
            events should have size 1
            val eventtext = events.map(_.attributes.print).mkString("\n")
            eventtext should include ("provider=test-provider")
            eventtext should include ("outcome=success")
            eventtext should not include "confidential-query"
            eventtext should not include "url-secret"
            eventtext should not include "header-secret"
            eventtext should not include "busy"
          } finally {
            ComponentMetricsRegistry.shared.clear()
            LogBackendHolder.reset()
          }
        }
      }

      "returns a permanent response without retrying" in {
        Given("a provider transport rejecting a POST request")
        val policy = ProviderResiliencePolicy.create(5, 2, 100, 200, 2, 1000).TAKE
        val transport = new RecordingTransport(Vector(SemanticHttpResponse(400, "invalid")))
        val executor = new ProviderHttpExecutor("test-provider", policy, transport)
        val control = new DeterministicControl(Instant.parse("2026-07-28T09:00:00Z"))

        When("the provider POST is executed")
        val result = executor.post(
          control,
          ExecutionContext.create(),
          "https://provider.example/update",
          "{}",
          Map("Content-Type" -> "application/json")
        )

        Then("the permanent failure returns after one transport attempt")
        result.isSuccess shouldBe false
        transport.requests.size shouldBe 1
        transport.requests.head.body shouldBe Some("{}")
        control.delays shouldBe empty
      }

      "rejects open work and admits one successful deadline probe" in {
        Given("a one-failure circuit and a transport recovery response")
        val policy = ProviderResiliencePolicy.create(5, 0, 100, 100, 1, 1000).TAKE
        val transport = new RecordingTransport(Vector(
          SemanticHttpResponse(503, "down"),
          SemanticHttpResponse(200, "recovered")
        ))
        val executor = new ProviderHttpExecutor("test-provider", policy, transport)
        val control = new DeterministicControl(Instant.parse("2026-07-28T09:00:00Z"))
        val context = ExecutionContext.withFrameworkCallTreeEnabled(
          ExecutionContext.create(),
          enabled = true
        )
        SemanticObservabilitySpecSupport.exclusive {
          ComponentMetricsRegistry.shared.clear()

          try {
            When("one call opens the circuit and another arrives before its deadline")
            val failed = executor.get(control, context, "https://provider.example/status")
            val rejected = executor.get(control, context, "https://provider.example/status")

            Then("only the first call reaches the transport")
            failed.isSuccess shouldBe false
            rejected.isSuccess shouldBe false
            transport.requests.size shouldBe 1

            When("the caller-owned execution time reaches the probe deadline")
            control.advanceBy(Duration.ofSeconds(1))
            val recovered = executor.get(control, context, "https://provider.example/status")

            Then("the probe reaches the transport and closes the circuit")
            recovered.TAKE shouldBe "recovered"
            transport.requests.size shouldBe 2

            And("CallTree distinguishes circuit rejection and recovery")
            val calltree = context.observability.callTreeContext.build()
              .getOrElse(fail("calltree missing"))
              .toRecord
              .print
            calltree should include ("admission=rejected")
            calltree should include ("circuit_after=open")
            calltree should include ("circuit_transition_before=half-open")
            calltree should include ("circuit_transition_after=closed")
            calltree should include ("circuit_after=closed")

            And("the rejected request contributes a bounded circuit-rejection metric")
            ComponentMetricsRegistry.shared.snapshot()
              .filter(x =>
                x.name == "semantic.provider.circuit_rejection" &&
                  x.labels.get("provider").contains("test-provider")
              )
              .map(_.count)
              .sum shouldBe 1L
          } finally {
            ComponentMetricsRegistry.shared.clear()
          }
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
