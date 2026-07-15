package org.simplemodeling.textus.semanticintegration.runtime.spi

import org.goldenport.Consequence
import org.goldenport.cncf.context.ExecutionContext
import org.simplemodeling.textus.semanticintegration.runtime.{
  SemanticHttp,
  SemanticHttpResponse
}

/*
 * @since   Jul. 15, 2026
 * @version Jul. 15, 2026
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
  policy: ProviderResiliencePolicy,
  transport: ProviderHttpTransport = ProviderHttpTransport.default
) {
  private val _executor = new ProviderResilienceExecutor(
    policy,
    new ProviderCircuitBreaker(policy)
  )

  def get(
    control: ProviderExecutionControl,
    executioncontext: ExecutionContext,
    url: String,
    headers: Map[String, String] = Map.empty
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
    headers: Map[String, String]
  ): Consequence[String] =
    _executor.execute(control, ProviderFailureDisposition.classify) { (_, timeout) =>
      val request = ProviderHttpRequest(
        method,
        url,
        body,
        headers,
        Math.toIntExact(timeout.toSeconds),
        executioncontext
      )
      transport.execute(request).flatMap(_.requireSuccess(url))
    }
}
