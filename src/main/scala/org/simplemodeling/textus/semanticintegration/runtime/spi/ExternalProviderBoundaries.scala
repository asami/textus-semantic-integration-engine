package org.simplemodeling.textus.semanticintegration.runtime.spi

import java.time.Instant

import org.goldenport.Consequence
import org.simplemodeling.textus.semanticintegration.runtime.{
  IndexDocumentResult,
  JobResult,
  SemanticChunk,
  SemanticSource
}

/*
 * @since   May. 15, 2026
 * @version May. 15, 2026
 * @author  ASAMI, Tomoharu
 */
final case class FusekiRdfDbConfig(
  endpoint: String = "http://fuseki:3030",
  dataset: String = "ds"
)

final class FusekiRdfDbProvider(config: FusekiRdfDbConfig) extends RdfDbProvider {
  override val name: String = "fuseki"

  override def status(detail: Option[String]): ProviderStatus =
    ProviderStatus(
      name = name,
      kind = "rdf",
      readiness = ProviderStatus.UNAVAILABLE,
      detail = Some(s"endpoint=${config.endpoint}, dataset=${config.dataset}"),
      error = Some("Fuseki connection is a Phase 3 implementation boundary")
    )

  override def searchConcepts(
    text: String,
    limit: Int
  ): Vector[RdfConcept] =
    Vector.empty

  override def explainEntity(
    entitytype: String,
    id: String,
    limit: Int
  ): Vector[SemanticChunk] =
    Vector.empty
}

final case class ChromaVectorDbConfig(
  endpoint: String = "http://sie-embedding:8081",
  collection: String = "simplemodeling"
)

final class ChromaVectorDbProvider(config: ChromaVectorDbConfig) extends VectorDbProvider {
  override val name: String = "chroma"

  override def status(detail: Option[String]): ProviderStatus =
    ProviderStatus(
      name = name,
      kind = "vector",
      readiness = ProviderStatus.UNAVAILABLE,
      detail = Some(s"endpoint=${config.endpoint}, collection=${config.collection}"),
      error = Some("Chroma connection is a Phase 3 implementation boundary")
    )

  override def registerSource(source: SemanticSource): Consequence[String] =
    Consequence.failure("Chroma provider is a Phase 3 implementation boundary")

  override def indexDocument(
    sourceid: String,
    documentid: Option[String],
    title: Option[String],
    uri: Option[String],
    content: Option[String],
    chunksize: Option[Int],
    overlap: Option[Int],
    metadata: Option[String]
  ): Consequence[IndexDocumentResult] =
    Consequence.failure("Chroma provider is a Phase 3 implementation boundary")

  override def search(
    text: String,
    sourceid: Option[String],
    limit: Option[Int]
  ): Vector[SemanticChunk] =
    Vector.empty

  override def rebuild(
    sourceid: Option[String],
    chunksize: Option[Int],
    overlap: Option[Int]
  ): JobResult =
    JobResult(s"chroma-${Instant.now().toEpochMilli}", "unavailable", 0)
}

final case class SemanticProviderDescriptor(
  rdfDb: String = "in-memory",
  vectorDb: String = "in-memory"
)

final case class SemanticProviderSet(
  rdfDb: RdfDbProvider,
  vectorDb: VectorDbProvider
)

object SemanticProviderFactory {
  def create(descriptor: SemanticProviderDescriptor): Consequence[SemanticProviderSet] =
    for {
      rdf <- _rdf_provider(descriptor.rdfDb)
      vector <- _vector_provider(descriptor.vectorDb)
    } yield SemanticProviderSet(rdf, vector)

  def inMemory(): SemanticProviderSet =
    SemanticProviderSet(new InMemoryRdfDbProvider(), new InMemoryVectorDbProvider())

  private def _rdf_provider(name: String): Consequence[RdfDbProvider] =
    _normalize(name) match {
      case "in-memory" | "memory" | "in-memory-rdf" =>
        Consequence.success(new InMemoryRdfDbProvider())
      case "fuseki" =>
        Consequence.success(new FusekiRdfDbProvider(FusekiRdfDbConfig()))
      case other =>
        Consequence.failure(s"Unknown RDF DB provider: $other")
    }

  private def _vector_provider(name: String): Consequence[VectorDbProvider] =
    _normalize(name) match {
      case "in-memory" | "memory" | "in-memory-vector" =>
        Consequence.success(new InMemoryVectorDbProvider())
      case "chroma" =>
        Consequence.success(new ChromaVectorDbProvider(ChromaVectorDbConfig()))
      case other =>
        Consequence.failure(s"Unknown Vector DB provider: $other")
    }

  private def _normalize(p: String): String =
    p.trim.toLowerCase
}
