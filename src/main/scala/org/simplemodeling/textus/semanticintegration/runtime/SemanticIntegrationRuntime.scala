package org.simplemodeling.textus.semanticintegration.runtime

import org.goldenport.Consequence
import org.simplemodeling.textus.semanticintegration.runtime.spi.{
  ProviderStatus,
  ProviderMutationResult,
  ProviderInvocation,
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
 * @version Jul. 15, 2026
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
    _register_source(None, source)

  private[semanticintegration] def registerSource(
    invocation: ProviderInvocation,
    source: SemanticSource
  ): Consequence[String] =
    _register_source(Some(invocation), source)

  private def _register_source(
    invocation: Option[ProviderInvocation],
    source: SemanticSource
  ): Consequence[String] =
    _provider_call(invocation)(
      vectordb.registerSource(source)
    )(x => vectordb.registerSource(x, source))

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
    _index_document(
      None,
      sourceid,
      documentid,
      title,
      uri,
      content,
      chunksize,
      overlap,
      metadata
    )

  private[semanticintegration] def indexDocument(
    invocation: ProviderInvocation,
    sourceid: String,
    documentid: Option[String],
    title: Option[String],
    uri: Option[String],
    content: Option[String],
    chunksize: Option[Int],
    overlap: Option[Int],
    metadata: Option[String]
  ): Consequence[IndexDocumentResult] =
    _index_document(
      Some(invocation),
      sourceid,
      documentid,
      title,
      uri,
      content,
      chunksize,
      overlap,
      metadata
    )

  private def _index_document(
    invocation: Option[ProviderInvocation],
    sourceid: String,
    documentid: Option[String],
    title: Option[String],
    uri: Option[String],
    content: Option[String],
    chunksize: Option[Int],
    overlap: Option[Int],
    metadata: Option[String]
  ): Consequence[IndexDocumentResult] =
    _provider_call(invocation)(vectordb.indexDocument(
      sourceid = sourceid,
      documentid = documentid,
      title = title,
      uri = uri,
      content = content,
      chunksize = chunksize,
      overlap = overlap,
      metadata = metadata
    ))(x => vectordb.indexDocument(
      x,
      sourceid,
      documentid,
      title,
      uri,
      content,
      chunksize,
      overlap,
      metadata
    ))

  def query(
    text: String,
    sourceid: Option[String],
    limit: Option[Int]
  ): Consequence[SemanticQueryResult] =
    _query(None, text, sourceid, limit)

  private[semanticintegration] def query(
    invocation: ProviderInvocation,
    text: String,
    sourceid: Option[String],
    limit: Option[Int]
  ): Consequence[SemanticQueryResult] =
    _query(Some(invocation), text, sourceid, limit)

  private def _query(
    invocation: Option[ProviderInvocation],
    text: String,
    sourceid: Option[String],
    limit: Option[Int]
  ): Consequence[SemanticQueryResult] = {
    val max = limit.getOrElse(10).max(0)
    for {
      vector <- _provider_call(invocation)(
        vectordb.search(text, sourceid, Some(max))
      )(x => vectordb.search(x, text, sourceid, Some(max)))
      remaining = (max - vector.size).max(0)
      graph <- if (sourceid.isEmpty && remaining > 0)
        _provider_call(invocation)(
          rdfdb.searchConcepts(text, remaining)
        )(x => rdfdb.searchConcepts(x, text, remaining))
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
    _query_rdf(None, text, limit)

  private[semanticintegration] def queryRdf(
    invocation: ProviderInvocation,
    text: String,
    limit: Option[Int]
  ): Consequence[Vector[RdfConcept]] =
    _query_rdf(Some(invocation), text, limit)

  private def _query_rdf(
    invocation: Option[ProviderInvocation],
    text: String,
    limit: Option[Int]
  ): Consequence[Vector[RdfConcept]] =
    _provider_call(invocation)(
      rdfdb.searchConcepts(text, limit.getOrElse(10).max(0))
    )(x => rdfdb.searchConcepts(x, text, limit.getOrElse(10).max(0)))

  def publishRdfConcept(concept: RdfConcept): Consequence[String] =
    _publish_rdf_concept(None, concept)

  private[semanticintegration] def publishRdfConcept(
    invocation: ProviderInvocation,
    concept: RdfConcept
  ): Consequence[String] =
    _publish_rdf_concept(Some(invocation), concept)

  private def _publish_rdf_concept(
    invocation: Option[ProviderInvocation],
    concept: RdfConcept
  ): Consequence[String] =
    _provider_call(invocation)(
      rdfdb.publishConcept(concept)
    )(x => rdfdb.publishConcept(x, concept))

  def replaceRdfDataset(dataset: RdfDataset): Consequence[ProviderMutationResult] =
    _replace_rdf_dataset(None, dataset)

  private[semanticintegration] def replaceRdfDataset(
    invocation: ProviderInvocation,
    dataset: RdfDataset
  ): Consequence[ProviderMutationResult] =
    _replace_rdf_dataset(Some(invocation), dataset)

  private def _replace_rdf_dataset(
    invocation: Option[ProviderInvocation],
    dataset: RdfDataset
  ): Consequence[ProviderMutationResult] =
    _provider_call(invocation)(
      rdfdb.replaceDataset(dataset)
    )(x => rdfdb.replaceDataset(x, dataset))

  def removeRdfDataset(datasetid: String): Consequence[ProviderMutationResult] =
    _remove_rdf_dataset(None, datasetid)

  private[semanticintegration] def removeRdfDataset(
    invocation: ProviderInvocation,
    datasetid: String
  ): Consequence[ProviderMutationResult] =
    _remove_rdf_dataset(Some(invocation), datasetid)

  private def _remove_rdf_dataset(
    invocation: Option[ProviderInvocation],
    datasetid: String
  ): Consequence[ProviderMutationResult] =
    _provider_call(invocation)(
      rdfdb.removeDataset(datasetid)
    )(x => rdfdb.removeDataset(x, datasetid))

  def replaceVectorDataset(dataset: VectorDataset): Consequence[ProviderMutationResult] =
    _replace_vector_dataset(None, dataset)

  private[semanticintegration] def replaceVectorDataset(
    invocation: ProviderInvocation,
    dataset: VectorDataset
  ): Consequence[ProviderMutationResult] =
    _replace_vector_dataset(Some(invocation), dataset)

  private def _replace_vector_dataset(
    invocation: Option[ProviderInvocation],
    dataset: VectorDataset
  ): Consequence[ProviderMutationResult] =
    _provider_call(invocation)(
      vectordb.replaceDataset(dataset)
    )(x => vectordb.replaceDataset(x, dataset))

  def removeVectorDataset(datasetid: String): Consequence[ProviderMutationResult] =
    _remove_vector_dataset(None, datasetid)

  private[semanticintegration] def removeVectorDataset(
    invocation: ProviderInvocation,
    datasetid: String
  ): Consequence[ProviderMutationResult] =
    _remove_vector_dataset(Some(invocation), datasetid)

  private def _remove_vector_dataset(
    invocation: Option[ProviderInvocation],
    datasetid: String
  ): Consequence[ProviderMutationResult] =
    _provider_call(invocation)(
      vectordb.removeDataset(datasetid)
    )(x => vectordb.removeDataset(x, datasetid))

  def explain(
    entitytype: String,
    id: String,
    limit: Option[Int]
  ): Consequence[Vector[SemanticChunk]] =
    _explain(None, entitytype, id, limit)

  private[semanticintegration] def explain(
    invocation: ProviderInvocation,
    entitytype: String,
    id: String,
    limit: Option[Int]
  ): Consequence[Vector[SemanticChunk]] =
    _explain(Some(invocation), entitytype, id, limit)

  private def _explain(
    invocation: Option[ProviderInvocation],
    entitytype: String,
    id: String,
    limit: Option[Int]
  ): Consequence[Vector[SemanticChunk]] = {
    val max = limit.getOrElse(10).max(0)
    for {
      graph <- _provider_call(invocation)(
        rdfdb.explainEntity(entitytype, id, max)
      )(x => rdfdb.explainEntity(x, entitytype, id, max))
      remaining = (max - graph.size).max(0)
      vector <- if (remaining == 0)
        Consequence.success(Vector.empty[SemanticChunk])
      else
        _provider_call(invocation)(
          vectordb.search(s"$entitytype $id", None, Some(remaining))
        )(x => vectordb.search(x, s"$entitytype $id", None, Some(remaining)))
    } yield graph ++ vector
  }

  def rebuild(
    sourceid: Option[String],
    chunksize: Option[Int],
    overlap: Option[Int]
  ): JobResult =
    _rebuild(None, sourceid, chunksize, overlap)

  private[semanticintegration] def rebuild(
    invocation: ProviderInvocation,
    sourceid: Option[String],
    chunksize: Option[Int],
    overlap: Option[Int]
  ): JobResult =
    _rebuild(Some(invocation), sourceid, chunksize, overlap)

  private def _rebuild(
    invocation: Option[ProviderInvocation],
    sourceid: Option[String],
    chunksize: Option[Int],
    overlap: Option[Int]
  ): JobResult =
    _provider_call(invocation)(
      vectordb.rebuild(sourceid, chunksize, overlap)
    )(x => vectordb.rebuild(x, sourceid, chunksize, overlap))

  def status(detail: Option[String]): RuntimeStatus =
    _status(None, detail)

  private[semanticintegration] def status(
    invocation: ProviderInvocation,
    detail: Option[String]
  ): RuntimeStatus =
    _status(Some(invocation), detail)

  private def _status(
    invocation: Option[ProviderInvocation],
    detail: Option[String]
  ): RuntimeStatus = {
    val rdfstatus = _provider_call(invocation)(
      rdfdb.status(detail)
    )(x => rdfdb.status(x, detail))
    val vectorstatus = _provider_call(invocation)(
      vectordb.status(detail)
    )(x => vectordb.status(x, detail))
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

  private def _provider_call[A](
    invocation: Option[ProviderInvocation]
  )(
    direct: => A
  )(
    controlled: ProviderInvocation => A
  ): A =
    invocation match {
      case Some(x) => controlled(x)
      case None => direct
    }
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
