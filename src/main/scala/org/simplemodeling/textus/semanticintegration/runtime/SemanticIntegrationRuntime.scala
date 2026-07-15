package org.simplemodeling.textus.semanticintegration.runtime

import scala.util.control.NonFatal
import org.goldenport.Consequence
import org.simplemodeling.textus.semanticintegration.runtime.spi.{
  ProviderStatus,
  ProviderDatasetInventory,
  ProviderMutationResult,
  ProviderInvocation,
  RdfDbProvider,
  RdfConcept,
  RdfDataset,
  SemanticChunkingParameters,
  SemanticChunkingPolicy,
  SemanticIndexingCapacityPolicy,
  SemanticIndexingParameters,
  SemanticProviderCapacityParameters,
  SemanticProviderCapacityPolicy,
  SemanticRebuildExecutionParameters,
  SemanticRebuildExecutionPolicy,
  SemanticRetrievalPolicy,
  SemanticProviderFactory,
  SemanticProviderSet,
  VectorDataset,
  VectorDbProvider
}

/*
 * @since   May. 15, 2026
 *  version May. 20, 2026
 * @version Jul. 16, 2026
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
  embeddingname: String = "lexical",
  retrievalpolicy: SemanticRetrievalPolicy = SemanticRetrievalPolicy.default,
  chunkingpolicy: SemanticChunkingPolicy = SemanticChunkingPolicy.default,
  indexingcapacitypolicy: SemanticIndexingCapacityPolicy = SemanticIndexingCapacityPolicy.default,
  providercapacitypolicy: SemanticProviderCapacityPolicy = SemanticProviderCapacityPolicy.default,
  rebuildexecutionpolicy: SemanticRebuildExecutionPolicy = SemanticRebuildExecutionPolicy.default
) {
  private val _invalid_rebuild_job_id = "semantic-index-not-started"

  def registerSource(source: SemanticSource): Consequence[String] =
    _register_source(None, source)

  private[semanticintegration] def registerSource(
    invocation: ProviderInvocation,
    source: SemanticSource
  ): Consequence[String] =
    _register_source(Some(invocation), source)

  private[semanticintegration] def resolveChunking(
    invocation: ProviderInvocation,
    chunksize: Option[Int],
    overlap: Option[Int]
  ): Consequence[SemanticChunkingParameters] =
    _resolve_chunking(Some(invocation), chunksize, overlap)

  private[semanticintegration] def resolveIndexing(
    invocation: ProviderInvocation,
    content: Option[String],
    chunksize: Option[Int],
    overlap: Option[Int]
  ): Consequence[SemanticIndexingParameters] =
    _resolve_indexing(Some(invocation), content, chunksize, overlap)

  private def _register_source(
    invocation: Option[ProviderInvocation],
    source: SemanticSource
  ): Consequence[String] =
    _validate_document_capacity(invocation, source.content).flatMap { _ =>
      _provider_call(invocation)(
        vectordb.registerSource(source)
      )(x => vectordb.registerSource(x, source))
    }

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
    for {
      indexing <- _resolve_indexing(invocation, content, chunksize, overlap)
      providercapacity <- _resolve_provider_capacity(invocation)
      result <-
      _provider_call(invocation)(vectordb.indexDocument(
        sourceid = sourceid,
        documentid = documentid,
        title = title,
        uri = uri,
        content = content,
        indexing = indexing,
        providercapacity = providercapacity,
        metadata = metadata
      ))(x => vectordb.indexDocument(
        x,
        sourceid,
        documentid,
        title,
        uri,
        content,
        indexing,
        providercapacity,
        metadata
      ))
    } yield result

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
  ): Consequence[SemanticQueryResult] =
    _resolve_retrieval_limit(invocation, limit).flatMap { max =>
      _observe_retrieval(invocation, "query", max, Some(sourceid.isDefined)) {
        val vectorresult = _provider_call(invocation)(
          vectordb.search(text, sourceid, Some(max))
        )(x => vectordb.search(x, text, sourceid, Some(max))).map(_.take(max))
        if (sourceid.isDefined) {
          val result = vectorresult.map(x => SemanticQueryResult(text, x, Vector.empty))
          (result, _retrieval_attributes(result, None, Some(vectorresult)))
        } else {
          val remaining = vectorresult match {
            case Consequence.Success(vector) => (max - vector.size).max(0)
            case Consequence.Failure(_) => max
          }
          val graphresult =
            if (remaining > 0)
              Some(_provider_call(invocation)(
                rdfdb.searchConcepts(text, remaining)
              )(x => rdfdb.searchConcepts(x, text, remaining)).map(_.take(remaining)))
            else
              None
          val result = _merge_query_results(
            text,
            vectorresult,
            graphresult.getOrElse(Consequence.success(Vector.empty[RdfConcept]))
          )
          (result, _retrieval_attributes(result, graphresult, Some(vectorresult)))
        }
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
    _resolve_retrieval_limit(invocation, limit).flatMap { max =>
      _observe_retrieval(invocation, "query-rdf", max, None) {
        val graphresult = _provider_call(invocation)(
          rdfdb.searchConcepts(text, max)
        )(x => rdfdb.searchConcepts(x, text, max)).map(_.take(max))
        (graphresult, _retrieval_attributes(graphresult, Some(graphresult), None))
      }
    }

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

  def inspectRdfDataset(datasetid: String): Consequence[ProviderDatasetInventory] =
    _inspect_rdf_dataset(None, datasetid)

  private[semanticintegration] def inspectRdfDataset(
    invocation: ProviderInvocation,
    datasetid: String
  ): Consequence[ProviderDatasetInventory] =
    _inspect_rdf_dataset(Some(invocation), datasetid)

  private def _inspect_rdf_dataset(
    invocation: Option[ProviderInvocation],
    datasetid: String
  ): Consequence[ProviderDatasetInventory] =
    _provider_call(invocation)(
      rdfdb.inspectDataset(datasetid)
    )(x => rdfdb.inspectDataset(x, datasetid))

  def replaceVectorDataset(dataset: VectorDataset): Consequence[ProviderMutationResult] =
    _replace_vector_dataset(None, dataset)

  private[semanticintegration] def replaceVectorDataset(
    invocation: ProviderInvocation,
    dataset: VectorDataset
  ): Consequence[ProviderMutationResult] =
    _replace_vector_dataset(Some(invocation), dataset)

  private[semanticintegration] def replaceVectorDataset(
    invocation: ProviderInvocation,
    dataset: VectorDataset,
    chunksize: Option[Int],
    overlap: Option[Int]
  ): Consequence[ProviderMutationResult] =
    _replace_vector_dataset(Some(invocation), dataset, chunksize, overlap)

  private def _replace_vector_dataset(
    invocation: Option[ProviderInvocation],
    dataset: VectorDataset,
    chunksize: Option[Int] = None,
    overlap: Option[Int] = None
  ): Consequence[ProviderMutationResult] =
    for {
      indexing <- _resolve_indexing(invocation, None, chunksize, overlap)
      providercapacity <- _resolve_provider_capacity(invocation)
      result <- _provider_call(invocation)(
        vectordb.replaceDataset(dataset, indexing, providercapacity)
      )(x => vectordb.replaceDataset(x, dataset, indexing, providercapacity))
    } yield result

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

  def inspectVectorDataset(datasetid: String): Consequence[ProviderDatasetInventory] =
    _inspect_vector_dataset(None, datasetid)

  private[semanticintegration] def inspectVectorDataset(
    invocation: ProviderInvocation,
    datasetid: String
  ): Consequence[ProviderDatasetInventory] =
    _inspect_vector_dataset(Some(invocation), datasetid)

  private def _inspect_vector_dataset(
    invocation: Option[ProviderInvocation],
    datasetid: String
  ): Consequence[ProviderDatasetInventory] =
    _provider_call(invocation)(
      vectordb.inspectDataset(datasetid)
    )(x => vectordb.inspectDataset(x, datasetid))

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
  ): Consequence[Vector[SemanticChunk]] =
    _resolve_retrieval_limit(invocation, limit).flatMap { max =>
      _observe_retrieval(invocation, "explain", max, None) {
        val graphresult = _provider_call(invocation)(
          rdfdb.explainEntity(entitytype, id, max)
        )(x => rdfdb.explainEntity(x, entitytype, id, max)).map(_.take(max))
        val remaining = graphresult match {
          case Consequence.Success(graph) => (max - graph.size).max(0)
          case Consequence.Failure(_) => max
        }
        val vectorresult =
          if (remaining == 0)
            None
          else
            Some(_provider_call(invocation)(
              vectordb.search(s"$entitytype $id", None, Some(remaining))
            )(x => vectordb.search(
              x,
              s"$entitytype $id",
              None,
              Some(remaining)
            )).map(_.take(remaining)))
        val result = _merge_provider_results(
          graphresult,
          vectorresult.getOrElse(Consequence.success(Vector.empty[SemanticChunk]))
        )
        (result, _retrieval_attributes(result, Some(graphresult), vectorresult))
      }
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
    (for {
      indexing <- _resolve_indexing(invocation, None, chunksize, overlap)
      providercapacity <- _resolve_provider_capacity(invocation)
      rebuildexecution <- _resolve_rebuild_execution(invocation)
    } yield (indexing, providercapacity, rebuildexecution)) match {
      case Consequence.Success((indexing, providercapacity, rebuildexecution)) =>
        _provider_call(invocation)(
          vectordb.rebuild(
            sourceid,
            indexing,
            providercapacity,
            rebuildexecution
          )
        )(x => vectordb.rebuild(
          x,
          sourceid,
          indexing,
          providercapacity,
          rebuildexecution
        ))
      case Consequence.Failure(_) =>
        JobResult(_invalid_rebuild_job_id, "invalid", 0)
    }

  def getRebuildStatus(jobid: String): JobResult =
    _get_rebuild_status(None, jobid)

  private[semanticintegration] def getRebuildStatus(
    invocation: ProviderInvocation,
    jobid: String
  ): JobResult =
    _get_rebuild_status(Some(invocation), jobid)

  private def _get_rebuild_status(
    invocation: Option[ProviderInvocation],
    jobid: String
  ): JobResult =
    _provider_call(invocation)(
      vectordb.getRebuildStatus(jobid)
    )(x => vectordb.getRebuildStatus(x, jobid))

  def cancelRebuild(jobid: String): JobResult =
    _cancel_rebuild(None, jobid)

  private[semanticintegration] def cancelRebuild(
    invocation: ProviderInvocation,
    jobid: String
  ): JobResult =
    _cancel_rebuild(Some(invocation), jobid)

  private def _cancel_rebuild(
    invocation: Option[ProviderInvocation],
    jobid: String
  ): JobResult =
    _provider_call(invocation)(
      vectordb.cancelRebuild(jobid)
    )(x => vectordb.cancelRebuild(x, jobid))

  def retryRebuild(jobid: String): JobResult =
    _retry_rebuild(None, jobid)

  private[semanticintegration] def retryRebuild(
    invocation: ProviderInvocation,
    jobid: String
  ): JobResult =
    _retry_rebuild(Some(invocation), jobid)

  private def _retry_rebuild(
    invocation: Option[ProviderInvocation],
    jobid: String
  ): JobResult =
    _provider_call(invocation)(
      vectordb.retryRebuild(jobid)
    )(x => vectordb.retryRebuild(x, jobid))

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
      else if (rdfstatus.isReady || vectorstatus.isReady)
        "degraded"
      else
        "unavailable"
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

  private def _merge_query_results(
    text: String,
    vectorresult: Consequence[Vector[SemanticChunk]],
    graphresult: Consequence[Vector[RdfConcept]]
  ): Consequence[SemanticQueryResult] =
    (vectorresult, graphresult) match {
      case (Consequence.Success(vector), Consequence.Success(graph)) =>
        val graphchunks = graph.map(_concept_chunk)
        Consequence.success(SemanticQueryResult(text, vector ++ graphchunks, graph))
      case (Consequence.Success(vector), Consequence.Failure(_)) =>
        Consequence.success(SemanticQueryResult(text, vector, Vector.empty))
      case (Consequence.Failure(_), Consequence.Success(graph)) =>
        Consequence.success(SemanticQueryResult(text, graph.map(_concept_chunk), graph))
      case (Consequence.Failure(_), Consequence.Failure(_)) =>
        Consequence.serviceUnavailable(
          s"Semantic retrieval unavailable: vector=${vectordb.name}, rdf=${rdfdb.name}"
        )
    }

  private def _merge_provider_results[A](
    first: Consequence[Vector[A]],
    second: Consequence[Vector[A]]
  ): Consequence[Vector[A]] =
    (first, second) match {
      case (Consequence.Success(left), Consequence.Success(right)) =>
        Consequence.success(left ++ right)
      case (Consequence.Success(left), Consequence.Failure(_)) =>
        Consequence.success(left)
      case (Consequence.Failure(_), Consequence.Success(right)) =>
        Consequence.success(right)
      case (Consequence.Failure(_), Consequence.Failure(_)) =>
        Consequence.serviceUnavailable(
          s"Semantic explanation unavailable: rdf=${rdfdb.name}, vector=${vectordb.name}"
        )
    }

  private def _observe_retrieval[A](
    invocation: Option[ProviderInvocation],
    operation: String,
    limit: Int,
    sourcefiltered: Option[Boolean]
  )(
    body: => (Consequence[A], Map[String, String])
  ): Consequence[A] =
    invocation match {
      case None => body._1
      case Some(x) =>
        val startedat = x.executioncontext.clock.instant()
        val calltree = x.executioncontext.observability.callTreeContext
        val sourceattributes = sourcefiltered.map(y => Map(
          "source_scope" -> (if (y) "filtered" else "all")
        )).getOrElse(Map.empty)
        if (calltree.isEnabled)
          calltree.enter("semantic-retrieval", Map(
            "calltree_kind" -> "semantic-retrieval",
            "operation" -> operation,
            "limit" -> limit.toString,
            "rdf_provider" -> rdfdb.name,
            "vector_provider" -> vectordb.name
          ) ++ sourceattributes)
        try {
          val (result, attributes) = body
          val outcomeattributes = attributes ++ (result match {
            case Consequence.Success(_) => Map("outcome" -> "success")
            case Consequence.Failure(conclusion) => Map(
              "outcome" -> "failure",
              "status" -> conclusion.status.webCode.code.toString
            )
          })
          if (calltree.isEnabled)
            calltree.leave(outcomeattributes)
          SemanticObservability.retrieval(
            x.executioncontext,
            operation,
            sourceattributes,
            outcomeattributes,
            startedat
          )
          result
        } catch {
          case NonFatal(e) =>
            val attributes = Map(
              "outcome" -> "exception",
              "retrieval_outcome" -> "unavailable",
              "rdf_outcome" -> "unknown",
              "vector_outcome" -> "unknown"
            )
            if (calltree.isEnabled)
              calltree.leave(attributes)
            SemanticObservability.retrieval(
              x.executioncontext,
              operation,
              sourceattributes,
              attributes,
              startedat
            )
            throw e
        }
    }

  private def _retrieval_attributes[A, R, V](
    result: Consequence[A],
    rdfresult: Option[Consequence[Vector[R]]],
    vectorresult: Option[Consequence[Vector[V]]]
  ): Map[String, String] = {
    val (rdfoutcome, rdfcount) = _provider_result(rdfresult)
    val (vectoroutcome, vectorcount) = _provider_result(vectorresult)
    val retrievaloutcome =
      if (!result.isSuccess)
        "unavailable"
      else if (rdfoutcome == "failure" || vectoroutcome == "failure")
        "partial"
      else
        "complete"
    Map(
      "retrieval_outcome" -> retrievaloutcome,
      "rdf_outcome" -> rdfoutcome,
      "rdf_result_count" -> rdfcount.toString,
      "vector_outcome" -> vectoroutcome,
      "vector_result_count" -> vectorcount.toString,
      "result_count" -> (rdfcount + vectorcount).toString
    )
  }

  private def _provider_result[A](
    result: Option[Consequence[Vector[A]]]
  ): (String, Int) =
    result match {
      case None => ("skipped", 0)
      case Some(Consequence.Success(values)) => ("success", values.size)
      case Some(Consequence.Failure(_)) => ("failure", 0)
    }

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

  private def _resolve_retrieval_limit(
    invocation: Option[ProviderInvocation],
    requested: Option[Int]
  ): Consequence[Int] =
    invocation match {
      case Some(x) => x.control.resolveRetrievalLimit(requested, retrievalpolicy)
      case None => Consequence.success(retrievalpolicy.effectiveLimit(requested))
    }

  private def _resolve_chunking(
    invocation: Option[ProviderInvocation],
    requestedchunksize: Option[Int],
    requestedoverlap: Option[Int]
  ): Consequence[SemanticChunkingParameters] =
    invocation match {
      case Some(x) => x.control.resolveChunking(
        requestedchunksize,
        requestedoverlap,
        chunkingpolicy
      )
      case None => chunkingpolicy.resolve(requestedchunksize, requestedoverlap)
    }

  private def _resolve_indexing(
    invocation: Option[ProviderInvocation],
    content: Option[String],
    requestedchunksize: Option[Int],
    requestedoverlap: Option[Int]
  ): Consequence[SemanticIndexingParameters] =
    _resolve_chunking(invocation, requestedchunksize, requestedoverlap).flatMap { chunking =>
      invocation match {
        case Some(x) => x.control.resolveIndexingCapacity(
          chunking,
          content,
          indexingcapacitypolicy
        )
        case None => indexingcapacitypolicy.resolve(chunking, content)
      }
    }

  private def _validate_document_capacity(
    invocation: Option[ProviderInvocation],
    content: String
  ): Consequence[Unit] =
    invocation match {
      case Some(x) => x.control.resolveIndexingCapacity(
        SemanticChunkingParameters(
          chunkingpolicy.defaultChunkSize,
          chunkingpolicy.defaultOverlap
        ),
        None,
        indexingcapacitypolicy
      ).flatMap(_.validateDocument(content))
      case None => indexingcapacitypolicy.validateDocument(content)
    }

  private def _resolve_provider_capacity(
    invocation: Option[ProviderInvocation]
  ): Consequence[SemanticProviderCapacityParameters] =
    invocation match {
      case Some(x) => x.control.resolveProviderCapacity(providercapacitypolicy)
      case None => Consequence.success(providercapacitypolicy.parameters)
    }

  private def _resolve_rebuild_execution(
    invocation: Option[ProviderInvocation]
  ): Consequence[SemanticRebuildExecutionParameters] =
    invocation match {
      case Some(x) => x.control.resolveRebuildExecution(rebuildexecutionpolicy)
      case None => Consequence.success(rebuildexecutionpolicy.parameters)
    }
}

object SemanticIntegrationRuntime {
  def create(): SemanticIntegrationRuntime =
    create(SemanticRuntimeConfig.load())

  def create(config: SemanticRuntimeConfig): SemanticIntegrationRuntime =
    (for {
      retrievalpolicy <- config.retrievalPolicy
      chunkingpolicy <- config.chunkingPolicy
      indexingcapacitypolicy <- config.indexingCapacityPolicy
      providercapacitypolicy <- config.providerCapacityPolicy
      rebuildexecutionpolicy <- config.rebuildExecutionPolicy
      providers <- SemanticProviderFactory.create(config.toDescriptor)
    } yield (
      providers,
      retrievalpolicy,
      chunkingpolicy,
      indexingcapacitypolicy,
      providercapacitypolicy,
      rebuildexecutionpolicy
    )) match {
      case Consequence.Success((
        providers,
        retrievalpolicy,
        chunkingpolicy,
        indexingcapacitypolicy,
        providercapacitypolicy,
        rebuildexecutionpolicy
      )) =>
        new SemanticIntegrationRuntime(
          providers.rdfDb,
          providers.vectorDb,
          retrievalpolicy = retrievalpolicy,
          chunkingpolicy = chunkingpolicy,
          indexingcapacitypolicy = indexingcapacitypolicy,
          providercapacitypolicy = providercapacitypolicy,
          rebuildexecutionpolicy = rebuildexecutionpolicy
        )
      case Consequence.Failure(conclusion) => throw new IllegalArgumentException(conclusion.show)
    }

  def create(providers: SemanticProviderSet): SemanticIntegrationRuntime =
    new SemanticIntegrationRuntime(providers.rdfDb, providers.vectorDb)
}
