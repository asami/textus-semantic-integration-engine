package org.simplemodeling.textus.semanticintegration.runtime

import org.goldenport.Consequence
import org.goldenport.cncf.information.{
  InformationAuthorityResolutionRequest,
  InformationAuthorityResolutionResult,
  InformationBindingStatus,
  InformationIdentityBinding,
  InformationIdentityBindingId,
  InformationPublicationId,
  InformationPublicationRequest,
  InformationPublicationResult,
  InformationPublicationState,
  InformationPublicationStatus,
  InformationRecordId,
  InformationResolutionCandidate,
  InformationResolutionCandidateId,
  InformationToKnowledgeProjection,
  KnowledgeEngineProvider,
  PaperInformation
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
 * @version May. 20, 2026
 * @author  ASAMI, Tomoharu
 */
final class InformationKnowledgeEngineProvider(
  runtime: SemanticIntegrationRuntime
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
    val paper = PaperInformation.from(request.item.data)
    val sourceid = s"information-${request.item.id.print}"
    val documentid = Some(s"${sourceid}-document")
    val source = SemanticSource(
      sourceId = sourceid,
      title = Some(paper.title).filter(_.nonEmpty),
      uri = paper.publicationIdentity,
      content = _paper_content(paper),
      mediaType = Some("text/plain"),
      metadata = Some(s"domain=${request.item.domain}")
    )
    val concept = RdfConcept(
      id = paper.publicationIdentity.getOrElse(s"urn:textus:information:${request.item.id.print}"),
      label = paper.title,
      description = paper.abstractText,
      entityType = Some("https://schema.org/ScholarlyArticle"),
      metadata = Some(s"domain=${request.item.domain};informationItem=${request.item.id.print}")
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
      snapshot <- materializeInformation(request.item)
    } yield {
      val frameid = snapshot.frames.headOption.map(_.id)
      val status = InformationPublicationStatus(
        id = InformationPublicationId(s"publication-${request.item.id.print}"),
        itemId = request.item.id,
        state = InformationPublicationState.Published,
        target = request.target,
        message = Some("published through textus-sie providers"),
        knowledgeFrameId = frameid,
        publishedAt = Some(java.time.Instant.now())
      )
      InformationPublicationResult(status, Some(snapshot))
    }
  }

  override def materializeInformation(
    item: org.goldenport.cncf.information.InformationItem
  ): Consequence[KnowledgeWorkingSetSnapshot] =
    Consequence.success(InformationToKnowledgeProjection.materialize(item))

  private def _resolution_candidate(
    request: InformationAuthorityResolutionRequest,
    concept: RdfConcept,
    index: Int
  ): InformationResolutionCandidate = {
    val recordid = request.item.sourceRecordId.getOrElse(InformationRecordId(s"record-${request.item.id.print}"))
    val binding = InformationIdentityBinding(
      id = InformationIdentityBindingId(s"binding-${request.item.id.print}-${index}"),
      informationItemId = Some(request.item.id),
      rdfSubject = Some(RdfNodeName(concept.id)),
      externalIdentifiers = Vector(ExternalKnowledgeIdentifier("textus.sie.rdf", concept.id, concept.entityType)),
      knowledgeNodeId = Some(KnowledgeNodeId(s"rdf-${_safe_id(concept.id)}")),
      authority = Some("textus-sie"),
      confidence = Some(1.0),
      status = InformationBindingStatus.Candidate
    )
    InformationResolutionCandidate(
      id = InformationResolutionCandidateId(s"candidate-${request.item.id.print}-${index}"),
      recordId = recordid,
      fieldPath = request.fieldPath,
      label = concept.label,
      binding = binding,
      confidence = Some(1.0),
      evidence = concept.description.orElse(concept.metadata)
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
