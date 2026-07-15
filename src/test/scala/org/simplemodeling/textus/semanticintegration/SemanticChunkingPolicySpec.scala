package org.simplemodeling.textus.semanticintegration

import org.scalatest.GivenWhenThen
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import org.simplemodeling.textus.semanticintegration.runtime.spi.SemanticChunkingPolicy

/*
 * @since   Jul. 16, 2026
 * @version Jul. 16, 2026
 * @author  ASAMI, Tomoharu
 */
final class SemanticChunkingPolicySpec
  extends AnyWordSpec
  with Matchers
  with GivenWhenThen {

  "Semantic chunking policy" should {
    "bound index and rebuild parameters" which {
      "resolves fixed defaults and a valid explicit request" in {
        Given("a policy with bounded chunk size and overlap")
        val policy = SemanticChunkingPolicy.create(
          defaultChunkSize = 400,
          defaultOverlap = 40,
          maximumChunkSize = 1000,
          maximumOverlap = 200
        ).TAKE

        When("default and explicit parameters are resolved")
        val defaults = policy.resolve(None, None).TAKE
        val explicit = policy.resolve(Some(900), Some(199)).TAKE

        Then("both parameter sets remain inside the configured boundary")
        defaults.chunkSize shouldBe 400
        defaults.overlap shouldBe 40
        explicit.chunkSize shouldBe 900
        explicit.overlap shouldBe 199
      }

      "rejects undersized oversized and non-progressing requests" in {
        Given("the default chunking policy")
        val policy = SemanticChunkingPolicy.default

        When("requests violate size and overlap boundaries")
        val undersized = policy.resolve(Some(79), Some(0))
        val oversized = policy.resolve(Some(8193), Some(100))
        val nonprogressing = policy.resolve(Some(100), Some(100))

        Then("none of the invalid requests reaches provider work")
        undersized.isSuccess shouldBe false
        oversized.isSuccess shouldBe false
        nonprogressing.isSuccess shouldBe false
      }

      "rejects an invalid configurable policy" in {
        Given("a default overlap and maximum overlap incompatible with chunk size")
        val policy = SemanticChunkingPolicy.create(
          defaultChunkSize = 800,
          defaultOverlap = 800,
          maximumChunkSize = 1000,
          maximumOverlap = 1000
        )

        Then("configuration fails before runtime construction")
        policy.isSuccess shouldBe false
      }
    }
  }
}
