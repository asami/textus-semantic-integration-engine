package org.simplemodeling.textus.semanticintegration.runtime

import java.net.URI
import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, Paths}
import java.time.Instant

import io.circe.{Decoder, HCursor}
import io.circe.parser.parse
import org.goldenport.Consequence
import org.goldenport.cncf.knowledge.*

/*
 * @since   Jun. 28, 2026
 * @version Jul. 16, 2026
 * @author  ASAMI, Tomoharu
 */
final case class BokKnowledgeSourceReadResult(
  baseUri: URI,
  sourceRef: KnowledgeSourceRef,
  termsUri: URI,
  terms: Vector[BokGlossaryTerm],
  warnings: Vector[String] = Vector.empty,
  manifestUri: Option[URI] = None
)

final case class BokGlossaryTerm(
  id: String,
  slug: String,
  title: String,
  reading: Option[String],
  category: Option[String],
  sourcePath: String,
  publicPath: String,
  definitionHtml: String,
  summary: Option[String],
  aliases: Vector[String],
  termType: String,
  event: Option[BokTermEvent],
  actor: Option[BokTermActor],
  role: Option[BokTermRole],
  articleRefs: Vector[BokTermReference],
  termRefs: Vector[BokTermReference],
  rdfRefs: Vector[BokTermRdfReference],
  videoRefs: Vector[BokTermReference],
  quality: BokTermQuality
)

final case class BokTermReference(
  title: String,
  path: String,
  relation: String
)

final case class BokTermRdfReference(
  resource: String,
  label: String,
  predicate: Option[String],
  direction: String
)

final case class BokTermEvent(
  occurredAt: Option[String],
  startAt: Option[String],
  endAt: Option[String],
  location: Option[String],
  actors: Vector[String],
  roles: Vector[String],
  participants: Vector[String],
  scenarios: Vector[String],
  evidence: Vector[String],
  cmlEvent: Option[String],
  cmlComponent: Option[String],
  cmlStatemachine: Option[String]
)

final case class BokTermActor(
  roles: Vector[String],
  organization: Option[String],
  description: Option[String]
)

final case class BokTermRole(
  actors: Vector[String],
  responsibilities: Vector[String],
  permissions: Vector[String]
)

final case class BokTermQuality(
  isolated: Boolean = false,
  unreferenced: Boolean = false,
  weaklyConnected: Boolean = false
)

object BokGlossaryTerms {
  def validate(terms: Vector[BokGlossaryTerm]): Consequence[Unit] = {
    val ids = terms.map(_.id.trim)
    val duplicates = ids.filter(_.nonEmpty).groupBy(identity).collect {
      case (id, values) if values.size > 1 => id
    }.toVector.sorted
    if (ids.exists(_.isEmpty))
      Consequence.failure("BoK glossary term id must not be empty.")
    else if (duplicates.nonEmpty)
      Consequence.failure(s"BoK glossary term ids must be unique: ${duplicates.mkString(", ")}")
    else
      Consequence.success(())
  }
}

object BokKnowledgeSourceReader {
  def read(
    baseuri: String,
    timeoutseconds: Int = 10
  ): Consequence[BokKnowledgeSourceReadResult] = {
    val base = _base_uri(baseuri)
    val manifesturi = _resolve(base, "metadata/cncf/knowledge-source.json")
    _fetch(manifesturi, timeoutseconds) match {
      case FetchResult.Found(body) =>
        for {
          manifest <- _parse_manifest(body)
          termsuri <- Consequence.successOrPropertyNotFound("glossary-terms resource", manifest.glossaryTermsHref.map(_resolve(base, _)))
          termsbody <- _fetch_required(termsuri, timeoutseconds)
          terms <- _parse_terms(termsbody)
        } yield BokKnowledgeSourceReadResult(
          base,
          manifest.sourceRef,
          termsuri,
          terms,
          manifestUri = Some(manifesturi)
        )
      case FetchResult.Missing(message) =>
        val termsuri = _resolve(base, "metadata/glossary/terms.json")
        for {
          termsbody <- _fetch_required(termsuri, timeoutseconds)
          terms <- _parse_terms(termsbody)
        } yield BokKnowledgeSourceReadResult(
          base,
          _fallback_source_ref(base),
          termsuri,
          terms,
          warnings = Vector(s"KnowledgeSource manifest not found; used Cozy BoK terms fallback: $message")
        )
      case FetchResult.Failed(message) =>
        Consequence.failure(message)
    }
  }

  private def _parse_manifest(value: String): Consequence[BokKnowledgeSourceManifest] =
    parse(value).left.map(_.message).flatMap(_.as[BokKnowledgeSourceManifest]) match {
      case Right(x) => Consequence.success(x)
      case Left(e) => Consequence.failure(s"Invalid KnowledgeSource manifest: $e")
    }

  private def _parse_terms(value: String): Consequence[Vector[BokGlossaryTerm]] =
    parse(value).left.map(_.message).flatMap(_.as[BokTermIndex]) match {
      case Right(x) => BokGlossaryTerms.validate(x.terms).map(_ => x.terms)
      case Left(e) => Consequence.failure(s"Invalid Cozy BoK terms.json: $e")
    }

  private def _fetch_required(
    uri: URI,
    timeoutseconds: Int
  ): Consequence[String] =
    _fetch(uri, timeoutseconds) match {
      case FetchResult.Found(value) => Consequence.success(value)
      case FetchResult.Missing(message) => Consequence.failure(message)
      case FetchResult.Failed(message) => Consequence.failure(message)
    }

  private def _fetch(
    uri: URI,
    timeoutseconds: Int
  ): FetchResult =
    uri.getScheme match {
      case "file" =>
        val path = Paths.get(uri)
        if (Files.isRegularFile(path))
          FetchResult.Found(Files.readString(path, StandardCharsets.UTF_8))
        else
          FetchResult.Missing(s"file not found: $uri")
      case "http" | "https" =>
        SemanticHttp.get(uri.toString, timeoutseconds = timeoutseconds) match {
          case Consequence.Success(response) =>
            response.statusCode match {
              case code if code >= 200 && code < 300 => FetchResult.Found(response.body)
              case 404 => FetchResult.Missing(s"HTTP 404: $uri")
              case code => FetchResult.Failed(s"HTTP $code while fetching $uri")
            }
          case Consequence.Failure(conclusion) =>
            FetchResult.Failed(conclusion.display)
        }
      case other =>
        FetchResult.Failed(s"Unsupported BoK KnowledgeSource URI scheme: $other")
    }

  private def _base_uri(value: String): URI = {
    val raw = URI.create(value)
    val uri =
      if (raw.getScheme == null)
        Paths.get(value).toAbsolutePath.normalize().toUri
      else
        raw
    val text = uri.toString
    if (text.endsWith("/"))
      uri
    else
      URI.create(text + "/")
  }

  private def _resolve(
    base: URI,
    href: String
  ): URI =
    base.resolve(href.stripPrefix("/"))

  private def _fallback_source_ref(base: URI): KnowledgeSourceRef =
    KnowledgeSourceRef("bok-site", _safe_id(base.toString), Some(base.toString))

  private def _safe_id(value: String): String =
    value.trim.toLowerCase.replaceAll("[^a-z0-9]+", "-").stripPrefix("-").stripSuffix("-")

  private sealed trait FetchResult
  private object FetchResult {
    final case class Found(value: String) extends FetchResult
    final case class Missing(message: String) extends FetchResult
    final case class Failed(message: String) extends FetchResult
  }

  private final case class BokKnowledgeSourceManifest(
    sourceRef: KnowledgeSourceRef,
    resources: Vector[BokKnowledgeSourceResource]
  ) {
    def glossaryTermsHref: Option[String] =
      resources.find(_.kind == "glossary-terms").map(_.href)
  }

  private final case class BokKnowledgeSourceResource(
    kind: String,
    href: String,
    mediaType: Option[String]
  )

  private final case class BokTermIndex(terms: Vector[BokGlossaryTerm])

  private given Decoder[KnowledgeSourceRef] = (c: HCursor) =>
    for {
      kind <- c.downField("kind").as[String]
      value <- c.downField("value").as[String]
      uri <- c.downField("uri").as[Option[String]]
    } yield KnowledgeSourceRef(kind, value, uri)

  private given Decoder[BokKnowledgeSourceResource] = (c: HCursor) =>
    for {
      kind <- c.downField("kind").as[String]
      href <- c.downField("href").as[String]
      mediatype <- c.downField("mediaType").as[Option[String]]
    } yield BokKnowledgeSourceResource(kind, href, mediatype)

  private given Decoder[BokKnowledgeSourceManifest] = (c: HCursor) =>
    for {
      sourceref <- c.downField("sourceRef").as[KnowledgeSourceRef]
      resources <- c.downField("resources").as[Option[Vector[BokKnowledgeSourceResource]]]
    } yield BokKnowledgeSourceManifest(sourceref, resources.getOrElse(Vector.empty))

  private given Decoder[BokTermReference] = (c: HCursor) =>
    for {
      title <- c.downField("title").as[String]
      path <- c.downField("path").as[String]
      relation <- c.downField("relation").as[Option[String]]
    } yield BokTermReference(title, path, relation.getOrElse("related"))

  private given Decoder[BokTermRdfReference] = (c: HCursor) =>
    for {
      resource <- c.downField("resource").as[String]
      label <- c.downField("label").as[Option[String]]
      predicate <- c.downField("predicate").as[Option[String]]
      direction <- c.downField("direction").as[Option[String]]
    } yield BokTermRdfReference(resource, label.getOrElse(resource), predicate, direction.getOrElse("related"))

  private given Decoder[BokTermEvent] = (c: HCursor) =>
    for {
      occurredat <- c.downField("occurred_at").as[Option[String]]
      startat <- c.downField("start_at").as[Option[String]]
      endat <- c.downField("end_at").as[Option[String]]
      location <- c.downField("location").as[Option[String]]
      actors <- c.downField("actors").as[Option[Vector[String]]]
      roles <- c.downField("roles").as[Option[Vector[String]]]
      participants <- c.downField("participants").as[Option[Vector[String]]]
      scenarios <- c.downField("scenarios").as[Option[Vector[String]]]
      evidence <- c.downField("evidence").as[Option[Vector[String]]]
      cmlevent <- c.downField("cml_event").as[Option[String]]
      cmlcomponent <- c.downField("cml_component").as[Option[String]]
      cmlstatemachine <- c.downField("cml_statemachine").as[Option[String]]
    } yield BokTermEvent(occurredat, startat, endat, location, actors.getOrElse(Vector.empty), roles.getOrElse(Vector.empty), participants.getOrElse(Vector.empty), scenarios.getOrElse(Vector.empty), evidence.getOrElse(Vector.empty), cmlevent, cmlcomponent, cmlstatemachine)

  private given Decoder[BokTermActor] = (c: HCursor) =>
    for {
      roles <- c.downField("roles").as[Option[Vector[String]]]
      organization <- c.downField("organization").as[Option[String]]
      description <- c.downField("description").as[Option[String]]
    } yield BokTermActor(roles.getOrElse(Vector.empty), organization, description)

  private given Decoder[BokTermRole] = (c: HCursor) =>
    for {
      actors <- c.downField("actors").as[Option[Vector[String]]]
      responsibilities <- c.downField("responsibilities").as[Option[Vector[String]]]
      permissions <- c.downField("permissions").as[Option[Vector[String]]]
    } yield BokTermRole(actors.getOrElse(Vector.empty), responsibilities.getOrElse(Vector.empty), permissions.getOrElse(Vector.empty))

  private given Decoder[BokTermQuality] = (c: HCursor) =>
    for {
      isolated <- c.downField("isolated").as[Option[Boolean]]
      unreferenced <- c.downField("unreferenced").as[Option[Boolean]]
      weaklyconnected <- c.downField("weakly_connected").as[Option[Boolean]]
    } yield BokTermQuality(isolated.getOrElse(false), unreferenced.getOrElse(false), weaklyconnected.getOrElse(false))

  private given Decoder[BokGlossaryTerm] = (c: HCursor) =>
    for {
      id <- c.downField("id").as[String]
      slug <- c.downField("slug").as[String]
      title <- c.downField("title").as[String]
      reading <- c.downField("reading").as[Option[String]]
      category <- c.downField("category").as[Option[String]]
      sourcepath <- c.downField("source_path").as[String]
      publicpath <- c.downField("public_path").as[String]
      definitionhtml <- c.downField("definition_html").as[String]
      summary <- c.downField("summary").as[Option[String]]
      aliases <- c.downField("aliases").as[Option[Vector[String]]]
      termtype <- c.downField("term_type").as[Option[String]]
      event <- c.downField("event").as[Option[BokTermEvent]]
      actor <- c.downField("actor").as[Option[BokTermActor]]
      role <- c.downField("role").as[Option[BokTermRole]]
      articlerefs <- c.downField("article_refs").as[Option[Vector[BokTermReference]]]
      termrefs <- c.downField("term_refs").as[Option[Vector[BokTermReference]]]
      rdfrefs <- c.downField("rdf_refs").as[Option[Vector[BokTermRdfReference]]]
      videorefs <- c.downField("video_refs").as[Option[Vector[BokTermReference]]]
      quality <- c.downField("quality").as[Option[BokTermQuality]]
    } yield BokGlossaryTerm(id, slug, title, reading, category, sourcepath, publicpath, definitionhtml, summary, aliases.getOrElse(Vector.empty), termtype.getOrElse("concept"), event, actor, role, articlerefs.getOrElse(Vector.empty), termrefs.getOrElse(Vector.empty), rdfrefs.getOrElse(Vector.empty), videorefs.getOrElse(Vector.empty), quality.getOrElse(BokTermQuality()))

  private given Decoder[BokTermIndex] = (c: HCursor) =>
    for {
      terms <- c.downField("terms").as[Option[Vector[BokGlossaryTerm]]]
    } yield BokTermIndex(terms.getOrElse(Vector.empty))
}

object BokKnowledgeSourceProjection {
  def materialize(
    read: BokKnowledgeSourceReadResult,
    operation: String = "bok-knowledge-source.ingest",
    observedat: Instant = Instant.EPOCH
  ): KnowledgeMaterializationResult = {
    val provenance = KnowledgeProvenance(
      KnowledgeProvenanceId(_safe_id("prov", operation, read.sourceRef.value)),
      origin = "textus-sie",
      generatedBy = Some(operation),
      owner = None,
      confidence = None,
      attributes = Map(
        "base_uri" -> read.baseUri.toString,
        "terms_uri" -> read.termsUri.toString,
        "manifest_uri" -> read.manifestUri.map(_.toString).getOrElse(""),
        "warning_count" -> read.warnings.size.toString
      )
    )
    val termnodes = read.terms.map(_term_node(_, provenance.id))
    val refnodes = _unique_nodes(read.terms.flatMap(_reference_nodes(_, provenance.id)))
    val nodes = _unique_nodes(termnodes ++ refnodes)
    val evidence = _unique_evidence(
      read.terms.map(_term_evidence(_, read, provenance.id)) ++
        read.terms.flatMap(_rdf_evidence(_, read, provenance.id)) ++
        read.warnings.zipWithIndex.map { case (warning, index) =>
          KnowledgeEvidence(
            id = KnowledgeEvidenceId(_safe_id("ev", "bok-warning", index.toString, read.sourceRef.value)),
            kind = "bok-knowledge-source-warning",
            source = read.sourceRef,
            summary = Some(warning),
            provenanceId = Some(provenance.id),
            attributes = KnowledgeAttributes("warning" -> warning)
          )
        }
    )
    val relationships = _unique_relationships(read.terms.flatMap(_term_relationships(_, provenance.id)))
    val facts = _unique_facts(
      read.terms.flatMap(_term_facts(_, provenance.id)) ++
        read.terms.flatMap(_rdf_facts(_, provenance.id))
    )
    val frame = KnowledgeFrame(
      id = KnowledgeFrameId(_safe_id("frame", operation, read.sourceRef.value)),
      kind = KnowledgeFrameKind.SourceContext,
      focusNodeIds = termnodes.map(_.id),
      nodeIds = nodes.map(_.id),
      relationshipIds = relationships.map(_.id),
      factIds = facts.map(_.id),
      evidenceIds = evidence.map(_.id),
      provenanceIds = Vector(provenance.id),
      origin = KnowledgeFrameOrigin(
        route = KnowledgeFrameInputRoute.ExternalGraphImport,
        provider = Some("textus-sie"),
        operation = Some(operation),
        sourceDataset = Some(read.baseUri.toString),
        provenanceId = Some(provenance.id)
      ),
      sourceRefs = (Vector(read.sourceRef) ++ evidence.map(_.source)).distinct,
      purpose = Some(KnowledgeFramePurpose("bok-knowledge-source-ingestion")),
      materializedAt = Some(observedat),
      attributes = KnowledgeAttributes(
        "term_count" -> read.terms.size.toString,
        "warning_count" -> read.warnings.size.toString,
        "source_kind" -> read.sourceRef.kind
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

  private def _term_node(
    term: BokGlossaryTerm,
    provenanceid: KnowledgeProvenanceId
  ): KnowledgeNode =
    KnowledgeNode(
      id = _term_node_id(term.id),
      category = KnowledgeNodeCategory.Concept,
      identity = KnowledgeNodeIdentity(
        externalIdentifiers = Vector(ExternalKnowledgeIdentifier("glossary-term", term.id, term.category))
      ),
      presentation = KnowledgeNodePresentation(
        labels = KnowledgeLabels(default = Some(term.title), alternatives = term.aliases),
        names = KnowledgeNames(canonical = Some(term.slug), aliases = term.reading.toVector),
        descriptions = KnowledgeDescriptions(default = term.summary.orElse(Some(_strip_html(term.definitionHtml))))
      ),
      semantics = KnowledgeNodeSemantics(
        semanticTypes = Vector(KnowledgeSemanticType("cozy-bok", term.termType)),
        roles = Set("glossary-term")
      ),
      sources = KnowledgeNodeSources(
        sourceRefs = KnowledgeSourceRefs(
          primarySource = Some(KnowledgeSourceRef("glossary-term", term.id)),
          sourceDocuments = Vector(KnowledgeSourceRef("bok-term-source", term.sourcePath), KnowledgeSourceRef("bok-term-page", term.publicPath))
        ),
        evidenceIds = Vector(KnowledgeEvidenceId(_safe_id("ev", "bok-term", term.id))),
        provenanceIds = Vector(provenanceid)
      ),
      attributes = KnowledgeAttributes(
        "id" -> term.id,
        "slug" -> term.slug,
        "category" -> term.category.getOrElse(""),
        "term_type" -> term.termType,
        "source_path" -> term.sourcePath,
        "public_path" -> term.publicPath,
        "reading" -> term.reading.getOrElse("")
      )
    )

  private def _reference_nodes(
    term: BokGlossaryTerm,
    provenanceid: KnowledgeProvenanceId
  ): Vector[KnowledgeNode] =
    (term.articleRefs.map(_reference_node(_, "article", provenanceid)) ++
      term.termRefs.map(_reference_node(_, "term", provenanceid)) ++
      term.videoRefs.map(_reference_node(_, "video", provenanceid))).distinct

  private def _reference_node(
    ref: BokTermReference,
    kind: String,
    provenanceid: KnowledgeProvenanceId
  ): KnowledgeNode =
    KnowledgeNode(
      id = _reference_node_id(kind, ref.path),
      category = KnowledgeNodeCategory(kind),
      presentation = KnowledgeNodePresentation.label(ref.title),
      semantics = KnowledgeNodeSemantics(semanticTypes = Vector(KnowledgeSemanticType("cozy-bok", kind))),
      sources = KnowledgeNodeSources(
        sourceRefs = KnowledgeSourceRefs(primarySource = Some(KnowledgeSourceRef(s"bok-$kind", ref.path))),
        provenanceIds = Vector(provenanceid)
      ),
      attributes = KnowledgeAttributes("path" -> ref.path, "relation" -> ref.relation)
    )

  private def _term_evidence(
    term: BokGlossaryTerm,
    read: BokKnowledgeSourceReadResult,
    provenanceid: KnowledgeProvenanceId
  ): KnowledgeEvidence =
    KnowledgeEvidence(
      id = KnowledgeEvidenceId(_safe_id("ev", "bok-term", term.id)),
      kind = "glossary-term",
      source = KnowledgeSourceRef("glossary-term", term.id, Some(read.termsUri.toString)),
      summary = Some(term.summary.getOrElse(_strip_html(term.definitionHtml))),
      provenanceId = Some(provenanceid),
      attributes = KnowledgeAttributes(
        "source_path" -> term.sourcePath,
        "public_path" -> term.publicPath,
        "definition_html" -> term.definitionHtml
      )
    )

  private def _rdf_evidence(
    term: BokGlossaryTerm,
    read: BokKnowledgeSourceReadResult,
    provenanceid: KnowledgeProvenanceId
  ): Vector[KnowledgeEvidence] =
    term.rdfRefs.map { ref =>
      KnowledgeEvidence(
        id = _rdf_evidence_id(term.id, ref),
        kind = "glossary-term-rdf-ref",
        source = KnowledgeSourceRef("glossary-term", term.id, Some(read.termsUri.toString)),
        summary = Some(s"${ref.label} ${ref.predicate.getOrElse("")}".trim),
        provenanceId = Some(provenanceid),
        attributes = KnowledgeAttributes(
          "resource" -> ref.resource,
          "label" -> ref.label,
          "predicate" -> ref.predicate.getOrElse(""),
          "direction" -> ref.direction,
          "confirmed_anchor" -> "false"
        )
      )
    }

  private def _term_relationships(
    term: BokGlossaryTerm,
    provenanceid: KnowledgeProvenanceId
  ): Vector[KnowledgeRelationship] =
    term.articleRefs.map(_reference_relationship(term, _, "article", provenanceid)) ++
      term.termRefs.map(_reference_relationship(term, _, "term", provenanceid)) ++
      term.videoRefs.map(_reference_relationship(term, _, "video", provenanceid))

  private def _reference_relationship(
    term: BokGlossaryTerm,
    ref: BokTermReference,
    kind: String,
    provenanceid: KnowledgeProvenanceId
  ): KnowledgeRelationship =
    KnowledgeRelationship(
      id = KnowledgeRelationshipId(_safe_id("rel", "bok", term.id, kind, ref.path)),
      kind = KnowledgeRelationshipKind(ref.relation),
      sourceNodeId = _term_node_id(term.id),
      targetNodeId = _reference_node_id(kind, ref.path),
      semanticTypes = Vector(KnowledgeRelationshipSemanticType("cozy-bok", s"term-${ref.relation}-$kind")),
      evidenceIds = Vector(KnowledgeEvidenceId(_safe_id("ev", "bok-term", term.id))),
      provenanceId = Some(provenanceid),
      attributes = KnowledgeAttributes("reference_kind" -> kind, "path" -> ref.path)
    )

  private def _term_facts(
    term: BokGlossaryTerm,
    provenanceid: KnowledgeProvenanceId
  ): Vector[KnowledgeFact] = {
    val base = Vector(
      term.category.map(_fact(term.id, "classification", _, provenanceid, Map("candidate" -> "true"))),
      Some(_fact(term.id, "term-type", term.termType, provenanceid)),
      Some(_fact(term.id, "quality.isolated", term.quality.isolated.toString, provenanceid)),
      Some(_fact(term.id, "quality.unreferenced", term.quality.unreferenced.toString, provenanceid)),
      Some(_fact(term.id, "quality.weaklyConnected", term.quality.weaklyConnected.toString, provenanceid))
    ).flatten
    base ++ _event_facts(term, provenanceid) ++ _actor_facts(term, provenanceid) ++ _role_facts(term, provenanceid)
  }

  private def _event_facts(
    term: BokGlossaryTerm,
    provenanceid: KnowledgeProvenanceId
  ): Vector[KnowledgeFact] =
    term.event.toVector.flatMap { event =>
      Vector(
        event.occurredAt.map(_fact(term.id, "event.occurredAt", _, provenanceid)),
        event.startAt.map(_fact(term.id, "event.startAt", _, provenanceid)),
        event.endAt.map(_fact(term.id, "event.endAt", _, provenanceid)),
        event.location.map(_fact(term.id, "event.location", _, provenanceid)),
        _non_empty(event.actors).map(_fact(term.id, "event.actors", _, provenanceid)),
        _non_empty(event.roles).map(_fact(term.id, "event.roles", _, provenanceid)),
        _non_empty(event.participants).map(_fact(term.id, "event.participants", _, provenanceid)),
        _non_empty(event.scenarios).map(_fact(term.id, "event.scenarios", _, provenanceid)),
        _non_empty(event.evidence).map(_fact(term.id, "event.evidence", _, provenanceid)),
        event.cmlEvent.map(_fact(term.id, "event.cmlEvent", _, provenanceid)),
        event.cmlComponent.map(_fact(term.id, "event.cmlComponent", _, provenanceid)),
        event.cmlStatemachine.map(_fact(term.id, "event.cmlStatemachine", _, provenanceid))
      ).flatten
    }

  private def _actor_facts(
    term: BokGlossaryTerm,
    provenanceid: KnowledgeProvenanceId
  ): Vector[KnowledgeFact] =
    term.actor.toVector.flatMap { actor =>
      Vector(
        _non_empty(actor.roles).map(_fact(term.id, "actor.roles", _, provenanceid)),
        actor.organization.map(_fact(term.id, "actor.organization", _, provenanceid)),
        actor.description.map(_fact(term.id, "actor.description", _, provenanceid))
      ).flatten
    }

  private def _role_facts(
    term: BokGlossaryTerm,
    provenanceid: KnowledgeProvenanceId
  ): Vector[KnowledgeFact] =
    term.role.toVector.flatMap { role =>
      Vector(
        _non_empty(role.actors).map(_fact(term.id, "role.actors", _, provenanceid)),
        _non_empty(role.responsibilities).map(_fact(term.id, "role.responsibilities", _, provenanceid)),
        _non_empty(role.permissions).map(_fact(term.id, "role.permissions", _, provenanceid))
      ).flatten
    }

  private def _rdf_facts(
    term: BokGlossaryTerm,
    provenanceid: KnowledgeProvenanceId
  ): Vector[KnowledgeFact] =
    term.rdfRefs.map { ref =>
      KnowledgeFact(
        id = KnowledgeFactId(_safe_id("fact", "rdf-ref", term.id, ref.resource, ref.predicate.getOrElse(""))),
        kind = KnowledgeFactKind.RdfDerived,
        subjectNodeId = Some(_term_node_id(term.id)),
        predicate = ref.predicate.orElse(Some("rdf-ref")),
        value = Some(ref.resource),
        evidenceIds = Vector(_rdf_evidence_id(term.id, ref)),
        provenanceId = Some(provenanceid),
        attributes = KnowledgeAttributes(
          "label" -> ref.label,
          "direction" -> ref.direction,
          "confirmed_anchor" -> "false"
        )
      )
    }

  private def _fact(
    termid: String,
    predicate: String,
    value: String,
    provenanceid: KnowledgeProvenanceId,
    attributes: Map[String, String] = Map.empty
  ): KnowledgeFact =
    KnowledgeFact(
      id = KnowledgeFactId(_safe_id("fact", "bok-term", termid, predicate, value)),
      kind = KnowledgeFactKind.Generated,
      subjectNodeId = Some(_term_node_id(termid)),
      predicate = Some(predicate),
      value = Some(value),
      evidenceIds = Vector(KnowledgeEvidenceId(_safe_id("ev", "bok-term", termid))),
      provenanceId = Some(provenanceid),
      attributes = KnowledgeAttributes(attributes)
    )

  private def _term_node_id(termid: String): KnowledgeNodeId =
    KnowledgeNodeId(_safe_id("glossary-term", termid))

  private def _reference_node_id(kind: String, path: String): KnowledgeNodeId =
    KnowledgeNodeId(_safe_id("bok-ref", kind, path))

  private def _rdf_evidence_id(
    termid: String,
    ref: BokTermRdfReference
  ): KnowledgeEvidenceId =
    KnowledgeEvidenceId(_safe_id("ev", "rdf-ref", termid, ref.resource, ref.predicate.getOrElse("")))

  private def _non_empty(values: Vector[String]): Option[String] =
    if (values.isEmpty) None else Some(values.mkString(", "))

  private def _strip_html(value: String): String =
    value.replaceAll("<[^>]+>", " ").replaceAll("\\s+", " ").trim

  private def _safe_id(parts: String*): String =
    parts
      .map(_.trim.toLowerCase.replaceAll("[^a-z0-9]+", "-").stripPrefix("-").stripSuffix("-"))
      .filter(_.nonEmpty)
      .mkString("-")

  private def _unique_nodes(nodes: Vector[KnowledgeNode]): Vector[KnowledgeNode] =
    nodes.foldLeft(Vector.empty[KnowledgeNode]) { (xs, x) =>
      if (xs.exists(_.id == x.id)) xs else xs :+ x
    }

  private def _unique_relationships(relationships: Vector[KnowledgeRelationship]): Vector[KnowledgeRelationship] =
    relationships.foldLeft(Vector.empty[KnowledgeRelationship]) { (xs, x) =>
      if (xs.exists(_.id == x.id)) xs else xs :+ x
    }

  private def _unique_evidence(evidence: Vector[KnowledgeEvidence]): Vector[KnowledgeEvidence] =
    evidence.foldLeft(Vector.empty[KnowledgeEvidence]) { (xs, x) =>
      if (xs.exists(_.id == x.id)) xs else xs :+ x
    }

  private def _unique_facts(facts: Vector[KnowledgeFact]): Vector[KnowledgeFact] =
    facts.foldLeft(Vector.empty[KnowledgeFact]) { (xs, x) =>
      if (xs.exists(_.id == x.id)) xs else xs :+ x
    }
}
