package org.simplemodeling.textus.semanticintegration.runtime

import org.goldenport.cncf.context.ExecutionContext
import org.goldenport.cncf.knowledge.*
import org.simplemodeling.textus.semanticintegration.runtime.spi.RdfConcept

/*
 * @since   May. 18, 2026
 * @version Jul. 16, 2026
 * @author  ASAMI, Tomoharu
 */
final case class KnowledgeMaterializationResult(
  frameId: KnowledgeFrameId,
  snapshot: KnowledgeWorkingSetSnapshot
) {
  def counts: KnowledgeWorkingSetCounts =
    KnowledgeWorkingSetCounts(
      nodeCount = snapshot.nodes.size,
      relationshipCount = snapshot.relationships.size,
      evidenceCount = snapshot.evidence.size,
      provenanceCount = snapshot.provenance.size,
      externalIdentifierCount = snapshot.nodes.map(_.externalIdentifiers.size).sum,
      frameCount = snapshot.frames.size,
      factCount = snapshot.facts.size,
      entityBindingCount = snapshot.nodes.map(_.bindings.entityBindings.size).sum,
      tagBindingCount = snapshot.nodes.map(_.bindings.tagBindings.size).sum
    )

  def append(rhs: KnowledgeMaterializationResult): KnowledgeMaterializationResult =
    copy(snapshot = KnowledgeWorkingSetSnapshot(
      nodes = snapshot.nodes ++ rhs.snapshot.nodes,
      relationships = snapshot.relationships ++ rhs.snapshot.relationships,
      evidence = snapshot.evidence ++ rhs.snapshot.evidence,
      provenance = snapshot.provenance ++ rhs.snapshot.provenance,
      frames = snapshot.frames ++ rhs.snapshot.frames,
      facts = snapshot.facts ++ rhs.snapshot.facts
    ))
}

object KnowledgeProjection {
  def query(
    query: String,
    result: SemanticQueryResult,
    operation: String = "semantic-retrieval.query"
  )(using executioncontext: ExecutionContext): KnowledgeMaterializationResult =
    _build(
      query = query,
      operation = operation,
      kind = KnowledgeFrameKind.RetrievalResult,
      chunks = result.results,
      rdfconcepts = result.rdfResults
    )

  def explain(
    query: String,
    chunks: Vector[SemanticChunk],
    operation: String = "semantic-retrieval.explain"
  )(using executioncontext: ExecutionContext): KnowledgeMaterializationResult =
    _build(
      query = query,
      operation = operation,
      kind = KnowledgeFrameKind.Explanation,
      chunks = chunks,
      rdfconcepts = Vector.empty
    )

  private def _build(
    query: String,
    operation: String,
    kind: KnowledgeFrameKind,
    chunks: Vector[SemanticChunk],
    rdfconcepts: Vector[RdfConcept]
  )(using executioncontext: ExecutionContext): KnowledgeMaterializationResult = {
    val now = executioncontext.clock.instant()
    val provenance = KnowledgeProvenance(
      KnowledgeProvenanceId(_safe_id("prov", operation, query)),
      origin = "textus-sie",
      generatedBy = Some(operation),
      owner = None,
      confidence = None,
      attributes = Map("query" -> query)
    )
    val documentnodes = _document_nodes(chunks, provenance.id)
    val chunknodes = chunks.map(_chunk_node(_, provenance.id))
    val rdfnodes = rdfconcepts.map(_rdf_concept_node(_, provenance.id))
    val nodes = _unique_nodes(documentnodes ++ chunknodes ++ rdfnodes)
    val evidence = _unique_evidence(chunks.map(_chunk_evidence(_, provenance.id)) ++
      rdfconcepts.map(_rdf_concept_evidence(_, provenance.id)))
    val relationships = _unique_relationships(chunks.map(_document_chunk_relationship(_, provenance.id)))
    val facts = _unique_facts(chunks.map(_chunk_fact(_, provenance.id)) ++
      rdfconcepts.map(_rdf_concept_fact(_, provenance.id)))
    val frame = KnowledgeFrame(
      id = KnowledgeFrameId(_safe_id("frame", operation, query)),
      kind = kind,
      focusNodeIds = nodes.map(_.id),
      nodeIds = nodes.map(_.id),
      relationshipIds = relationships.map(_.id),
      factIds = facts.map(_.id),
      evidenceIds = evidence.map(_.id),
      provenanceIds = Vector(provenance.id),
      origin = KnowledgeFrameOrigin(
        route = KnowledgeFrameInputRoute.SieRetrieval,
        provider = Some("textus-sie"),
        operation = Some(operation),
        provenanceId = Some(provenance.id)
      ),
      sourceRefs = evidence.map(_.source).distinct,
      purpose = Some(KnowledgeFramePurpose("semantic-retrieval")),
      query = Some(KnowledgeQueryRef(query)),
      materializedAt = Some(now),
      attributes = KnowledgeAttributes(
        "chunk_count" -> chunks.size.toString,
        "rdf_concept_count" -> rdfconcepts.size.toString
      )
    )
    KnowledgeMaterializationResult(
      frame.id,
      KnowledgeWorkingSetSnapshot(
        nodes = nodes,
        relationships = relationships,
        evidence = evidence,
        provenance = Vector(provenance),
        frames = Vector(frame),
        facts = facts
      )
    )
  }

  private def _document_nodes(
    chunks: Vector[SemanticChunk],
    provenanceid: KnowledgeProvenanceId
  ): Vector[KnowledgeNode] =
    chunks
      .map(chunk => (chunk.sourceId, chunk.documentId))
      .distinct
      .map { case (sourceid, documentid) =>
        KnowledgeNode(
          id = _document_node_id(sourceid, documentid),
          category = KnowledgeNodeCategory.Document,
          identity = KnowledgeNodeIdentity(
            externalIdentifiers = Vector(ExternalKnowledgeIdentifier("textus.sie.document", documentid, Some(sourceid)))
          ),
          presentation = KnowledgeNodePresentation(
            labels = KnowledgeLabels(default = Some(documentid))
          ),
          semantics = KnowledgeNodeSemantics(
            semanticTypes = Vector(KnowledgeSemanticType("textus.sie", "semantic-document"))
          ),
          sources = KnowledgeNodeSources(
            sourceRefs = KnowledgeSourceRefs(primarySource = Some(KnowledgeSourceRef("semantic-document", documentid))),
            provenanceIds = Vector(provenanceid)
          ),
          attributes = KnowledgeAttributes("source_id" -> sourceid, "document_id" -> documentid)
        )
      }

  private def _chunk_node(
    chunk: SemanticChunk,
    provenanceid: KnowledgeProvenanceId
  ): KnowledgeNode =
    KnowledgeNode(
      id = KnowledgeNodeId(_safe_id("chunk", chunk.sourceId, chunk.documentId, chunk.id)),
      category = KnowledgeNodeCategory.Chunk,
      identity = KnowledgeNodeIdentity(
        externalIdentifiers = Vector(
          ExternalKnowledgeIdentifier("textus.sie.chunk", chunk.id, Some(chunk.sourceId)),
          ExternalKnowledgeIdentifier("textus.sie.document", chunk.documentId, Some(chunk.sourceId))
        )
      ),
      presentation = KnowledgeNodePresentation(
        labels = KnowledgeLabels(default = Some(_preview(chunk.text, 80))),
        descriptions = KnowledgeDescriptions(default = Some(_preview(chunk.text, 240)))
      ),
      semantics = KnowledgeNodeSemantics(
        semanticTypes = Vector(KnowledgeSemanticType("textus.sie", "semantic-chunk")),
        confidence = KnowledgeConfidenceProfile(value = chunk.score)
      ),
      sources = KnowledgeNodeSources(
        sourceRefs = KnowledgeSourceRefs(
          primarySource = Some(KnowledgeSourceRef("semantic-chunk", chunk.id)),
          sourceDocuments = Vector(KnowledgeSourceRef("semantic-document", chunk.documentId)),
          sourceChunks = Vector(KnowledgeSourceRef("semantic-chunk", chunk.id))
        ),
        provenanceIds = Vector(provenanceid)
      ),
      similarity = KnowledgeNodeSimilarity(
        representations = Vector(KnowledgeSimilarityRepresentation(
          method = Some("semantic-retrieval"),
          metric = Some("score"),
          context = chunk.metadata,
          source = Some(KnowledgeSourceRef("semantic-chunk", chunk.id))
        )),
        searchEntries = Vector(KnowledgeSimilaritySearchEntry(
          provider = Some(chunk.sourceId),
          collection = Some(chunk.documentId),
          searchId = Some(chunk.id)
        )),
        status = KnowledgeSimilarityStatus.Indexed
      ),
      attributes = KnowledgeAttributes(
        "source_id" -> chunk.sourceId,
        "document_id" -> chunk.documentId,
        "metadata" -> chunk.metadata.getOrElse("")
      )
    )

  private def _document_chunk_relationship(
    chunk: SemanticChunk,
    provenanceid: KnowledgeProvenanceId
  ): KnowledgeRelationship =
    KnowledgeRelationship(
      id = KnowledgeRelationshipId(_safe_id("rel", "document", "chunk", chunk.sourceId, chunk.documentId, chunk.id)),
      kind = KnowledgeRelationshipKind.HasPart,
      sourceNodeId = _document_node_id(chunk.sourceId, chunk.documentId),
      targetNodeId = KnowledgeNodeId(_safe_id("chunk", chunk.sourceId, chunk.documentId, chunk.id)),
      semanticTypes = Vector(KnowledgeRelationshipSemanticType("textus.sie", "document-has-chunk")),
      evidenceIds = Vector(KnowledgeEvidenceId(_safe_id("ev", "chunk", chunk.sourceId, chunk.documentId, chunk.id))),
      provenanceId = Some(provenanceid)
    )

  private def _rdf_concept_node(
    concept: RdfConcept,
    provenanceid: KnowledgeProvenanceId
  ): KnowledgeNode =
    KnowledgeNode(
      id = KnowledgeNodeId(_safe_id("rdf", concept.id)),
      category = KnowledgeNodeCategory.Concept,
      identity = KnowledgeNodeIdentity(
        rdfNode = Some(RdfNodeName(concept.id)),
        externalIdentifiers = Vector(ExternalKnowledgeIdentifier("textus.sie.rdf", concept.id, concept.entityType))
      ),
      presentation = KnowledgeNodePresentation(
        labels = KnowledgeLabels(default = Some(concept.label)),
        descriptions = KnowledgeDescriptions(default = concept.description)
      ),
      semantics = KnowledgeNodeSemantics(
        semanticTypes = concept.entityType.toVector.map(KnowledgeSemanticType("rdf", _))
      ),
      sources = KnowledgeNodeSources(
        sourceRefs = KnowledgeSourceRefs(primarySource = Some(KnowledgeSourceRef("rdf-concept", concept.id))),
        provenanceIds = Vector(provenanceid)
      ),
      attributes = KnowledgeAttributes(
        "entity_type" -> concept.entityType.getOrElse(""),
        "metadata" -> concept.metadata.getOrElse("")
      )
    )

  private def _chunk_evidence(
    chunk: SemanticChunk,
    provenanceid: KnowledgeProvenanceId
  ): KnowledgeEvidence =
    KnowledgeEvidence(
      id = KnowledgeEvidenceId(_safe_id("ev", "chunk", chunk.sourceId, chunk.documentId, chunk.id)),
      kind = "semantic-chunk",
      source = KnowledgeSourceRef("semantic-chunk", chunk.id),
      summary = Some(_preview(chunk.text, 240)),
      provenanceId = Some(provenanceid),
      attributes = Map(
        "source_id" -> chunk.sourceId,
        "document_id" -> chunk.documentId,
        "score" -> chunk.score.map(_.toString).getOrElse("")
      )
    )

  private def _rdf_concept_evidence(
    concept: RdfConcept,
    provenanceid: KnowledgeProvenanceId
  ): KnowledgeEvidence =
    KnowledgeEvidence(
      id = KnowledgeEvidenceId(_safe_id("ev", "rdf", concept.id)),
      kind = "rdf-concept",
      source = KnowledgeSourceRef("rdf-concept", concept.id),
      summary = Some(Vector(Some(concept.label), concept.description).flatten.mkString(" ")),
      provenanceId = Some(provenanceid),
      attributes = Map("entity_type" -> concept.entityType.getOrElse(""))
    )

  private def _chunk_fact(
    chunk: SemanticChunk,
    provenanceid: KnowledgeProvenanceId
  ): KnowledgeFact =
    KnowledgeFact(
      id = KnowledgeFactId(_safe_id("fact", "chunk", chunk.sourceId, chunk.documentId, chunk.id)),
      kind = KnowledgeFactKind.Generated,
      subjectNodeId = Some(KnowledgeNodeId(_safe_id("chunk", chunk.sourceId, chunk.documentId, chunk.id))),
      predicate = Some("semantic-result"),
      value = Some(_preview(chunk.text, 240)),
      evidenceIds = Vector(KnowledgeEvidenceId(_safe_id("ev", "chunk", chunk.sourceId, chunk.documentId, chunk.id))),
      provenanceId = Some(provenanceid),
      attributes = KnowledgeAttributes("score" -> chunk.score.map(_.toString).getOrElse(""))
    )

  private def _rdf_concept_fact(
    concept: RdfConcept,
    provenanceid: KnowledgeProvenanceId
  ): KnowledgeFact =
    KnowledgeFact(
      id = KnowledgeFactId(_safe_id("fact", "rdf", concept.id)),
      kind = KnowledgeFactKind.RdfDerived,
      subjectNodeId = Some(KnowledgeNodeId(_safe_id("rdf", concept.id))),
      predicate = Some("rdf-concept"),
      value = Some(concept.label),
      evidenceIds = Vector(KnowledgeEvidenceId(_safe_id("ev", "rdf", concept.id))),
      provenanceId = Some(provenanceid)
    )

  private def _unique_nodes(nodes: Vector[KnowledgeNode]): Vector[KnowledgeNode] =
    nodes.foldLeft(Vector.empty[KnowledgeNode]) { (xs, x) =>
      if (xs.exists(_.id == x.id)) xs else xs :+ x
    }

  private def _unique_relationships(
    relationships: Vector[KnowledgeRelationship]
  ): Vector[KnowledgeRelationship] =
    relationships.foldLeft(Vector.empty[KnowledgeRelationship]) { (xs, x) =>
      if (xs.exists(_.id == x.id)) xs else xs :+ x
    }

  private def _unique_evidence(
    evidence: Vector[KnowledgeEvidence]
  ): Vector[KnowledgeEvidence] =
    evidence.foldLeft(Vector.empty[KnowledgeEvidence]) { (xs, x) =>
      if (xs.exists(_.id == x.id)) xs else xs :+ x
    }

  private def _unique_facts(
    facts: Vector[KnowledgeFact]
  ): Vector[KnowledgeFact] =
    facts.foldLeft(Vector.empty[KnowledgeFact]) { (xs, x) =>
      if (xs.exists(_.id == x.id)) xs else xs :+ x
    }

  private def _document_node_id(
    sourceid: String,
    documentid: String
  ): KnowledgeNodeId =
    KnowledgeNodeId(_safe_id("document", sourceid, documentid))

  private def _safe_id(parts: String*): String =
    parts
      .map(_.trim.toLowerCase.replaceAll("[^a-z0-9]+", "-").stripPrefix("-").stripSuffix("-"))
      .filter(_.nonEmpty)
      .mkString("-")

  private def _preview(
    text: String,
    limit: Int
  ): String =
    if (text.length <= limit)
      text
    else
      text.take(limit) + "..."
}
