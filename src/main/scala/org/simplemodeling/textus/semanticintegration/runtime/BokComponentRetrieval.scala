package org.simplemodeling.textus.semanticintegration.runtime

import org.goldenport.Consequence

/*
 * @since   Jul. 14, 2026
 * @version Jul. 15, 2026
 * @author  ASAMI, Tomoharu
 */
final case class BokComponentSearchFilters(
  kind: Option[String] = None,
  runtimeVersion: Option[String] = None,
  capability: Option[String] = None,
  componentVersion: Option[String] = None
)

final case class BokComponentMatch(
  datasetId: String,
  profile: BokComponentProfile,
  matchKind: String,
  score: Double,
  matchedRequirements: Vector[String],
  rationale: String
)

final case class BokComponentSearchResult(
  status: String,
  results: Vector[BokComponentMatch]
)

final case class BokComponentLookupResult(
  status: String,
  datasetId: Option[String],
  profile: Option[BokComponentProfile]
)

final class BokComponentCatalog {
  private final case class CatalogEntry(
    datasetId: String,
    profile: BokComponentProfile
  )

  private var _datasets = Map.empty[String, Vector[BokComponentProfile]]

  def replaceDataset(
    datasetid: String,
    profiles: Vector[BokComponentProfile]
  ): Unit = synchronized {
    _datasets = _datasets.updated(datasetid, profiles)
  }

  def commitVectorDataset(
    publication: BokComponentPublicationResult,
    profiles: Vector[BokComponentProfile]
  ): Boolean = synchronized {
    val status = publication.vector.status.trim.toLowerCase
    val failed = Set("failed", "unavailable", "degraded").contains(status)
    if (publication.vector.error.isEmpty && !failed) {
      _datasets = _datasets.updated(publication.datasetId, profiles)
      true
    } else {
      false
    }
  }

  def removeDataset(datasetid: String): Unit = synchronized {
    _datasets = _datasets.removed(datasetid)
  }

  def getComponent(
    name: String,
    version: Option[String],
    kind: Option[String] = None
  ): BokComponentLookupResult = {
    val normalizedname = _normalize(name)
    val found = _entries
      .filter(x => _normalize(x.profile.name) == normalizedname)
      .filter(x => version.forall(_has_component_version(x.profile, _)))
      .filter(x => kind.forall(y => _normalize(x.profile.kind) == _normalize(y)))
      .sortBy(x => (x.profile.name, x.datasetId))
      .headOption
    BokComponentLookupResult(
      status = if (found.isDefined) "matched" else "no-match",
      datasetId = found.map(_.datasetId),
      profile = found.map(_.profile)
    )
  }

  def searchComponents(
    runtime: SemanticIntegrationRuntime,
    query: String,
    filters: BokComponentSearchFilters,
    limit: Int
  ): Consequence[BokComponentSearchResult] =
    _search(runtime, Vector(query), filters, limit)

  def recommendComponents(
    runtime: SemanticIntegrationRuntime,
    requirements: Vector[String],
    filters: BokComponentSearchFilters,
    limit: Int
  ): Consequence[BokComponentSearchResult] =
    _search(runtime, requirements, filters, limit)

  private def _search(
    runtime: SemanticIntegrationRuntime,
    requirements: Vector[String],
    filters: BokComponentSearchFilters,
    limit: Int
  ): Consequence[BokComponentSearchResult] = {
    val normalizedrequirements = requirements.map(_.trim).filter(_.nonEmpty).distinct
    val entries = _entries.filter(x => _accepts(x.profile, filters))
    if (normalizedrequirements.isEmpty || entries.isEmpty)
      Consequence.success(BokComponentSearchResult("no-match", Vector.empty))
    else
      _semantic_scores(runtime, normalizedrequirements, entries, limit).map { semanticscores =>
        val matches = entries.flatMap { entry =>
          val exactrequirements = normalizedrequirements.filter(_is_exact(entry.profile, _))
          val semanticrequirements = normalizedrequirements.filter { requirement =>
            semanticscores.get((entry.datasetId, entry.profile.name, requirement))
              .exists(_ >= BokComponentCatalog.MINIMUM_CANDIDATE_SCORE)
          }
          val matchedrequirements = (exactrequirements ++ semanticrequirements).distinct
          if (matchedrequirements.isEmpty)
            None
          else {
            val isexact = exactrequirements.size == normalizedrequirements.size
            val semanticscore = normalizedrequirements.map { requirement =>
              semanticscores.getOrElse((entry.datasetId, entry.profile.name, requirement), 0.0)
            }.sum / normalizedrequirements.size.toDouble
            val score = if (isexact) 1.0 else semanticscore
            val rationale =
              if (isexact)
                s"Exact identity or capability match for ${exactrequirements.mkString(", ")}."
              else
                s"Semantic candidate matching ${matchedrequirements.size} of ${normalizedrequirements.size} requirements: ${matchedrequirements.mkString(", ")}."
            Some(BokComponentMatch(
              entry.datasetId,
              entry.profile,
              if (isexact) "exact" else "candidate",
              score,
              matchedrequirements,
              rationale
            ))
          }
        }
        val ranked = matches
          .sortBy(x => (if (x.matchKind == "exact") 0 else 1, -x.score, x.profile.name, x.datasetId))
          .take(limit.max(1).min(100))
        BokComponentSearchResult(
          status = if (ranked.nonEmpty) "matched" else "no-match",
          results = ranked
        )
      }
  }

  private def _semantic_scores(
    runtime: SemanticIntegrationRuntime,
    requirements: Vector[String],
    entries: Vector[CatalogEntry],
    limit: Int
  ): Consequence[Map[(String, String, String), Double]] = {
    val entrymap = entries.map { entry =>
      (entry.datasetId, BokComponentProviderProjection.documentId(entry.profile)) -> entry
    }.toMap
    val searches = for {
      datasetid <- entries.map(_.datasetId).distinct
      requirement <- requirements
    } yield {
      runtime.query(requirement, Some(datasetid), Some(limit.max(10).min(100))).map { result =>
        result.results.flatMap { chunk =>
          entrymap.get((datasetid, chunk.documentId)).map { entry =>
            (datasetid, entry.profile.name, requirement) -> chunk.score.getOrElse(0.0)
          }
        }
      }
    }
    _sequence(searches).map { groups =>
      groups.flatten
        .groupMapReduce(_._1)(_._2)(_.max(_))
    }
  }

  private def _entries: Vector[CatalogEntry] = synchronized {
    _datasets.toVector.flatMap { case (datasetid, profiles) =>
      profiles.map(CatalogEntry(datasetid, _))
    }
  }

  private def _accepts(
    profile: BokComponentProfile,
    filters: BokComponentSearchFilters
  ): Boolean =
    filters.kind.forall(x => _normalize(profile.kind) == _normalize(x)) &&
      filters.capability.forall(_has_capability(profile, _)) &&
      filters.componentVersion.forall(_has_component_version(profile, _)) &&
      filters.runtimeVersion.forall(_supports_runtime(profile, _))

  private def _is_exact(profile: BokComponentProfile, requirement: String): Boolean = {
    val normalized = _normalize(requirement)
    normalized.nonEmpty && (
      _normalize(profile.name) == normalized ||
        _normalize(profile.title) == normalized ||
        profile.capabilities.exists { capability =>
          _capability_identifiers(capability).contains(normalized)
        }
    )
  }

  private def _has_capability(
    profile: BokComponentProfile,
    required: String
  ): Boolean = {
    val normalized = _normalize(required)
    profile.capabilities.exists { capability =>
      _capability_identifiers(capability).exists(x => x == normalized || x.contains(normalized))
    }
  }

  private def _capability_identifiers(capability: BokComponentCapability): Set[String] = {
    val serviceoperation = for {
      service <- capability.service
      operation <- capability.operation
    } yield s"$service $operation"
    Vector(
      Some(capability.name),
      capability.service,
      capability.operation,
      serviceoperation
    ).flatten.map(_normalize).filter(_.nonEmpty).toSet
  }

  private def _has_component_version(
    profile: BokComponentProfile,
    required: String
  ): Boolean = {
    val normalized = required.trim.toLowerCase
    (profile.versions ++ profile.latestRelease.toVector ++ profile.freshness.projectVersion.toVector)
      .exists(_.trim.toLowerCase == normalized)
  }

  private def _supports_runtime(
    profile: BokComponentProfile,
    required: String
  ): Boolean =
    profile.runtimeCompatibility.exists { compatibility =>
      val excluded = compatibility.excluded.exists(_same_version(_, required))
      val aboveMinimum = compatibility.minimum.forall(x => _compare_versions(required, x).exists(_ >= 0))
      val belowMaximum = compatibility.maximum.forall(x => _compare_versions(required, x).exists(_ <= 0))
      val bounded = compatibility.minimum.isDefined || compatibility.maximum.isDefined
      val explicitlyTested = compatibility.tested.exists(_same_version(_, required))
      !excluded && aboveMinimum && belowMaximum && (bounded || explicitlyTested)
    }

  private def _same_version(lhs: String, rhs: String): Boolean =
    _compare_versions(lhs, rhs).contains(0)

  private def _compare_versions(lhs: String, rhs: String): Option[Int] =
    for {
      left <- BokComponentCatalog._parse_runtime_version(lhs)
      right <- BokComponentCatalog._parse_runtime_version(rhs)
    } yield left.compare(right)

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

object BokComponentCatalog {
  val MINIMUM_CANDIDATE_SCORE = 0.6

  private final case class RuntimeVersion(
    core: Vector[BigInt],
    prerelease: Option[Vector[VersionIdentifier]]
  ) {
    def compare(rhs: RuntimeVersion): Int = {
      val corecomparison = _compare_core(core, rhs.core)
      if (corecomparison != 0)
        corecomparison
      else
        (prerelease, rhs.prerelease) match {
          case (None, None) => 0
          case (None, Some(_)) => 1
          case (Some(_), None) => -1
          case (Some(left), Some(right)) => _compare_prerelease(left, right)
        }
    }
  }

  private sealed trait VersionIdentifier
  private final case class NumericIdentifier(value: BigInt) extends VersionIdentifier
  private final case class TextIdentifier(value: String) extends VersionIdentifier

  private def _parse_runtime_version(p: String): Option[RuntimeVersion] = {
    val withoutbuild = p.trim.takeWhile(_ != '+')
    val parts = withoutbuild.split("-", 2).toVector
    val core = parts.headOption.toVector.flatMap(_.split("[.]").toVector)
    val corenumbers = core.map(x => Option.when(x.nonEmpty && x.forall(_.isDigit))(BigInt(x)))
    val prerelease = parts.drop(1).headOption.map { value =>
      "[A-Za-z]+|[0-9]+".r.findAllIn(value).map { identifier =>
        if (identifier.forall(_.isDigit))
          NumericIdentifier(BigInt(identifier))
        else
          TextIdentifier(identifier.toLowerCase)
      }.toVector
    }
    Option.when(core.nonEmpty && corenumbers.forall(_.isDefined) && prerelease.forall(_.nonEmpty))(
      RuntimeVersion(corenumbers.flatten, prerelease)
    )
  }

  private def _compare_core(lhs: Vector[BigInt], rhs: Vector[BigInt]): Int = {
    val size = lhs.size.max(rhs.size)
    _first_difference(lhs.padTo(size, BigInt(0)).zip(rhs.padTo(size, BigInt(0))).map { case (l, r) =>
      l.compare(r)
    })
  }

  private def _compare_prerelease(
    lhs: Vector[VersionIdentifier],
    rhs: Vector[VersionIdentifier]
  ): Int = {
    val comparisons = lhs.zip(rhs).map {
      case (NumericIdentifier(l), NumericIdentifier(r)) => l.compare(r)
      case (_: NumericIdentifier, _: TextIdentifier) => -1
      case (_: TextIdentifier, _: NumericIdentifier) => 1
      case (TextIdentifier(l), TextIdentifier(r)) => l.compareTo(r)
    }
    val comparison = _first_difference(comparisons)
    if (comparison != 0) comparison else lhs.size.compare(rhs.size)
  }

  private def _first_difference(values: Vector[Int]): Int =
    values.find(_ != 0).getOrElse(0)
}
