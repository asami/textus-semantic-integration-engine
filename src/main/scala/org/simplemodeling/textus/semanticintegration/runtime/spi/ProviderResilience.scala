package org.simplemodeling.textus.semanticintegration.runtime.spi

import java.time.{Duration, Instant}
import org.goldenport.{Conclusion, Consequence}

/*
 * @since   Jul. 15, 2026
 * @version Jul. 16, 2026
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
  openedUntil: Option[Instant],
  revision: Long
)

private[semanticintegration] final case class ProviderCircuitTransition(
  before: ProviderCircuitSnapshot,
  after: ProviderCircuitSnapshot
)

final class ProviderCircuitBreaker(policy: ProviderResiliencePolicy) {
  private var _state: ProviderCircuitState = ProviderCircuitState.Closed
  private var _consecutive_failures: Int = 0
  private var _opened_until: Option[Instant] = None
  private var _revision: Long = 0L

  def admit(now: Instant): ProviderCircuitAdmission = synchronized {
    _state match {
      case ProviderCircuitState.Closed =>
        ProviderCircuitAdmission.Admitted(_state)
      case ProviderCircuitState.Open =>
        if (_opened_until.exists(!now.isBefore(_))) {
          _state = ProviderCircuitState.HalfOpen
          _opened_until = None
          _revision += 1L
          ProviderCircuitAdmission.Admitted(_state)
        } else {
          ProviderCircuitAdmission.Rejected(_state, _opened_until)
        }
      case ProviderCircuitState.HalfOpen =>
        ProviderCircuitAdmission.Rejected(_state, None)
    }
  }

  def recordSuccess(): ProviderCircuitSnapshot =
    recordSuccessTransition().after

  private[semanticintegration] def recordSuccessTransition(): ProviderCircuitTransition = synchronized {
    val before = _snapshot
    _state = ProviderCircuitState.Closed
    _consecutive_failures = 0
    _opened_until = None
    _revision += 1L
    ProviderCircuitTransition(before, _snapshot)
  }

  def recordFailure(now: Instant): ProviderCircuitSnapshot =
    recordFailureTransition(now).after

  private[semanticintegration] def recordFailureTransition(
    now: Instant
  ): ProviderCircuitTransition = synchronized {
    val before = _snapshot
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
    _revision += 1L
    ProviderCircuitTransition(before, _snapshot)
  }

  def snapshot: ProviderCircuitSnapshot = synchronized {
    _snapshot
  }

  private def _open(now: Instant): Unit = {
    _state = ProviderCircuitState.Open
    _opened_until = Some(now.plus(policy.circuitOpenDuration))
  }

  private def _snapshot: ProviderCircuitSnapshot =
    ProviderCircuitSnapshot(_state, _consecutive_failures, _opened_until, _revision)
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

  def resolveChunking(
    requestedChunkSize: Option[Int],
    requestedOverlap: Option[Int],
    configured: SemanticChunkingPolicy
  ): Consequence[SemanticChunkingParameters] =
    configured.resolve(requestedChunkSize, requestedOverlap)

  def resolveIndexingCapacity(
    chunking: SemanticChunkingParameters,
    content: Option[String],
    configured: SemanticIndexingCapacityPolicy
  ): Consequence[SemanticIndexingParameters] =
    configured.resolve(chunking, content)

  def resolveProviderCapacity(
    configured: SemanticProviderCapacityPolicy
  ): Consequence[SemanticProviderCapacityParameters] =
    Consequence.success(configured.parameters)

  def resolveRebuildExecution(
    configured: SemanticRebuildExecutionPolicy
  ): Consequence[SemanticRebuildExecutionParameters] =
    Consequence.success(configured.parameters)

  def resolveEmbedding(
    configured: SemanticEmbeddingPolicy
  ): Consequence[SemanticEmbeddingParameters] =
    Consequence.success(configured.parameters)

  def resolveRetrievalLimit(
    requested: Option[Int],
    configured: SemanticRetrievalPolicy
  ): Consequence[Int] =
    Consequence.success(configured.effectiveLimit(requested))

  def resolveAuthentication(
    providername: String,
    configured: Option[ProviderAuthentication]
  ): Consequence[Option[ProviderAuthentication]] =
    Consequence.success(configured)

  def resolveCredential(configkey: String): Consequence[String] =
    Consequence.securityAuthenticationRequired(
      "Provider authentication credential resolution is unavailable"
    )
}

private[semanticintegration] enum ProviderExecutionOutcome {
  case Reachable
  case Failed
}

private[semanticintegration] final case class ProviderExecutionObservation(
  outcome: ProviderExecutionOutcome,
  circuit: ProviderCircuitTransition,
  error: Option[String]
)

private[semanticintegration] final class ProviderResilienceExecutor(
  policy: ProviderResiliencePolicy,
  circuitbreaker: ProviderCircuitBreaker
) {
  def circuitSnapshot: ProviderCircuitSnapshot =
    circuitbreaker.snapshot

  def execute[A](
    control: ProviderExecutionControl,
    classify: Conclusion => ProviderFailureDisposition
  )(
    attempt: (Int, Duration) => Consequence[A]
  ): Consequence[A] =
    executeObserved(control, classify, _ => ())(attempt)

  def executeObserved[A](
    control: ProviderExecutionControl,
    classify: Conclusion => ProviderFailureDisposition,
    observe: ProviderExecutionObservation => Unit
  )(
    attempt: (Int, Duration) => Consequence[A]
  ): Consequence[A] =
    circuitbreaker.admit(control.currentInstant) match {
      case ProviderCircuitAdmission.Admitted(_) =>
        def _attempt_(attemptnumber: Int): Consequence[A] =
          attempt(attemptnumber, policy.timeout) match {
            case success @ Consequence.Success(_) =>
              observe(ProviderExecutionObservation(
                ProviderExecutionOutcome.Reachable,
                circuitbreaker.recordSuccessTransition(),
                None
              ))
              success
            case failure @ Consequence.Failure(conclusion) =>
              classify(conclusion) match {
                case ProviderFailureDisposition.Permanent =>
                  observe(ProviderExecutionObservation(
                    ProviderExecutionOutcome.Reachable,
                    circuitbreaker.recordSuccessTransition(),
                    None
                  ))
                  failure
                case ProviderFailureDisposition.Transient =>
                  policy.retryBackoff(attemptnumber) match {
                    case Some(backoff) =>
                      control.awaitDelay(backoff) match {
                        case Consequence.Success(_) => _attempt_(attemptnumber + 1)
                        case Consequence.Failure(conclusion) =>
                          observe(ProviderExecutionObservation(
                            ProviderExecutionOutcome.Failed,
                            circuitbreaker.recordFailureTransition(control.currentInstant),
                            Some(conclusion.display)
                          ))
                          Consequence.Failure(conclusion)
                      }
                    case None =>
                      observe(ProviderExecutionObservation(
                        ProviderExecutionOutcome.Failed,
                        circuitbreaker.recordFailureTransition(control.currentInstant),
                        Some(conclusion.display)
                      ))
                      failure
                  }
              }
          }

        _attempt_(1)
      case ProviderCircuitAdmission.Rejected(state, retryat) =>
        val retrydetail = retryat.map(x => s"; retryAt=$x").getOrElse("")
        val message = s"Provider circuit rejected execution: state=$state$retrydetail"
        val snapshot = circuitbreaker.snapshot
        observe(ProviderExecutionObservation(
          ProviderExecutionOutcome.Failed,
          ProviderCircuitTransition(snapshot, snapshot),
          Some(message)
        ))
        Consequence.serviceUnavailable(message)
    }
}
