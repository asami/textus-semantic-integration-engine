package org.simplemodeling.textus.semanticintegration

import org.scalatest.GivenWhenThen
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import org.simplemodeling.textus.semanticintegration.runtime.spi.SemanticEmbeddingPolicy

/*
 * @since   Jul. 16, 2026
 * @version Jul. 16, 2026
 * @author  ASAMI, Tomoharu
 */
final class SemanticEmbeddingPolicySpec
  extends AnyWordSpec
  with Matchers
  with GivenWhenThen {

  "Semantic embedding policy" should {
    "bound adapter compatibility and execution" which {
      "accepts the supported protocol and exact absolute maxima" in {
        Given("a supported model at every absolute execution boundary")
        val policy = SemanticEmbeddingPolicy.create(
          SemanticEmbeddingPolicy.SUPPORTED_PROTOCOL_VERSION,
          "provider/model-v1",
          SemanticEmbeddingPolicy.ABSOLUTE_MAXIMUM_DIMENSIONS,
          SemanticEmbeddingPolicy.ABSOLUTE_MAXIMUM_REQUEST_BATCH_SIZE,
          SemanticEmbeddingPolicy.ABSOLUTE_MAXIMUM_TIMEOUT_SECONDS
        ).TAKE

        Then("the complete compatibility contract is executable")
        policy.protocolVersion shouldBe "textus.sie.embedding.v1"
        policy.model shouldBe "provider/model-v1"
        policy.dimensions shouldBe 65536
        policy.requestBatchSize shouldBe 2048
        policy.timeoutSeconds shouldBe 300
      }

      "rejects incompatible identity and unbounded execution values" in {
        Given("unsupported protocol, model, dimensions, batch, and timeout values")
        val invalid = Vector(
          SemanticEmbeddingPolicy.create("textus.sie.embedding.v2", "model", 128, 32, 10),
          SemanticEmbeddingPolicy.create("textus.sie.embedding.v1", "", 128, 32, 10),
          SemanticEmbeddingPolicy.create("textus.sie.embedding.v1", "model", 0, 32, 10),
          SemanticEmbeddingPolicy.create("textus.sie.embedding.v1", "model", 128, 2049, 10),
          SemanticEmbeddingPolicy.create("textus.sie.embedding.v1", "model", 128, 32, 301)
        )

        Then("none of the invalid contracts can reach provider work")
        all(invalid.map(_.isSuccess)) shouldBe false
      }
    }
  }
}
