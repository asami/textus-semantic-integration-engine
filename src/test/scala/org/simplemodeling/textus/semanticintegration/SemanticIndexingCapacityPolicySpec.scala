package org.simplemodeling.textus.semanticintegration

import org.scalatest.GivenWhenThen
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import org.simplemodeling.textus.semanticintegration.runtime.spi.{
  SemanticChunkingParameters,
  SemanticIndexingCapacityPolicy
}

/*
 * @since   Jul. 16, 2026
 * @version Jul. 16, 2026
 * @author  ASAMI, Tomoharu
 */
final class SemanticIndexingCapacityPolicySpec
  extends AnyWordSpec
  with Matchers
  with GivenWhenThen {

  "Semantic indexing capacity policy" should {
    "bound each indexed document" which {
      "accepts content within both document and generated-chunk maxima" in {
        Given("a capacity policy and forward-progress chunking parameters")
        val policy = SemanticIndexingCapacityPolicy.create(100, 10).TAKE
        val chunking = SemanticChunkingParameters(80, 79)

        When("a ten-character document is resolved")
        val parameters = policy.resolve(chunking, Some("0123456789")).TAKE

        Then("the exact generated chunk boundary is accepted")
        parameters.estimatedChunkCount("0123456789") shouldBe 10
        parameters.maximumDocumentCharacters shouldBe 100
        parameters.maximumChunksPerDocument shouldBe 10
      }

      "rejects document and generated-chunk excess independently" in {
        Given("a capacity policy with distinct document and chunk-count maxima")
        val policy = SemanticIndexingCapacityPolicy.create(100, 10).TAKE
        val chunking = SemanticChunkingParameters(80, 79)

        When("one input exceeds document size and another exceeds generated chunks")
        val documentexcess = policy.resolve(chunking, Some("x" * 101))
        val chunkexcess = policy.resolve(chunking, Some("x" * 11))

        Then("both requests fail before provider work")
        documentexcess.isSuccess shouldBe false
        chunkexcess.isSuccess shouldBe false
      }

      "rejects capacity configuration outside absolute bounds" in {
        Given("zero chunks and an excessive document maximum")
        val zerochunks = SemanticIndexingCapacityPolicy.create(100, 0)
        val excessivedocument = SemanticIndexingCapacityPolicy.create(16777217, 10)

        Then("neither configuration becomes executable")
        zerochunks.isSuccess shouldBe false
        excessivedocument.isSuccess shouldBe false
      }
    }
  }
}
