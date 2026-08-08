package org.simplemodeling.textus.semanticintegration.runtime

import java.net.URI
import scala.util.Try

import cats.syntax.flatMap.*
import cats.syntax.functor.*
import cats.~>
import org.goldenport.Consequence
import org.goldenport.cncf.context.{ExecutionContext, RuntimeContext}
import org.goldenport.cncf.http.HttpDriverFactory
import org.goldenport.cncf.provider.{ProviderCall, ProviderEngine, ProviderRequest}
import org.goldenport.cncf.unitofwork.{ExecUowM, UnitOfWork, UnitOfWorkInterpreter, UnitOfWorkOp}
import org.goldenport.protocol.Property

/*
 * @since   Jul. 14, 2026
 *  version Jul. 16, 2026
 * @version Aug.  8, 2026
 * @author  ASAMI, Tomoharu
 */
final case class SemanticHttpResponse(
  statusCode: Int,
  body: String
) {
  def requireSuccess(url: String): Consequence[String] =
    if (statusCode >= 200 && statusCode < 300)
      Consequence.success(body)
    else
      _failure(url)

  private def _failure(url: String): Consequence[String] = {
    val message = s"HTTP $statusCode while contacting ${SemanticHttp.diagnosticOrigin(url)}"
    statusCode match {
      case 401 => Consequence.securityAuthenticationRequired(message)
      case 403 => Consequence.securityPermissionDenied(message)
      case 404 => Consequence.resourceNotFound(message)
      case 408 | 425 | 429 | 500 | 502 | 503 | 504 =>
        Consequence.serviceUnavailable(message)
      case _ => Consequence.protocolInvalid(message)
    }
  }
}

object SemanticHttp {
  private[semanticintegration] def diagnosticOrigin(url: String): String =
    Try(new URI(url.trim)).toOption
      .filter(x => x.getScheme != null && x.getHost != null)
      .map { uri =>
        val scheme = uri.getScheme.toLowerCase
        val host = _diagnostic_host(uri.getHost)
        val port = uri.getPort
        val portpart =
          if (port < 0 || (scheme == "http" && port == 80) || (scheme == "https" && port == 443))
            ""
          else
            s":$port"
        s"$scheme://$host$portpart"
      }
      .getOrElse("configured provider endpoint")

  def get(
    url: String,
    headers: Map[String, String] = Map.empty,
    timeoutseconds: Int = 10,
    executioncontext: Option[ExecutionContext] = None
  ): Consequence[SemanticHttpResponse] =
    _execute("get", url, None, headers, timeoutseconds, executioncontext)

  def post(
    url: String,
    body: String,
    headers: Map[String, String] = Map.empty,
    timeoutseconds: Int = 10,
    executioncontext: Option[ExecutionContext] = None
  ): Consequence[SemanticHttpResponse] =
    _execute("post", url, Some(body), headers, timeoutseconds, executioncontext)

  private def _execute(
    method: String,
    url: String,
    body: Option[String],
    headers: Map[String, String],
    timeoutseconds: Int,
    executioncontext: Option[ExecutionContext]
  ): Consequence[SemanticHttpResponse] = {
    val context = executioncontext.getOrElse(_standalone_execution_context())
    ProviderEngine.execute(Call(
      ProviderCall.Core(
        ProviderRequest(
          "semantic-http",
          method,
          Map("url" -> url, "timeout_seconds" -> timeoutseconds.max(1).toString)
        ),
        context,
        None,
        context.observability.correlationId
      ),
      method,
      url,
      body,
      headers,
      timeoutseconds.max(1)
    ))
  }

  private def _standalone_execution_context(): ExecutionContext =
    new StandaloneExecution().context

  private def _diagnostic_host(host: String): String = {
    val normalized = host.toLowerCase
    if (normalized.contains(":") && !normalized.startsWith("[")) s"[$normalized]" else normalized
  }

  private final class StandaloneExecution {
    private val _base = ExecutionContext.create()

    lazy val context: ExecutionContext =
      ExecutionContext.create(_runtime)

    private lazy val _unit_of_work =
      new UnitOfWork(context)

    private lazy val _interpreter = new (UnitOfWorkOp ~> Consequence) {
      def apply[A](operation: UnitOfWorkOp[A]): Consequence[A] =
        new UnitOfWorkInterpreter(_unit_of_work).interpret(operation)
    }

    private lazy val _runtime = new RuntimeContext(
      core = RuntimeContext.core(
        name = "semantic-http",
        parent = Some(_base.scope),
        observabilitycontext = _base.observability,
        httpdriveroption = Some(HttpDriverFactory.default)
      ),
      unitOfWorkSupplier = () => _unit_of_work,
      unitOfWorkInterpreterFn = _interpreter,
      commitAction = unitofwork => {
        val _ = unitofwork.commit()
        ()
      },
      abortAction = unitofwork => {
        val _ = unitofwork.rollback()
        ()
      },
      disposeAction = _ => (),
      token = "semantic-http"
    )
  }

  private final case class Call(
    core: ProviderCall.Core,
    method: String,
    url: String,
    body: Option[String],
    headers: Map[String, String],
    timeoutseconds: Int
  ) extends ProviderCall[SemanticHttpResponse] {
    protected def build_Program: ExecUowM[SemanticHttpResponse] =
      for {
        response <- method match {
          case "get" => http_get(url, headers, _properties)
          case "post" => http_post(url, body, headers, _properties)
          case other => throw new IllegalArgumentException(s"Unsupported semantic HTTP method: $other")
        }
      } yield SemanticHttpResponse(
        response.status.code,
        response.getString.getOrElse("")
      )

    private def _properties: Vector[Property] =
      Vector(
        Property("http.timeout-seconds", timeoutseconds.toString, None),
        Property("http.follow-redirects", "false", None)
      )
  }
}
