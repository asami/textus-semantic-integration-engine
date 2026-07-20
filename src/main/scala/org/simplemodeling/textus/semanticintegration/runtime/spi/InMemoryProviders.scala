package org.simplemodeling.textus.semanticintegration.runtime.spi

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.{AtomicBoolean, AtomicLong}
import scala.util.boundary
import org.goldenport.Consequence
import org.simplemodeling.textus.semanticintegration.runtime.{
  IndexDocumentResult,
  JobResult,
  SemanticChunk,
  SemanticSource
}

private final case class InMemoryRebuildRequest(
  sourceId: Option[String],
  indexing: SemanticIndexingParameters,
  providerCapacity: SemanticProviderCapacityParameters,
  execution: SemanticRebuildExecutionParameters
)

/*
 * @since   May. 15, 2026
 *  version May. 20, 2026
 * @version Jul. 21, 2026
 * @author  ASAMI, Tomoharu
 */
final class InMemoryRdfDbProvider(
  initialconcepts: Vector[RdfConcept] = Vector.empty
) extends RdfDbProvider {
  override val name: String = "in-memory-rdf"

  private var _legacy_concepts: Vector[RdfConcept] = initialconcepts
  private var _datasets: Map[String, RdfDataset] = Map.empty

  override def status(detail: Option[String]): ProviderStatus = synchronized {
    ProviderStatus(
      name = name,
      kind = "rdf",
      readiness = ProviderStatus.READY,
      detail = detail.map(_ =>
        s"concepts=${_all_concepts.size}, relations=${_datasets.valuesIterator.map(_.relations.size).sum}, datasets=${_datasets.size}"
      )
    )
  }

  override def searchConcepts(
    text: String,
    limit: Int
  ): Consequence[Vector[RdfConcept]] = synchronized {
    val terms = _terms(text)
    val result = _all_concepts
      .map(concept => concept -> _score(terms, _concept_text(concept)))
      .filter(_._2 > 0.0)
      .sortBy { case (concept, score) => (-score, concept.id) }
      .map(_._1)
      .take(limit.max(0))
    Consequence.success(result)
  }

  override def publishConcept(concept: RdfConcept): Consequence[String] = synchronized {
    _legacy_concepts = _legacy_concepts.filterNot(_.id == concept.id) :+ concept
    Consequence.success("published")
  }

  override def replaceDataset(dataset: RdfDataset): Consequence[ProviderMutationResult] = synchronized {
    _datasets = _datasets.updated(dataset.datasetId, dataset)
    Consequence.success(ProviderMutationResult(
      dataset.datasetId,
      "replaced",
      dataset.concepts.size + dataset.relations.size
    ))
  }

  override def removeDataset(datasetid: String): Consequence[ProviderMutationResult] = synchronized {
    val removed = _datasets.get(datasetid).toVector.map(x => x.concepts.size + x.relations.size).sum
    _datasets = _datasets.removed(datasetid)
    Consequence.success(ProviderMutationResult(datasetid, "removed", removed))
  }

  override def inspectDataset(datasetid: String): Consequence[ProviderDatasetInventory] = synchronized {
    val dataset = _datasets.getOrElse(datasetid, RdfDataset(datasetid, Vector.empty, Vector.empty))
    val recordids = dataset.concepts.map(_.id).distinct.sorted
    Consequence.success(ProviderDatasetInventory(
      datasetid,
      recordids,
      dataset.concepts.size + dataset.relations.size,
      dataset.metadata
    ))
  }

  override def explainEntity(
    entitytype: String,
    id: String,
    limit: Int
  ): Consequence[Vector[SemanticChunk]] = synchronized {
    val matched = _all_concepts.filter { concept =>
      val idmatched = concept.id == id || concept.label == id
      val typematched = concept.entityType.forall(_.equalsIgnoreCase(entitytype))
      idmatched && typematched
    }
    val explanation =
      if (matched.nonEmpty)
        matched.map(_concept_chunk(entitytype, id))
      else
        Vector(SemanticChunk(
          id = s"rdf-$entitytype-$id",
          documentId = s"rdf-$entitytype",
          sourceId = name,
          text = s"$entitytype $id",
          score = Some(1.0),
          metadata = Some("provider=in-memory-rdf")
        ))
    Consequence.success(explanation.take(limit.max(0)))
  }

  private def _concept_chunk(
    entitytype: String,
    id: String
  )(concept: RdfConcept): SemanticChunk =
    SemanticChunk(
      id = s"rdf-$entitytype-$id-${concept.id}",
      documentId = s"rdf-$entitytype",
      sourceId = name,
      text = _concept_text(concept),
      score = Some(1.0),
      metadata = concept.metadata.orElse(Some("provider=in-memory-rdf"))
    )

  private def _all_concepts: Vector[RdfConcept] =
    (_legacy_concepts ++ _datasets.valuesIterator.flatMap(_.concepts).toVector)
      .groupBy(_.id)
      .valuesIterator
      .map(_.last)
      .toVector

  private def _concept_text(concept: RdfConcept): String =
    Vector(
      Some(concept.id),
      Some(concept.label),
      concept.description,
      concept.entityType
    ).flatten.mkString(" ")

  private def _score(terms: Vector[String], text: String): Double =
    if (terms.isEmpty)
      0.0
    else {
      val normalized = text.toLowerCase
      val matched = terms.count(normalized.contains)
      matched.toDouble / terms.size.toDouble
    }

  private def _terms(p: String): Vector[String] =
    p.toLowerCase
      .split("[^\\p{IsAlphabetic}\\p{IsDigit}]+")
      .toVector
      .map(_.trim)
      .filter(_.nonEmpty)
      .distinct
}

final class InMemoryVectorDbProvider private[semanticintegration] (
  rebuildbatchaction: () => Unit
) extends VectorDbProvider {
  def this() = this(() => ())
  override val name: String = "in-memory-vector"

  private var _sources: Map[String, SemanticSource] = Map.empty
  private var _chunks: Vector[SemanticChunk] = Vector.empty
  private var _indexed_documents: Map[String, (String, Int)] = Map.empty
  private var _datasets: Map[String, VectorDataset] = Map.empty
  private var _dataset_chunks: Map[String, Vector[SemanticChunk]] = Map.empty
  private val _rebuild_sequence = new AtomicLong(0L)
  private val _rebuild_gate = new SemanticRebuildExecutionGate()
  private val _rebuild_requests = new ConcurrentHashMap[String, InMemoryRebuildRequest]()
  private val _rebuild_results = new ConcurrentHashMap[String, JobResult]()
  private val _rebuild_cancellations = new ConcurrentHashMap[String, AtomicBoolean]()

  override def status(detail: Option[String]): ProviderStatus = synchronized {
    ProviderStatus(
      name = name,
      kind = "vector",
      readiness = ProviderStatus.READY,
      detail = detail.map(_ =>
        s"sources=${_sources.size}, chunks=${_all_chunks.size}, datasets=${_datasets.size}, documents=${_provider_document_count(_indexed_documents, _datasets)}"
      )
    )
  }

  override def registerSource(source: SemanticSource): Consequence[String] = synchronized {
    _sources = _sources.updated(source.sourceId, source)
    Consequence.success("registered")
  }

  override def indexDocument(
    sourceid: String,
    documentid: Option[String],
    title: Option[String],
    uri: Option[String],
    content: Option[String],
    chunksize: Option[Int],
    overlap: Option[Int],
    metadata: Option[String]
  ): Consequence[IndexDocumentResult] = synchronized {
    _index_document(
      sourceid,
      documentid,
      title,
      uri,
      content,
      chunksize.getOrElse(800),
      overlap.getOrElse(100),
      metadata,
      None,
      None
    )
  }

  private[semanticintegration] override def indexDocument(
    sourceid: String,
    documentid: Option[String],
    title: Option[String],
    uri: Option[String],
    content: Option[String],
    indexing: SemanticIndexingParameters,
    metadata: Option[String]
  ): Consequence[IndexDocumentResult] = synchronized {
    _index_document(
      sourceid,
      documentid,
      title,
      uri,
      content,
      indexing.chunkSize,
      indexing.overlap,
      metadata,
      Some(indexing),
      None
    )
  }

  private[semanticintegration] override def indexDocument(
    sourceid: String,
    documentid: Option[String],
    title: Option[String],
    uri: Option[String],
    content: Option[String],
    indexing: SemanticIndexingParameters,
    providercapacity: SemanticProviderCapacityParameters,
    metadata: Option[String]
  ): Consequence[IndexDocumentResult] = synchronized {
    _index_document(
      sourceid,
      documentid,
      title,
      uri,
      content,
      indexing.chunkSize,
      indexing.overlap,
      metadata,
      Some(indexing),
      Some(providercapacity)
    )
  }

  private def _index_document(
    sourceid: String,
    documentid: Option[String],
    title: Option[String],
    uri: Option[String],
    content: Option[String],
    chunksize: Int,
    overlap: Int,
    metadata: Option[String],
    indexing: Option[SemanticIndexingParameters],
    providercapacity: Option[SemanticProviderCapacityParameters]
  ): Consequence[IndexDocumentResult] = {
    val resolved = content
      .filter(_.trim.nonEmpty)
      .map { text =>
        SemanticSource(sourceid, title, uri, text, None, metadata)
      }
      .orElse(_sources.get(sourceid))

    resolved match {
      case Some(source) =>
        indexing.fold(Consequence.success(()))(_.validateContent(source.content)).flatMap { _ =>
          val docid = documentid.filter(_.nonEmpty).getOrElse(source.sourceId)
          val nextchunks = _chunk(source, docid, chunksize, overlap)
          val retainedchunks = _chunks.filterNot(c =>
            c.documentId == docid || c.sourceId == source.sourceId
          )
          val retaineddocuments = _indexed_documents.filterNot { case (id, (sourceid, _)) =>
            id == docid || sourceid == source.sourceId
          }
          val nextdocuments = retaineddocuments.updated(
            docid,
            source.sourceId -> nextchunks.size
          )
          _validate_provider_capacity(
            nextdocuments,
            _datasets,
            _dataset_chunks,
            providercapacity
          ).map { _ =>
            _chunks = retainedchunks ++ nextchunks
            _indexed_documents = nextdocuments
            _sources = _sources.updated(source.sourceId, source)
            IndexDocumentResult(docid, nextchunks.size, "indexed")
          }
        }
      case None =>
        Consequence.failure(s"Source not found: $sourceid")
    }
  }

  override def replaceDataset(dataset: VectorDataset): Consequence[ProviderMutationResult] = synchronized {
    _replace_dataset(dataset, 800, 100)
  }

  private[semanticintegration] override def replaceDataset(
    dataset: VectorDataset,
    indexing: SemanticIndexingParameters
  ): Consequence[ProviderMutationResult] = synchronized {
    dataset.documents.foldLeft(Consequence.success(())) { (z, document) =>
      z.flatMap(_ => indexing.validateContent(document.content))
    }.flatMap(_ => _replace_dataset(dataset, indexing.chunkSize, indexing.overlap, None))
  }

  private[semanticintegration] override def replaceDataset(
    dataset: VectorDataset,
    indexing: SemanticIndexingParameters,
    providercapacity: SemanticProviderCapacityParameters
  ): Consequence[ProviderMutationResult] = synchronized {
    dataset.documents.foldLeft(Consequence.success(())) { (z, document) =>
      z.flatMap(_ => indexing.validateContent(document.content))
    }.flatMap(_ => _replace_dataset(
      dataset,
      indexing.chunkSize,
      indexing.overlap,
      Some(providercapacity)
    ))
  }

  private def _replace_dataset(
    dataset: VectorDataset,
    chunksize: Int,
    overlap: Int,
    providercapacity: Option[SemanticProviderCapacityParameters] = None
  ): Consequence[ProviderMutationResult] = {
    val chunks = _chunks_for_dataset(dataset, chunksize, overlap)
    val nextdatasets = _datasets.updated(dataset.datasetId, dataset)
    val nextdatasetchunks = _dataset_chunks.updated(dataset.datasetId, chunks)
    val datasetvalidation = providercapacity.fold(Consequence.success(()))(
      _.validateDataset(dataset.documents.size, chunks.size)
    )
    for {
      _ <- datasetvalidation
      _ <- _validate_provider_capacity(
        _indexed_documents,
        nextdatasets,
        nextdatasetchunks,
        providercapacity
      )
    } yield {
      _datasets = nextdatasets
      _dataset_chunks = nextdatasetchunks
      ProviderMutationResult(dataset.datasetId, "replaced", dataset.documents.size)
    }
  }

  override def removeDataset(datasetid: String): Consequence[ProviderMutationResult] = synchronized {
    val removed = _datasets.get(datasetid).map(_.documents.size).getOrElse(0)
    _datasets = _datasets.removed(datasetid)
    _dataset_chunks = _dataset_chunks.removed(datasetid)
    Consequence.success(ProviderMutationResult(datasetid, "removed", removed))
  }

  override def inspectDataset(datasetid: String): Consequence[ProviderDatasetInventory] = synchronized {
    val dataset = _datasets.getOrElse(datasetid, VectorDataset(datasetid, Vector.empty))
    Consequence.success(ProviderDatasetInventory(
      datasetid,
      dataset.documents.map(_.documentId).distinct.sorted,
      _dataset_chunks.getOrElse(datasetid, Vector.empty).size,
      dataset.metadata
    ))
  }

  override def search(
    text: String,
    sourceid: Option[String],
    limit: Option[Int]
  ): Consequence[Vector[SemanticChunk]] = synchronized {
    val terms = _terms(text)
    val chunks = _all_chunks
    val scoped = sourceid match {
      case Some(id) => chunks.filter(_.sourceId == id)
      case None => chunks
    }
    val result = scoped
      .map(chunk => chunk.copy(score = Some(_score(terms, chunk))))
      .filter(_.score.exists(_ > 0.0))
      .sortBy(c => (-c.score.getOrElse(0.0), c.id))
      .take(limit.getOrElse(10).max(0))
    Consequence.success(result)
  }

  override def rebuild(
    sourceid: Option[String],
    chunksize: Option[Int],
    overlap: Option[Int]
  ): JobResult =
    _rebuild(_next_rebuild_job_id(), sourceid, chunksize, overlap, None, None, None, None)

  private[semanticintegration] override def rebuild(
    invocation: ProviderInvocation,
    sourceid: Option[String],
    chunksize: Option[Int],
    overlap: Option[Int]
  ): JobResult =
    _rebuild(
      s"semantic-index-${invocation.executioncontext.idGeneration.opaqueId("semantic-index-rebuild")}",
      sourceid,
      chunksize,
      overlap,
      None,
      None,
      None,
      None
    )

  private[semanticintegration] override def rebuild(
    sourceid: Option[String],
    indexing: SemanticIndexingParameters,
    providercapacity: SemanticProviderCapacityParameters
  ): JobResult =
    _rebuild(
      _next_rebuild_job_id(),
      sourceid,
      Some(indexing.chunkSize),
      Some(indexing.overlap),
      Some(indexing),
      Some(providercapacity),
      None,
      None
    )

  private[semanticintegration] override def rebuild(
    invocation: ProviderInvocation,
    sourceid: Option[String],
    indexing: SemanticIndexingParameters,
    providercapacity: SemanticProviderCapacityParameters
  ): JobResult =
    _rebuild(
      s"semantic-index-${invocation.executioncontext.idGeneration.opaqueId("semantic-index-rebuild")}",
      sourceid,
      Some(indexing.chunkSize),
      Some(indexing.overlap),
      Some(indexing),
      Some(providercapacity),
      None,
      None
    )

  private[semanticintegration] override def rebuild(
    sourceid: Option[String],
    indexing: SemanticIndexingParameters,
    providercapacity: SemanticProviderCapacityParameters,
    rebuildexecution: SemanticRebuildExecutionParameters
  ): JobResult = {
    val jobid = _next_rebuild_job_id()
    _execute_rebuild(jobid, InMemoryRebuildRequest(
      sourceid,
      indexing,
      providercapacity,
      rebuildexecution
    ))
  }

  private[semanticintegration] override def rebuild(
    invocation: ProviderInvocation,
    sourceid: Option[String],
    indexing: SemanticIndexingParameters,
    providercapacity: SemanticProviderCapacityParameters,
    rebuildexecution: SemanticRebuildExecutionParameters
  ): JobResult = {
    val jobid =
      s"semantic-index-${invocation.executioncontext.idGeneration.opaqueId("semantic-index-rebuild")}"
    _execute_rebuild(jobid, InMemoryRebuildRequest(
      sourceid,
      indexing,
      providercapacity,
      rebuildexecution
    ))
  }

  override def getRebuildStatus(jobid: String): JobResult =
    Option(_rebuild_results.get(jobid)).getOrElse(JobResult(jobid, "not-found", 0))

  override def cancelRebuild(jobid: String): JobResult = {
    Option(_rebuild_cancellations.get(jobid)) match {
      case Some(token) =>
        token.set(true)
        val current = Option(_rebuild_results.get(jobid))
          .getOrElse(JobResult(jobid, "running", 0))
        val result = JobResult(jobid, "cancelling", current.processedCount)
        _rebuild_results.put(jobid, result)
        result
      case None => getRebuildStatus(jobid)
    }
  }

  override def retryRebuild(jobid: String): JobResult =
    _retry_rebuild(_next_rebuild_job_id(), jobid)

  private[semanticintegration] override def retryRebuild(
    invocation: ProviderInvocation,
    jobid: String
  ): JobResult =
    _retry_rebuild(
      s"semantic-index-${invocation.executioncontext.idGeneration.opaqueId("semantic-index-rebuild-retry")}",
      jobid
    )

  private def _retry_rebuild(
    nextjobid: String,
    jobid: String
  ): JobResult =
    Option(_rebuild_requests.get(jobid)) match {
      case Some(request) if !_is_active_status(getRebuildStatus(jobid).status) =>
        _execute_rebuild(nextjobid, request)
      case Some(_) => JobResult(jobid, "active", 0)
      case None => JobResult(jobid, "not-found", 0)
    }

  private def _execute_rebuild(
    jobid: String,
    request: InMemoryRebuildRequest
  ): JobResult = {
    val cancellation = new AtomicBoolean(false)
    _rebuild_requests.put(jobid, request)
    _rebuild_cancellations.put(jobid, cancellation)
    _rebuild_results.put(jobid, JobResult(jobid, "running", 0))
    val result = _rebuild_gate.execute(jobid, request.execution) {
      _rebuild(
        jobid,
        request.sourceId,
        Some(request.indexing.chunkSize),
        Some(request.indexing.overlap),
        Some(request.indexing),
        Some(request.providerCapacity),
        Some(request.execution),
        Some(cancellation)
      )
    }
    _rebuild_cancellations.remove(jobid)
    _rebuild_results.put(jobid, result)
    result
  }

  private def _is_active_status(status: String): Boolean =
    status == "accepted" || status == "running" || status == "cancelling"

  private def _rebuild(
    jobid: String,
    sourceid: Option[String],
    chunksize: Option[Int],
    overlap: Option[Int],
    indexing: Option[SemanticIndexingParameters],
    providercapacity: Option[SemanticProviderCapacityParameters],
    rebuildexecution: Option[SemanticRebuildExecutionParameters],
    cancellation: Option[AtomicBoolean]
  ): JobResult = synchronized {
    boundary {
    val targets = sourceid match {
      case Some(id) => _sources.get(id).toVector
      case None => _sources.values.toVector
    }
    val batchsize = rebuildexecution.map(_.batchSize).getOrElse(targets.size.max(1))
    val rebuilt = _rebuild_source_chunks(
      targets,
      chunksize.getOrElse(800),
      overlap.getOrElse(100),
      batchsize,
      cancellation
    ).getOrElse(boundary.break(JobResult(jobid, "cancelled", 0)))
    val targetids = targets.map(_.sourceId).toSet
    val nextchunks =
      if (sourceid.isDefined)
        _chunks.filterNot(c => targetids.contains(c.sourceId)) ++ rebuilt
      else
        rebuilt
    val rebuiltcounts = rebuilt.groupMapReduce(_.sourceId)(_ => 1)(_ + _)
    val rebuiltdocuments = targets.map { source =>
      source.sourceId -> (source.sourceId -> rebuiltcounts.getOrElse(source.sourceId, 0))
    }.toMap
    val nextdocuments =
      if (sourceid.isDefined)
        _indexed_documents.filterNot { case (_, (id, _)) => targetids.contains(id) } ++ rebuiltdocuments
      else
        rebuiltdocuments
    val datasets = sourceid match {
      case Some(id) => _datasets.get(id).toVector
      case None => _datasets.values.toVector
    }
    val datasetchunks = _rebuild_dataset_chunks(
      datasets,
      chunksize.getOrElse(800),
      overlap.getOrElse(100),
      batchsize,
      cancellation
    ).getOrElse(boundary.break(JobResult(jobid, "cancelled", 0)))
    val nextdatasetchunks =
      if (sourceid.isDefined)
        _dataset_chunks ++ datasetchunks
      else
        datasetchunks.toMap
    val documentvalidation = indexing.fold(Consequence.success(())) { parameters =>
      (targets.map(_.content) ++ datasets.flatMap(_.documents.map(_.content))).foldLeft(
        Consequence.success(())
      ) { (z, content) => z.flatMap(_ => parameters.validateContent(content)) }
    }
    val datasetvalidation = providercapacity.fold(Consequence.success(())) { capacity =>
      datasets.foldLeft(Consequence.success(())) { (z, dataset) =>
        z.flatMap(_ => capacity.validateDataset(
          dataset.documents.size,
          nextdatasetchunks.getOrElse(dataset.datasetId, Vector.empty).size
        ))
      }
    }
    val validation = for {
      _ <- documentvalidation
      _ <- datasetvalidation
      _ <- _validate_provider_capacity(
        nextdocuments,
        _datasets,
        nextdatasetchunks,
        providercapacity
      )
    } yield ()
    if (_is_cancelled(cancellation))
      JobResult(jobid, "cancelled", 0)
    else validation match {
      case Consequence.Success(_) =>
        _chunks = nextchunks
        _indexed_documents = nextdocuments
        _dataset_chunks = nextdatasetchunks
        JobResult(jobid, "rebuilt", rebuilt.size + datasetchunks.map(_._2.size).sum)
      case Consequence.Failure(_) =>
        JobResult(jobid, "invalid", 0)
    }
    }
  }

  private def _next_rebuild_job_id(): String =
    s"semantic-index-legacy-${_rebuild_sequence.incrementAndGet()}"

  private def _all_chunks: Vector[SemanticChunk] =
    _chunks ++ _dataset_chunks.valuesIterator.flatten.toVector

  private def _validate_provider_capacity(
    indexeddocuments: Map[String, (String, Int)],
    datasets: Map[String, VectorDataset],
    datasetchunks: Map[String, Vector[SemanticChunk]],
    capacity: Option[SemanticProviderCapacityParameters]
  ): Consequence[Unit] =
    capacity.fold(Consequence.success(())) { parameters =>
      datasets.foldLeft(Consequence.success(())) { case (z, (datasetid, dataset)) =>
        z.flatMap(_ => parameters.validateDataset(
          dataset.documents.size,
          datasetchunks.getOrElse(datasetid, Vector.empty).size
        ))
      }.flatMap(_ => parameters.validateProvider(
        _provider_document_count(indexeddocuments, datasets),
        _provider_chunk_count(indexeddocuments, datasetchunks)
      ))
    }

  private def _provider_document_count(
    indexeddocuments: Map[String, (String, Int)],
    datasets: Map[String, VectorDataset]
  ): Int =
    _bounded_count(
      indexeddocuments.size.toLong +
        datasets.valuesIterator.map(_.documents.size.toLong).sum
    )

  private def _provider_chunk_count(
    indexeddocuments: Map[String, (String, Int)],
    datasetchunks: Map[String, Vector[SemanticChunk]]
  ): Int =
    _bounded_count(
      indexeddocuments.valuesIterator.map(_._2.toLong).sum +
        datasetchunks.valuesIterator.map(_.size.toLong).sum
    )

  private def _bounded_count(count: Long): Int =
    count.min(Int.MaxValue.toLong).toInt

  private def _chunks_for_dataset(
    dataset: VectorDataset,
    chunksize: Int,
    overlap: Int,
    batchsize: Int = Int.MaxValue
  ): Vector[SemanticChunk] =
    _chunks_for_dataset_cancellable(
      dataset,
      chunksize,
      overlap,
      batchsize,
      None
    ).getOrElse(Vector.empty)

  private def _rebuild_source_chunks(
    sources: Vector[SemanticSource],
    chunksize: Int,
    overlap: Int,
    batchsize: Int,
    cancellation: Option[AtomicBoolean]
  ): Option[Vector[SemanticChunk]] = {
    val builder = Vector.newBuilder[SemanticChunk]
    val batches = sources.grouped(batchsize)
    while (batches.hasNext && !_is_cancelled(cancellation)) {
      rebuildbatchaction()
      builder ++= batches.next().flatMap { source =>
        _chunk(source, source.sourceId, chunksize, overlap)
      }
    }
    Option.unless(_is_cancelled(cancellation))(builder.result())
  }

  private def _rebuild_dataset_chunks(
    datasets: Vector[VectorDataset],
    chunksize: Int,
    overlap: Int,
    batchsize: Int,
    cancellation: Option[AtomicBoolean]
  ): Option[Vector[(String, Vector[SemanticChunk])]] = {
    val builder = Vector.newBuilder[(String, Vector[SemanticChunk])]
    val batches = datasets.grouped(batchsize)
    while (batches.hasNext && !_is_cancelled(cancellation)) {
      rebuildbatchaction()
      batches.next().foreach { dataset =>
        _chunks_for_dataset_cancellable(
          dataset,
          chunksize,
          overlap,
          batchsize,
          cancellation
        ).foreach(chunks => builder += dataset.datasetId -> chunks)
      }
    }
    Option.unless(_is_cancelled(cancellation))(builder.result())
  }

  private def _chunks_for_dataset_cancellable(
    dataset: VectorDataset,
    chunksize: Int,
    overlap: Int,
    batchsize: Int,
    cancellation: Option[AtomicBoolean]
  ): Option[Vector[SemanticChunk]] = {
    val builder = Vector.newBuilder[SemanticChunk]
    val batches = dataset.documents.grouped(batchsize)
    while (batches.hasNext && !_is_cancelled(cancellation)) {
      rebuildbatchaction()
      builder ++= batches.next().flatMap { document =>
        _chunk(
          SemanticSource(
            sourceId = document.sourceId.getOrElse(dataset.datasetId),
            title = document.title,
            uri = document.uri,
            content = document.content,
            mediaType = Some("text/plain"),
            metadata = document.metadata
          ),
          document.documentId,
          chunksize,
          overlap
        )
      }
    }
    Option.unless(_is_cancelled(cancellation))(builder.result())
  }

  private def _is_cancelled(cancellation: Option[AtomicBoolean]): Boolean =
    cancellation.exists(_.get())

  private def _chunk(
    source: SemanticSource,
    documentid: String,
    chunksize: Int,
    overlap: Int
  ): Vector[SemanticChunk] = {
    val normalized = source.content.replaceAll("\\s+", " ").trim
    if (normalized.isEmpty)
      Vector.empty
    else {
      val size = chunksize.max(80)
      val step = (size - overlap.max(0)).max(1)
      Iterator
        .iterate(0)(_ + step)
        .takeWhile(_ < normalized.length)
        .zipWithIndex
        .map { case (start, index) =>
          val end = (start + size).min(normalized.length)
          val text = normalized.substring(start, end)
          SemanticChunk(
            id = s"$documentid-$index",
            documentId = documentid,
            sourceId = source.sourceId,
            text = text,
            score = None,
            metadata = source.metadata
          )
        }
        .toVector
    }
  }

  private def _score(terms: Vector[String], chunk: SemanticChunk): Double =
    if (terms.isEmpty)
      0.0
    else {
      val text = chunk.text.toLowerCase
      val matched = terms.count(text.contains)
      matched.toDouble / terms.size.toDouble
    }

  private def _terms(p: String): Vector[String] =
    p.toLowerCase
      .split("[^\\p{IsAlphabetic}\\p{IsDigit}]+")
      .toVector
      .map(_.trim)
      .filter(_.nonEmpty)
      .distinct

}
