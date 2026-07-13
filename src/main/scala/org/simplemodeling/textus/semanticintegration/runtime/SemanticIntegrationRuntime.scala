package org.simplemodeling.textus.semanticintegration.runtime

import org.goldenport.Consequence
import org.simplemodeling.textus.semanticintegration.runtime.spi.{
  ProviderStatus,
  ProviderMutationResult,
  RdfDbProvider,
  RdfConcept,
  RdfDataset,
  SemanticProviderFactory,
  SemanticProviderSet,
  VectorDataset,
  VectorDbProvider
}

/*
 * @since   May. 15, 2026
 *  version May. 20, 2026
 * @version Jul. 14, 2026
 * @author  ASAMI, Tomoharu
 */
final case class SemanticSource(
  sourceId: String,
  title: Option[String],
  uri: Option[String],
  content: String,
  mediaType: Option[String],
  metadata: Option[String]
)

final case class SemanticChunk(
  id: String,
  documentId: String,
  sourceId: String,
  text: String,
  score: Option[Double],
  metadata: Option[String]
)

final case class IndexDocumentResult(
  documentId: String,
  chunkCount: Int,
  status: String
)

final case class JobResult(
  jobId: String,
  status: String,
  processedCount: Int
)

final case class RuntimeStatus(
  overall: String,
  graph: String,
  vector: String,
  embedding: String,
  detail: Option[String]
)

final case class SemanticQueryResult(
  query: String,
  results: Vector[SemanticChunk],
  rdfResults: Vector[RdfConcept]
)

final class SemanticIntegrationRuntime(
  rdfdb: RdfDbProvider,
  vectordb: VectorDbProvider,
  embeddingname: String = "lexical"
) {
  def registerSource(source: SemanticSource): Consequence[String] =
    vectordb.registerSource(source)

  def indexDocument(
    sourceid: String,
    documentid: Option[String],
    title: Option[String],
    uri: Option[String],
    content: Option[String],
    chunksize: Option[Int],
    overlap: Option[Int],
    metadata: Option[String]
  ): Consequence[IndexDocumentResult] =
    vectordb.indexDocument(
      sourceid = sourceid,
      documentid = documentid,
      title = title,
      uri = uri,
      content = content,
      chunksize = chunksize,
      overlap = overlap,
      metadata = metadata
    )

  def query(
    text: String,
    sourceid: Option[String],
    limit: Option[Int]
  ): Consequence[SemanticQueryResult] = {
    val max = limit.getOrElse(10).max(0)
    for {
      vector <- vectordb.search(text, sourceid, Some(max))
      remaining = (max - vector.size).max(0)
      graph <- if (sourceid.isEmpty && remaining > 0)
        rdfdb.searchConcepts(text, remaining)
      else
        Consequence.success(Vector.empty[RdfConcept])
    } yield {
      val graphchunks = graph.map(_concept_chunk)
      SemanticQueryResult(text, vector ++ graphchunks, graph)
    }
  }

  def queryRdf(
    text: String,
    limit: Option[Int]
  ): Consequence[Vector[RdfConcept]] =
    rdfdb.searchConcepts(text, limit.getOrElse(10).max(0))

  def publishRdfConcept(concept: RdfConcept): Consequence[String] =
    rdfdb.publishConcept(concept)

  def replaceRdfDataset(dataset: RdfDataset): Consequence[ProviderMutationResult] =
    rdfdb.replaceDataset(dataset)

  def removeRdfDataset(datasetid: String): Consequence[ProviderMutationResult] =
    rdfdb.removeDataset(datasetid)

  def replaceVectorDataset(dataset: VectorDataset): Consequence[ProviderMutationResult] =
    vectordb.replaceDataset(dataset)

  def removeVectorDataset(datasetid: String): Consequence[ProviderMutationResult] =
    vectordb.removeDataset(datasetid)

  def explain(
    entitytype: String,
    id: String,
    limit: Option[Int]
  ): Consequence[Vector[SemanticChunk]] = {
    val max = limit.getOrElse(10).max(0)
    for {
      graph <- rdfdb.explainEntity(entitytype, id, max)
      remaining = (max - graph.size).max(0)
      vector <- if (remaining == 0)
        Consequence.success(Vector.empty[SemanticChunk])
      else
        vectordb.search(s"$entitytype $id", None, Some(remaining))
    } yield graph ++ vector
  }

  def rebuild(
    sourceid: Option[String],
    chunksize: Option[Int],
    overlap: Option[Int]
  ): JobResult =
    vectordb.rebuild(sourceid, chunksize, overlap)

  def status(detail: Option[String]): RuntimeStatus = {
    val rdfstatus = rdfdb.status(detail)
    val vectorstatus = vectordb.status(detail)
    val overall =
      if (rdfstatus.isReady && vectorstatus.isReady)
        "healthy"
      else
        "degraded"
    RuntimeStatus(
      overall = overall,
      graph = rdfstatus.name,
      vector = vectorstatus.name,
      embedding = embeddingname,
      detail = _status_detail(detail, rdfstatus, vectorstatus)
    )
  }

  private def _status_detail(
    detail: Option[String],
    rdfstatus: ProviderStatus,
    vectorstatus: ProviderStatus
  ): Option[String] =
    if (detail.isDefined || !rdfstatus.isReady || !vectorstatus.isReady)
      Some(Vector(rdfstatus.summary, vectorstatus.summary).mkString("; "))
    else
      None

  private def _concept_chunk(
    concept: org.simplemodeling.textus.semanticintegration.runtime.spi.RdfConcept
  ): SemanticChunk =
    SemanticChunk(
      id = s"rdf-concept-${concept.id}",
      documentId = "rdf-concepts",
      sourceId = rdfdb.name,
      text = Vector(Some(concept.label), concept.description).flatten.mkString(" "),
      score = Some(0.5),
      metadata = concept.metadata.orElse(Some("provider=rdf-db"))
    )
}

object SemanticIntegrationRuntime {
  def create(): SemanticIntegrationRuntime =
    create(SemanticRuntimeConfig.load())

  def create(config: SemanticRuntimeConfig): SemanticIntegrationRuntime =
    SemanticProviderFactory.create(config.toDescriptor) match {
      case Consequence.Success(providers) => create(providers)
      case Consequence.Failure(conclusion) => throw new IllegalArgumentException(conclusion.show)
    }

  def create(providers: SemanticProviderSet): SemanticIntegrationRuntime =
    new SemanticIntegrationRuntime(providers.rdfDb, providers.vectorDb)
}
