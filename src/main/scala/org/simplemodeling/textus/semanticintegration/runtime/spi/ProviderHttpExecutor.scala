package org.simplemodeling.textus.semanticintegration.runtime.spi

import scala.util.control.NonFatal
import org.goldenport.Consequence
import org.goldenport.cncf.context.ExecutionContext
import org.simplemodeling.textus.semanticintegration.runtime.{
  SemanticHttp,
  SemanticObservability,
  SemanticHttpResponse
}

/*
 * @since   Jul. 15, 2026
 * @version Jul. 16, 2026
 * @author  ASAMI, Tomoharu
 */
private[semanticintegration] enum ProviderHttpMethod {
  case Get
  case Post
}

private[semanticintegration] final case class ProviderHttpRequest(
  method: ProviderHttpMethod,
  url: String,
  body: Option[String],
  headers: Map[String, String],
  timeoutseconds: Int,
  executioncontext: ExecutionContext
)

private[semanticintegration] trait ProviderHttpTransport {
  def execute(request: ProviderHttpRequest): Consequence[SemanticHttpResponse]
}

private[semanticintegration] object ProviderHttpTransport {
  val default: ProviderHttpTransport = new ProviderHttpTransport {
    def execute(request: ProviderHttpRequest): Consequence[SemanticHttpResponse] =
      request.method match {
        case ProviderHttpMethod.Get =>
          SemanticHttp.get(
            request.url,
            request.headers,
            request.timeoutseconds,
            Some(request.executioncontext)
          )
        case ProviderHttpMethod.Post =>
          SemanticHttp.post(
            request.url,
            request.body.getOrElse(""),
            request.headers,
            request.timeoutseconds,
            Some(request.executioncontext)
          )
      }
  }
}

private[semanticintegration] final class ProviderHttpExecutor(
  providername: String,
  policy: ProviderResiliencePolicy,
  transport: ProviderHttpTransport = ProviderHttpTransport.default
) {
  private val _executor = new ProviderResilienceExecutor(
    policy,
    new ProviderCircuitBreaker(policy)
  )
  private val _availability = new ProviderAvailabilityTracker

  def healthStatus(
    control: ProviderExecutionControl,
    executioncontext: ExecutionContext,
    url: String,
    name: String,
    kind: String,
    detail: String,
    headers: Map[String, String] = Map.empty
  ): ProviderStatus =
    healthStatusResolving(
      control,
      executioncontext,
      url,
      name,
      kind,
      detail,
      () => Consequence.success(headers)
    )

  def healthStatusResolving(
    control: ProviderExecutionControl,
    executioncontext: ExecutionContext,
    url: String,
    name: String,
    kind: String,
    detail: String,
    headers: () => Consequence[Map[String, String]]
  ): ProviderStatus =
    healthStatusResolving(
      control,
      executioncontext,
      url,
      name,
      kind,
      detail,
      headers,
      _ => Consequence.success(())
    )

  def healthStatusResolving(
    control: ProviderExecutionControl,
    executioncontext: ExecutionContext,
    url: String,
    name: String,
    kind: String,
    detail: String,
    headers: () => Consequence[Map[String, String]],
    validate: String => Consequence[Unit]
  ): ProviderStatus = {
    _execute(
      control,
      executioncontext,
      ProviderHttpMethod.Get,
      url,
      None,
      headers
    ).flatMap(validate) match {
      case Consequence.Success(_) =>
        ()
      case Consequence.Failure(conclusion) =>
        _availability.observeHealthFailure(
          conclusion.display,
          _executor.circuitSnapshot
        )
    }
    _availability.status(name, kind, detail)
  }

  def get(
    control: ProviderExecutionControl,
    executioncontext: ExecutionContext,
    url: String,
    headers: Map[String, String] = Map.empty
  ): Consequence[String] =
    getResolving(control, executioncontext, url, () => Consequence.success(headers))

  def getResolving(
    control: ProviderExecutionControl,
    executioncontext: ExecutionContext,
    url: String,
    headers: () => Consequence[Map[String, String]]
  ): Consequence[String] =
    _execute(
      control,
      executioncontext,
      ProviderHttpMethod.Get,
      url,
      None,
      headers
    )

  def post(
    control: ProviderExecutionControl,
    executioncontext: ExecutionContext,
    url: String,
    body: String,
    headers: Map[String, String]
  ): Consequence[String] =
    postResolving(
      control,
      executioncontext,
      url,
      body,
      () => Consequence.success(headers)
    )

  def postResolving(
    control: ProviderExecutionControl,
    executioncontext: ExecutionContext,
    url: String,
    body: String,
    headers: () => Consequence[Map[String, String]]
  ): Consequence[String] =
    _execute(
      control,
      executioncontext,
      ProviderHttpMethod.Post,
      url,
      Some(body),
      headers
    )

  private def _execute(
    control: ProviderExecutionControl,
    executioncontext: ExecutionContext,
    method: ProviderHttpMethod,
    url: String,
    body: Option[String],
    headers: () => Consequence[Map[String, String]]
  ): Consequence[String] = {
    val startedat = executioncontext.clock.instant()
    val calltree = executioncontext.observability.callTreeContext
    val circuitbefore = _executor.circuitSnapshot
    var attemptcount = 0
    var observation: Option[ProviderExecutionObservation] = None
    if (calltree.isEnabled)
      calltree.enter("provider-http", Map(
        "calltree_kind" -> "provider-http",
        "provider" -> providername,
        "method" -> _method_label(method),
        "timeout_ms" -> policy.timeout.toMillis.toString,
        "max_attempts" -> (policy.maxRetries + 1).toString,
        "circuit_state" -> _circuit_label(circuitbefore.state),
        "circuit_revision" -> circuitbefore.revision.toString
      ))
    try {
      val result = _executor.executeObserved(
        control,
        ProviderFailureDisposition.classify,
        x => {
          observation = Some(x)
          _availability.observe(x)
        }
      ) { (attemptnumber, timeout) =>
        attemptcount = attemptnumber
        _execute_attempt(
          executioncontext,
          method,
          url,
          body,
          headers,
          attemptnumber,
          timeout
        )
      }
      val attributes = _execution_attributes(
        result,
        circuitbefore,
        observation,
        attemptcount
      )
      if (calltree.isEnabled)
        calltree.leave(attributes)
      SemanticObservability.providerExecution(
        executioncontext,
        providername,
        _method_label(method),
        attributes,
        startedat
      )
      result
    } catch {
      case NonFatal(e) =>
        val attributes = Map(
          "outcome" -> "exception",
          "attempt_count" -> attemptcount.toString,
          "retry_count" -> Math.max(0, attemptcount - 1).toString,
          "admission" -> (if (attemptcount == 0) "rejected" else "admitted"),
          "circuit_after" -> _circuit_label(_executor.circuitSnapshot.state),
          "circuit_revision" -> _executor.circuitSnapshot.revision.toString
        )
        if (calltree.isEnabled)
          calltree.leave(attributes)
        SemanticObservability.providerExecution(
          executioncontext,
          providername,
          _method_label(method),
          attributes,
          startedat
        )
        throw e
    }
  }

  private def _execute_attempt(
    executioncontext: ExecutionContext,
    method: ProviderHttpMethod,
    url: String,
    body: Option[String],
    headers: () => Consequence[Map[String, String]],
    attemptnumber: Int,
    timeout: java.time.Duration
  ): Consequence[String] = {
    val startedat = executioncontext.clock.instant()
    val calltree = executioncontext.observability.callTreeContext
    if (calltree.isEnabled)
      calltree.enter("provider-http-attempt", Map(
        "calltree_kind" -> "provider-http-attempt",
        "provider" -> providername,
        "method" -> _method_label(method),
        "attempt" -> attemptnumber.toString,
        "timeout_ms" -> timeout.toMillis.toString
      ))
    try {
      val result = headers().flatMap { resolvedheaders =>
        val request = ProviderHttpRequest(
          method,
          url,
          body,
          resolvedheaders,
          Math.toIntExact(timeout.toSeconds),
          executioncontext
        )
        transport.execute(request).flatMap(_.requireSuccess(url))
      }
      val attributes = result match {
        case Consequence.Success(_) => Map("outcome" -> "success")
        case Consequence.Failure(conclusion) => Map(
          "outcome" -> "failure",
          "status" -> conclusion.status.webCode.code.toString,
          "failure_disposition" -> _disposition_label(
            ProviderFailureDisposition.classify(conclusion)
          )
        )
      }
      if (calltree.isEnabled)
        calltree.leave(attributes)
      SemanticObservability.providerAttempt(
        executioncontext,
        providername,
        _method_label(method),
        attributes,
        startedat
      )
      result
    } catch {
      case NonFatal(e) =>
        val attributes = Map("outcome" -> "exception")
        if (calltree.isEnabled)
          calltree.leave(attributes)
        SemanticObservability.providerAttempt(
          executioncontext,
          providername,
          _method_label(method),
          attributes,
          startedat
        )
        throw e
    }
  }

  private def _execution_attributes(
    result: Consequence[String],
    circuitbefore: ProviderCircuitSnapshot,
    observation: Option[ProviderExecutionObservation],
    attemptcount: Int
  ): Map[String, String] = {
    val circuitafter = observation.map(_.circuit.after).getOrElse(_executor.circuitSnapshot)
    val base = Map(
      "outcome" -> (if (result.isSuccess) "success" else "failure"),
      "attempt_count" -> attemptcount.toString,
      "retry_count" -> Math.max(0, attemptcount - 1).toString,
      "admission" -> (if (attemptcount == 0) "rejected" else "admitted"),
      "circuit_before" -> _circuit_label(circuitbefore.state),
      "circuit_after" -> _circuit_label(circuitafter.state),
      "circuit_revision" -> circuitafter.revision.toString
    )
    val reachability = observation.map(x => Map(
      "provider_outcome" -> (x.outcome match {
        case ProviderExecutionOutcome.Reachable => "reachable"
        case ProviderExecutionOutcome.Failed => "failed"
      }),
      "circuit_transition_before" -> _circuit_label(x.circuit.before.state),
      "circuit_transition_after" -> _circuit_label(x.circuit.after.state)
    )).getOrElse(Map.empty)
    val status = result match {
      case Consequence.Success(_) => Map.empty
      case Consequence.Failure(conclusion) =>
        Map("status" -> conclusion.status.webCode.code.toString)
    }
    base ++ reachability ++ status
  }

  private def _method_label(method: ProviderHttpMethod): String =
    method match {
      case ProviderHttpMethod.Get => "GET"
      case ProviderHttpMethod.Post => "POST"
    }

  private def _circuit_label(state: ProviderCircuitState): String =
    state match {
      case ProviderCircuitState.Closed => "closed"
      case ProviderCircuitState.Open => "open"
      case ProviderCircuitState.HalfOpen => "half-open"
    }

  private def _disposition_label(disposition: ProviderFailureDisposition): String =
    disposition match {
      case ProviderFailureDisposition.Transient => "transient"
      case ProviderFailureDisposition.Permanent => "permanent"
    }
}
