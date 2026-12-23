package org.simplemodeling.textus.semanticintegration.runtime

import org.goldenport.Consequence
import org.simplemodeling.textus.semanticintegration.runtime.spi.{
  ProviderInvocation,
  RdfDataset,
  VectorDataset
}

/*
 * @since   Jul. 16, 2026
 * @version Jul. 16, 2026
 * @author  ASAMI, Tomoharu
 */
final case class ProviderDatasetMigrationPlan(
  datasetId: String,
  rdfDataset: RdfDataset,
  vectorDataset: VectorDataset,
  expectedRdfConceptIds: Vector[String],
  expectedVectorDocumentIds: Vector[String]
)

final case class ProviderDatasetMigrationResult(
  datasetId: String,
  publication: ProviderDatasetLifecycleResult,
  observedRdfConceptIds: Vector[String],
  observedVectorDocumentIds: Vector[String],
  missingRdfConceptIds: Vector[String],
  missingVectorDocumentIds: Vector[String],
  verificationErrors: Vector[String],
  state: String
) {
  def isVerified: Boolean =
    state == ProviderDatasetMigration.VERIFIED
}

object ProviderDatasetMigration {
  val VERIFIED = "verified"
  val PUBLICATION_DEGRADED = "publication-degraded"
  val VERIFICATION_FAILED = "verification-failed"

  def rebuildAndVerify(
    runtime: SemanticIntegrationRuntime,
    plan: ProviderDatasetMigrationPlan
  ): Consequence[ProviderDatasetMigrationResult] =
    _rebuild_and_verify(runtime, plan, None)

  private[semanticintegration] def rebuildAndVerify(
    runtime: SemanticIntegrationRuntime,
    plan: ProviderDatasetMigrationPlan,
    invocation: ProviderInvocation
  ): Consequence[ProviderDatasetMigrationResult] =
    _rebuild_and_verify(runtime, plan, Some(invocation))

  private def _rebuild_and_verify(
    runtime: SemanticIntegrationRuntime,
    plan: ProviderDatasetMigrationPlan,
    invocation: Option[ProviderInvocation]
  ): Consequence[ProviderDatasetMigrationResult] =
    _validate(plan).flatMap { validplan =>
      val replacement = invocation match {
        case Some(call) =>
          ProviderDatasetLifecycle.replace(runtime, call, validplan.rdfDataset, validplan.vectorDataset)
        case None =>
          ProviderDatasetLifecycle.replace(runtime, validplan.rdfDataset, validplan.vectorDataset)
      }
      replacement.map { publication =>
        if (publication.isComplete)
          _verify(runtime, validplan, publication, invocation)
        else
          ProviderDatasetMigrationResult(
            validplan.datasetId,
            publication,
            Vector.empty,
            Vector.empty,
            validplan.expectedRdfConceptIds.sorted,
            validplan.expectedVectorDocumentIds.sorted,
            Vector("provider publication did not complete"),
            PUBLICATION_DEGRADED
          )
      }
    }

  private def _validate(
    plan: ProviderDatasetMigrationPlan
  ): Consequence[ProviderDatasetMigrationPlan] = {
    val datasetids = Vector(
      plan.datasetId,
      plan.rdfDataset.datasetId,
      plan.vectorDataset.datasetId
    )
    val expectedrdfids = plan.expectedRdfConceptIds.map(_.trim)
    val expectedvectorids = plan.expectedVectorDocumentIds.map(_.trim)
    if (datasetids.exists(_.trim.isEmpty))
      Consequence.stateInvalid("Provider migration dataset ID must not be empty")
    else if (datasetids.distinct.size != 1)
      Consequence.stateInvalid("Provider migration RDF and Vector dataset IDs must match")
    else if (expectedrdfids.isEmpty || expectedrdfids.exists(_.isEmpty) || expectedrdfids.distinct.size != expectedrdfids.size)
      Consequence.stateInvalid("Provider migration RDF verification IDs must be non-empty and unique")
    else if (expectedvectorids.isEmpty || expectedvectorids.exists(_.isEmpty) || expectedvectorids.distinct.size != expectedvectorids.size)
      Consequence.stateInvalid("Provider migration Vector verification IDs must be non-empty and unique")
    else if (!expectedrdfids.toSet.subsetOf(plan.rdfDataset.concepts.map(_.id).toSet))
      Consequence.stateInvalid("Provider migration expected RDF IDs must belong to the replacement dataset")
    else if (!expectedvectorids.toSet.subsetOf(plan.vectorDataset.documents.map(_.documentId).toSet))
      Consequence.stateInvalid("Provider migration expected Vector IDs must belong to the replacement dataset")
    else
      Consequence.success(plan.copy(
        datasetId = plan.datasetId.trim,
        expectedRdfConceptIds = expectedrdfids,
        expectedVectorDocumentIds = expectedvectorids
      ))
  }

  private def _verify(
    runtime: SemanticIntegrationRuntime,
    plan: ProviderDatasetMigrationPlan,
    publication: ProviderDatasetLifecycleResult,
    invocation: Option[ProviderInvocation]
  ): ProviderDatasetMigrationResult = {
    val rdfresult = invocation.fold(runtime.inspectRdfDataset(plan.datasetId))(
      runtime.inspectRdfDataset(_, plan.datasetId)
    )
    val vectorresult = invocation.fold(runtime.inspectVectorDataset(plan.datasetId))(
      runtime.inspectVectorDataset(_, plan.datasetId)
    )
    val observedrdfids = rdfresult.toOption
      .toVector
      .flatMap(_.recordIds)
    val observedvectorids = vectorresult.toOption
      .toVector
      .flatMap(_.recordIds)
    val missingrdfids = plan.expectedRdfConceptIds.diff(observedrdfids).sorted
    val missingvectorids = plan.expectedVectorDocumentIds.diff(observedvectorids).sorted
    val errors = Vector(
      _failure_message("RDF", rdfresult),
      _failure_message("Vector", vectorresult)
    ).flatten
    ProviderDatasetMigrationResult(
      plan.datasetId,
      publication,
      observedrdfids,
      observedvectorids,
      missingrdfids,
      missingvectorids,
      errors,
      if (missingrdfids.isEmpty && missingvectorids.isEmpty && errors.isEmpty)
        VERIFIED
      else
        VERIFICATION_FAILED
    )
  }

  private def _failure_message[A](
    providerkind: String,
    result: Consequence[A]
  ): Option[String] =
    result match {
      case Consequence.Success(_) => None
      case Consequence.Failure(conclusion) =>
        Some(s"$providerkind verification failed: ${conclusion.display}")
    }
}
