package org.simplemodeling.textus.semanticintegration

import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicBoolean
import scala.concurrent.{Await, Future}
import scala.concurrent.duration.*
import scala.concurrent.ExecutionContext.Implicits.global

import org.scalatest.GivenWhenThen
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import org.simplemodeling.textus.semanticintegration.runtime.{
  SemanticIntegrationRuntime,
  SemanticSource
}
import org.simplemodeling.textus.semanticintegration.runtime.spi.{
  InMemoryRdfDbProvider,
  InMemoryVectorDbProvider
}

/*
 * @since   Jul. 16, 2026
 * @version Jul. 16, 2026
 * @author  ASAMI, Tomoharu
 */
final class SemanticRebuildJobLifecycleSpec
  extends AnyWordSpec
  with Matchers
  with GivenWhenThen {

  "In-memory rebuild job lifecycle" should {
    "support observation, cooperative cancellation, and retry recovery" in {
      Given("a rebuild whose first batch is held before provider mutation")
      val firstbatch = new AtomicBoolean(true)
      val entered = new CountDownLatch(1)
      val release = new CountDownLatch(1)
      val provider = new InMemoryVectorDbProvider(() => {
        if (firstbatch.compareAndSet(true, false)) {
          entered.countDown()
          val _ = release.await(5, java.util.concurrent.TimeUnit.SECONDS)
        }
      })
      val runtime = new SemanticIntegrationRuntime(
        new InMemoryRdfDbProvider(),
        provider
      )
      runtime.registerSource(SemanticSource(
        "cancel-source",
        None,
        None,
        "cancel-safe content",
        Some("text/plain"),
        None
      )).TAKE

      When("the active job is observed and cancellation is requested")
      val rebuild = Future(runtime.rebuild(None, Some(80), Some(0)))
      entered.await(5, java.util.concurrent.TimeUnit.SECONDS) shouldBe true
      val running = runtime.getRebuildStatus("semantic-index-legacy-1")
      val cancelling = runtime.cancelRebuild("semantic-index-legacy-1")
      release.countDown()
      val cancelled = Await.result(rebuild, 5.seconds)

      Then("the job reaches cancelled without publishing rebuilt chunks")
      running.status shouldBe "running"
      cancelling.status shouldBe "cancelling"
      cancelled.status shouldBe "cancelled"
      cancelled.processedCount shouldBe 0
      runtime.getRebuildStatus(cancelled.jobId).status shouldBe "cancelled"
      provider.search("cancel-safe", None, Some(10)).TAKE shouldBe empty

      When("the cancelled job is retried from its recorded configuration")
      val retried = runtime.retryRebuild(cancelled.jobId)

      Then("a distinct attempt completes and becomes observable")
      retried.jobId should not be cancelled.jobId
      retried.status shouldBe "rebuilt"
      runtime.getRebuildStatus(retried.jobId) shouldBe retried
      provider.search("cancel-safe", None, Some(10)).TAKE should not be empty

      And("unknown jobs remain explicit no-match lifecycle states")
      runtime.getRebuildStatus("missing-job").status shouldBe "not-found"
      runtime.cancelRebuild("missing-job").status shouldBe "not-found"
      runtime.retryRebuild("missing-job").status shouldBe "not-found"
    }
  }
}
