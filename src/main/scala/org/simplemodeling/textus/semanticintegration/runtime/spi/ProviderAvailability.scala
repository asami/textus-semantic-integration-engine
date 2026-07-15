package org.simplemodeling.textus.semanticintegration.runtime.spi

import org.goldenport.Consequence

/*
 * @since   Jul. 15, 2026
 * @version Jul. 15, 2026
 * @author  ASAMI, Tomoharu
 */
private[semanticintegration] object ProviderAvailability {
  def directStatus(
    name: String,
    kind: String,
    detail: String,
    result: Consequence[String]
  ): ProviderStatus =
    result match {
      case Consequence.Success(_) =>
        ProviderStatus(name, kind, ProviderStatus.READY, Some(detail))
      case Consequence.Failure(conclusion) =>
        ProviderStatus(
          name,
          kind,
          ProviderStatus.UNAVAILABLE,
          Some(detail),
          error = Some(conclusion.display),
          transition = Some(s"${ProviderStatus.READY}->${ProviderStatus.UNAVAILABLE}")
        )
    }

  private[semanticintegration] def circuitReadiness(
    snapshot: ProviderCircuitSnapshot
  ): String =
    snapshot.state match {
      case ProviderCircuitState.Open | ProviderCircuitState.HalfOpen =>
        ProviderStatus.UNAVAILABLE
      case ProviderCircuitState.Closed if snapshot.consecutiveFailures > 0 =>
        ProviderStatus.DEGRADED
      case ProviderCircuitState.Closed =>
        ProviderStatus.READY
    }
}

private[semanticintegration] final class ProviderAvailabilityTracker {
  private var _readiness: String = ProviderStatus.READY
  private var _transition: Option[String] = None
  private var _circuit: Option[ProviderCircuitSnapshot] = None
  private var _error: Option[String] = None
  private var _revision: Long = -1L

  def observe(observation: ProviderExecutionObservation): Unit = synchronized {
    if (observation.circuit.after.revision >= _revision) {
      observation.outcome match {
        case ProviderExecutionOutcome.Reachable =>
          _observe_reachable(observation)
        case ProviderExecutionOutcome.Failed =>
          _observe_failed(observation)
      }
      _circuit = Some(observation.circuit.after)
      _revision = observation.circuit.after.revision
    }
  }

  def observeHealthFailure(
    error: String,
    circuit: ProviderCircuitSnapshot
  ): Unit = synchronized {
    if (circuit.revision >= _revision) {
      val next = ProviderAvailability.circuitReadiness(circuit) match {
        case ProviderStatus.READY => ProviderStatus.DEGRADED
        case x => x
      }
      _set_readiness(next, Some(error))
      _circuit = Some(circuit)
      _revision = circuit.revision
    }
  }

  def status(
    name: String,
    kind: String,
    detail: String
  ): ProviderStatus = synchronized {
    val result = ProviderStatus(
      name = name,
      kind = kind,
      readiness = _readiness,
      detail = Some(detail),
      error = _error,
      transition = _transition,
      circuit = _circuit
    )
    if (_readiness == ProviderStatus.RECOVERED)
      _readiness = ProviderStatus.READY
    _transition = None
    result
  }

  private def _observe_reachable(
    observation: ProviderExecutionObservation
  ): Unit = {
    val prior = ProviderAvailability.circuitReadiness(observation.circuit.before)
    if (_readiness == ProviderStatus.RECOVERED)
      ()
    else if (prior == ProviderStatus.DEGRADED || prior == ProviderStatus.UNAVAILABLE)
      _set_readiness(ProviderStatus.RECOVERED, None, Some(prior))
    else
      _set_readiness(ProviderStatus.READY, None)
  }

  private def _observe_failed(
    observation: ProviderExecutionObservation
  ): Unit = {
    val next = ProviderAvailability.circuitReadiness(observation.circuit.after) match {
      case ProviderStatus.READY => ProviderStatus.DEGRADED
      case x => x
    }
    _set_readiness(next, observation.error)
  }

  private def _set_readiness(
    next: String,
    error: Option[String],
    transitionfrom: Option[String] = None
  ): Unit = {
    val previous = transitionfrom.getOrElse(_readiness)
    _readiness = next
    if (previous != next)
      _transition = Some(s"$previous->$next")
    _error = error
  }
}
