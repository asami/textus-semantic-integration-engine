package org.simplemodeling.textus.semanticintegration.runtime

import org.goldenport.Consequence
import org.simplemodeling.textus.semanticintegration.runtime.spi.{
  ProviderAuthentication,
  ProviderEndpointSecurityPolicy,
  ProviderResiliencePolicy,
  SemanticChunkingPolicy,
  SemanticEmbeddingPolicy,
  SemanticIndexingCapacityPolicy,
  SemanticProviderCapacityPolicy,
  SemanticRebuildExecutionPolicy,
  SemanticRetrievalPolicy,
  SemanticProviderDescriptor
}

/*
 * @since   May. 18, 2026
 * @version Jul. 20, 2026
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
  circuitOpenMillis: Long = 30000,
  retrievalDefaultLimit: Int = 10,
  retrievalMaximumLimit: Int = 100,
  chunkingDefaultSize: Int = 800,
  chunkingDefaultOverlap: Int = 100,
  chunkingMaximumSize: Int = 8192,
  chunkingMaximumOverlap: Int = 2048,
  indexingMaximumDocumentCharacters: Int = 1048576,
  indexingMaximumChunksPerDocument: Int = 4096,
  indexingMaximumDocumentsPerDataset: Int = 10000,
  indexingMaximumChunksPerDataset: Int = 100000,
  indexingMaximumProviderDocuments: Int = 100000,
  indexingMaximumProviderChunks: Int = 1000000,
  rebuildBatchSize: Int = 500,
  rebuildMaximumConcurrentJobs: Int = 1,
  embeddingProtocolVersion: String = SemanticEmbeddingPolicy.SUPPORTED_PROTOCOL_VERSION,
  embeddingModel: String = "deterministic-sha256-v1",
  embeddingDimensions: Int = 128,
  embeddingRequestBatchSize: Int = 128,
  embeddingTimeoutSeconds: Int = 30,
  fusekiAuthentication: Option[ProviderAuthentication] = None,
  chromaAuthentication: Option[ProviderAuthentication] = None,
  fusekiServiceMode: String = "external",
  fusekiServiceImage: Option[String] = None,
  fusekiServiceVolumeName: String = "textus-sie-fuseki",
  fusekiServiceStartupTimeoutSeconds: Long = 120L,
  chromaServiceMode: String = "external",
  chromaServiceImage: Option[String] = None,
  chromaServiceVolumeName: String = "textus-sie-vector",
  chromaServiceStartupTimeoutSeconds: Long = 120L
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

  def retrievalPolicy: Consequence[SemanticRetrievalPolicy] =
    SemanticRetrievalPolicy.create(
      defaultLimit = retrievalDefaultLimit,
      maximumLimit = retrievalMaximumLimit
    )

  def chunkingPolicy: Consequence[SemanticChunkingPolicy] =
    SemanticChunkingPolicy.create(
      defaultChunkSize = chunkingDefaultSize,
      defaultOverlap = chunkingDefaultOverlap,
      maximumChunkSize = chunkingMaximumSize,
      maximumOverlap = chunkingMaximumOverlap
    )

  def indexingCapacityPolicy: Consequence[SemanticIndexingCapacityPolicy] =
    SemanticIndexingCapacityPolicy.create(
      maximumDocumentCharacters = indexingMaximumDocumentCharacters,
      maximumChunksPerDocument = indexingMaximumChunksPerDocument
    )

  def providerCapacityPolicy: Consequence[SemanticProviderCapacityPolicy] =
    SemanticProviderCapacityPolicy.create(
      maximumDocumentsPerDataset = indexingMaximumDocumentsPerDataset,
      maximumChunksPerDataset = indexingMaximumChunksPerDataset,
      maximumProviderDocuments = indexingMaximumProviderDocuments,
      maximumProviderChunks = indexingMaximumProviderChunks
    )

  def rebuildExecutionPolicy: Consequence[SemanticRebuildExecutionPolicy] =
    SemanticRebuildExecutionPolicy.create(
      batchSize = rebuildBatchSize,
      maximumConcurrentJobs = rebuildMaximumConcurrentJobs
    )

  def embeddingPolicy: Consequence[SemanticEmbeddingPolicy] =
    SemanticEmbeddingPolicy.create(
      protocolVersion = embeddingProtocolVersion,
      model = embeddingModel,
      dimensions = embeddingDimensions,
      requestBatchSize = embeddingRequestBatchSize,
      timeoutSeconds = embeddingTimeoutSeconds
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
      ).TAKE,
      fusekiAuthentication = fusekiAuthentication,
      chromaAuthentication = chromaAuthentication,
      embeddingPolicy = embeddingPolicy.TAKE
    )
}

object SemanticRuntimeConfig {
  def load(): SemanticRuntimeConfig =
    _load(_ => None)

  private[semanticintegration] def load(
    properties: Map[String, String]
  ): SemanticRuntimeConfig =
    _load(properties.get)

  private def _load(
    lookup: String => Option[String]
  ): SemanticRuntimeConfig = {
    val config = SemanticRuntimeConfig(
      rdfDb = _string(lookup, "textus.sie.rdf-db").getOrElse("in-memory"),
      vectorDb = _string(lookup, "textus.sie.vector-db").getOrElse("in-memory"),
      fusekiEndpoint = _string(lookup, "textus.sie.fuseki.endpoint").getOrElse("http://127.0.0.1:9030"),
      fusekiDataset = _string(lookup, "textus.sie.fuseki.dataset").getOrElse("ds"),
      chromaEndpoint = _string(lookup, "textus.sie.chroma.endpoint").getOrElse("http://127.0.0.1:8081"),
      chromaCollection = _string(lookup, "textus.sie.chroma.collection").getOrElse("simplemodeling"),
      timeoutSeconds = _int(lookup, "textus.sie.provider.timeout-seconds", 5),
      maxRetries = _int(lookup, "textus.sie.provider.max-retries", 2),
      initialBackoffMillis = _long(lookup, "textus.sie.provider.initial-backoff-millis", 100),
      maxBackoffMillis = _long(lookup, "textus.sie.provider.max-backoff-millis", 1000),
      circuitFailureThreshold = _int(lookup, "textus.sie.provider.circuit-failure-threshold", 3),
      circuitOpenMillis = _long(lookup, "textus.sie.provider.circuit-open-millis", 30000),
      retrievalDefaultLimit = _int(lookup, "textus.sie.retrieval.default-limit", 10),
      retrievalMaximumLimit = _int(lookup, "textus.sie.retrieval.maximum-limit", 100),
      chunkingDefaultSize = _int(lookup, "textus.sie.chunking.default-size", 800),
      chunkingDefaultOverlap = _int(lookup, "textus.sie.chunking.default-overlap", 100),
      chunkingMaximumSize = _int(lookup, "textus.sie.chunking.maximum-size", 8192),
      chunkingMaximumOverlap = _int(lookup, "textus.sie.chunking.maximum-overlap", 2048),
      indexingMaximumDocumentCharacters = _int(
        lookup,
        "textus.sie.indexing.maximum-document-characters",
        1048576
      ),
      indexingMaximumChunksPerDocument = _int(
        lookup,
        "textus.sie.indexing.maximum-chunks-per-document",
        4096
      ),
      indexingMaximumDocumentsPerDataset = _int(
        lookup,
        "textus.sie.indexing.maximum-documents-per-dataset",
        10000
      ),
      indexingMaximumChunksPerDataset = _int(
        lookup,
        "textus.sie.indexing.maximum-chunks-per-dataset",
        100000
      ),
      indexingMaximumProviderDocuments = _int(
        lookup,
        "textus.sie.indexing.maximum-provider-documents",
        100000
      ),
      indexingMaximumProviderChunks = _int(
        lookup,
        "textus.sie.indexing.maximum-provider-chunks",
        1000000
      ),
      rebuildBatchSize = _int(
        lookup,
        "textus.sie.rebuild.batch-size",
        500
      ),
      rebuildMaximumConcurrentJobs = _int(
        lookup,
        "textus.sie.rebuild.maximum-concurrent-jobs",
        1
      ),
      embeddingProtocolVersion = _string(
        lookup,
        "textus.sie.embedding.protocol-version"
      ).getOrElse(SemanticEmbeddingPolicy.SUPPORTED_PROTOCOL_VERSION),
      embeddingModel = _string(
        lookup,
        "textus.sie.embedding.model"
      ).getOrElse("deterministic-sha256-v1"),
      embeddingDimensions = _int(
        lookup,
        "textus.sie.embedding.dimensions",
        128
      ),
      embeddingRequestBatchSize = _int(
        lookup,
        "textus.sie.embedding.request-batch-size",
        128
      ),
      embeddingTimeoutSeconds = _int(
        lookup,
        "textus.sie.embedding.timeout-seconds",
        30
      ),
      fusekiAuthentication = _authentication(lookup, "fuseki"),
      chromaAuthentication = _authentication(lookup, "chroma"),
      fusekiServiceMode = _string(lookup, "textus.sie.fuseki.service.mode").getOrElse("external"),
      fusekiServiceImage = _string(lookup, "textus.sie.fuseki.service.image"),
      fusekiServiceVolumeName = _string(
        lookup,
        "textus.sie.fuseki.service.volume-name"
      ).getOrElse("textus-sie-fuseki"),
      fusekiServiceStartupTimeoutSeconds = _long(
        lookup,
        "textus.sie.fuseki.service.startup-timeout-seconds",
        120L
      ),
      chromaServiceMode = _string(lookup, "textus.sie.chroma.service.mode").getOrElse("external"),
      chromaServiceImage = _string(lookup, "textus.sie.chroma.service.image"),
      chromaServiceVolumeName = _string(
        lookup,
        "textus.sie.chroma.service.volume-name"
      ).getOrElse("textus-sie-vector"),
      chromaServiceStartupTimeoutSeconds = _long(
        lookup,
        "textus.sie.chroma.service.startup-timeout-seconds",
        120L
      )
    )
    config.resiliencePolicy match {
      case Consequence.Success(_) => config
      case Consequence.Failure(conclusion) =>
        throw new IllegalArgumentException(conclusion.show)
    }
    config.retrievalPolicy match {
      case Consequence.Success(_) => config
      case Consequence.Failure(conclusion) =>
        throw new IllegalArgumentException(conclusion.show)
    }
    config.chunkingPolicy match {
      case Consequence.Success(_) => config
      case Consequence.Failure(conclusion) =>
        throw new IllegalArgumentException(conclusion.show)
    }
    config.indexingCapacityPolicy match {
      case Consequence.Success(_) => config
      case Consequence.Failure(conclusion) =>
        throw new IllegalArgumentException(conclusion.show)
    }
    config.providerCapacityPolicy match {
      case Consequence.Success(_) => config
      case Consequence.Failure(conclusion) =>
        throw new IllegalArgumentException(conclusion.show)
    }
    config.rebuildExecutionPolicy match {
      case Consequence.Success(_) => config
      case Consequence.Failure(conclusion) =>
        throw new IllegalArgumentException(conclusion.show)
    }
    config.embeddingPolicy match {
      case Consequence.Success(_) => config
      case Consequence.Failure(conclusion) =>
        throw new IllegalArgumentException(conclusion.show)
    }
  }

  private def _string(
    lookup: String => Option[String],
    key: String
  ): Option[String] =
    _raw_string(lookup, key)
      .filter(_.nonEmpty)

  private def _raw_string(
    lookup: String => Option[String],
    key: String
  ): Option[String] =
    lookup(key)
      .map(_.trim)

  private def _int(
    lookup: String => Option[String],
    key: String,
    default: Int
  ): Int =
    _raw_string(lookup, key).fold(default)(x => scala.util.Try(x.toInt).getOrElse(
      throw new IllegalArgumentException(s"$key must be an integer")
    ))

  private def _long(
    lookup: String => Option[String],
    key: String,
    default: Long
  ): Long =
    _raw_string(lookup, key).fold(default)(x => scala.util.Try(x.toLong).getOrElse(
      throw new IllegalArgumentException(s"$key must be an integer")
    ))

  private def _authentication(
    lookup: String => Option[String],
    providername: String
  ): Option[ProviderAuthentication] = {
    val prefix = s"textus.sie.$providername.authentication"
    val scheme = _raw_string(lookup, s"$prefix.scheme")
    val credentialreference = _raw_string(lookup, s"$prefix.credential-reference")
    ProviderAuthentication.createOptional(scheme, credentialreference) match {
      case Consequence.Success(value) => value
      case Consequence.Failure(_) => _invalid_authentication(providername)
    }
  }

  private def _invalid_authentication(providername: String): Nothing =
    throw new IllegalArgumentException(
      s"textus.sie.$providername authentication configuration is invalid"
    )

  private def _env_key(key: String): String =
    key.toUpperCase.replace('.', '_').replace('-', '_')
}
