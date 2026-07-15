package org.simplemodeling.textus.semanticintegration.runtime.spi

import org.goldenport.Consequence
import org.simplemodeling.textus.semanticintegration.runtime.JobResult

/*
 * @since   Jul. 16, 2026
 * @version Jul. 16, 2026
 * @author  ASAMI, Tomoharu
 */
final case class SemanticRebuildExecutionParameters(
  batchSize: Int,
  maximumConcurrentJobs: Int
)

final class SemanticRebuildExecutionPolicy private (
  val batchSize: Int,
  val maximumConcurrentJobs: Int
) {
  def parameters: SemanticRebuildExecutionParameters =
    SemanticRebuildExecutionParameters(batchSize, maximumConcurrentJobs)
}

object SemanticRebuildExecutionPolicy {
  val ABSOLUTE_MAXIMUM_BATCH_SIZE = 10000
  val ABSOLUTE_MAXIMUM_CONCURRENT_JOBS = 16

  val default: SemanticRebuildExecutionPolicy =
    new SemanticRebuildExecutionPolicy(
      batchSize = 500,
      maximumConcurrentJobs = 1
    )

  def create(
    batchSize: Int,
    maximumConcurrentJobs: Int
  ): Consequence[SemanticRebuildExecutionPolicy] = {
    val errors = Vector(
      _bounded("batchSize", batchSize, ABSOLUTE_MAXIMUM_BATCH_SIZE),
      _bounded(
        "maximumConcurrentJobs",
        maximumConcurrentJobs,
        ABSOLUTE_MAXIMUM_CONCURRENT_JOBS
      )
    ).flatten
    if (errors.isEmpty)
      Consequence.success(new SemanticRebuildExecutionPolicy(
        batchSize,
        maximumConcurrentJobs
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

private[semanticintegration] final class SemanticRebuildExecutionGate {
  private var _active_jobs = 0

  def execute(
    jobid: => String,
    parameters: SemanticRebuildExecutionParameters
  )(work: => JobResult): JobResult = {
    val admitted = synchronized {
      if (_active_jobs >= parameters.maximumConcurrentJobs)
        false
      else {
        _active_jobs += 1
        true
      }
    }
    if (!admitted)
      JobResult(jobid, "busy", 0)
    else
      try {
        work
      } finally {
        synchronized {
          _active_jobs -= 1
        }
      }
  }
}
