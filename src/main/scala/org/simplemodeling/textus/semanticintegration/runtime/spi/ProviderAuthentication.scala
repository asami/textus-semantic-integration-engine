package org.simplemodeling.textus.semanticintegration.runtime.spi

import scala.util.control.NonFatal

import org.goldenport.Consequence

/*
 * @since   Jul. 16, 2026
 * @version Jul. 16, 2026
 * @author  ASAMI, Tomoharu
 */
enum ProviderAuthenticationScheme {
  case Bearer
  case Basic
  case ApiKey
}

object ProviderAuthenticationScheme {
  def create(value: String): Consequence[ProviderAuthenticationScheme] =
    value.trim.toLowerCase match {
      case "bearer" => Consequence.success(ProviderAuthenticationScheme.Bearer)
      case "basic" => Consequence.success(ProviderAuthenticationScheme.Basic)
      case "api-key" => Consequence.success(ProviderAuthenticationScheme.ApiKey)
      case _ => Consequence.argumentInvalid("Provider authentication scheme is invalid")
    }
}

final case class ProviderCredentialReference private (
  configKey: String
)

object ProviderCredentialReference {
  val PREFIX = "config-key/"
  val CONFIG_KEY_PREFIX = "textus.sie.provider-secret."

  def create(value: String): Consequence[ProviderCredentialReference] = {
    val normalized = value.trim
    val key = normalized.stripPrefix(PREFIX)
    if (
      !normalized.startsWith(PREFIX) ||
      key.isEmpty ||
      key.length > 160 ||
      !key.startsWith(CONFIG_KEY_PREFIX) ||
      !key.matches("[A-Za-z0-9][A-Za-z0-9._/-]*")
    )
      Consequence.argumentInvalid("Provider credential reference is invalid")
    else
      Consequence.success(ProviderCredentialReference(key))
  }
}

final case class ProviderAuthentication(
  scheme: ProviderAuthenticationScheme,
  credentialReference: ProviderCredentialReference
)

object ProviderAuthentication {
  def create(
    scheme: String,
    credentialreference: String
  ): Consequence[ProviderAuthentication] =
    for {
      s <- ProviderAuthenticationScheme.create(scheme)
      r <- ProviderCredentialReference.create(credentialreference)
    } yield ProviderAuthentication(s, r)

  def createOptional(
    scheme: Option[String],
    credentialreference: Option[String]
  ): Consequence[Option[ProviderAuthentication]] =
    (scheme, credentialreference) match {
      case (None, None) => Consequence.success(None)
      case (Some(s), Some(r)) if s.nonEmpty && r.nonEmpty =>
        create(s, r).map(Some(_))
      case _ =>
        Consequence.argumentInvalid("Provider authentication configuration is invalid")
    }
}

private[semanticintegration] object ProviderAuthenticationHeaders {
  val AUTHORIZATION = "Authorization"
  val API_KEY = "X-Api-Key"

  def forRequest(
    authentication: Option[ProviderAuthentication],
    endpoint: ProviderEndpoint,
    requesturl: String,
    providername: String,
    invocation: Option[ProviderInvocation]
  ): Consequence[Map[String, String]] =
    _authentication(authentication, providername, invocation).flatMap {
      case None => Consequence.success(Map.empty)
      case Some(_) if !endpoint.authorizes(requesturl) =>
        Consequence.securityPermissionDenied(
          s"$providername authentication cannot be used outside its configured origin"
        )
      case Some(value) =>
        invocation match {
          case None =>
            Consequence.securityAuthenticationRequired(
              s"$providername authentication requires a CNCF execution context"
            )
          case Some(x) =>
            _resolve(value, providername, x)
        }
    }

  private def _authentication(
    configured: Option[ProviderAuthentication],
    providername: String,
    invocation: Option[ProviderInvocation]
  ): Consequence[Option[ProviderAuthentication]] =
    invocation match {
      case Some(value) =>
        value.control.resolveAuthentication(providername, configured)
      case None =>
        Consequence.success(configured)
    }

  private def _resolve(
    authentication: ProviderAuthentication,
    providername: String,
    invocation: ProviderInvocation
  ): Consequence[Map[String, String]] =
    try {
      invocation.control.resolveCredential(authentication.credentialReference.configKey) match {
        case Consequence.Success(value) if _is_header_value(value) =>
          Consequence.success(_headers(authentication.scheme, value))
        case Consequence.Success(_) =>
          Consequence.securityPermissionDenied(
            s"$providername authentication credential is invalid"
          )
        case Consequence.Failure(conclusion) if conclusion.status.webCode.code == 503 =>
          Consequence.serviceUnavailable(
            s"$providername authentication credential is unavailable"
          )
        case Consequence.Failure(_) =>
          Consequence.securityAuthenticationRequired(
            s"$providername authentication credential is missing"
          )
      }
    } catch {
      case NonFatal(_) =>
        Consequence.serviceUnavailable(
          s"$providername authentication credential is unavailable"
        )
    }

  private def _is_header_value(value: String): Boolean =
    value.nonEmpty && !value.exists(x => Character.isISOControl(x))

  private def _headers(
    scheme: ProviderAuthenticationScheme,
    credential: String
  ): Map[String, String] =
    scheme match {
      case ProviderAuthenticationScheme.Bearer =>
        Map(AUTHORIZATION -> s"Bearer $credential")
      case ProviderAuthenticationScheme.Basic =>
        Map(AUTHORIZATION -> s"Basic $credential")
      case ProviderAuthenticationScheme.ApiKey =>
        Map(API_KEY -> credential)
    }
}
