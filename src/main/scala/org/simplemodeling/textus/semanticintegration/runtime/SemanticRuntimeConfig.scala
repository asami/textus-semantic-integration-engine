package org.simplemodeling.textus.semanticintegration.runtime

import org.simplemodeling.textus.semanticintegration.runtime.spi.SemanticProviderDescriptor

/*
 * @since   May. 18, 2026
 * @version May. 18, 2026
 * @author  ASAMI, Tomoharu
 */
final case class SemanticRuntimeConfig(
  rdfDb: String = "in-memory",
  vectorDb: String = "in-memory",
  fusekiEndpoint: String = "http://127.0.0.1:9030",
  fusekiDataset: String = "ds",
  chromaEndpoint: String = "http://127.0.0.1:8081",
  chromaCollection: String = "simplemodeling",
  timeoutSeconds: Int = 5
) {
  def toDescriptor: SemanticProviderDescriptor =
    SemanticProviderDescriptor(
      rdfDb = rdfDb,
      vectorDb = vectorDb,
      fusekiEndpoint = fusekiEndpoint,
      fusekiDataset = fusekiDataset,
      chromaEndpoint = chromaEndpoint,
      chromaCollection = chromaCollection,
      timeoutSeconds = timeoutSeconds
    )
}

object SemanticRuntimeConfig {
  def load(): SemanticRuntimeConfig =
    SemanticRuntimeConfig(
      rdfDb = _string("textus.sie.rdf-db").getOrElse("in-memory"),
      vectorDb = _string("textus.sie.vector-db").getOrElse("in-memory"),
      fusekiEndpoint = _string("textus.sie.fuseki.endpoint").getOrElse("http://127.0.0.1:9030"),
      fusekiDataset = _string("textus.sie.fuseki.dataset").getOrElse("ds"),
      chromaEndpoint = _string("textus.sie.chroma.endpoint").getOrElse("http://127.0.0.1:8081"),
      chromaCollection = _string("textus.sie.chroma.collection").getOrElse("simplemodeling"),
      timeoutSeconds = _int("textus.sie.provider.timeout-seconds").getOrElse(5)
    )

  private def _string(key: String): Option[String] =
    sys.props.get(key)
      .orElse(sys.env.get(_env_key(key)))
      .map(_.trim)
      .filter(_.nonEmpty)

  private def _int(key: String): Option[Int] =
    _string(key).flatMap(x => scala.util.Try(x.toInt).toOption).filter(_ > 0)

  private def _env_key(key: String): String =
    key.toUpperCase.replace('.', '_').replace('-', '_')
}
