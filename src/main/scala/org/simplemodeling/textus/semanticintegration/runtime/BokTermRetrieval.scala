package org.simplemodeling.textus.semanticintegration.runtime

import java.net.URI
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.util.Base64
import scala.util.Try

import org.goldenport.Consequence
import org.goldenport.cncf.knowledge.{KnowledgeNodeId, KnowledgeSourceRef}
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
 * @version Jul. 14, 2026
 * @author  ASAMI, Tomoharu
 */
final case class BokTermPublicationResult(
  datasetId: String,
  rdf: ProviderMutationResult,
  vector: ProviderMutationResult,
  termCount: Int,
  providerPublicationState: String
) {
  def isComplete: Boolean =
    providerPublicationState == "complete"
}

final case class BokTermStatement(
  kind: String,
  predicate: String,
  value: String,
  source: String
)

final case class BokTermRelationship(
  kind: String,
  relation: String,
  title: String,
  target: String,
  predicate: Option[String],
  direction: Option[String]
)

final case class BokTermInference(
  kind: String,
  basis: String,
  score: Double,
  rationale: String
)

final case class BokTermSourceLinks(
  sourcePath: String,
  publicPath: String,
  sourceUri: Option[String],
  publicUri: Option[String],
  termsUri: String,
  manifestUri: Option[String]
)

final case class BokTermEvidence(
  kind: String,
  uri: String,
  summary: Option[String]
)

final case class BokTermProvenance(
  sourceKind: String,
  sourceValue: String,
  sourceUri: Option[String],
  manifestUri: Option[String]
)

final case class BokTermFreshness(
  state: String,
  observedAt: String,
  sourceUri: String
)

final case class BokTermGrounding(
  id: String,
  slug: String,
  title: String,
  reading: Option[String],
  category: Option[String],
  definition: String,
  summary: Option[String],
  aliases: Vector[String],
  termType: String,
  curatedStatements: Vector[BokTermStatement],
  curatedRelationships: Vector[BokTermRelationship],
  inferredRelationships: Vector[BokTermInference],
  sourceLinks: BokTermSourceLinks,
  evidence: Vector[BokTermEvidence],
  provenance: BokTermProvenance,
  freshness: BokTermFreshness,
  warnings: Vector[String]
)

final case class BokTermMatch(
  datasetId: String,
  matchKind: String,
  score: Double,
  rationale: String,
  grounding: BokTermGrounding
)

final case class BokTermSearchResult(
  status: String,
  query: String,
  results: Vector[BokTermMatch],
  warnings: Vector[String]
)

final class BokTermCatalog {
  private final case class CatalogDataset(
    read: BokKnowledgeSourceReadResult,
    observedat: Instant
  )

  private final case class CatalogEntry(
    datasetid: String,
    read: BokKnowledgeSourceReadResult,
    observedat: Instant,
    term: BokGlossaryTerm
  )

  private var _datasets = Map.empty[String, CatalogDataset]

  def replaceDataset(
    datasetid: String,
    read: BokKnowledgeSourceReadResult,
    observedat: Instant = Instant.now()
  ): Unit = synchronized {
    _datasets = _datasets.updated(datasetid, CatalogDataset(read, observedat))
  }

  def commitVectorDataset(
    publication: BokTermPublicationResult,
    read: BokKnowledgeSourceReadResult,
    observedat: Instant = Instant.now()
  ): Boolean = synchronized {
    val status = publication.vector.status.trim.toLowerCase
    val failed = Set("failed", "unavailable", "degraded").contains(status)
    if (publication.vector.error.isEmpty && !failed) {
      _datasets = _datasets.updated(publication.datasetId, CatalogDataset(read, observedat))
      true
    } else {
      false
    }
  }

  def removeDataset(datasetid: String): Unit = synchronized {
    _datasets = _datasets.removed(datasetid)
  }

  def searchTerms(
    runtime: SemanticIntegrationRuntime,
    query: String,
    category: Option[String],
    limit: Int
  ): Consequence[BokTermSearchResult] = {
    val normalizedquery = _normalize(query)
    val entries = _entries.filter(x => category.forall(_same_category(x.term, _)))
    val exact = entries.filter(x => _identity_values(x.term).contains(normalizedquery))
    if (normalizedquery.isEmpty || entries.isEmpty)
      Consequence.success(BokTermSearchResult("no-match", query, Vector.empty, Vector.empty))
    else if (exact.nonEmpty)
      Consequence.success(_result(query, exact.map(x => _term_match(x, "exact", 1.0, query)), exactmatch = true, limit))
    else
      _semantic_matches(runtime, query, entries, limit).map(_result(query, _, exactmatch = false, limit))
  }

  def explainTerm(query: String): BokTermSearchResult = {
    val normalizedquery = _normalize(query)
    val exact = _entries.filter(x => _identity_values(x.term).contains(normalizedquery))
    if (normalizedquery.isEmpty || exact.isEmpty)
      BokTermSearchResult("no-match", query, Vector.empty, Vector.empty)
    else
      _result(query, exact.map(x => _term_match(x, "exact", 1.0, query)), exactmatch = true, 100)
  }

  private def _semantic_matches(
    runtime: SemanticIntegrationRuntime,
    query: String,
    entries: Vector[CatalogEntry],
    limit: Int
  ): Consequence[Vector[BokTermMatch]] = {
    val entrymap = entries.map { entry =>
      (entry.datasetid, BokTermProviderProjection.documentId(entry.term)) -> entry
    }.toMap
    val targetlimit = limit.max(1).min(100).min(entries.size)
    val searches = entries.map(_.datasetid).distinct.map { datasetid =>
      val datasettarget = targetlimit.min(entries.count(_.datasetid == datasetid))
      _semantic_matches_for_dataset(runtime, query, datasetid, entrymap, datasettarget)
    }
    _sequence(searches).map { groups =>
      groups.flatten
        .groupBy { case (entry, _) => (entry.datasetid, entry.term.id) }
        .values
        .map(_.maxBy(_._2))
        .map { case (entry, score) => _term_match(entry, "candidate", score, query) }
        .toVector
        .sortBy(x => (-x.score, x.grounding.title, x.grounding.id))
    }
  }

  private def _semantic_matches_for_dataset(
    runtime: SemanticIntegrationRuntime,
    query: String,
    datasetid: String,
    entrymap: Map[(String, String), CatalogEntry],
    targetlimit: Int,
    providerlimit: Int = BokTermCatalog.INITIAL_PROVIDER_RESULT_LIMIT
  ): Consequence[Vector[(CatalogEntry, Double)]] =
    runtime.query(query, Some(datasetid), Some(providerlimit)).flatMap { result =>
      val matches = result.results.flatMap { chunk =>
        entrymap.get((datasetid, chunk.documentId)).flatMap { entry =>
          chunk.score
            .filter(_ >= BokTermCatalog.MINIMUM_CANDIDATE_SCORE)
            .map(entry -> _)
        }
      }
      val distinct = _distinct_entries(matches)
      val exhausted = result.results.size < providerlimit
      if (
        distinct.size >= targetlimit ||
        exhausted ||
        providerlimit >= BokTermCatalog.MAXIMUM_PROVIDER_RESULT_LIMIT
      )
        Consequence.success(distinct)
      else
        _semantic_matches_for_dataset(
          runtime,
          query,
          datasetid,
          entrymap,
          targetlimit,
          (providerlimit * 2).min(BokTermCatalog.MAXIMUM_PROVIDER_RESULT_LIMIT)
        )
    }

  private def _distinct_entries(
    matches: Vector[(CatalogEntry, Double)]
  ): Vector[(CatalogEntry, Double)] =
    matches
      .groupBy { case (entry, _) => (entry.datasetid, entry.term.id) }
      .values
      .map(_.maxBy(_._2))
      .toVector

  private def _result(
    query: String,
    matches: Vector[BokTermMatch],
    exactmatch: Boolean,
    limit: Int
  ): BokTermSearchResult = {
    val status = _result_status(matches, exactmatch)
    val ranked = matches.take(limit.max(1).min(100))
    BokTermSearchResult(status, query, ranked, _result_warnings(status, ranked))
  }

  private def _result_status(matches: Vector[BokTermMatch], exactmatch: Boolean): String =
    if (matches.isEmpty)
      "no-match"
    else if (matches.forall(x => !_has_sufficient_evidence(x.grounding)))
      "insufficient-evidence"
    else if (exactmatch && matches.size > 1) {
      val definitions = matches.map(_.grounding.definition).filter(_.nonEmpty).distinct
      if (definitions.size > 1) "conflict" else "ambiguous"
    } else if (!exactmatch && matches.size > 1 && _same_score(matches(0).score, matches(1).score))
      "ambiguous"
    else
      "matched"

  private def _result_warnings(
    status: String,
    matches: Vector[BokTermMatch]
  ): Vector[String] = {
    val statuswarning = status match {
      case "ambiguous" => Vector("Multiple BoK terms satisfy the request; select an explicit term identity before grounding.")
      case "conflict" => Vector("BoK contains conflicting curated definitions for the requested term identity.")
      case "insufficient-evidence" => Vector("The matched BoK term has no usable curated definition or source evidence.")
      case _ => Vector.empty
    }
    (statuswarning ++ matches.flatMap(_.grounding.warnings)).distinct
  }

  private def _term_match(
    entry: CatalogEntry,
    matchkind: String,
    score: Double,
    query: String
  ): BokTermMatch = {
    val inference =
      if (matchkind == "candidate")
        Vector(BokTermInference(
          kind = "semantic-similarity",
          basis = "vector-db-spi",
          score = score,
          rationale = s"Provider-backed semantic similarity between the request '$query' and curated term '${entry.term.title}'."
        ))
      else
        Vector.empty
    BokTermMatch(
      datasetId = entry.datasetid,
      matchKind = matchkind,
      score = score,
      rationale =
        if (matchkind == "exact")
          s"Exact BoK term identity, label, reading, or alias match for '$query'."
        else
          s"Semantic BoK term candidate for '$query'; treat the relationship as inferred until explicitly selected.",
      grounding = _grounding(entry, inference)
    )
  }

  private def _grounding(
    entry: CatalogEntry,
    inference: Vector[BokTermInference]
  ): BokTermGrounding = {
    val term = entry.term
    val definition = BokTermProviderProjection.plainDefinition(term)
    val sourcelinks = BokTermSourceLinks(
      sourcePath = term.sourcePath,
      publicPath = term.publicPath,
      sourceUri = _resolve_uri(entry.read.baseUri, term.sourcePath),
      publicUri = _resolve_uri(entry.read.baseUri, term.publicPath),
      termsUri = entry.read.termsUri.toString,
      manifestUri = entry.read.manifestUri.map(_.toString)
    )
    BokTermGrounding(
      id = term.id,
      slug = term.slug,
      title = term.title,
      reading = term.reading,
      category = term.category,
      definition = definition,
      summary = term.summary,
      aliases = term.aliases,
      termType = term.termType,
      curatedStatements = _curated_statements(term, definition, sourcelinks),
      curatedRelationships = _curated_relationships(term),
      inferredRelationships = inference,
      sourceLinks = sourcelinks,
      evidence = _evidence(term, definition, entry.read),
      provenance = BokTermProvenance(
        sourceKind = entry.read.sourceRef.kind,
        sourceValue = entry.read.sourceRef.value,
        sourceUri = entry.read.sourceRef.uri,
        manifestUri = entry.read.manifestUri.map(_.toString)
      ),
      freshness = BokTermFreshness(
        state = "observed-at-ingestion",
        observedAt = entry.observedat.toString,
        sourceUri = entry.read.termsUri.toString
      ),
      warnings = _term_warnings(term, definition, entry.read, sourcelinks)
    )
  }

  private def _curated_statements(
    term: BokGlossaryTerm,
    definition: String,
    links: BokTermSourceLinks
  ): Vector[BokTermStatement] = {
    val source = links.publicUri.getOrElse(links.termsUri)
    Vector(
      Option.when(definition.nonEmpty)(BokTermStatement("curated", "definition", definition, source)),
      term.summary.filter(_.trim.nonEmpty).map(BokTermStatement("curated", "summary", _, source)),
      term.category.filter(_.trim.nonEmpty).map(BokTermStatement("curated", "category", _, source)),
      Option.when(term.termType.trim.nonEmpty)(BokTermStatement("curated", "term-type", term.termType, source))
    ).flatten
  }

  private def _curated_relationships(term: BokGlossaryTerm): Vector[BokTermRelationship] =
    term.termRefs.map(x => BokTermRelationship("term", x.relation, x.title, x.path, None, None)) ++
      term.articleRefs.map(x => BokTermRelationship("article", x.relation, x.title, x.path, None, None)) ++
      term.videoRefs.map(x => BokTermRelationship("video", x.relation, x.title, x.path, None, None)) ++
      term.rdfRefs.map(x => BokTermRelationship("rdf", "rdf-reference", x.label, x.resource, x.predicate, Some(x.direction)))

  private def _evidence(
    term: BokGlossaryTerm,
    definition: String,
    read: BokKnowledgeSourceReadResult
  ): Vector[BokTermEvidence] =
    Vector(BokTermEvidence("glossary-term", read.termsUri.toString, Option.when(definition.nonEmpty)(definition))) ++
      term.rdfRefs.map(x => BokTermEvidence("glossary-term-rdf-ref", x.resource, Some(x.label)))

  private def _term_warnings(
    term: BokGlossaryTerm,
    definition: String,
    read: BokKnowledgeSourceReadResult,
    links: BokTermSourceLinks
  ): Vector[String] =
    (read.warnings ++
      Option.when(definition.isEmpty)(s"Term ${term.id} has no usable plain-text definition.") ++
      Option.when(term.sourcePath.trim.isEmpty || term.publicPath.trim.isEmpty)(s"Term ${term.id} has incomplete source links.") ++
      Option.when(term.sourcePath.trim.nonEmpty && links.sourceUri.isEmpty)(s"Term ${term.id} has a source path outside its BoK base.") ++
      Option.when(term.publicPath.trim.nonEmpty && links.publicUri.isEmpty)(s"Term ${term.id} has a public path outside its BoK base.") ++
      Option.when(term.quality.isolated)(s"Term ${term.id} is marked isolated.") ++
      Option.when(term.quality.unreferenced)(s"Term ${term.id} is marked unreferenced.") ++
      Option.when(term.quality.weaklyConnected)(s"Term ${term.id} is marked weakly connected.")).distinct

  private def _identity_values(term: BokGlossaryTerm): Set[String] =
    (Vector(term.id, term.slug, term.title) ++ term.reading.toVector ++ term.aliases)
      .map(_normalize)
      .filter(_.nonEmpty)
      .toSet

  private def _same_category(term: BokGlossaryTerm, category: String): Boolean =
    term.category.exists(x => _normalize(x) == _normalize(category))

  private def _has_sufficient_evidence(grounding: BokTermGrounding): Boolean =
    grounding.definition.nonEmpty &&
      grounding.evidence.nonEmpty &&
      grounding.sourceLinks.sourceUri.nonEmpty &&
      grounding.sourceLinks.publicUri.nonEmpty

  private def _entries: Vector[CatalogEntry] = synchronized {
    _datasets.toVector.flatMap { case (datasetid, dataset) =>
      dataset.read.terms.map(CatalogEntry(datasetid, dataset.read, dataset.observedat, _))
    }
  }

  private def _resolve_uri(baseuri: URI, path: String): Option[String] =
    BokTermSourceLink.resolve(baseuri, path)

  private def _same_score(lhs: Double, rhs: Double): Boolean =
    Math.abs(lhs - rhs) < 0.000001

  private def _normalize(p: String): String =
    p.toLowerCase
      .split("[^\\p{IsAlphabetic}\\p{IsDigit}]+")
      .toVector
      .filter(_.nonEmpty)
      .mkString(" ")

  private def _sequence[A](values: Vector[Consequence[A]]): Consequence[Vector[A]] =
    values.foldLeft(Consequence.success(Vector.empty[A])) { (z, consequence) =>
      for {
        xs <- z
        x <- consequence
      } yield xs :+ x
    }
}

object BokTermCatalog {
  val MINIMUM_CANDIDATE_SCORE = 0.6
  val INITIAL_PROVIDER_RESULT_LIMIT = 10
  val MAXIMUM_PROVIDER_RESULT_LIMIT = 10000
}

object BokTermSourceLink {
  def resolve(baseUri: URI, path: String): Option[String] =
    Option.when(path.trim.nonEmpty)(path.trim).flatMap { value =>
      Try(URI.create(value)).toOption.flatMap { relative =>
        val relativepath = Option(relative.getPath).getOrElse("")
        val pathsegments = relativepath.split('/').toVector.filter(_.nonEmpty)
        Option.when(
          !relative.isAbsolute &&
          relative.getRawAuthority == null &&
          relativepath.nonEmpty &&
          !value.startsWith("/") &&
          !pathsegments.contains("..")
        ) {
          baseUri.resolve(relative).normalize()
        }.filter(_is_within_base(baseUri, _)).map(_.toString)
      }
    }

  private def _is_within_base(baseuri: URI, resolved: URI): Boolean = {
    val basepath = Option(baseuri.normalize().getPath).getOrElse("")
    val resolvedpath = Option(resolved.getPath).getOrElse("")
    resolved.getScheme == baseuri.getScheme &&
      resolved.getAuthority == baseuri.getAuthority &&
      resolvedpath.startsWith(basepath)
  }
}

object BokTermProviderProjection {
  def datasetId(sourceref: KnowledgeSourceRef): String =
    s"urn:textus:sie:bok-terms:${_safe_id(sourceref.kind, sourceref.value)}"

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
    read: BokKnowledgeSourceReadResult
  ): VectorDataset =
    VectorDataset(
      datasetid,
      read.terms.map { term =>
        VectorDocument(
          documentId = documentId(term),
          title = Some(term.title),
          uri = BokTermSourceLink.resolve(read.baseUri, term.publicPath).orElse(Some(read.termsUri.toString)),
          content = _term_text(term),
          metadata = Some(_metadata(Map(
            "term_id" -> term.id,
            "slug" -> term.slug,
            "category" -> term.category.getOrElse(""),
            "term_type" -> term.termType,
            "source_path" -> term.sourcePath,
            "public_path" -> term.publicPath
          )))
        )
      }
    )

  def documentId(term: BokGlossaryTerm): String =
    s"bok-term-${Base64.getUrlEncoder.withoutPadding().encodeToString(term.id.trim.getBytes(StandardCharsets.UTF_8))}"

  def plainDefinition(term: BokGlossaryTerm): String =
    term.definitionHtml.replaceAll("<[^>]+>", " ").replaceAll("\\s+", " ").trim

  private def _term_text(term: BokGlossaryTerm): String =
    Vector(
      Some(term.id),
      Some(term.slug),
      Some(term.title),
      term.reading,
      term.category,
      Option.when(term.aliases.nonEmpty)(s"aliases ${term.aliases.mkString(" ")}"),
      Option.when(plainDefinition(term).nonEmpty)(plainDefinition(term)),
      term.summary,
      Some(term.termType),
      Option.when(term.termRefs.nonEmpty)(s"related terms ${term.termRefs.flatMap(x => Vector(x.title, x.path, x.relation)).mkString(" ")}"),
      Option.when(term.articleRefs.nonEmpty)(s"articles ${term.articleRefs.flatMap(x => Vector(x.title, x.path, x.relation)).mkString(" ")}"),
      Option.when(term.videoRefs.nonEmpty)(s"videos ${term.videoRefs.flatMap(x => Vector(x.title, x.path, x.relation)).mkString(" ")}"),
      Option.when(term.rdfRefs.nonEmpty)(s"rdf ${term.rdfRefs.flatMap(x => Vector(x.label, x.resource) ++ x.predicate.toVector).mkString(" ")}")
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

object BokTermProviderPublisher {
  def replace(
    runtime: SemanticIntegrationRuntime,
    datasetid: String,
    read: BokKnowledgeSourceReadResult,
    knowledge: KnowledgeMaterializationResult
  ): Consequence[BokTermPublicationResult] =
    for {
      _ <- BokGlossaryTerms.validate(read.terms)
      rdf = _mutation_result(
        datasetid,
        runtime.replaceRdfDataset(BokTermProviderProjection.rdfDataset(datasetid, knowledge))
      )
      vector = _mutation_result(
        datasetid,
        runtime.replaceVectorDataset(BokTermProviderProjection.vectorDataset(datasetid, read))
      )
    } yield BokTermPublicationResult(
      datasetid,
      rdf,
      vector,
      read.terms.size,
      _publication_state(rdf, vector)
    )

  def remove(
    runtime: SemanticIntegrationRuntime,
    datasetid: String
  ): Consequence[BokTermPublicationResult] = {
    val rdf = _mutation_result(datasetid, runtime.removeRdfDataset(datasetid))
    val vector = _mutation_result(datasetid, runtime.removeVectorDataset(datasetid))
    Consequence.success(BokTermPublicationResult(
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
