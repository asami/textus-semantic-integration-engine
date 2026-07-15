package org.simplemodeling.textus.semanticintegration

import io.circe.Json
import io.circe.parser.parse

/*
 * @since   Jul. 16, 2026
 * @version Jul. 16, 2026
 * @author  ASAMI, Tomoharu
 */
private[semanticintegration] object EmbeddingSpecSupport {
  def compatibleResponse(
    body: String,
    protocolversion: String = "textus.sie.embedding.v1",
    model: String = "deterministic-sha256-v1",
    dimensions: Int = 128,
    requestbatchsize: Int = 128,
    timeoutseconds: Int = 30
  ): String = {
    val source = parse(body).fold(throw _, identity)
    source.deepMerge(Json.obj(
      "embedding" -> Json.obj(
        "protocolVersion" -> Json.fromString(protocolversion),
        "model" -> Json.fromString(model),
        "dimensions" -> Json.fromInt(dimensions),
        "requestBatchSize" -> Json.fromInt(requestbatchsize),
        "timeoutSeconds" -> Json.fromInt(timeoutseconds)
      )
    )).noSpaces
  }

  def compatibleHeartbeat(
    protocolversion: String = "textus.sie.embedding.v1",
    model: String = "deterministic-sha256-v1",
    dimensions: Int = 128,
    maximumbatchsize: Int = 128,
    maximumtimeoutseconds: Int = 30
  ): String =
    Json.obj(
      "status" -> Json.fromString("ok"),
      "embedding" -> Json.obj(
        "protocolVersion" -> Json.fromString(protocolversion),
        "model" -> Json.fromString(model),
        "dimensions" -> Json.fromInt(dimensions),
        "maximumBatchSize" -> Json.fromInt(maximumbatchsize),
        "maximumTimeoutSeconds" -> Json.fromInt(maximumtimeoutseconds)
      )
    ).noSpaces
}
