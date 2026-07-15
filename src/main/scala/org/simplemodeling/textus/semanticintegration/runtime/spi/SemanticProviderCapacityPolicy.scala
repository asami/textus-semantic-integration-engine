package org.simplemodeling.textus.semanticintegration.runtime.spi

import org.goldenport.Consequence

/*
 * @since   Jul. 16, 2026
 * @version Jul. 16, 2026
 * @author  ASAMI, Tomoharu
 */
final case class SemanticProviderCapacityParameters(
  maximumDocumentsPerDataset: Int,
  maximumChunksPerDataset: Int,
  maximumProviderDocuments: Int,
  maximumProviderChunks: Int
) {
  def validateDataset(documentcount: Int, chunkcount: Int): Consequence[Unit] =
    _validate(
      Vector(
        Option.when(documentcount < 0 || documentcount > maximumDocumentsPerDataset)(
          s"dataset document count must be between 0 and $maximumDocumentsPerDataset: $documentcount"
        ),
        Option.when(chunkcount < 0 || chunkcount > maximumChunksPerDataset)(
          s"dataset chunk count must be between 0 and $maximumChunksPerDataset: $chunkcount"
        )
      ).flatten
    )

  def validateProvider(documentcount: Int, chunkcount: Int): Consequence[Unit] =
    _validate(
      Vector(
        Option.when(documentcount < 0 || documentcount > maximumProviderDocuments)(
          s"provider document count must be between 0 and $maximumProviderDocuments: $documentcount"
        ),
        Option.when(chunkcount < 0 || chunkcount > maximumProviderChunks)(
          s"provider chunk count must be between 0 and $maximumProviderChunks: $chunkcount"
        )
      ).flatten
    )

  private def _validate(errors: Vector[String]): Consequence[Unit] =
    if (errors.isEmpty)
      Consequence.success(())
    else
      Consequence.operationInvalid(errors.mkString("; "))
}

final class SemanticProviderCapacityPolicy private (
  val maximumDocumentsPerDataset: Int,
  val maximumChunksPerDataset: Int,
  val maximumProviderDocuments: Int,
  val maximumProviderChunks: Int
) {
  def parameters: SemanticProviderCapacityParameters =
    SemanticProviderCapacityParameters(
      maximumDocumentsPerDataset,
      maximumChunksPerDataset,
      maximumProviderDocuments,
      maximumProviderChunks
    )
}

object SemanticProviderCapacityPolicy {
  val ABSOLUTE_MAXIMUM_DOCUMENTS_PER_DATASET = 1000000
  val ABSOLUTE_MAXIMUM_CHUNKS_PER_DATASET = 10000000
  val ABSOLUTE_MAXIMUM_PROVIDER_DOCUMENTS = 10000000
  val ABSOLUTE_MAXIMUM_PROVIDER_CHUNKS = 100000000

  val default: SemanticProviderCapacityPolicy =
    new SemanticProviderCapacityPolicy(
      maximumDocumentsPerDataset = 10000,
      maximumChunksPerDataset = 100000,
      maximumProviderDocuments = 100000,
      maximumProviderChunks = 1000000
    )

  def create(
    maximumDocumentsPerDataset: Int,
    maximumChunksPerDataset: Int,
    maximumProviderDocuments: Int,
    maximumProviderChunks: Int
  ): Consequence[SemanticProviderCapacityPolicy] = {
    val errors = Vector(
      _bounded(
        "maximumDocumentsPerDataset",
        maximumDocumentsPerDataset,
        ABSOLUTE_MAXIMUM_DOCUMENTS_PER_DATASET
      ),
      _bounded(
        "maximumChunksPerDataset",
        maximumChunksPerDataset,
        ABSOLUTE_MAXIMUM_CHUNKS_PER_DATASET
      ),
      _bounded(
        "maximumProviderDocuments",
        maximumProviderDocuments,
        ABSOLUTE_MAXIMUM_PROVIDER_DOCUMENTS
      ),
      _bounded(
        "maximumProviderChunks",
        maximumProviderChunks,
        ABSOLUTE_MAXIMUM_PROVIDER_CHUNKS
      ),
      Option.when(maximumDocumentsPerDataset > maximumProviderDocuments)(
        "maximumDocumentsPerDataset must be less than or equal to maximumProviderDocuments"
      ),
      Option.when(maximumChunksPerDataset > maximumProviderChunks)(
        "maximumChunksPerDataset must be less than or equal to maximumProviderChunks"
      )
    ).flatten
    if (errors.isEmpty)
      Consequence.success(new SemanticProviderCapacityPolicy(
        maximumDocumentsPerDataset,
        maximumChunksPerDataset,
        maximumProviderDocuments,
        maximumProviderChunks
      ))
    else
      Consequence.configurationInvalid(errors.mkString("; "))
  }

  private def _bounded(
    name: String,
    value: Int,
    maximum: Int
  ): Option[String] =
    Option.when(value < 1 || value > maximum)(
      s"$name must be between 1 and $maximum: $value"
    )
}
