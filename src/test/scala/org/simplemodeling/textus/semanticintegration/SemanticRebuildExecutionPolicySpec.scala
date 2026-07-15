package org.simplemodeling.textus.semanticintegration

import scala.concurrent.{Await, Future, Promise}
import scala.concurrent.duration.*
import scala.concurrent.ExecutionContext.Implicits.global

import org.scalatest.GivenWhenThen
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import org.simplemodeling.textus.semanticintegration.runtime.JobResult
import org.simplemodeling.textus.semanticintegration.runtime.spi.{
  SemanticRebuildExecutionGate,
  SemanticRebuildExecutionParameters,
  SemanticRebuildExecutionPolicy
}

/*
 * @since   Jul. 16, 2026
 * @version Jul. 16, 2026
 * @author  ASAMI, Tomoharu
 */
final class SemanticRebuildExecutionPolicySpec
  extends AnyWordSpec
  with Matchers
  with GivenWhenThen {

  "Semantic rebuild execution policy" should {
    "bound rebuild submission" which {
      "accepts exact defaults and absolute maxima" in {
        Given("the built-in policy and its absolute boundary")

        When("both policies are resolved")
        val default = SemanticRebuildExecutionPolicy.default.parameters
        val maximum = SemanticRebuildExecutionPolicy.create(
          SemanticRebuildExecutionPolicy.ABSOLUTE_MAXIMUM_BATCH_SIZE,
          SemanticRebuildExecutionPolicy.ABSOLUTE_MAXIMUM_CONCURRENT_JOBS
        ).TAKE.parameters

        Then("batch and concurrent job limits remain finite")
        default shouldBe SemanticRebuildExecutionParameters(500, 1)
        maximum shouldBe SemanticRebuildExecutionParameters(10000, 16)
      }

      "rejects zero and excessive values" in {
        Given("invalid batch and concurrency limits")

        When("policy construction validates them")
        val zerobatch = SemanticRebuildExecutionPolicy.create(0, 1)
        val excessivejobs = SemanticRebuildExecutionPolicy.create(1, 17)

        Then("neither policy becomes executable")
        zerobatch.isSuccess shouldBe false
        excessivejobs.isSuccess shouldBe false
      }

      "rejects a concurrent submit and admits work after completion" in {
        Given("a one-job gate whose first rebuild remains active")
        val gate = new SemanticRebuildExecutionGate()
        val parameters = SemanticRebuildExecutionParameters(1, 1)
        val entered = Promise[Unit]()
        val release = Promise[Unit]()
        val first = Future {
          gate.execute("job-1", parameters) {
            entered.success(())
            Await.result(release.future, 5.seconds)
            JobResult("job-1", "rebuilt", 1)
          }
        }
        Await.result(entered.future, 5.seconds)

        When("another submit arrives before the active rebuild completes")
        val concurrent = gate.execute("job-2", parameters) {
          JobResult("job-2", "rebuilt", 1)
        }

        Then("the concurrent submit fails fast without running its work")
        concurrent shouldBe JobResult("job-2", "busy", 0)

        When("the active rebuild completes and a later submit arrives")
        release.success(())
        Await.result(first, 5.seconds) shouldBe JobResult("job-1", "rebuilt", 1)
        val recovered = gate.execute("job-3", parameters) {
          JobResult("job-3", "rebuilt", 1)
        }

        Then("admission capacity is released for recovery")
        recovered shouldBe JobResult("job-3", "rebuilt", 1)
      }
    }
  }
}
