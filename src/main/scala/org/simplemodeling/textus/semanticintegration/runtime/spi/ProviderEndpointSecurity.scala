package org.simplemodeling.textus.semanticintegration.runtime.spi

import java.net.URI
import scala.util.Try

import org.goldenport.Consequence

/*
 * @since   Jul. 16, 2026
 * @version Jul. 16, 2026
 * @author  ASAMI, Tomoharu
 */
final case class ProviderEndpoint(
  baseUrl: String,
  origin: String,
  isLoopback: Boolean
) {
  def authorizes(requesturl: String): Boolean =
    ProviderEndpointSecurityPolicy.canonicalOrigin(requesturl).contains(origin)
}

final case class ProviderEndpointSecurityPolicy(
  allowedOrigins: Set[String] = Set.empty,
  allowLoopbackHttp: Boolean = true
) {
  def validate(
    endpoint: String,
    providername: String
  ): Consequence[ProviderEndpoint] =
    for {
      uri <- _parse_endpoint(endpoint, providername)
      origins <- _allowed_origins(providername)
      result <- _authorize(uri, endpoint.trim, origins, providername)
    } yield result

  private def _allowed_origins(providername: String): Consequence[Set[String]] =
    allowedOrigins.toVector.sorted.foldLeft(Consequence.success(Set.empty[String])) {
      case (z, origin) =>
        for {
          xs <- z
          x <- _parse_allowed_origin(origin, providername)
        } yield xs + x
    }

  private def _parse_allowed_origin(
    origin: String,
    providername: String
  ): Consequence[String] =
    _parse_uri(origin, s"$providername allowed origin").flatMap { uri =>
      val path = Option(uri.getRawPath).getOrElse("")
      if (path.nonEmpty && path != "/")
        Consequence.stateInvalid(s"$providername allowed origin must not contain a path")
      else if (uri.getRawQuery != null || uri.getRawFragment != null || uri.getRawUserInfo != null)
        Consequence.stateInvalid(
          s"$providername allowed origin must not contain user information, query, or fragment"
        )
      else if (uri.getScheme.equalsIgnoreCase("http") && !_is_loopback(uri.getHost))
        Consequence.stateInvalid(s"$providername non-loopback allowed origin must use HTTPS")
      else
        Consequence.success(_canonical_origin(uri))
    }

  private def _parse_endpoint(
    endpoint: String,
    providername: String
  ): Consequence[URI] =
    _parse_uri(endpoint, s"$providername endpoint").flatMap { uri =>
      if (uri.getRawUserInfo != null)
        Consequence.stateInvalid(s"$providername endpoint must not contain embedded credentials")
      else if (uri.getRawQuery != null || uri.getRawFragment != null)
        Consequence.stateInvalid(s"$providername endpoint must not contain query or fragment data")
      else
        Consequence.success(uri)
    }

  private def _parse_uri(
    value: String,
    label: String
  ): Consequence[URI] = {
    val normalized = value.trim
    if (normalized.isEmpty)
      Consequence.stateInvalid(s"$label must not be empty")
    else
      Try(new URI(normalized)).toOption match {
        case None =>
          Consequence.stateInvalid(s"$label must be an absolute HTTP or HTTPS URI")
        case Some(uri) if !_is_http_scheme(uri.getScheme) || uri.getHost == null =>
          Consequence.stateInvalid(s"$label must be an absolute HTTP or HTTPS URI")
        case Some(uri) =>
          Consequence.success(uri)
      }
  }

  private def _authorize(
    uri: URI,
    endpoint: String,
    origins: Set[String],
    providername: String
  ): Consequence[ProviderEndpoint] = {
    val origin = _canonical_origin(uri)
    val isloopback = _is_loopback(uri.getHost)
    if (uri.getScheme.equalsIgnoreCase("http") && (!isloopback || !allowLoopbackHttp))
      Consequence.securityPermissionDenied(
        s"$providername endpoint requires HTTPS; plain HTTP is restricted to explicitly enabled loopback development"
      )
    else if (!isloopback && !origins.contains(origin))
      Consequence.securityPermissionDenied(
        s"$providername endpoint origin is not present in the outbound origin allowlist"
      )
    else
      Consequence.success(ProviderEndpoint(endpoint.stripSuffix("/"), origin, isloopback))
  }

  private def _canonical_origin(uri: URI): String = {
    val scheme = uri.getScheme.toLowerCase
    val rawhost = uri.getHost.toLowerCase
    val host = if (rawhost.contains(":") && !rawhost.startsWith("[")) s"[$rawhost]" else rawhost
    val port = uri.getPort
    val portpart =
      if (port < 0 || (scheme == "http" && port == 80) || (scheme == "https" && port == 443))
        ""
      else
        s":$port"
    s"$scheme://$host$portpart"
  }

  private def _is_http_scheme(scheme: String): Boolean =
    Option(scheme).exists(x => x.equalsIgnoreCase("http") || x.equalsIgnoreCase("https"))

  private def _is_loopback(host: String): Boolean = {
    val normalized = Option(host).getOrElse("").toLowerCase
    normalized == "localhost" ||
      normalized == "::1" ||
      normalized == "[::1]" ||
      _is_ipv4_loopback(normalized)
  }

  private def _is_ipv4_loopback(host: String): Boolean = {
    val octets = host.split("\\.", -1).toVector
    octets.size == 4 &&
      octets.headOption.contains("127") &&
      octets.forall(x => x.nonEmpty && x.forall(_.isDigit) && x.toIntOption.exists(_ <= 255))
  }
}

object ProviderEndpointSecurityPolicy {
  val default: ProviderEndpointSecurityPolicy = ProviderEndpointSecurityPolicy()

  private[semanticintegration] def canonicalOrigin(
    value: String
  ): Option[String] = {
    val policy = default
    Try(new URI(value.trim)).toOption
      .filter(x => policy._is_http_scheme(x.getScheme) && x.getHost != null)
      .map(policy._canonical_origin)
  }

  def forConfiguredEndpoints(
    endpoints: Vector[String]
  ): Consequence[ProviderEndpointSecurityPolicy] = {
    val policy = default
    endpoints.zipWithIndex.foldLeft(Consequence.success(Set.empty[String])) {
      case (z, (endpoint, index)) =>
        for {
          xs <- z
          uri <- policy._parse_endpoint(endpoint, s"Provider ${index + 1}")
          origin = policy._canonical_origin(uri)
          _ <- policy._authorize(uri, endpoint.trim, Set(origin), s"Provider ${index + 1}")
        } yield xs + origin
    }.map(x => ProviderEndpointSecurityPolicy(allowedOrigins = x))
  }
}
