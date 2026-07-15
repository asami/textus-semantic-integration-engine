package org.simplemodeling.textus.semanticintegration.runtime.spi

import org.goldenport.Consequence

/*
 * @since   Jul. 16, 2026
 * @version Jul. 16, 2026
 * @author  ASAMI, Tomoharu
 */
final case class SemanticEmbeddingParameters(
  protocolVersion: String,
  model: String,
  dimensions: Int,
  requestBatchSize: Int,
  timeoutSeconds: Int
)

final class SemanticEmbeddingPolicy private (
  val protocolVersion: String,
  val model: String,
  val dimensions: Int,
  val requestBatchSize: Int,
  val timeoutSeconds: Int
) {
  def parameters: SemanticEmbeddingParameters =
    SemanticEmbeddingParameters(
      protocolVersion,
      model,
      dimensions,
      requestBatchSize,
      timeoutSeconds
    )
}

object SemanticEmbeddingPolicy {
  val SUPPORTED_PROTOCOL_VERSION = "textus.sie.embedding.v1"
  val ABSOLUTE_MAXIMUM_MODEL_LENGTH = 256
  val ABSOLUTE_MAXIMUM_DIMENSIONS = 65536
  val ABSOLUTE_MAXIMUM_REQUEST_BATCH_SIZE = 2048
  val ABSOLUTE_MAXIMUM_TIMEOUT_SECONDS = 300

  val default: SemanticEmbeddingPolicy =
    new SemanticEmbeddingPolicy(
      protocolVersion = SUPPORTED_PROTOCOL_VERSION,
      model = "deterministic-sha256-v1",
      dimensions = 128,
      requestBatchSize = 128,
      timeoutSeconds = 30
    )

  def create(
    protocolVersion: String,
    model: String,
    dimensions: Int,
    requestBatchSize: Int,
    timeoutSeconds: Int
  ): Consequence[SemanticEmbeddingPolicy] = {
    val normalizedprotocol = protocolVersion.trim
    val normalizedmodel = model.trim
    val errors = Vector(
      Option.when(normalizedprotocol != SUPPORTED_PROTOCOL_VERSION)(
        s"protocolVersion must be $SUPPORTED_PROTOCOL_VERSION"
      ),
      Option.when(
        normalizedmodel.isEmpty ||
          normalizedmodel.length > ABSOLUTE_MAXIMUM_MODEL_LENGTH ||
          normalizedmodel.exists(_.isControl)
      )("model must be a non-empty bounded identifier without control characters"),
      _bounded("dimensions", dimensions, ABSOLUTE_MAXIMUM_DIMENSIONS),
      _bounded(
        "requestBatchSize",
        requestBatchSize,
        ABSOLUTE_MAXIMUM_REQUEST_BATCH_SIZE
      ),
      _bounded("timeoutSeconds", timeoutSeconds, ABSOLUTE_MAXIMUM_TIMEOUT_SECONDS)
    ).flatten
    if (errors.isEmpty)
      Consequence.success(new SemanticEmbeddingPolicy(
        normalizedprotocol,
        normalizedmodel,
        dimensions,
        requestBatchSize,
        timeoutSeconds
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
