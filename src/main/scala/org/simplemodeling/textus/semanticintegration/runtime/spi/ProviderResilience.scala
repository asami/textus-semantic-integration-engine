package org.simplemodeling.textus.semanticintegration.runtime.spi

import java.time.{Duration, Instant}
import org.goldenport.{Conclusion, Consequence}

/*
 * @since   Jul. 15, 2026
 * @version Jul. 15, 2026
 * @author  ASAMI, Tomoharu
 */
final class ProviderResiliencePolicy private (
  val timeout: Duration,
  val maxRetries: Int,
  val initialBackoff: Duration,
  val maxBackoff: Duration,
  val circuitFailureThreshold: Int,
  val circuitOpenDuration: Duration
) {
  def retryBackoff(retrynumber: Int): Option[Duration] =
    if (retrynumber < 1 || retrynumber > maxRetries)
      None
    else {
      val multiplier = 1L << (retrynumber - 1)
      val candidate = initialBackoff.toMillis * multiplier
      Some(Duration.ofMillis(candidate.min(maxBackoff.toMillis)))
    }

  def withTimeoutSeconds(timeoutseconds: Int): Consequence[ProviderResiliencePolicy] =
    ProviderResiliencePolicy.create(
      timeoutSeconds = timeoutseconds,
      maxRetries = maxRetries,
      initialBackoffMillis = initialBackoff.toMillis,
      maxBackoffMillis = maxBackoff.toMillis,
      circuitFailureThreshold = circuitFailureThreshold,
      circuitOpenMillis = circuitOpenDuration.toMillis
    )
}

object ProviderResiliencePolicy {
  val MIN_TIMEOUT_SECONDS = 1L
  val MAX_TIMEOUT_SECONDS = 120L
  val MIN_RETRIES = 0
  val MAX_RETRIES = 5
  val MIN_BACKOFF_MILLIS = 1L
  val MAX_BACKOFF_MILLIS = 60000L
  val MIN_CIRCUIT_FAILURE_THRESHOLD = 1
  val MAX_CIRCUIT_FAILURE_THRESHOLD = 20
  val MIN_CIRCUIT_OPEN_MILLIS = 100L
  val MAX_CIRCUIT_OPEN_MILLIS = 300000L

  val default: ProviderResiliencePolicy =
    _create(
      timeoutseconds = 5,
      maxretries = 2,
      initialbackoffmillis = 100,
      maxbackoffmillis = 1000,
      circuitfailurethreshold = 3,
      circuitopenmillis = 30000
    )

  def create(
    timeoutSeconds: Int,
    maxRetries: Int,
    initialBackoffMillis: Long,
    maxBackoffMillis: Long,
    circuitFailureThreshold: Int,
    circuitOpenMillis: Long
  ): Consequence[ProviderResiliencePolicy] = {
    val errors = Vector(
      _bounded(
        "timeoutSeconds",
        timeoutSeconds.toLong,
        MIN_TIMEOUT_SECONDS,
        MAX_TIMEOUT_SECONDS
      ),
      _bounded("maxRetries", maxRetries.toLong, MIN_RETRIES, MAX_RETRIES),
      _bounded(
        "initialBackoffMillis",
        initialBackoffMillis,
        MIN_BACKOFF_MILLIS,
        MAX_BACKOFF_MILLIS
      ),
      _bounded(
        "maxBackoffMillis",
        maxBackoffMillis,
        MIN_BACKOFF_MILLIS,
        MAX_BACKOFF_MILLIS
      ),
      Option.when(maxBackoffMillis < initialBackoffMillis)(
        "maxBackoffMillis must be greater than or equal to initialBackoffMillis"
      ),
      _bounded(
        "circuitFailureThreshold",
        circuitFailureThreshold.toLong,
        MIN_CIRCUIT_FAILURE_THRESHOLD,
        MAX_CIRCUIT_FAILURE_THRESHOLD
      ),
      _bounded(
        "circuitOpenMillis",
        circuitOpenMillis,
        MIN_CIRCUIT_OPEN_MILLIS,
        MAX_CIRCUIT_OPEN_MILLIS
      )
    ).flatten

    if (errors.isEmpty)
      Consequence.success(_create(
        timeoutseconds = timeoutSeconds,
        maxretries = maxRetries,
        initialbackoffmillis = initialBackoffMillis,
        maxbackoffmillis = maxBackoffMillis,
        circuitfailurethreshold = circuitFailureThreshold,
        circuitopenmillis = circuitOpenMillis
      ))
    else
      Consequence.configurationInvalid(errors.mkString("; "))
  }

  private def _create(
    timeoutseconds: Int,
    maxretries: Int,
    initialbackoffmillis: Long,
    maxbackoffmillis: Long,
    circuitfailurethreshold: Int,
    circuitopenmillis: Long
  ): ProviderResiliencePolicy =
    new ProviderResiliencePolicy(
      timeout = Duration.ofSeconds(timeoutseconds.toLong),
      maxRetries = maxretries,
      initialBackoff = Duration.ofMillis(initialbackoffmillis),
      maxBackoff = Duration.ofMillis(maxbackoffmillis),
      circuitFailureThreshold = circuitfailurethreshold,
      circuitOpenDuration = Duration.ofMillis(circuitopenmillis)
    )

  private def _bounded(
    name: String,
    value: Long,
    minimum: Long,
    maximum: Long
  ): Option[String] =
    Option.when(value < minimum || value > maximum)(
      s"$name must be between $minimum and $maximum: $value"
    )
}

enum ProviderCircuitState {
  case Closed
  case Open
  case HalfOpen
}

sealed trait ProviderCircuitAdmission

object ProviderCircuitAdmission {
  final case class Admitted(state: ProviderCircuitState)
    extends ProviderCircuitAdmission

  final case class Rejected(
    state: ProviderCircuitState,
    retryAt: Option[Instant]
  ) extends ProviderCircuitAdmission
}

final case class ProviderCircuitSnapshot(
  state: ProviderCircuitState,
  consecutiveFailures: Int,
  openedUntil: Option[Instant]
)

final class ProviderCircuitBreaker(policy: ProviderResiliencePolicy) {
  private var _state: ProviderCircuitState = ProviderCircuitState.Closed
  private var _consecutive_failures: Int = 0
  private var _opened_until: Option[Instant] = None

  def admit(now: Instant): ProviderCircuitAdmission = synchronized {
    _state match {
      case ProviderCircuitState.Closed =>
        ProviderCircuitAdmission.Admitted(_state)
      case ProviderCircuitState.Open =>
        if (_opened_until.exists(!now.isBefore(_))) {
          _state = ProviderCircuitState.HalfOpen
          _opened_until = None
          ProviderCircuitAdmission.Admitted(_state)
        } else {
          ProviderCircuitAdmission.Rejected(_state, _opened_until)
        }
      case ProviderCircuitState.HalfOpen =>
        ProviderCircuitAdmission.Rejected(_state, None)
    }
  }

  def recordSuccess(): ProviderCircuitSnapshot = synchronized {
    _state = ProviderCircuitState.Closed
    _consecutive_failures = 0
    _opened_until = None
    _snapshot
  }

  def recordFailure(now: Instant): ProviderCircuitSnapshot = synchronized {
    _state match {
      case ProviderCircuitState.Closed =>
        _consecutive_failures += 1
        if (_consecutive_failures >= policy.circuitFailureThreshold)
          _open(now)
      case ProviderCircuitState.HalfOpen =>
        _consecutive_failures = policy.circuitFailureThreshold
        _open(now)
      case ProviderCircuitState.Open =>
        ()
    }
    _snapshot
  }

  def snapshot: ProviderCircuitSnapshot = synchronized {
    _snapshot
  }

  private def _open(now: Instant): Unit = {
    _state = ProviderCircuitState.Open
    _opened_until = Some(now.plus(policy.circuitOpenDuration))
  }

  private def _snapshot: ProviderCircuitSnapshot =
    ProviderCircuitSnapshot(_state, _consecutive_failures, _opened_until)
}

private[semanticintegration] enum ProviderFailureDisposition {
  case Transient
  case Permanent
}

private[semanticintegration] object ProviderFailureDisposition {
  def classify(conclusion: Conclusion): ProviderFailureDisposition =
    if (conclusion.status.webCode.code == 503)
      ProviderFailureDisposition.Transient
    else
      ProviderFailureDisposition.Permanent
}

private[semanticintegration] trait ProviderExecutionControl {
  def currentInstant: Instant

  def awaitDelay(duration: Duration): Consequence[Unit]
}

private[semanticintegration] final class ProviderResilienceExecutor(
  policy: ProviderResiliencePolicy,
  circuitbreaker: ProviderCircuitBreaker
) {
  def execute[A](
    control: ProviderExecutionControl,
    classify: Conclusion => ProviderFailureDisposition
  )(
    attempt: (Int, Duration) => Consequence[A]
  ): Consequence[A] =
    circuitbreaker.admit(control.currentInstant) match {
      case ProviderCircuitAdmission.Admitted(_) =>
        def _attempt_(attemptnumber: Int): Consequence[A] =
          attempt(attemptnumber, policy.timeout) match {
            case success @ Consequence.Success(_) =>
              val _ = circuitbreaker.recordSuccess()
              success
            case failure @ Consequence.Failure(conclusion) =>
              classify(conclusion) match {
                case ProviderFailureDisposition.Permanent =>
                  val _ = circuitbreaker.recordSuccess()
                  failure
                case ProviderFailureDisposition.Transient =>
                  policy.retryBackoff(attemptnumber) match {
                    case Some(backoff) =>
                      control.awaitDelay(backoff) match {
                        case Consequence.Success(_) => _attempt_(attemptnumber + 1)
                        case Consequence.Failure(conclusion) =>
                          val _ = circuitbreaker.recordFailure(control.currentInstant)
                          Consequence.Failure(conclusion)
                      }
                    case None =>
                      val _ = circuitbreaker.recordFailure(control.currentInstant)
                      failure
                  }
              }
          }

        _attempt_(1)
      case ProviderCircuitAdmission.Rejected(state, retryat) =>
        val retrydetail = retryat.map(x => s"; retryAt=$x").getOrElse("")
        Consequence.serviceUnavailable(
          s"Provider circuit rejected execution: state=$state$retrydetail"
        )
    }
}
