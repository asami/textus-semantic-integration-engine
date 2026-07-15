package org.simplemodeling.textus.semanticintegration.runtime

import org.goldenport.Consequence
import org.simplemodeling.textus.semanticintegration.runtime.spi.{
  ProviderEndpointSecurityPolicy,
  ProviderResiliencePolicy,
  SemanticProviderDescriptor
}

/*
 * @since   May. 18, 2026
 * @version Jul. 16, 2026
 * @author  ASAMI, Tomoharu
 */
final case class SemanticRuntimeConfig(
  rdfDb: String = "in-memory",
  vectorDb: String = "in-memory",
  fusekiEndpoint: String = "http://127.0.0.1:9030",
  fusekiDataset: String = "ds",
  chromaEndpoint: String = "http://127.0.0.1:8081",
  chromaCollection: String = "simplemodeling",
  timeoutSeconds: Int = 5,
  maxRetries: Int = 2,
  initialBackoffMillis: Long = 100,
  maxBackoffMillis: Long = 1000,
  circuitFailureThreshold: Int = 3,
  circuitOpenMillis: Long = 30000
) {
  def resiliencePolicy: Consequence[ProviderResiliencePolicy] =
    ProviderResiliencePolicy.create(
      timeoutSeconds = timeoutSeconds,
      maxRetries = maxRetries,
      initialBackoffMillis = initialBackoffMillis,
      maxBackoffMillis = maxBackoffMillis,
      circuitFailureThreshold = circuitFailureThreshold,
      circuitOpenMillis = circuitOpenMillis
    )

  def toDescriptor: SemanticProviderDescriptor =
    SemanticProviderDescriptor(
      rdfDb = rdfDb,
      vectorDb = vectorDb,
      fusekiEndpoint = fusekiEndpoint,
      fusekiDataset = fusekiDataset,
      chromaEndpoint = chromaEndpoint,
      chromaCollection = chromaCollection,
      timeoutSeconds = timeoutSeconds,
      resiliencePolicy = resiliencePolicy.TAKE,
      endpointSecurityPolicy = ProviderEndpointSecurityPolicy.forConfiguredEndpoints(
        Vector(fusekiEndpoint, chromaEndpoint)
      ).TAKE
    )
}

object SemanticRuntimeConfig {
  def load(): SemanticRuntimeConfig = {
    val config = SemanticRuntimeConfig(
      rdfDb = _string("textus.sie.rdf-db").getOrElse("in-memory"),
      vectorDb = _string("textus.sie.vector-db").getOrElse("in-memory"),
      fusekiEndpoint = _string("textus.sie.fuseki.endpoint").getOrElse("http://127.0.0.1:9030"),
      fusekiDataset = _string("textus.sie.fuseki.dataset").getOrElse("ds"),
      chromaEndpoint = _string("textus.sie.chroma.endpoint").getOrElse("http://127.0.0.1:8081"),
      chromaCollection = _string("textus.sie.chroma.collection").getOrElse("simplemodeling"),
      timeoutSeconds = _int("textus.sie.provider.timeout-seconds", 5),
      maxRetries = _int("textus.sie.provider.max-retries", 2),
      initialBackoffMillis = _long("textus.sie.provider.initial-backoff-millis", 100),
      maxBackoffMillis = _long("textus.sie.provider.max-backoff-millis", 1000),
      circuitFailureThreshold = _int("textus.sie.provider.circuit-failure-threshold", 3),
      circuitOpenMillis = _long("textus.sie.provider.circuit-open-millis", 30000)
    )
    config.resiliencePolicy match {
      case Consequence.Success(_) => config
      case Consequence.Failure(conclusion) =>
        throw new IllegalArgumentException(conclusion.show)
    }
  }

  private def _string(key: String): Option[String] =
    _raw_string(key)
      .filter(_.nonEmpty)

  private def _raw_string(key: String): Option[String] =
    sys.props.get(key)
      .orElse(sys.env.get(_env_key(key)))
      .map(_.trim)

  private def _int(key: String, default: Int): Int =
    _raw_string(key).fold(default)(x => scala.util.Try(x.toInt).getOrElse(
      throw new IllegalArgumentException(s"$key must be an integer")
    ))

  private def _long(key: String, default: Long): Long =
    _raw_string(key).fold(default)(x => scala.util.Try(x.toLong).getOrElse(
      throw new IllegalArgumentException(s"$key must be an integer")
    ))

  private def _env_key(key: String): String =
    key.toUpperCase.replace('.', '_').replace('-', '_')
}
