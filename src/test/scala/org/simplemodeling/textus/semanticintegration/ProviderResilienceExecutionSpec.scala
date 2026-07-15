package org.simplemodeling.textus.semanticintegration

import java.time.{Duration, Instant}
import scala.collection.mutable.ArrayBuffer
import org.goldenport.{Conclusion, Consequence}
import org.scalatest.GivenWhenThen
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import org.simplemodeling.textus.semanticintegration.runtime.spi.{
  ProviderCircuitBreaker,
  ProviderCircuitState,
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
final class ProviderResilienceExecutionSpec
  extends AnyWordSpec
  with Matchers
  with GivenWhenThen {

  "Provider resilience execution" should {
    "use caller-owned deterministic execution control" which {
      "applies the same bounded timeout and advances virtual backoff before each retry" in {
        Given("two transient failures followed by a successful provider response")
        val policy = ProviderResiliencePolicy.create(5, 2, 100, 1000, 3, 30000).TAKE
        val control = new DeterministicControl(Instant.parse("2026-07-28T09:00:00Z"))
        val executor = new ProviderResilienceExecutor(
          policy,
          new ProviderCircuitBreaker(policy)
        )
        val attempts = ArrayBuffer.empty[(Int, Duration, Instant)]

        When("the classified provider execution is run")
        val result = executor.execute(control, _transient) { (attemptnumber, timeout) =>
          attempts += ((attemptnumber, timeout, control.currentInstant))
          if (attemptnumber < 3)
            Consequence.serviceUnavailable(s"transient-$attemptnumber")
          else
            Consequence.success("ready")
        }

        Then("retry count, timeout, and capped backoff follow the policy without ambient time")
        result.TAKE shouldBe "ready"
        attempts.toVector shouldBe Vector(
          (1, Duration.ofSeconds(5), Instant.parse("2026-07-28T09:00:00Z")),
          (2, Duration.ofSeconds(5), Instant.parse("2026-07-28T09:00:00.100Z")),
          (3, Duration.ofSeconds(5), Instant.parse("2026-07-28T09:00:00.300Z"))
        )
        control.delays shouldBe Vector(Duration.ofMillis(100), Duration.ofMillis(200))
      }

      "returns a permanent outcome without retrying or opening the circuit" in {
        Given("a provider request rejected as permanently invalid")
        val policy = ProviderResiliencePolicy.create(5, 2, 100, 1000, 1, 1000).TAKE
        val breaker = new ProviderCircuitBreaker(policy)
        val control = new DeterministicControl(Instant.parse("2026-07-28T09:00:00Z"))
        val executor = new ProviderResilienceExecutor(policy, breaker)
        var attemptcount = 0

        When("the permanent outcome is classified")
        val result = executor.execute(control, _permanent) { (_, _) =>
          attemptcount += 1
          Consequence.argumentInvalid("invalid provider request")
        }

        Then("the original failure is returned and provider availability remains closed")
        result.isSuccess shouldBe false
        result.display should include("invalid provider request")
        attemptcount shouldBe 1
        control.delays shouldBe empty
        breaker.snapshot.state shouldBe ProviderCircuitState.Closed
      }

      "rejects open-circuit work and recovers through one deadline probe" in {
        Given("a one-failure circuit and caller-controlled execution time")
        val policy = ProviderResiliencePolicy.create(5, 0, 100, 1000, 1, 1000).TAKE
        val breaker = new ProviderCircuitBreaker(policy)
        val control = new DeterministicControl(Instant.parse("2026-07-28T09:00:00Z"))
        val executor = new ProviderResilienceExecutor(policy, breaker)
        var attemptcount = 0

        When("a terminal transient execution opens the circuit")
        val failed = executor.execute(control, _transient) { (_, _) =>
          attemptcount += 1
          Consequence.serviceUnavailable("provider unavailable")
        }
        val rejected = executor.execute(control, _transient) { (_, _) =>
          attemptcount += 1
          Consequence.success("unexpected")
        }

        Then("the open circuit rejects without invoking provider work")
        failed.isSuccess shouldBe false
        rejected.isSuccess shouldBe false
        rejected.display should include("state=Open")
        attemptcount shouldBe 1

        When("the execution clock reaches the half-open deadline and the probe succeeds")
        control.advanceBy(Duration.ofSeconds(1))
        val recovered = executor.execute(control, _transient) { (_, _) =>
          attemptcount += 1
          Consequence.success("recovered")
        }

        Then("the circuit closes and ordinary execution can resume")
        recovered.TAKE shouldBe "recovered"
        attemptcount shouldBe 2
        breaker.snapshot.state shouldBe ProviderCircuitState.Closed
      }

      "returns a failed CNCF delay without starting another provider attempt" in {
        Given("a transient provider failure and an unavailable scheduling boundary")
        val policy = ProviderResiliencePolicy.create(5, 2, 100, 1000, 1, 1000).TAKE
        val breaker = new ProviderCircuitBreaker(policy)
        val control = new FailingDelayControl(Instant.parse("2026-07-28T09:00:00Z"))
        val executor = new ProviderResilienceExecutor(policy, breaker)
        var attemptcount = 0

        When("the retry backoff cannot be scheduled")
        val result = executor.execute(control, _transient) { (_, _) =>
          attemptcount += 1
          Consequence.serviceUnavailable("provider unavailable")
        }

        Then("execution fails closed and records one terminal availability failure")
        result.isSuccess shouldBe false
        result.display should include("delay unavailable")
        attemptcount shouldBe 1
        breaker.snapshot.state shouldBe ProviderCircuitState.Open
      }
    }
  }

  private def _transient(conclusion: Conclusion): ProviderFailureDisposition =
    ProviderFailureDisposition.Transient

  private def _permanent(conclusion: Conclusion): ProviderFailureDisposition =
    ProviderFailureDisposition.Permanent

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

  private final class FailingDelayControl(start: Instant) extends ProviderExecutionControl {
    def currentInstant: Instant = start

    def awaitDelay(duration: Duration): Consequence[Unit] =
      Consequence.serviceUnavailable("CNCF execution delay unavailable")
  }
}
