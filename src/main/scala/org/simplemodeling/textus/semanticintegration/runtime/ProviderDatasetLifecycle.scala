package org.simplemodeling.textus.semanticintegration.runtime

import org.goldenport.Consequence
import org.simplemodeling.textus.semanticintegration.runtime.spi.{
  ProviderMutationResult,
  RdfDataset,
  VectorDataset
}

/*
 * @since   Jul. 15, 2026
 * @version Jul. 16, 2026
 * @author  ASAMI, Tomoharu
 */
final case class ProviderDatasetLifecycleResult(
  datasetId: String,
  rdf: ProviderMutationResult,
  vector: ProviderMutationResult,
  state: String,
  failedProviders: Vector[String]
) {
  def isComplete: Boolean =
    state == ProviderDatasetLifecycle.COMPLETE
}

object ProviderDatasetLifecycle {
  val COMPLETE = "complete"
  val DEGRADED = "degraded"

  private val _failure_statuses =
    Set("failed", "degraded", "unavailable")

  def replace(
    runtime: SemanticIntegrationRuntime,
    rdfdataset: RdfDataset,
    vectordataset: VectorDataset
  ): Consequence[ProviderDatasetLifecycleResult] =
    _validate_dataset_ids(rdfdataset.datasetId, vectordataset.datasetId).map { datasetid =>
      _result(
        datasetid,
        _capture(datasetid, "rdf", runtime.replaceRdfDataset(rdfdataset)),
        _capture(datasetid, "vector", runtime.replaceVectorDataset(vectordataset))
      )
    }

  def remove(
    runtime: SemanticIntegrationRuntime,
    datasetid: String
  ): Consequence[ProviderDatasetLifecycleResult] =
    if (datasetid.trim.isEmpty)
      Consequence.stateInvalid("Provider dataset ID must not be empty")
    else
      Consequence.success(_result(
        datasetid,
        _capture(datasetid, "rdf", runtime.removeRdfDataset(datasetid)),
        _capture(datasetid, "vector", runtime.removeVectorDataset(datasetid))
      ))

  private def _validate_dataset_ids(
    rdfdatasetid: String,
    vectordatasetid: String
  ): Consequence[String] =
    if (rdfdatasetid.trim.isEmpty || vectordatasetid.trim.isEmpty)
      Consequence.stateInvalid("Provider dataset ID must not be empty")
    else if (rdfdatasetid != vectordatasetid)
      Consequence.stateInvalid(
        s"RDF and Vector dataset IDs must match: rdf=$rdfdatasetid, vector=$vectordatasetid"
      )
    else
      Consequence.success(rdfdatasetid)

  private def _capture(
    datasetid: String,
    providerkind: String,
    result: Consequence[ProviderMutationResult]
  ): ProviderMutationResult =
    result match {
      case Consequence.Success(value) if value.datasetId == datasetid =>
        value
      case Consequence.Success(value) =>
        ProviderMutationResult(
          datasetid,
          "failed",
          0,
          Some(
            s"$providerkind provider returned a mismatched dataset ID: expected=$datasetid, actual=${value.datasetId}"
          )
        )
      case Consequence.Failure(conclusion) =>
        ProviderMutationResult(datasetid, "failed", 0, Some(conclusion.display))
    }

  private def _result(
    datasetid: String,
    rdf: ProviderMutationResult,
    vector: ProviderMutationResult
  ): ProviderDatasetLifecycleResult = {
    val failed = Vector(
      Option.when(!_is_success(rdf))("rdf"),
      Option.when(!_is_success(vector))("vector")
    ).flatten
    ProviderDatasetLifecycleResult(
      datasetid,
      rdf,
      vector,
      if (failed.isEmpty) COMPLETE else DEGRADED,
      failed
    )
  }

  private def _is_success(result: ProviderMutationResult): Boolean =
    result.error.isEmpty && !_failure_statuses.contains(result.status.trim.toLowerCase)
}
