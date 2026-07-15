package org.simplemodeling.textus.semanticintegration

import org.scalatest.GivenWhenThen
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import org.simplemodeling.textus.semanticintegration.runtime.spi.SemanticRetrievalPolicy

/*
 * @since   Jul. 16, 2026
 * @version Jul. 16, 2026
 * @author  ASAMI, Tomoharu
 */
final class SemanticRetrievalPolicySpec
  extends AnyWordSpec
  with Matchers
  with GivenWhenThen {

  "Semantic retrieval policy" should {
    "bound effective provider work" which {
      "uses the configured default and caps an oversized request" in {
        Given("a valid retrieval policy")
        val policy = SemanticRetrievalPolicy.create(
          defaultLimit = 4,
          maximumLimit = 12
        ).TAKE

        When("an omitted and an oversized limit are resolved")
        val omitted = policy.effectiveLimit(None)
        val oversized = policy.effectiveLimit(Some(40))

        Then("the default and maximum bound the effective limits")
        omitted shouldBe 4
        oversized shouldBe 12
      }

      "preserves zero-result behavior for a negative request" in {
        Given("the default retrieval policy")
        val policy = SemanticRetrievalPolicy.default

        When("a negative limit is resolved")
        val effective = policy.effectiveLimit(Some(-1))

        Then("the request remains a bounded zero-result query")
        effective shouldBe 0
      }

      "rejects an invalid default or maximum" in {
        Given("limits outside the supported policy relationship")
        val defaultabove = SemanticRetrievalPolicy.create(11, 10)
        val maximumabove = SemanticRetrievalPolicy.create(10, 1001)

        Then("both invalid policies fail before provider work")
        defaultabove.isSuccess shouldBe false
        maximumabove.isSuccess shouldBe false
      }
    }
  }
}
