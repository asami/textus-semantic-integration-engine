package org.simplemodeling.textus.semanticintegration.runtime

import java.time.{Duration, Instant}
import org.goldenport.cncf.context.ExecutionContext
import org.goldenport.cncf.metrics.{ComponentMetricDefinition, ComponentMetricsRegistry}
import org.goldenport.record.Record

/*
 * @since   Jul. 16, 2026
 *  version Jul. 16, 2026
 * @version Aug.  8, 2026
 * @author  ASAMI, Tomoharu
 */
private[semanticintegration] object SemanticObservability {
  private val _component = "textus-semantic-integration-engine"
  private val _none = "none"
  private val _unknown = "unknown"

  private val _provider_request_metric = ComponentMetricDefinition(
    "semantic.provider.request",
    Vector(
      "component", "provider", "method", "outcome", "admission", "circuit",
      "reachability", "status"
    ),
    128
  )
  private val _provider_attempt_metric = ComponentMetricDefinition(
    "semantic.provider.attempt",
    Vector("component", "provider", "method", "outcome", "disposition", "status"),
    128
  )
  private val _provider_retry_metric = ComponentMetricDefinition(
    "semantic.provider.retry",
    Vector("component", "provider", "method", "outcome"),
    128
  )
  private val _provider_circuit_rejection_metric = ComponentMetricDefinition(
    "semantic.provider.circuit_rejection",
    Vector("component", "provider", "method", "circuit"),
    128
  )
  private val _provider_availability_metric = ComponentMetricDefinition(
    "semantic.provider.availability",
    Vector("component", "provider", "reachability", "circuit"),
    128
  )
  private val _retrieval_metric = ComponentMetricDefinition(
    "semantic.retrieval.request",
    Vector("component", "operation", "outcome", "rdf_outcome", "vector_outcome", "source_scope", "status"),
    128
  )

  def providerExecution(
    executioncontext: ExecutionContext,
    provider: String,
    method: String,
    attributes: Map[String, String],
    startedat: Instant
  ): Unit = {
    val labels = Map(
      "component" -> _component,
      "provider" -> provider,
      "method" -> method,
      "outcome" -> _value(attributes, "outcome"),
      "admission" -> _value(attributes, "admission"),
      "circuit" -> _value(attributes, "circuit_after"),
      "reachability" -> _value(attributes, "provider_outcome"),
      "status" -> _value(attributes, "status")
    )
    val error = _is_error(labels("outcome"))
    _record(_provider_request_metric, labels, error, _duration(executioncontext, startedat))
    _emit(
      executioncontext,
      "semantic.provider.completed",
      labels ++ _provider_event_attributes(attributes),
      error
    )
    if (_positive(attributes, "retry_count"))
      _record(
        _provider_retry_metric,
        _select(labels, Vector("component", "provider", "method", "outcome")),
        error,
        None
      )
    if (labels("admission") == "rejected")
      _record(
        _provider_circuit_rejection_metric,
        _select(labels, Vector("component", "provider", "method", "circuit")),
        error = true,
        None
      )
    if (labels("reachability") != _unknown)
      _record(
        _provider_availability_metric,
        _select(labels, Vector("component", "provider", "reachability", "circuit")),
        labels("reachability") == "failed",
        None
      )
  }

  def providerAttempt(
    executioncontext: ExecutionContext,
    provider: String,
    method: String,
    attributes: Map[String, String],
    startedat: Instant
  ): Unit = {
    val labels = Map(
      "component" -> _component,
      "provider" -> provider,
      "method" -> method,
      "outcome" -> _value(attributes, "outcome"),
      "disposition" -> _value(attributes, "failure_disposition"),
      "status" -> _value(attributes, "status")
    )
    _record(
      _provider_attempt_metric,
      labels,
      _is_error(labels("outcome")),
      _duration(executioncontext, startedat)
    )
  }

  def retrieval(
    executioncontext: ExecutionContext,
    operation: String,
    sourceattributes: Map[String, String],
    attributes: Map[String, String],
    startedat: Instant
  ): Unit = {
    val outcome = _value(attributes, "outcome")
    val retrievaloutcome = _value(attributes, "retrieval_outcome")
    val labels = Map(
      "component" -> _component,
      "operation" -> operation,
      "outcome" -> retrievaloutcome,
      "rdf_outcome" -> _value(attributes, "rdf_outcome"),
      "vector_outcome" -> _value(attributes, "vector_outcome"),
      "source_scope" -> sourceattributes.getOrElse("source_scope", "not-applicable"),
      "status" -> _value(attributes, "status")
    )
    val error = _is_error(outcome) || retrievaloutcome != "complete"
    val eventattributes = labels ++ Map("semantic_outcome" -> outcome) ++
      _retrieval_event_attributes(attributes)
    _record(_retrieval_metric, labels, _is_error(outcome), _duration(executioncontext, startedat))
    _emit(executioncontext, "semantic.retrieval.completed", eventattributes, error)
  }

  private def _record(
    definition: ComponentMetricDefinition,
    labels: Map[String, String],
    error: Boolean,
    duration: Option[Long]
  ): Unit = {
    val _ = ComponentMetricsRegistry.shared.record(definition, labels, error, duration)
  }

  private def _emit(
    executioncontext: ExecutionContext,
    name: String,
    attributes: Map[String, String],
    error: Boolean
  ): Unit = {
    val record = Record.dataAuto(attributes.toVector*)
    if (error)
      executioncontext.observability.emitWarn(executioncontext.scope, name, record)
    else
      executioncontext.observability.emitInfo(executioncontext.scope, name, record)
  }

  private def _duration(executioncontext: ExecutionContext, startedat: Instant): Option[Long] =
    Some(Math.max(0L, Duration.between(startedat, executioncontext.clock.instant()).toMillis))

  private def _value(attributes: Map[String, String], key: String): String =
    attributes.getOrElse(key, if (key == "status" || key == "failure_disposition") _none else _unknown)

  private def _select(
    attributes: Map[String, String],
    keys: Vector[String]
  ): Map[String, String] =
    keys.flatMap(key => attributes.get(key).map(key -> _)).toMap

  private def _provider_event_attributes(attributes: Map[String, String]): Map[String, String] =
    Vector("attempt_count", "retry_count", "circuit_before", "circuit_revision")
      .map(key => key -> _value(attributes, key))
      .toMap

  private def _retrieval_event_attributes(attributes: Map[String, String]): Map[String, String] =
    Vector("rdf_result_count", "vector_result_count", "result_count")
      .map(key => key -> _value(attributes, key))
      .toMap

  private def _positive(attributes: Map[String, String], key: String): Boolean =
    attributes.get(key).flatMap(_.toIntOption).exists(_ > 0)

  private def _is_error(outcome: String): Boolean =
    outcome != "success" && outcome != "complete"
}
