package org.simplemodeling.textus.semanticintegration

import java.time.Instant
import org.scalatest.GivenWhenThen
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import org.simplemodeling.textus.semanticintegration.runtime.SemanticRuntimeConfig
import org.simplemodeling.textus.semanticintegration.runtime.spi.{
  ProviderCircuitAdmission,
  ProviderCircuitBreaker,
  ProviderCircuitState,
  ProviderResiliencePolicy
}

/*
 * @since   Jul. 15, 2026
 * @version Jul. 15, 2026
 * @author  ASAMI, Tomoharu
 */
final class ProviderResilienceSpec
  extends AnyWordSpec
  with Matchers
  with GivenWhenThen {

  "Provider resilience policy" should {
    "bound provider work" which {
      "accepts inclusive production limits and caps exponential retry backoff" in {
        Given("policies at every supported lower and upper bound")
        val lower = ProviderResiliencePolicy.create(
          timeoutSeconds = 1,
          maxRetries = 0,
          initialBackoffMillis = 1,
          maxBackoffMillis = 1,
          circuitFailureThreshold = 1,
          circuitOpenMillis = 100
        ).TAKE
        val upper = ProviderResiliencePolicy.create(
          timeoutSeconds = 120,
          maxRetries = 5,
          initialBackoffMillis = 10000,
          maxBackoffMillis = 60000,
          circuitFailureThreshold = 20,
          circuitOpenMillis = 300000
        ).TAKE

        When("retry delays are calculated for the admitted attempts")
        val lowerdelays = (1 to 2).map(lower.retryBackoff(_).map(_.toMillis))
        val upperdelays = (1 to 6).map(upper.retryBackoff(_).map(_.toMillis))

        Then("timeout, retries, backoff, and circuit work remain finite")
        lower.timeout.toSeconds shouldBe 1
        lower.maxRetries shouldBe 0
        lowerdelays shouldBe Vector(None, None)
        upper.timeout.toSeconds shouldBe 120
        upper.maxRetries shouldBe 5
        upperdelays shouldBe Vector(
          Some(10000L),
          Some(20000L),
          Some(40000L),
          Some(60000L),
          Some(60000L),
          None
        )
      }

      "rejects zero, excessive, and internally inconsistent values" in {
        Given("values outside each provider resilience boundary")
        val invalidvalues = Vector(
          ProviderResiliencePolicy.create(0, 0, 1, 1, 1, 100),
          ProviderResiliencePolicy.create(121, 0, 1, 1, 1, 100),
          ProviderResiliencePolicy.create(1, -1, 1, 1, 1, 100),
          ProviderResiliencePolicy.create(1, 6, 1, 1, 1, 100),
          ProviderResiliencePolicy.create(1, 0, 0, 1, 1, 100),
          ProviderResiliencePolicy.create(1, 0, 2, 1, 1, 100),
          ProviderResiliencePolicy.create(1, 0, 1, 60001, 1, 100),
          ProviderResiliencePolicy.create(1, 0, 1, 1, 0, 100),
          ProviderResiliencePolicy.create(1, 0, 1, 1, 21, 100),
          ProviderResiliencePolicy.create(1, 0, 1, 1, 1, 99),
          ProviderResiliencePolicy.create(1, 0, 1, 1, 1, 300001)
        )

        When("the configuration is validated before provider construction")
        val accepted = invalidvalues.flatMap(_.toOption)

        Then("no invalid policy becomes executable")
        accepted shouldBe empty
      }
    }

    "load component configuration" which {
      "preserves every validated policy value through the provider descriptor" in {
        Given("explicit bounded provider resilience system properties")
        val properties = Map(
          "textus.sie.provider.timeout-seconds" -> "17",
          "textus.sie.provider.max-retries" -> "4",
          "textus.sie.provider.initial-backoff-millis" -> "250",
          "textus.sie.provider.max-backoff-millis" -> "4000",
          "textus.sie.provider.circuit-failure-threshold" -> "7",
          "textus.sie.provider.circuit-open-millis" -> "45000"
        )
        val previous = properties.keys.map(x => x -> sys.props.get(x)).toMap

        try {
          properties.foreach(sys.props.update)

          When("runtime configuration constructs the provider descriptor")
          val config = SemanticRuntimeConfig.load()
          val descriptor = config.toDescriptor

          Then("the validated policy reaches the provider construction boundary unchanged")
          descriptor.timeoutSeconds shouldBe 17
          descriptor.effectiveResiliencePolicy.timeout.toSeconds shouldBe 17
          descriptor.resiliencePolicy.maxRetries shouldBe 4
          descriptor.resiliencePolicy.initialBackoff.toMillis shouldBe 250L
          descriptor.resiliencePolicy.maxBackoff.toMillis shouldBe 4000L
          descriptor.resiliencePolicy.circuitFailureThreshold shouldBe 7
          descriptor.resiliencePolicy.circuitOpenDuration.toMillis shouldBe 45000L
        } finally {
          previous.foreach {
            case (key, Some(value)) => sys.props.update(key, value)
            case (key, None) => sys.props.remove(key)
          }
        }
      }

      "rejects malformed or out-of-bound explicit values instead of using defaults" in {
        Given("one malformed retry count and one excessive timeout")
        val retrykey = "textus.sie.provider.max-retries"
        val timeoutkey = "textus.sie.provider.timeout-seconds"
        val previousretry = sys.props.get(retrykey)
        val previoustimeout = sys.props.get(timeoutkey)

        try {
          sys.props.update(retrykey, "many")

          When("the malformed configuration is loaded")
          val malformed = the[IllegalArgumentException] thrownBy SemanticRuntimeConfig.load()

          Then("the named invalid property is reported")
          malformed.getMessage should include(retrykey)

          sys.props.update(retrykey, "")

          When("an explicitly empty numeric configuration is loaded")
          val empty = the[IllegalArgumentException] thrownBy SemanticRuntimeConfig.load()

          Then("the empty value is not reinterpreted as an absent default")
          empty.getMessage should include(retrykey)

          sys.props.update(retrykey, "2")
          sys.props.update(timeoutkey, "121")

          When("the numeric configuration exceeds the policy bound")
          val excessive = the[IllegalArgumentException] thrownBy SemanticRuntimeConfig.load()

          Then("policy validation rejects the explicit value")
          excessive.getMessage should include("timeoutSeconds")
        } finally {
          previousretry match {
            case Some(value) => sys.props.update(retrykey, value)
            case None => sys.props.remove(retrykey)
          }
          previoustimeout match {
            case Some(value) => sys.props.update(timeoutkey, value)
            case None => sys.props.remove(timeoutkey)
          }
        }
      }
    }
  }

  "Provider circuit breaker" should {
    "control deterministic provider admission" which {
      "opens at the failure threshold and admits one probe at the virtual deadline" in {
        Given("a breaker driven only by caller-supplied execution instants")
        val policy = ProviderResiliencePolicy.create(5, 2, 100, 1000, 2, 1000).TAKE
        val breaker = new ProviderCircuitBreaker(policy)
        val start = Instant.parse("2026-07-28T09:00:00Z")

        When("two consecutive provider executions fail")
        breaker.recordFailure(start)
        val opened = breaker.recordFailure(start.plusMillis(1))

        Then("calls fail closed until the configured open duration elapses")
        opened.state shouldBe ProviderCircuitState.Open
        opened.openedUntil shouldBe Some(start.plusMillis(1001))
        breaker.admit(start.plusMillis(1000)) shouldBe
          ProviderCircuitAdmission.Rejected(
            ProviderCircuitState.Open,
            Some(start.plusMillis(1001))
          )

        When("the injected execution instant reaches the retry boundary")
        val probe = breaker.admit(start.plusMillis(1001))
        val concurrent = breaker.admit(start.plusMillis(1001))

        Then("exactly one half-open probe is admitted")
        probe shouldBe ProviderCircuitAdmission.Admitted(ProviderCircuitState.HalfOpen)
        concurrent shouldBe ProviderCircuitAdmission.Rejected(
          ProviderCircuitState.HalfOpen,
          None
        )
      }

      "closes after a successful probe and reopens after a failed probe" in {
        Given("an open circuit at its caller-controlled retry boundary")
        val policy = ProviderResiliencePolicy.create(5, 2, 100, 1000, 1, 1000).TAKE
        val breaker = new ProviderCircuitBreaker(policy)
        val start = Instant.parse("2026-07-28T09:00:00Z")
        breaker.recordFailure(start)
        breaker.admit(start.plusMillis(1000)) shouldBe
          ProviderCircuitAdmission.Admitted(ProviderCircuitState.HalfOpen)

        When("the half-open probe fails")
        val reopened = breaker.recordFailure(start.plusMillis(1000))

        Then("a complete new open interval is applied")
        reopened.state shouldBe ProviderCircuitState.Open
        reopened.openedUntil shouldBe Some(start.plusMillis(2000))

        When("the next half-open probe succeeds")
        breaker.admit(start.plusMillis(2000)) shouldBe
          ProviderCircuitAdmission.Admitted(ProviderCircuitState.HalfOpen)
        val recovered = breaker.recordSuccess()

        Then("the closed state forgets prior provider failures")
        recovered.state shouldBe ProviderCircuitState.Closed
        recovered.consecutiveFailures shouldBe 0
        recovered.openedUntil shouldBe None
      }
    }
  }
}
