package org.simplemodeling.textus.semanticintegration.runtime.spi

import org.goldenport.Consequence

/*
 * @since   Jul. 16, 2026
 * @version Jul. 16, 2026
 * @author  ASAMI, Tomoharu
 */
final case class SemanticIndexingParameters(
  chunkSize: Int,
  overlap: Int,
  maximumDocumentCharacters: Int,
  maximumChunksPerDocument: Int
) {
  def validateDocument(content: String): Consequence[Unit] =
    if (content.length <= maximumDocumentCharacters)
      Consequence.success(())
    else
      Consequence.operationInvalid(
        s"document characters exceed maximum $maximumDocumentCharacters: ${content.length}"
      )

  def validateContent(content: String): Consequence[Unit] = {
    val documentcharacters = content.length
    if (documentcharacters > maximumDocumentCharacters)
      Consequence.operationInvalid(
        s"document characters exceed maximum $maximumDocumentCharacters: $documentcharacters"
      )
    else {
      val chunkcount = estimatedChunkCount(content)
      if (chunkcount <= maximumChunksPerDocument)
        Consequence.success(())
      else
        Consequence.operationInvalid(
          s"generated chunks exceed maximum $maximumChunksPerDocument: $chunkcount"
        )
    }
  }

  def validateChunkCount(chunkcount: Int): Consequence[Unit] =
    if (chunkcount >= 0 && chunkcount <= maximumChunksPerDocument)
      Consequence.success(())
    else
      Consequence.operationInvalid(
        s"provider chunk count must be between 0 and $maximumChunksPerDocument: $chunkcount"
      )

  def estimatedChunkCount(content: String): Int = {
    val length = content.replaceAll("\\s+", " ").trim.length
    if (length == 0)
      0
    else {
      val step = chunkSize - overlap
      (((length.toLong - 1L) / step.toLong) + 1L).min(Int.MaxValue.toLong).toInt
    }
  }
}

final class SemanticIndexingCapacityPolicy private (
  val maximumDocumentCharacters: Int,
  val maximumChunksPerDocument: Int
) {
  def resolve(
    chunking: SemanticChunkingParameters,
    content: Option[String]
  ): Consequence[SemanticIndexingParameters] = {
    val parameters = SemanticIndexingParameters(
      chunking.chunkSize,
      chunking.overlap,
      maximumDocumentCharacters,
      maximumChunksPerDocument
    )
    content.fold(Consequence.success(parameters)) { text =>
      parameters.validateContent(text).map(_ => parameters)
    }
  }

  def validateDocument(content: String): Consequence[Unit] =
    if (content.length <= maximumDocumentCharacters)
      Consequence.success(())
    else
      Consequence.operationInvalid(
        s"document characters exceed maximum $maximumDocumentCharacters: ${content.length}"
      )
}

object SemanticIndexingCapacityPolicy {
  val MIN_MAXIMUM_DOCUMENT_CHARACTERS = 80
  val ABSOLUTE_MAXIMUM_DOCUMENT_CHARACTERS = 16777216
  val MIN_MAXIMUM_CHUNKS_PER_DOCUMENT = 1
  val ABSOLUTE_MAXIMUM_CHUNKS_PER_DOCUMENT = 65536

  val default: SemanticIndexingCapacityPolicy =
    new SemanticIndexingCapacityPolicy(
      maximumDocumentCharacters = 1048576,
      maximumChunksPerDocument = 4096
    )

  def create(
    maximumDocumentCharacters: Int,
    maximumChunksPerDocument: Int
  ): Consequence[SemanticIndexingCapacityPolicy] = {
    val errors = Vector(
      Option.when(
        maximumDocumentCharacters < MIN_MAXIMUM_DOCUMENT_CHARACTERS ||
          maximumDocumentCharacters > ABSOLUTE_MAXIMUM_DOCUMENT_CHARACTERS
      )(
        s"maximumDocumentCharacters must be between $MIN_MAXIMUM_DOCUMENT_CHARACTERS and $ABSOLUTE_MAXIMUM_DOCUMENT_CHARACTERS: $maximumDocumentCharacters"
      ),
      Option.when(
        maximumChunksPerDocument < MIN_MAXIMUM_CHUNKS_PER_DOCUMENT ||
          maximumChunksPerDocument > ABSOLUTE_MAXIMUM_CHUNKS_PER_DOCUMENT
      )(
        s"maximumChunksPerDocument must be between $MIN_MAXIMUM_CHUNKS_PER_DOCUMENT and $ABSOLUTE_MAXIMUM_CHUNKS_PER_DOCUMENT: $maximumChunksPerDocument"
      )
    ).flatten
    if (errors.isEmpty)
      Consequence.success(new SemanticIndexingCapacityPolicy(
        maximumDocumentCharacters,
        maximumChunksPerDocument
      ))
    else
      Consequence.configurationInvalid(errors.mkString("; "))
  }
}
