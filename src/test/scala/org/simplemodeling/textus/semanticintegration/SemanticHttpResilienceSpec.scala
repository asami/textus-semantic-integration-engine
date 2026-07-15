package org.simplemodeling.textus.semanticintegration

import java.time.{Duration, Instant}
import scala.collection.mutable.ArrayBuffer
import org.goldenport.{Conclusion, Consequence}
import org.scalatest.GivenWhenThen
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import org.simplemodeling.textus.semanticintegration.runtime.SemanticHttpResponse
import org.simplemodeling.textus.semanticintegration.runtime.spi.{
  ProviderCircuitBreaker,
  ProviderExecutionControl,
  ProviderFailureDisposition,
  ProviderResilienceExecutor,
  ProviderResiliencePolicy
}

/*
 * @since   Jul. 15, 2026
 * @version Jul. 15, 2026
 * @author  ASAMI, Tomoharu
 */
final class SemanticHttpResilienceSpec
  extends AnyWordSpec
  with Matchers
  with GivenWhenThen {

  "Semantic HTTP resilience" should {
    "classify provider outcomes without parsing failure text" which {
      "marks only the bounded retry status allowlist as transient" in {
        Given("retryable provider responses and permanent request or compatibility responses")
        val transientcodes = Vector(408, 425, 429, 500, 502, 503, 504)
        val permanentcodes = Vector(300, 400, 401, 403, 404, 409, 422, 501, 505)

        When("each response is converted into a structured provider failure")
        val transient = transientcodes.map(_disposition)
        val permanent = permanentcodes.map(_disposition)

        Then("classification uses semantic failure status and the response body is not exposed")
        transient should contain only ProviderFailureDisposition.Transient
        permanent should contain only ProviderFailureDisposition.Permanent
        _failure(503, "provider-secret").display should not include "provider-secret"
      }

      "retries a transient response but returns a permanent response immediately" in {
        Given("one retry and a caller-owned virtual backoff control")
        val policy = ProviderResiliencePolicy.create(5, 1, 100, 100, 3, 1000).TAKE
        val control = new DeterministicControl(Instant.parse("2026-07-28T09:00:00Z"))
        val executor = new ProviderResilienceExecutor(
          policy,
          new ProviderCircuitBreaker(policy)
        )
        var transientattempts = 0

        When("a service-unavailable response is followed by success")
        val recovered = executor.execute(control, ProviderFailureDisposition.classify) { (_, _) =>
          transientattempts += 1
          if (transientattempts == 1)
            SemanticHttpResponse(503, "busy").requireSuccess("https://provider.example/query")
          else
            Consequence.success("ready")
        }

        Then("one policy backoff precedes the successful retry")
        recovered.TAKE shouldBe "ready"
        transientattempts shouldBe 2
        control.delays shouldBe Vector(Duration.ofMillis(100))

        When("a bad request is returned by a fresh provider circuit")
        val permanentexecutor = new ProviderResilienceExecutor(
          policy,
          new ProviderCircuitBreaker(policy)
        )
        var permanentattempts = 0
        val rejected = permanentexecutor.execute(control, ProviderFailureDisposition.classify) { (_, _) =>
          permanentattempts += 1
          SemanticHttpResponse(400, "invalid").requireSuccess("https://provider.example/query")
        }

        Then("the permanent response is returned without another delay or attempt")
        rejected.isSuccess shouldBe false
        permanentattempts shouldBe 1
        control.delays shouldBe Vector(Duration.ofMillis(100))
      }
    }
  }

  private def _disposition(statuscode: Int): ProviderFailureDisposition =
    ProviderFailureDisposition.classify(_conclusion(statuscode))

  private def _conclusion(statuscode: Int): Conclusion =
    _failure(statuscode, "body") match {
      case Consequence.Failure(conclusion) => conclusion
      case Consequence.Success(_) => fail(s"Expected HTTP $statuscode to fail")
    }

  private def _failure(statuscode: Int, body: String): Consequence[String] =
    SemanticHttpResponse(statuscode, body).requireSuccess("https://provider.example/query")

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
