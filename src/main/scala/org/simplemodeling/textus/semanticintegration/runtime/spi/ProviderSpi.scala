package org.simplemodeling.textus.semanticintegration.runtime.spi

import org.goldenport.Consequence
import org.simplemodeling.textus.semanticintegration.runtime.{
  IndexDocumentResult,
  JobResult,
  SemanticChunk,
  SemanticSource
}

/*
 * @since   May. 15, 2026
 * @version May. 20, 2026
 * @author  ASAMI, Tomoharu
 */
final case class ProviderStatus(
  name: String,
  kind: String,
  readiness: String,
  detail: Option[String] = None,
  error: Option[String] = None
) {
  def isReady: Boolean =
    readiness == ProviderStatus.READY

  def summary: String = {
    val base = s"$kind=$name:$readiness"
    val withdetail = detail.fold(base)(x => s"$base $x")
    error.fold(withdetail)(x => s"$withdetail error=$x")
  }
}

object ProviderStatus {
  val READY = "ready"
  val DEGRADED = "degraded"
  val UNAVAILABLE = "unavailable"
}

final case class RdfConcept(
  id: String,
  label: String,
  description: Option[String],
  entityType: Option[String],
  metadata: Option[String]
)

trait RdfDbProvider {
  def name: String

  def status(detail: Option[String]): ProviderStatus

  def publishConcept(concept: RdfConcept): Consequence[String]

  def searchConcepts(
    text: String,
    limit: Int
  ): Consequence[Vector[RdfConcept]]

  def explainEntity(
    entitytype: String,
    id: String,
    limit: Int
  ): Consequence[Vector[SemanticChunk]]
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
}
