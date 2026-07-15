package org.simplemodeling.textus.semanticintegration.runtime

import java.net.URI
import java.time.Instant

import org.goldenport.Consequence
import org.goldenport.cncf.knowledge.*
import org.simplemodeling.textus.semanticintegration.runtime.spi.{
  ProviderMutationResult,
  RdfConcept,
  RdfDataset,
  RdfRelation,
  VectorDataset,
  VectorDocument
}

/*
 * @since   Jul. 14, 2026
 * @version Jul. 15, 2026
 * @author  ASAMI, Tomoharu
 */
final case class BokComponentPublicationResult(
  datasetId: String,
  rdf: ProviderMutationResult,
  vector: ProviderMutationResult,
  componentCount: Int,
  providerPublicationState: String
) {
  def isComplete: Boolean =
    providerPublicationState == "complete"
}

object BokComponentKnowledgeProjection {
  def materialize(
    profiles: Vector[BokComponentProfile],
    sourceref: KnowledgeSourceRef,
    baseuri: URI,
    operation: String = "bok-component-metadata.ingest"
  ): KnowledgeMaterializationResult = {
    val now = Instant.now()
    val datasetprovenance = KnowledgeProvenance(
      KnowledgeProvenanceId(_safe_id("prov", operation, sourceref.value)),
      origin = "textus-sie",
      generatedBy = Some(operation),
      owner = None,
      confidence = None,
      attributes = Map(
        "base_uri" -> baseuri.toString,
        "source_kind" -> sourceref.kind,
        "source_value" -> sourceref.value,
        "component_count" -> profiles.size.toString
      )
    )
    val componentprovenance = profiles.map(x => _profile_key(x) -> _component_provenance(x, operation)).toMap
    val profilemap = profiles.map(x => _profile_key(x) -> x).toMap
    val nodes = _unique_nodes(profiles.flatMap(x => _nodes(x, profilemap, componentprovenance(_profile_key(x)).id)))
    val evidence = _unique_evidence(profiles.flatMap(x => _evidence(x, componentprovenance(_profile_key(x)).id)))
    val relationships = _unique_relationships(profiles.flatMap(x => _relationships(x, profilemap, componentprovenance(_profile_key(x)).id)))
    val facts = _unique_facts(profiles.flatMap(x => _facts(x, componentprovenance(_profile_key(x)).id)))
    val provenance = Vector(datasetprovenance) ++ componentprovenance.values.toVector.sortBy(_.id.print)
    val componentids = profiles.map(_component_node_id)
    val frame = KnowledgeFrame(
      id = KnowledgeFrameId(_safe_id("frame", operation, sourceref.value)),
      kind = KnowledgeFrameKind.SourceContext,
      focusNodeIds = componentids,
      nodeIds = nodes.map(_.id),
      relationshipIds = relationships.map(_.id),
      factIds = facts.map(_.id),
      evidenceIds = evidence.map(_.id),
      provenanceIds = provenance.map(_.id),
      origin = KnowledgeFrameOrigin(
        route = KnowledgeFrameInputRoute.ExternalGraphImport,
        provider = Some("textus-sie"),
        operation = Some(operation),
        sourceDataset = Some(baseuri.toString),
        provenanceId = Some(datasetprovenance.id)
      ),
      sourceRefs = (Vector(sourceref) ++ evidence.map(_.source)).distinct,
      purpose = Some(KnowledgeFramePurpose("bok-component-metadata-ingestion")),
      materializedAt = Some(now),
      attributes = KnowledgeAttributes(
        "component_count" -> profiles.size.toString,
        "warning_count" -> profiles.map(_.warnings.size).sum.toString,
        "source_kind" -> sourceref.kind
      )
    )
    KnowledgeMaterializationResult(
      frame.id,
      KnowledgeWorkingSetSnapshot(
        nodes = nodes,
        relationships = relationships,
        evidence = evidence,
        provenance = provenance,
        frames = Vector(frame),
        facts = facts
      )
    )
  }

  private def _nodes(
    profile: BokComponentProfile,
    profilemap: Map[(String, String), BokComponentProfile],
    provenanceid: KnowledgeProvenanceId
  ): Vector[KnowledgeNode] = {
    val component = _component_node(profile, provenanceid)
    val versions = profile.versions.map(_version_node(profile, _, provenanceid))
    val capabilities = profile.capabilities.map(_capability_node(profile, _, provenanceid))
    val dependencies = profile.dependencies.flatMap { dependency =>
      val dependencykind = _dependency_kind(dependency, profilemap)
      Option.unless(profilemap.contains(dependencykind -> dependency.name))(
        _dependency_node(dependency, dependencykind, provenanceid)
      )
    }
    val artifacts = profile.references.artifacts.map(_artifact_node(profile, _, provenanceid))
    Vector(component) ++ versions ++ capabilities ++ dependencies ++ artifacts
  }

  private def _component_provenance(
    profile: BokComponentProfile,
    operation: String
  ): KnowledgeProvenance =
    KnowledgeProvenance(
      KnowledgeProvenanceId(_safe_id("prov", operation, profile.kind, profile.name)),
      origin = "cozy-bok-component-metadata",
      generatedBy = Some(operation),
      owner = profile.organization,
      confidence = None,
      attributes = Map(
        "component" -> profile.name,
        "source_ref_kind" -> profile.provenance.sourceRef.kind,
        "source_ref_value" -> profile.provenance.sourceRef.value,
        "source_ref_uri" -> profile.provenance.sourceRef.uri.getOrElse(""),
        "source_repository" -> profile.provenance.sourceRepository.getOrElse(""),
        "source_path" -> profile.provenance.sourcePath.getOrElse(""),
        "source_commit" -> profile.provenance.sourceCommit.getOrElse(""),
        "manifest_uri" -> profile.provenance.manifestUri.toString
      )
    )

  private def _component_node(
    profile: BokComponentProfile,
    provenanceid: KnowledgeProvenanceId
  ): KnowledgeNode =
    KnowledgeNode(
      id = _component_node_id(profile),
      category = KnowledgeNodeCategory("component"),
      identity = KnowledgeNodeIdentity(
        externalIdentifiers = Vector(
          ExternalKnowledgeIdentifier("cozy-bok-component", profile.name, Some(profile.kind))
        )
      ),
      presentation = KnowledgeNodePresentation(
        labels = KnowledgeLabels(default = Some(profile.title)),
        names = KnowledgeNames(canonical = Some(profile.name)),
        descriptions = KnowledgeDescriptions(default = profile.summary.orElse(profile.description))
      ),
      semantics = KnowledgeNodeSemantics(
        semanticTypes = Vector(KnowledgeSemanticType("cozy-bok", profile.kind)),
        roles = Set("reusable-component")
      ),
      sources = _node_sources(profile, provenanceid),
      attributes = KnowledgeAttributes(
        "name" -> profile.name,
        "kind" -> profile.kind,
        "organization" -> profile.organization.getOrElse(""),
        "latest_release" -> profile.latestRelease.getOrElse(""),
        "project_uri" -> profile.references.project.toString
      )
    )

  private def _version_node(
    profile: BokComponentProfile,
    version: String,
    provenanceid: KnowledgeProvenanceId
  ): KnowledgeNode =
    KnowledgeNode(
      id = _version_node_id(profile, version),
      category = KnowledgeNodeCategory("component-version"),
      identity = KnowledgeNodeIdentity(
        externalIdentifiers = Vector(
          ExternalKnowledgeIdentifier("cozy-bok-component-version", s"${profile.name}:$version", Some(profile.kind))
        )
      ),
      presentation = KnowledgeNodePresentation.label(s"${profile.title} $version"),
      semantics = KnowledgeNodeSemantics(
        semanticTypes = Vector(KnowledgeSemanticType("cozy-bok", "component-version"))
      ),
      sources = _node_sources(profile, provenanceid),
      attributes = KnowledgeAttributes(
        "component" -> profile.name,
        "version" -> version,
        "latest" -> (profile.latestRelease.contains(version)).toString
      )
    )

  private def _capability_node(
    profile: BokComponentProfile,
    capability: BokComponentCapability,
    provenanceid: KnowledgeProvenanceId
  ): KnowledgeNode =
    KnowledgeNode(
      id = _capability_node_id(profile, capability),
      category = KnowledgeNodeCategory("component-capability"),
      identity = KnowledgeNodeIdentity(
        externalIdentifiers = Vector(
          ExternalKnowledgeIdentifier(
            "cozy-bok-component-capability",
            s"${profile.name}:${capability.name}",
            capability.service
          )
        )
      ),
      presentation = KnowledgeNodePresentation(
        labels = KnowledgeLabels(default = Some(capability.name)),
        descriptions = KnowledgeDescriptions(default = capability.description)
      ),
      semantics = KnowledgeNodeSemantics(
        semanticTypes = Vector(KnowledgeSemanticType("cozy-bok", "component-capability"))
      ),
      sources = _node_sources(profile, provenanceid),
      attributes = KnowledgeAttributes(
        "component" -> profile.name,
        "service" -> capability.service.getOrElse(""),
        "operation" -> capability.operation.getOrElse("")
      )
    )

  private def _dependency_node(
    dependency: BokComponentDependency,
    dependencykind: String,
    provenanceid: KnowledgeProvenanceId
  ): KnowledgeNode =
    KnowledgeNode(
      id = _component_node_id(dependencykind, dependency.name),
      category = KnowledgeNodeCategory("component"),
      identity = KnowledgeNodeIdentity(
        externalIdentifiers = Vector(
          ExternalKnowledgeIdentifier("cozy-bok-component", dependency.name, Some(dependencykind))
        )
      ),
      presentation = KnowledgeNodePresentation.label(dependency.name),
      semantics = KnowledgeNodeSemantics(
        semanticTypes = Vector(KnowledgeSemanticType("cozy-bok", dependencykind)),
        roles = Set("component-dependency-reference")
      ),
      sources = KnowledgeNodeSources(provenanceIds = Vector(provenanceid)),
      attributes = KnowledgeAttributes(
        "name" -> dependency.name,
        "version" -> dependency.version.getOrElse(""),
        "kind" -> dependencykind
      )
    )

  private def _artifact_node(
    profile: BokComponentProfile,
    artifact: URI,
    provenanceid: KnowledgeProvenanceId
  ): KnowledgeNode =
    KnowledgeNode(
      id = _artifact_node_id(profile, artifact),
      category = KnowledgeNodeCategory("component-artifact"),
      identity = KnowledgeNodeIdentity(
        externalIdentifiers = Vector(
          ExternalKnowledgeIdentifier("cozy-bok-component-artifact", artifact.toString, Some(profile.name))
        )
      ),
      presentation = KnowledgeNodePresentation.label(artifact.toString),
      semantics = KnowledgeNodeSemantics(
        semanticTypes = Vector(KnowledgeSemanticType("cozy-bok", "component-artifact"))
      ),
      sources = _node_sources(profile, provenanceid),
      attributes = KnowledgeAttributes("component" -> profile.name, "uri" -> artifact.toString)
    )

  private def _node_sources(
    profile: BokComponentProfile,
    provenanceid: KnowledgeProvenanceId
  ): KnowledgeNodeSources =
    KnowledgeNodeSources(
      sourceRefs = KnowledgeSourceRefs(
        primarySource = Some(_profile_source_ref(profile)),
        sourceDocuments = profile.evidence.map(x => KnowledgeSourceRef(x.kind, profile.name, Some(x.uri.toString)))
      ),
      evidenceIds = Vector(_profile_evidence_id(profile)),
      provenanceIds = Vector(provenanceid)
    )

  private def _relationships(
    profile: BokComponentProfile,
    profilemap: Map[(String, String), BokComponentProfile],
    provenanceid: KnowledgeProvenanceId
  ): Vector[KnowledgeRelationship] = {
    val componentid = _component_node_id(profile)
    val versions = profile.versions.map { version =>
      _relationship(profile, "has-version", componentid, _version_node_id(profile, version), provenanceid)
    }
    val capabilities = profile.capabilities.map { capability =>
      _relationship(profile, "provides-capability", componentid, _capability_node_id(profile, capability), provenanceid)
    }
    val dependencies = profile.dependencies.map { dependency =>
      val dependencykind = _dependency_kind(dependency, profilemap)
      _relationship(profile, "depends-on", componentid, _component_node_id(dependencykind, dependency.name), provenanceid)
        .copy(attributes = KnowledgeAttributes(
          "version" -> dependency.version.getOrElse(""),
          "kind" -> dependencykind
        ))
    }
    val artifacts = profile.references.artifacts.map { artifact =>
      _relationship(profile, "has-artifact", componentid, _artifact_node_id(profile, artifact), provenanceid)
    }
    versions ++ capabilities ++ dependencies ++ artifacts
  }

  private def _relationship(
    profile: BokComponentProfile,
    kind: String,
    sourceid: KnowledgeNodeId,
    targetid: KnowledgeNodeId,
    provenanceid: KnowledgeProvenanceId
  ): KnowledgeRelationship =
    KnowledgeRelationship(
      id = KnowledgeRelationshipId(_safe_id("rel", kind, sourceid.print, targetid.print)),
      kind = KnowledgeRelationshipKind(kind),
      sourceNodeId = sourceid,
      targetNodeId = targetid,
      rdfPredicate = Some(RdfPredicateName(s"urn:textus:sie:relationship:$kind")),
      semanticTypes = Vector(KnowledgeRelationshipSemanticType("cozy-bok", kind)),
      evidenceIds = Vector(_profile_evidence_id(profile)),
      provenanceId = Some(provenanceid)
    )

  private def _evidence(
    profile: BokComponentProfile,
    provenanceid: KnowledgeProvenanceId
  ): Vector[KnowledgeEvidence] = {
    val primary = KnowledgeEvidence(
      id = _profile_evidence_id(profile),
      kind = "bok-component-profile",
      source = _profile_source_ref(profile),
      summary = profile.summary.orElse(profile.description).orElse(Some(profile.title)),
      provenanceId = Some(provenanceid),
      attributes = KnowledgeAttributes(
        "component" -> profile.name,
        "kind" -> profile.kind,
        "project_uri" -> profile.references.project.toString
      )
    )
    val sources = profile.evidence.zipWithIndex.map { case (evidence, index) =>
      KnowledgeEvidence(
        id = KnowledgeEvidenceId(_safe_id("ev", "bok-component-source", profile.kind, profile.name, index.toString, evidence.kind)),
        kind = evidence.kind,
        source = KnowledgeSourceRef(evidence.kind, profile.name, Some(evidence.uri.toString)),
        summary = Some(s"${profile.name} ${evidence.kind}"),
        provenanceId = Some(provenanceid)
      )
    }
    val warnings = profile.warnings.zipWithIndex.map { case (warning, index) =>
      KnowledgeEvidence(
        id = KnowledgeEvidenceId(_safe_id("ev", "bok-component-warning", profile.kind, profile.name, index.toString)),
        kind = "bok-component-warning",
        source = _profile_source_ref(profile),
        summary = Some(warning),
        provenanceId = Some(provenanceid),
        attributes = KnowledgeAttributes("warning" -> warning)
      )
    }
    Vector(primary) ++ sources ++ warnings
  }

  private def _facts(
    profile: BokComponentProfile,
    provenanceid: KnowledgeProvenanceId
  ): Vector[KnowledgeFact] = {
    val compatibility = profile.runtimeCompatibility.toVector.flatMap { runtime =>
      Vector(
        runtime.minimum.map(_fact(profile, "runtime.minimum", _, provenanceid)),
        runtime.maximum.map(_fact(profile, "runtime.maximum", _, provenanceid)),
        Option.when(runtime.excluded.nonEmpty)(_fact(profile, "runtime.excluded", runtime.excluded.mkString(","), provenanceid)),
        Option.when(runtime.tested.nonEmpty)(_fact(profile, "runtime.tested", runtime.tested.mkString(","), provenanceid))
      ).flatten
    }
    Vector(
      Some(_fact(profile, "component.kind", profile.kind, provenanceid)),
      profile.organization.map(_fact(profile, "component.organization", _, provenanceid)),
      profile.latestRelease.map(_fact(profile, "release.latest", _, provenanceid)),
      profile.freshness.projectVersion.map(_fact(profile, "freshness.project-version", _, provenanceid)),
      profile.freshness.sourceCommit.map(_fact(profile, "freshness.source-commit", _, provenanceid)),
      profile.freshness.publishedAt.map(_fact(profile, "freshness.published-at", _, provenanceid)),
      profile.freshness.releaseCurrent.map(x => _fact(profile, "freshness.release-current", x.toString, provenanceid))
    ).flatten ++ compatibility
  }

  private def _fact(
    profile: BokComponentProfile,
    predicate: String,
    value: String,
    provenanceid: KnowledgeProvenanceId
  ): KnowledgeFact =
    KnowledgeFact(
      id = KnowledgeFactId(_safe_id("fact", "bok-component", profile.kind, profile.name, predicate, value)),
      kind = KnowledgeFactKind.Generated,
      subjectNodeId = Some(_component_node_id(profile)),
      predicate = Some(predicate),
      value = Some(value),
      evidenceIds = Vector(_profile_evidence_id(profile)),
      provenanceId = Some(provenanceid)
    )

  private def _profile_source_ref(profile: BokComponentProfile): KnowledgeSourceRef =
    KnowledgeSourceRef("bok-component-profile", s"${profile.kind}:${profile.name}", Some(profile.references.project.toString))

  private def _profile_evidence_id(profile: BokComponentProfile): KnowledgeEvidenceId =
    KnowledgeEvidenceId(_safe_id("ev", "bok-component", profile.kind, profile.name))

  private def _component_node_id(profile: BokComponentProfile): KnowledgeNodeId =
    _component_node_id(profile.kind, profile.name)

  private def _component_node_id(kind: String, name: String): KnowledgeNodeId =
    KnowledgeNodeId(_safe_id("bok-component", kind, name))

  private def _version_node_id(profile: BokComponentProfile, version: String): KnowledgeNodeId =
    KnowledgeNodeId(_safe_id("bok-component-version", profile.kind, profile.name, version))

  private def _capability_node_id(
    profile: BokComponentProfile,
    capability: BokComponentCapability
  ): KnowledgeNodeId =
    KnowledgeNodeId(_safe_id(
      "bok-component-capability",
      profile.kind,
      profile.name,
      capability.service.getOrElse(""),
      capability.operation.getOrElse(""),
      capability.name
    ))

  private def _artifact_node_id(profile: BokComponentProfile, artifact: URI): KnowledgeNodeId =
    KnowledgeNodeId(_safe_id("bok-component-artifact", profile.kind, profile.name, artifact.toString))

  private def _profile_key(profile: BokComponentProfile): (String, String) =
    profile.kind -> profile.name

  private def _dependency_kind(
    dependency: BokComponentDependency,
    profilemap: Map[(String, String), BokComponentProfile]
  ): String =
    dependency.kind.getOrElse {
      val kinds = profilemap.keysIterator.collect {
        case (kind, name) if name == dependency.name => kind
      }.toSet
      if (kinds.size == 1) kinds.head else "component"
    }

  private def _safe_id(parts: String*): String =
    parts
      .map(_.trim.toLowerCase.replaceAll("[^a-z0-9]+", "-").stripPrefix("-").stripSuffix("-"))
      .filter(_.nonEmpty)
      .mkString("-")

  private def _unique_nodes(nodes: Vector[KnowledgeNode]): Vector[KnowledgeNode] =
    nodes.groupBy(_.id).valuesIterator.map(_.head).toVector.sortBy(_.id.print)

  private def _unique_relationships(
    relationships: Vector[KnowledgeRelationship]
  ): Vector[KnowledgeRelationship] =
    relationships.groupBy(_.id).valuesIterator.map(_.head).toVector.sortBy(_.id.print)

  private def _unique_evidence(evidence: Vector[KnowledgeEvidence]): Vector[KnowledgeEvidence] =
    evidence.groupBy(_.id).valuesIterator.map(_.head).toVector.sortBy(_.id.print)

  private def _unique_facts(facts: Vector[KnowledgeFact]): Vector[KnowledgeFact] =
    facts.groupBy(_.id).valuesIterator.map(_.head).toVector.sortBy(_.id.print)
}

object BokComponentProviderProjection {
  def datasetId(sourceref: KnowledgeSourceRef): String =
    s"urn:textus:sie:bok-components:${_safe_id(sourceref.kind, sourceref.value)}"

  def rdfDataset(
    datasetid: String,
    knowledge: KnowledgeMaterializationResult
  ): RdfDataset = {
    val concepts = knowledge.snapshot.nodes.map { node =>
      RdfConcept(
        id = _node_iri(node.id),
        label = node.label.getOrElse(node.id.print),
        description = node.presentation.descriptions.default,
        entityType = Some(s"urn:textus:sie:type:${_safe_id(node.category.print)}"),
        metadata = Some(_metadata(node.attributes.values ++ Map("knowledge_node_id" -> node.id.print)))
      )
    }
    val relations = knowledge.snapshot.relationships.map { relationship =>
      RdfRelation(
        subject = _node_iri(relationship.sourceNodeId),
        predicate = relationship.rdfPredicate.map(_.print)
          .getOrElse(s"urn:textus:sie:relationship:${_safe_id(relationship.kind.print)}"),
        target = _node_iri(relationship.targetNodeId),
        metadata = Some(_metadata(relationship.attributes.values ++ Map(
          "knowledge_relationship_id" -> relationship.id.print,
          "kind" -> relationship.kind.print
        )))
      )
    }
    RdfDataset(datasetid, concepts, relations)
  }

  def vectorDataset(
    datasetid: String,
    profiles: Vector[BokComponentProfile]
  ): VectorDataset =
    VectorDataset(
      datasetid,
      profiles.map { profile =>
        VectorDocument(
          documentId = documentId(profile),
          title = Some(profile.title),
          uri = Some(profile.references.project.toString),
          content = _component_text(profile),
          metadata = Some(_metadata(Map(
            "component" -> profile.name,
            "kind" -> profile.kind,
            "latest_release" -> profile.latestRelease.getOrElse(""),
            "warnings" -> profile.warnings.mkString(" | ")
          )))
        )
      }
    )

  def documentId(profile: BokComponentProfile): String =
    s"bok-component-${_safe_id(profile.kind, profile.name)}"

  private def _component_text(profile: BokComponentProfile): String =
    Vector(
      Some(profile.name),
      Some(profile.title),
      profile.summary,
      profile.description,
      Some(profile.kind),
      Option.when(profile.versions.nonEmpty)(s"versions ${profile.versions.mkString(" ")}"),
      profile.latestRelease.map(x => s"latest release $x"),
      Option.when(profile.capabilities.nonEmpty)(
        "capabilities " + profile.capabilities.map { capability =>
          Vector(Some(capability.name), capability.service, capability.operation, capability.description).flatten.mkString(" ")
        }.mkString(" ")
      ),
      Option.when(profile.dependencies.nonEmpty)(
        "dependencies " + profile.dependencies.map(_.name).mkString(" ")
      )
    ).flatten.mkString("\n")

  private def _node_iri(id: KnowledgeNodeId): String =
    s"urn:textus:sie:knowledge:${_safe_id(id.print)}"

  private def _metadata(values: Map[String, String]): String =
    values.toVector.sortBy(_._1).map { case (key, value) => s"$key=$value" }.mkString(";")

  private def _safe_id(parts: String*): String =
    parts
      .map(_.trim.toLowerCase.replaceAll("[^a-z0-9]+", "-").stripPrefix("-").stripSuffix("-"))
      .filter(_.nonEmpty)
      .mkString("-")
}

object BokComponentProviderPublisher {
  def replace(
    runtime: SemanticIntegrationRuntime,
    datasetid: String,
    profiles: Vector[BokComponentProfile],
    knowledge: KnowledgeMaterializationResult
  ): Consequence[BokComponentPublicationResult] = {
    val rdf = _mutation_result(
      datasetid,
      runtime.replaceRdfDataset(BokComponentProviderProjection.rdfDataset(datasetid, knowledge))
    )
    val vector = _mutation_result(
      datasetid,
      runtime.replaceVectorDataset(BokComponentProviderProjection.vectorDataset(datasetid, profiles))
    )
    Consequence.success(BokComponentPublicationResult(
      datasetid,
      rdf,
      vector,
      profiles.size,
      _publication_state(rdf, vector)
    ))
  }

  def remove(
    runtime: SemanticIntegrationRuntime,
    datasetid: String
  ): Consequence[BokComponentPublicationResult] = {
    val rdf = _mutation_result(datasetid, runtime.removeRdfDataset(datasetid))
    val vector = _mutation_result(datasetid, runtime.removeVectorDataset(datasetid))
    Consequence.success(BokComponentPublicationResult(
      datasetid,
      rdf,
      vector,
      0,
      _publication_state(rdf, vector)
    ))
  }

  private def _mutation_result(
    datasetid: String,
    result: Consequence[ProviderMutationResult]
  ): ProviderMutationResult =
    result match {
      case Consequence.Success(value) => value
      case Consequence.Failure(conclusion) =>
        ProviderMutationResult(datasetid, "failed", 0, Some(conclusion.display))
    }

  private def _publication_state(
    rdf: ProviderMutationResult,
    vector: ProviderMutationResult
  ): String =
    if (rdf.error.isEmpty && vector.error.isEmpty)
      "complete"
    else
      "degraded"
}
