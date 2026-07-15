package org.simplemodeling.textus.semanticintegration.runtime.spi

import org.goldenport.Consequence

/*
 * @since   Jul. 16, 2026
 * @version Jul. 16, 2026
 * @author  ASAMI, Tomoharu
 */
final case class SemanticChunkingParameters(
  chunkSize: Int,
  overlap: Int
)

final class SemanticChunkingPolicy private (
  val defaultChunkSize: Int,
  val defaultOverlap: Int,
  val maximumChunkSize: Int,
  val maximumOverlap: Int
) {
  def resolve(
    requestedChunkSize: Option[Int],
    requestedOverlap: Option[Int]
  ): Consequence[SemanticChunkingParameters] = {
    val chunksize = requestedChunkSize.getOrElse(defaultChunkSize)
    val overlap = requestedOverlap.getOrElse(defaultOverlap)
    val errors = SemanticChunkingPolicy.validationErrors(
      chunksize,
      overlap,
      maximumChunkSize,
      maximumOverlap
    )
    if (errors.isEmpty)
      Consequence.success(SemanticChunkingParameters(chunksize, overlap))
    else
      Consequence.operationInvalid(errors.mkString("; "))
  }
}

object SemanticChunkingPolicy {
  val MIN_CHUNK_SIZE = 80
  val ABSOLUTE_MAX_CHUNK_SIZE = 32768
  val ABSOLUTE_MAX_OVERLAP = 8192

  val default: SemanticChunkingPolicy =
    _create(
      defaultchunksize = 800,
      defaultoverlap = 100,
      maximumchunksize = 8192,
      maximumoverlap = 2048
    )

  def create(
    defaultChunkSize: Int,
    defaultOverlap: Int,
    maximumChunkSize: Int,
    maximumOverlap: Int
  ): Consequence[SemanticChunkingPolicy] = {
    val errors = validationErrors(
      defaultChunkSize,
      defaultOverlap,
      maximumChunkSize,
      maximumOverlap
    ) ++ Vector(
      Option.when(maximumChunkSize < MIN_CHUNK_SIZE ||
        maximumChunkSize > ABSOLUTE_MAX_CHUNK_SIZE)(
        s"maximumChunkSize must be between $MIN_CHUNK_SIZE and $ABSOLUTE_MAX_CHUNK_SIZE: $maximumChunkSize"
      ),
      Option.when(maximumOverlap < 0 || maximumOverlap > ABSOLUTE_MAX_OVERLAP)(
        s"maximumOverlap must be between 0 and $ABSOLUTE_MAX_OVERLAP: $maximumOverlap"
      ),
      Option.when(maximumOverlap >= maximumChunkSize)(
        "maximumOverlap must be less than maximumChunkSize"
      )
    ).flatten

    if (errors.isEmpty)
      Consequence.success(_create(
        defaultChunkSize,
        defaultOverlap,
        maximumChunkSize,
        maximumOverlap
      ))
    else
      Consequence.configurationInvalid(errors.distinct.mkString("; "))
  }

  private[semanticintegration] def validationErrors(
    chunksize: Int,
    overlap: Int,
    maximumchunksize: Int,
    maximumoverlap: Int
  ): Vector[String] =
    Vector(
      Option.when(chunksize < MIN_CHUNK_SIZE || chunksize > maximumchunksize)(
        s"chunkSize must be between $MIN_CHUNK_SIZE and $maximumchunksize: $chunksize"
      ),
      Option.when(overlap < 0 || overlap > maximumoverlap)(
        s"overlap must be between 0 and $maximumoverlap: $overlap"
      ),
      Option.when(overlap >= chunksize)(
        "overlap must be less than chunkSize"
      )
    ).flatten

  private def _create(
    defaultchunksize: Int,
    defaultoverlap: Int,
    maximumchunksize: Int,
    maximumoverlap: Int
  ): SemanticChunkingPolicy =
    new SemanticChunkingPolicy(
      defaultchunksize,
      defaultoverlap,
      maximumchunksize,
      maximumoverlap
    )
}
