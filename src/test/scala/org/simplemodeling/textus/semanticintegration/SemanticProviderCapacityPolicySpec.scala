package org.simplemodeling.textus.semanticintegration

import org.scalatest.GivenWhenThen
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import org.simplemodeling.textus.semanticintegration.runtime.spi.SemanticProviderCapacityPolicy

/*
 * @since   Jul. 16, 2026
 * @version Jul. 16, 2026
 * @author  ASAMI, Tomoharu
 */
final class SemanticProviderCapacityPolicySpec
  extends AnyWordSpec
  with Matchers
  with GivenWhenThen {

  "Semantic provider capacity policy" should {
    "bound aggregate Vector state" which {
      "accepts exact dataset and provider maxima" in {
        Given("a provider capacity policy with nested dataset bounds")
        val parameters = SemanticProviderCapacityPolicy.create(2, 10, 3, 20).TAKE.parameters

        When("dataset and provider state reaches each exact maximum")
        val dataset = parameters.validateDataset(2, 10)
        val provider = parameters.validateProvider(3, 20)

        Then("both aggregate states remain admissible")
        dataset.isSuccess shouldBe true
        provider.isSuccess shouldBe true
      }

      "rejects dataset and provider excess independently" in {
        Given("the same bounded provider capacity")
        val parameters = SemanticProviderCapacityPolicy.create(2, 10, 3, 20).TAKE.parameters

        Then("document and chunk excess cannot be admitted")
        parameters.validateDataset(3, 10).isSuccess shouldBe false
        parameters.validateDataset(2, 11).isSuccess shouldBe false
        parameters.validateProvider(4, 20).isSuccess shouldBe false
        parameters.validateProvider(3, 21).isSuccess shouldBe false
      }

      "rejects invalid nesting and absolute maxima" in {
        Given("dataset limits above provider limits and an excessive provider maximum")
        val invalidnesting = SemanticProviderCapacityPolicy.create(4, 21, 3, 20)
        val excessive = SemanticProviderCapacityPolicy.create(2, 10, 3, 100000001)

        Then("neither policy becomes executable")
        invalidnesting.isSuccess shouldBe false
        excessive.isSuccess shouldBe false
      }
    }
  }
}
