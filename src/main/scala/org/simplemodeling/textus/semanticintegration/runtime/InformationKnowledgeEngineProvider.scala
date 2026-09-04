package org.simplemodeling.textus.semanticintegration.runtime

import org.goldenport.Consequence
import org.goldenport.cncf.context.ExecutionContext
import org.goldenport.cncf.information.{
  InformationAuthorityResolutionRequest,
  InformationAuthorityResolutionResult,
  InformationPublicationRequest,
  InformationPublicationResult,
  InformationToKnowledgeProjection,
  KnowledgeEngineProvider,
  PaperInformation
}
import org.goldenport.cncf.information.entity.Information
import org.goldenport.cncf.information.value.{
  InformationBindingStatus,
  InformationIdentityBinding,
  InformationPublicationState,
  InformationPublicationStatus,
  InformationResolutionCandidate
}
import org.goldenport.cncf.knowledge.{
  ExternalKnowledgeIdentifier,
  KnowledgeNodeId,
  KnowledgeWorkingSetSnapshot,
  RdfNodeName
}
import org.simplemodeling.textus.semanticintegration.runtime.spi.RdfConcept

/*
 * @since   May. 20, 2026
 *  version Jul. 30, 2026
 * @version Sep.  4, 2026
 * @author  ASAMI, Tomoharu
 */
final class InformationKnowledgeEngineProvider(
  runtime: SemanticIntegrationRuntime,
  executioncontext: ExecutionContext
) extends KnowledgeEngineProvider {
  override def resolveAuthority(
    request: InformationAuthorityResolutionRequest
  ): Consequence[InformationAuthorityResolutionResult] =
    runtime.queryRdf(request.value, Some(request.limit)).map { concepts =>
      InformationAuthorityResolutionResult(
        concepts.zipWithIndex.map { case (concept, index) =>
          _resolution_candidate(request, concept, index + 1)
        }
      )
    }

  override def publishInformation(
    request: InformationPublicationRequest
  ): Consequence[InformationPublicationResult] = {
    val information = request.information
    val paper = PaperInformation.from(information.workingData)
    val sourceid = s"information-${information.id.print}"
    val documentid = Some(s"${sourceid}-document")
    val source = SemanticSource(
      sourceId = sourceid,
      title = Some(paper.title).filter(_.nonEmpty),
      uri = paper.publicationIdentity,
      content = _paper_content(paper),
      mediaType = Some("text/plain"),
      metadata = Some(s"domain=${information.domain}")
    )
    val concept = RdfConcept(
      id = paper.publicationIdentity.getOrElse(s"urn:textus:information:${information.id.print}"),
      label = paper.title,
      description = paper.abstractText,
      entityType = Some("https://schema.org/ScholarlyArticle"),
      metadata = Some(s"domain=${information.domain};information=${information.id.print}")
    )
    for {
      _ <- runtime.publishRdfConcept(concept)
      _ <- runtime.registerSource(source)
      _ <- runtime.indexDocument(
        sourceid = sourceid,
        documentid = documentid,
        title = Some(paper.title).filter(_.nonEmpty),
        uri = paper.publicationIdentity,
        content = Some(source.content),
        chunksize = None,
        overlap = None,
        metadata = source.metadata
      )
      snapshot <- materializeInformation(information)
    } yield {
      val frameid = snapshot.frames.headOption.map(_.id)
      val status = InformationPublicationStatus(
        publicationKey = s"publication-${information.id.print}",
        state = InformationPublicationState.published,
        target = request.target,
        message = Some("published through textus-sie providers"),
        knowledgeFrameId = frameid,
        publishedAt = Some(executioncontext.clock.instant())
      )
      InformationPublicationResult(status, Some(snapshot))
    }
  }

  override def materializeInformation(
    information: Information
  ): Consequence[KnowledgeWorkingSetSnapshot] =
    Consequence.success(
      InformationToKnowledgeProjection.materialize(information)(using executioncontext)
    )

  private def _resolution_candidate(
    request: InformationAuthorityResolutionRequest,
    concept: RdfConcept,
    index: Int
  ): InformationResolutionCandidate = {
    val information = request.information
    val binding = InformationIdentityBinding(
      rdfSubject = Some(RdfNodeName(concept.id)),
      externalIdentifiers = Vector(ExternalKnowledgeIdentifier("textus.sie.rdf", concept.id, concept.entityType)),
      entityBindings = Vector.empty,
      knowledgeNodeId = Some(KnowledgeNodeId(s"rdf-${_safe_id(concept.id)}")),
      authority = Some("textus-sie"),
      confidence = Some(1.0),
      status = InformationBindingStatus.candidate
    )
    InformationResolutionCandidate(
      candidateKey = s"candidate-${information.id.print}-${index}",
      fieldPath = request.fieldPath,
      candidateLabel = concept.label,
      binding = binding,
      confidence = Some(1.0),
      evidence = concept.description.orElse(concept.metadata),
      selected = false
    )
  }

  private def _paper_content(paper: PaperInformation): String =
    Vector(
      Some(paper.title),
      if (paper.authors.isEmpty) None else Some(paper.authors.mkString(", ")),
      paper.publicationIdentity,
      paper.venue,
      paper.publicationDate,
      paper.abstractText,
      if (paper.keywords.isEmpty) None else Some(paper.keywords.mkString(", ")),
      if (paper.citations.isEmpty) None else Some(paper.citations.mkString("\n"))
    ).flatten.mkString("\n")

  private def _safe_id(value: String): String =
    value.trim.toLowerCase.replaceAll("[^a-z0-9]+", "-").stripPrefix("-").stripSuffix("-")
}
