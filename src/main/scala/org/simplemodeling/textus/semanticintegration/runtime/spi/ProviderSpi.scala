package org.simplemodeling.textus.semanticintegration.runtime.spi

import org.goldenport.Consequence
import org.goldenport.cncf.context.ExecutionContext
import org.simplemodeling.textus.semanticintegration.runtime.{
  IndexDocumentResult,
  JobResult,
  SemanticChunk,
  SemanticSource
}

/*
 * @since   May. 15, 2026
 *  version May. 20, 2026
 * @version Jul. 21, 2026
 * @author  ASAMI, Tomoharu
 */
final case class ProviderStatus(
  name: String,
  kind: String,
  readiness: String,
  detail: Option[String] = None,
  error: Option[String] = None,
  transition: Option[String] = None,
  circuit: Option[ProviderCircuitSnapshot] = None
) {
  def isReady: Boolean =
    readiness == ProviderStatus.READY || readiness == ProviderStatus.RECOVERED

  def summary: String = {
    val base = s"$kind=$name:$readiness"
    val withdetail = detail.fold(base)(x => s"$base $x")
    val withtransition = transition.fold(withdetail)(x => s"$withdetail transition=$x")
    val withcircuit = circuit.fold(withtransition) { x =>
      val retryat = x.openedUntil.fold("")(y => s",retryAt=$y")
      s"$withtransition circuit=${x.state.toString.toLowerCase},failures=${x.consecutiveFailures},revision=${x.revision}$retryat"
    }
    error.fold(withcircuit)(x => s"$withcircuit error=$x")
  }
}

object ProviderStatus {
  val READY = "ready"
  val DEGRADED = "degraded"
  val UNAVAILABLE = "unavailable"
  val RECOVERED = "recovered"
}

final case class RdfConcept(
  id: String,
  label: String,
  description: Option[String],
  entityType: Option[String],
  metadata: Option[String]
)

final case class RdfRelation(
  subject: String,
  predicate: String,
  target: String,
  metadata: Option[String] = None,
  objectType: String = "iri"
)

final case class RdfDataset(
  datasetId: String,
  concepts: Vector[RdfConcept],
  relations: Vector[RdfRelation],
  metadata: Option[String] = None
)

final case class VectorDocument(
  documentId: String,
  title: Option[String],
  uri: Option[String],
  content: String,
  metadata: Option[String],
  sourceId: Option[String] = None
)

final case class VectorDataset(
  datasetId: String,
  documents: Vector[VectorDocument],
  metadata: Option[String] = None
)

final case class ProviderMutationResult(
  datasetId: String,
  status: String,
  recordCount: Int,
  error: Option[String] = None
)

final case class ProviderDatasetInventory(
  datasetId: String,
  recordIds: Vector[String],
  recordCount: Int,
  metadata: Option[String] = None
)

private[semanticintegration] final case class ProviderInvocation(
  control: ProviderExecutionControl,
  executioncontext: ExecutionContext
)

trait RdfDbProvider {
  def name: String

  def status(detail: Option[String]): ProviderStatus

  def publishConcept(concept: RdfConcept): Consequence[String]

  def replaceDataset(dataset: RdfDataset): Consequence[ProviderMutationResult]

  def removeDataset(datasetid: String): Consequence[ProviderMutationResult]

  def inspectDataset(datasetid: String): Consequence[ProviderDatasetInventory] =
    Consequence.operationInvalid(
      s"RDF provider $name does not implement dataset inspection"
    )

  def searchConcepts(
    text: String,
    limit: Int
  ): Consequence[Vector[RdfConcept]]

  def explainEntity(
    entitytype: String,
    id: String,
    limit: Int
  ): Consequence[Vector[SemanticChunk]]

  private[semanticintegration] def status(
    invocation: ProviderInvocation,
    detail: Option[String]
  ): ProviderStatus =
    status(detail)

  private[semanticintegration] def publishConcept(
    invocation: ProviderInvocation,
    concept: RdfConcept
  ): Consequence[String] =
    publishConcept(concept)

  private[semanticintegration] def replaceDataset(
    invocation: ProviderInvocation,
    dataset: RdfDataset
  ): Consequence[ProviderMutationResult] =
    replaceDataset(dataset)

  private[semanticintegration] def removeDataset(
    invocation: ProviderInvocation,
    datasetid: String
  ): Consequence[ProviderMutationResult] =
    removeDataset(datasetid)

  private[semanticintegration] def inspectDataset(
    invocation: ProviderInvocation,
    datasetid: String
  ): Consequence[ProviderDatasetInventory] =
    inspectDataset(datasetid)

  private[semanticintegration] def searchConcepts(
    invocation: ProviderInvocation,
    text: String,
    limit: Int
  ): Consequence[Vector[RdfConcept]] =
    searchConcepts(text, limit)

  private[semanticintegration] def explainEntity(
    invocation: ProviderInvocation,
    entitytype: String,
    id: String,
    limit: Int
  ): Consequence[Vector[SemanticChunk]] =
    explainEntity(entitytype, id, limit)
}

trait VectorDbProvider {
  def name: String

  def status(detail: Option[String]): ProviderStatus

  def registerSource(source: SemanticSource): Consequence[String]

  def indexDocument(
    sourceid: String,
    documentid: Option[String],
    title: Option[String],
    uri: Option[String],
    content: Option[String],
    chunksize: Option[Int],
    overlap: Option[Int],
    metadata: Option[String]
  ): Consequence[IndexDocumentResult]

  private[semanticintegration] def indexDocument(
    sourceid: String,
    documentid: Option[String],
    title: Option[String],
    uri: Option[String],
    content: Option[String],
    indexing: SemanticIndexingParameters,
    metadata: Option[String]
  ): Consequence[IndexDocumentResult] =
    content.fold(Consequence.success(()))(indexing.validateContent).flatMap { _ =>
      indexDocument(
        sourceid,
        documentid,
        title,
        uri,
        content,
        Some(indexing.chunkSize),
        Some(indexing.overlap),
        metadata
      ).flatMap { result =>
        indexing.validateChunkCount(result.chunkCount).map(_ => result)
      }
    }

  private[semanticintegration] def indexDocument(
    sourceid: String,
    documentid: Option[String],
    title: Option[String],
    uri: Option[String],
    content: Option[String],
    indexing: SemanticIndexingParameters,
    providercapacity: SemanticProviderCapacityParameters,
    metadata: Option[String]
  ): Consequence[IndexDocumentResult] =
    Consequence.operationInvalid(
      s"Vector provider $name does not implement aggregate index capacity"
    )

  def replaceDataset(dataset: VectorDataset): Consequence[ProviderMutationResult]

  private[semanticintegration] def replaceDataset(
    dataset: VectorDataset,
    indexing: SemanticIndexingParameters
  ): Consequence[ProviderMutationResult] =
    _validate_vector_documents(dataset, indexing).flatMap(_ => replaceDataset(dataset))

  private[semanticintegration] def replaceDataset(
    dataset: VectorDataset,
    indexing: SemanticIndexingParameters,
    providercapacity: SemanticProviderCapacityParameters
  ): Consequence[ProviderMutationResult] =
    Consequence.operationInvalid(
      s"Vector provider $name does not implement aggregate dataset capacity"
    )

  def removeDataset(datasetid: String): Consequence[ProviderMutationResult]

  def inspectDataset(datasetid: String): Consequence[ProviderDatasetInventory] =
    Consequence.operationInvalid(
      s"Vector provider $name does not implement dataset inspection"
    )

  def search(
    text: String,
    sourceid: Option[String],
    limit: Option[Int]
  ): Consequence[Vector[SemanticChunk]]

  def rebuild(
    sourceid: Option[String],
    chunksize: Option[Int],
    overlap: Option[Int]
  ): JobResult

  private[semanticintegration] def status(
    invocation: ProviderInvocation,
    detail: Option[String]
  ): ProviderStatus =
    status(detail)

  private[semanticintegration] def registerSource(
    invocation: ProviderInvocation,
    source: SemanticSource
  ): Consequence[String] =
    registerSource(source)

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
    indexDocument(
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
    indexing: SemanticIndexingParameters,
    providercapacity: SemanticProviderCapacityParameters,
    metadata: Option[String]
  ): Consequence[IndexDocumentResult] =
    indexDocument(
      sourceid,
      documentid,
      title,
      uri,
      content,
      indexing,
      providercapacity,
      metadata
    )

  private[semanticintegration] def indexDocument(
    invocation: ProviderInvocation,
    sourceid: String,
    documentid: Option[String],
    title: Option[String],
    uri: Option[String],
    content: Option[String],
    indexing: SemanticIndexingParameters,
    metadata: Option[String]
  ): Consequence[IndexDocumentResult] =
    indexDocument(
      sourceid,
      documentid,
      title,
      uri,
      content,
      indexing,
      metadata
    )

  private[semanticintegration] def replaceDataset(
    invocation: ProviderInvocation,
    dataset: VectorDataset
  ): Consequence[ProviderMutationResult] =
    replaceDataset(dataset)

  private[semanticintegration] def replaceDataset(
    invocation: ProviderInvocation,
    dataset: VectorDataset,
    indexing: SemanticIndexingParameters
  ): Consequence[ProviderMutationResult] =
    replaceDataset(dataset, indexing)

  private[semanticintegration] def replaceDataset(
    invocation: ProviderInvocation,
    dataset: VectorDataset,
    indexing: SemanticIndexingParameters,
    providercapacity: SemanticProviderCapacityParameters
  ): Consequence[ProviderMutationResult] =
    replaceDataset(dataset, indexing, providercapacity)

  private[semanticintegration] def removeDataset(
    invocation: ProviderInvocation,
    datasetid: String
  ): Consequence[ProviderMutationResult] =
    removeDataset(datasetid)

  private[semanticintegration] def inspectDataset(
    invocation: ProviderInvocation,
    datasetid: String
  ): Consequence[ProviderDatasetInventory] =
    inspectDataset(datasetid)

  private[semanticintegration] def search(
    invocation: ProviderInvocation,
    text: String,
    sourceid: Option[String],
    limit: Option[Int]
  ): Consequence[Vector[SemanticChunk]] =
    search(text, sourceid, limit)

  private[semanticintegration] def rebuild(
    invocation: ProviderInvocation,
    sourceid: Option[String],
    chunksize: Option[Int],
    overlap: Option[Int]
  ): JobResult =
    rebuild(sourceid, chunksize, overlap)

  private[semanticintegration] def rebuild(
    sourceid: Option[String],
    indexing: SemanticIndexingParameters,
    providercapacity: SemanticProviderCapacityParameters
  ): JobResult =
    JobResult("semantic-index-not-started", "invalid", 0)

  private[semanticintegration] def rebuild(
    sourceid: Option[String],
    indexing: SemanticIndexingParameters,
    providercapacity: SemanticProviderCapacityParameters,
    rebuildexecution: SemanticRebuildExecutionParameters
  ): JobResult =
    JobResult("semantic-index-not-started", "invalid", 0)

  private[semanticintegration] def rebuild(
    invocation: ProviderInvocation,
    sourceid: Option[String],
    indexing: SemanticIndexingParameters,
    providercapacity: SemanticProviderCapacityParameters
  ): JobResult =
    rebuild(sourceid, indexing, providercapacity)

  private[semanticintegration] def rebuild(
    invocation: ProviderInvocation,
    sourceid: Option[String],
    indexing: SemanticIndexingParameters,
    providercapacity: SemanticProviderCapacityParameters,
    rebuildexecution: SemanticRebuildExecutionParameters
  ): JobResult =
    rebuild(sourceid, indexing, providercapacity, rebuildexecution)

  def getRebuildStatus(jobid: String): JobResult =
    JobResult(jobid, "unsupported", 0)

  private[semanticintegration] def getRebuildStatus(
    invocation: ProviderInvocation,
    jobid: String
  ): JobResult =
    getRebuildStatus(jobid)

  def cancelRebuild(jobid: String): JobResult =
    JobResult(jobid, "unsupported", 0)

  private[semanticintegration] def cancelRebuild(
    invocation: ProviderInvocation,
    jobid: String
  ): JobResult =
    cancelRebuild(jobid)

  def retryRebuild(jobid: String): JobResult =
    JobResult(jobid, "unsupported", 0)

  private[semanticintegration] def retryRebuild(
    invocation: ProviderInvocation,
    jobid: String
  ): JobResult =
    retryRebuild(jobid)

  private def _validate_vector_documents(
    dataset: VectorDataset,
    indexing: SemanticIndexingParameters
  ): Consequence[Unit] =
    dataset.documents.foldLeft(Consequence.success(())) { (z, document) =>
      z.flatMap(_ => indexing.validateContent(document.content))
    }

}
