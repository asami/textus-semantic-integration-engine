package org.simplemodeling.textus.semanticintegration.runtime

import java.net.URI
import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Paths}
import scala.util.control.NonFatal

import io.circe.Json
import io.circe.parser.parse
import org.goldenport.Consequence
import org.goldenport.cncf.knowledge.KnowledgeSourceRef

/*
 * @since   Jul. 14, 2026
 * @version Jul. 15, 2026
 * @author  ASAMI, Tomoharu
 */
final case class BokComponentProfile(
  name: String,
  title: String,
  summary: Option[String],
  description: Option[String],
  kind: String,
  organization: Option[String],
  versions: Vector[String],
  latestRelease: Option[String],
  runtimeCompatibility: Option[BokComponentRuntimeCompatibility],
  capabilities: Vector[BokComponentCapability],
  dependencies: Vector[BokComponentDependency],
  references: BokComponentReferences,
  freshness: BokComponentFreshness,
  evidence: Vector[BokComponentEvidence],
  provenance: BokComponentProvenance,
  warnings: Vector[String]
)

final case class BokComponentRuntimeCompatibility(
  minimum: Option[String],
  maximum: Option[String],
  excluded: Vector[String],
  tested: Vector[String]
)

final case class BokComponentCapability(
  name: String,
  service: Option[String],
  operation: Option[String],
  description: Option[String]
)

final case class BokComponentDependency(
  name: String,
  version: Option[String],
  kind: Option[String]
)

final case class BokComponentReferences(
  catalog: URI,
  project: URI,
  repositoryArtifact: Option[URI],
  releaseHistory: Option[URI],
  artifacts: Vector[URI],
  documentation: Option[URI],
  source: Option[URI],
  bok: Option[URI]
)

final case class BokComponentFreshness(
  projectVersion: Option[String],
  latestRelease: Option[String],
  sourceCommit: Option[String],
  publishedAt: Option[String],
  releaseCurrent: Option[Boolean]
)

final case class BokComponentEvidence(
  kind: String,
  uri: URI
)

final case class BokComponentProvenance(
  sourceRef: KnowledgeSourceRef,
  sourceRepository: Option[String],
  sourcePath: Option[String],
  sourceCommit: Option[String],
  manifestUri: URI
)

object BokComponentMetadataReader {
  private val _manifest_schema = "cncf.knowledge-source.v1"
  private val _publication_schema = "cozy.publish-project.v1"
  private val _reference_index_schema = "cncf.component-reference-index.v1"
  private val _reference_index_kind = "component-reference-index"
  private val _resource_types = Map(
    "component-catalog-project" -> "catalog-project",
    "component-project-metadata" -> "project-metadata",
    "component-repository-artifact" -> "repository-artifact",
    "component-release-history" -> "release-history"
  )

  def read(
    baseuri: String,
    timeoutseconds: Int = 10
  ): Consequence[Vector[BokComponentProfile]] =
    _guard(s"Failed to read BoK component metadata from '$baseuri'") {
      val base = _base_uri(baseuri)
      val manifesturi = _resolve(base, "metadata/cncf/knowledge-source.json")
      for {
        manifestbody <- _fetch_required(manifesturi, timeoutseconds)
        manifest <- _parse_manifest(manifestbody, manifesturi)
        documents <- _sequence(manifest.resources.filter(x => _resource_types.contains(x.kind)).map(_read_document(base, _, timeoutseconds)))
        detailedprofiles <- _profiles(base, manifesturi, manifest.sourceref, documents)
        referenceprofiles <- _sequence(
          manifest.resources.filter(_.kind == _reference_index_kind).
            map(_read_reference_index(base, manifesturi, manifest.sourceref, _, timeoutseconds))
        )
      } yield _merge_profiles(detailedprofiles, referenceprofiles.flatten)
    }

  private def _parse_manifest(
    value: String,
    uri: URI
  ): Consequence[ManifestContract] =
    for {
      json <- _parse_json(value, s"KnowledgeSource manifest $uri")
      schema <- _required_string(json, "schemaVersion")
      _ <- _require(schema == _manifest_schema, s"Unsupported KnowledgeSource schemaVersion '$schema' at $uri")
      sourcekind <- _required_string(json, "sourceRef", "kind")
      sourcevalue <- _required_string(json, "sourceRef", "value")
      sourceuri = _string(json, "sourceRef", "uri")
      resourcesjson = _array(json, "resources")
      resources <- _sequence(resourcesjson.map(_manifest_resource(_, uri)))
    } yield ManifestContract(
      KnowledgeSourceRef(sourcekind, sourcevalue, sourceuri),
      resources.filter(x => _resource_types.contains(x.kind) || x.kind == _reference_index_kind)
    )

  private def _read_reference_index(
    base: URI,
    manifesturi: URI,
    sourceref: KnowledgeSourceRef,
    resource: ManifestResource,
    timeoutseconds: Int
  ): Consequence[Vector[BokComponentProfile]] = {
    val uri = _resolve(base, resource.href)
    for {
      body <- _fetch_required(uri, timeoutseconds)
      json <- _parse_json(body, s"${resource.kind} resource $uri")
      schema <- _required_string(json, "schemaVersion")
      _ <- _require(schema == _reference_index_schema, s"Unsupported component reference index schemaVersion '$schema' at $uri")
      kind <- _required_string(json, "kind")
      _ <- _require(kind == "car" || kind == "sar", s"Unsupported component reference index kind '$kind' at $uri")
      profiles <- _sequence(_array(json, "entries").map(_reference_profile(base, manifesturi, sourceref, uri, kind, _)))
    } yield profiles
  }

  private def _reference_profile(
    base: URI,
    manifesturi: URI,
    sourceref: KnowledgeSourceRef,
    indexuri: URI,
    indexkind: String,
    json: Json
  ): Consequence[BokComponentProfile] =
    for {
      name <- _required_string(json, "name")
      entrykind = _string(json, "kind").getOrElse(indexkind)
      _ <- _require(entrykind == indexkind, s"Component reference kind mismatch for '$name': index '$indexkind', entry '$entrykind'")
    } yield {
      val versions = _versions(json, "versions")
      val latestrelease = _string(json, "recommended").
        orElse(_string(json, "latest_stable")).
        orElse(_string(json, "latest_snapshot")).
        orElse(versions.headOption)
      val latestentry = latestrelease.flatMap { latest =>
        _array(json, "versions").find(x => _string(x, "version").contains(latest))
      }
      val artifacturis = _array(json, "versions").flatMap(x => _string(x, "file")).map(_resolve(base, _)).distinct
      val bok = _string(json, "public_path").map(_resolve(base, _))
      BokComponentProfile(
        name = name,
        title = _string(json, "title").getOrElse(name),
        summary = _string(json, "summary"),
        description = None,
        kind = entrykind,
        organization = _string(json, "organization"),
        versions = versions,
        latestRelease = latestrelease,
        runtimeCompatibility = None,
        capabilities = Vector.empty,
        dependencies = Vector.empty,
        references = BokComponentReferences(
          catalog = indexuri,
          project = indexuri,
          repositoryArtifact = None,
          releaseHistory = None,
          artifacts = artifacturis,
          documentation = None,
          source = None,
          bok = bok
        ),
        freshness = BokComponentFreshness(
          projectVersion = None,
          latestRelease = latestrelease,
          sourceCommit = None,
          publishedAt = latestentry.flatMap(x => _string(x, "published_at")),
          releaseCurrent = None
        ),
        evidence = Vector(BokComponentEvidence(_reference_index_kind, indexuri)),
        provenance = BokComponentProvenance(
          sourceref,
          sourceRepository = None,
          sourcePath = _string(json, "source_path"),
          sourceCommit = None,
          manifestUri = manifesturi
        ),
        warnings = Vector(
          s"Component '$name' is published as an existence-only repository reference.",
          s"Component '$name' usage, capabilities, and dependencies remain owned by CBD Support."
        )
      )
    }

  private def _merge_profiles(
    detailed: Vector[BokComponentProfile],
    references: Vector[BokComponentProfile]
  ): Vector[BokComponentProfile] = {
    val detailedkeys = detailed.map(x => (x.kind, x.name)).toSet
    (detailed ++ references.filterNot(x => detailedkeys.contains((x.kind, x.name)))).
      groupBy(x => (x.kind, x.name)).values.map(_.head).toVector.sortBy(x => (x.kind, x.name))
  }

  private def _manifest_resource(
    json: Json,
    manifesturi: URI
  ): Consequence[ManifestResource] =
    for {
      kind <- _required_string(json, "kind")
      href <- _required_string(json, "href")
      relativehref <- _relative_resource_href(href, manifesturi)
    } yield ManifestResource(kind, relativehref)

  private def _relative_resource_href(href: String, manifesturi: URI): Consequence[String] =
    try {
      val uri = URI.create(href)
      val segments = Option(uri.getPath).toVector.flatMap(_.split("/")).filter(_.nonEmpty)
      _require(
        !uri.isAbsolute && uri.getRawAuthority == null && !href.startsWith("/") && !segments.contains(".."),
        s"KnowledgeSource component resource must be relative to its BoK base at $manifesturi: $href"
      ).map(_ => href)
    } catch {
      case NonFatal(error) =>
        Consequence.failure(s"Invalid KnowledgeSource component resource URI at $manifesturi: $href: ${error.getMessage}")
    }

  private def _read_document(
    base: URI,
    resource: ManifestResource,
    timeoutseconds: Int
  ): Consequence[ComponentDocument] = {
    val uri = _resolve(base, resource.href)
    for {
      body <- _fetch_required(uri, timeoutseconds)
      json <- _parse_json(body, s"${resource.kind} resource $uri")
      schema <- _required_string(json, "schema")
      _ <- _require(schema == _publication_schema, s"Unsupported Cozy publication schema '$schema' at $uri")
      actualtype <- _required_string(json, "type")
      expectedtype = _resource_types(resource.kind)
      _ <- _require(actualtype == expectedtype, s"Expected Cozy publication type '$expectedtype' at $uri but found '$actualtype'")
      expectedname <- _expected_name(resource.kind, uri)
      actualname <- _document_name(resource.kind, json)
      _ <- _require(actualname == expectedname, s"Component identity mismatch at $uri: expected '$expectedname' but found '$actualname'")
    } yield ComponentDocument(resource.kind, actualname, uri, json)
  }

  private def _profiles(
    base: URI,
    manifesturi: URI,
    sourceref: KnowledgeSourceRef,
    documents: Vector[ComponentDocument]
  ): Consequence[Vector[BokComponentProfile]] = {
    val grouped = documents.groupBy(_.name)
    _sequence(grouped.keys.toVector.sorted.map { name =>
      _profile(base, manifesturi, sourceref, name, grouped(name))
    })
  }

  private def _profile(
    base: URI,
    manifesturi: URI,
    sourceref: KnowledgeSourceRef,
    name: String,
    documents: Vector[ComponentDocument]
  ): Consequence[BokComponentProfile] =
    for {
      catalog <- _required_document(name, "component-catalog-project", documents)
      project <- _required_document(name, "component-project-metadata", documents)
      kind <- _required_string(project.json, "project", "kind")
      _ <- _require(kind == "car" || kind == "sar", s"Unsupported component kind '$kind' for '$name'")
      catalogkind <- _required_string(catalog.json, "project", "kind")
      _ <- _require(catalogkind == kind, s"Component kind mismatch for '$name': catalog '$catalogkind', project '$kind'")
    } yield {
      val artifact = documents.find(_.kind == "component-repository-artifact")
      val release = documents.find(_.kind == "component-release-history")
      val artifactkind = artifact.flatMap(x => _artifact_kind(x.json, kind))
      val projectversion = _string(project.json, "project", "version")
      val artifactversions = artifactkind.toVector.flatMap(_versions(_, "versions"))
      val releaseversions = release.toVector.flatMap(x => _versions(x.json, "release", "versions"))
      val versions = (artifactversions ++ releaseversions ++ projectversion).distinct
      val latestrelease = release.flatMap(x => _string(x.json, "release", "latest")).
        orElse(artifactkind.flatMap(_string(_, "latestRelease")))
      val title = _string(project.json, "project", "title").getOrElse(name)
      val runtime = _runtime_compatibility(project.json, artifactkind)
      val capabilities = _capabilities(project.json)
      val dependencies = _dependencies(project.json)
      val sourcerepository = _string(project.json, "sourceRepository")
      val sourcepath = _string(project.json, "sourcePath")
      val sourcecommit = _string(project.json, "sourceCommit")
      val publishedat = release.flatMap(x => _latest_published_at(x.json, latestrelease))
      val warnings = Vector(
        Option.when(_string(project.json, "project", "title").isEmpty)(s"Component '$name' has no title; name was used."),
        Option.when(_string(project.json, "project", "summary").isEmpty)(s"Component '$name' has no summary."),
        Option.when(_string(project.json, "project", "description").isEmpty)(s"Component '$name' has no description."),
        Option.when(artifact.isEmpty)(s"Component '$name' has no repository artifact metadata."),
        Option.when(release.isEmpty)(s"Component '$name' has no release history metadata."),
        Option.when(versions.isEmpty)(s"Component '$name' has no published versions."),
        Option.when(latestrelease.isEmpty)(s"Component '$name' has no latest release."),
        Option.when(runtime.isEmpty)(s"Component '$name' has no runtime compatibility metadata."),
        Option.when(capabilities.isEmpty)(s"Component '$name' has no published capabilities."),
        Option.when(dependencies.isEmpty)(s"Component '$name' has no published component dependencies."),
        Option.when(sourcecommit.isEmpty)(s"Component '$name' has no source commit provenance."),
        Option.when(projectversion.nonEmpty && latestrelease.nonEmpty && projectversion != latestrelease)(
          s"Component '$name' project version '${projectversion.get}' differs from latest release '${latestrelease.get}'."
        )
      ).flatten
      val artifacturis = artifact.toVector.flatMap(x => _artifact_uris(base, x.json))
      val documentation = _string(project.json, "project", "documentation").map(_resolve(base, _))
      val source = _string(project.json, "project", "source").map(_resolve(base, _))
      val bok = _string(project.json, "publication", "path").map(_resolve(base, _))
      val evidence = documents.sortBy(_.kind).map(x => BokComponentEvidence(x.kind, x.uri))
      BokComponentProfile(
        name = name,
        title = title,
        summary = _string(project.json, "project", "summary"),
        description = _string(project.json, "project", "description"),
        kind = kind,
        organization = _string(project.json, "project", "organization"),
        versions = versions,
        latestRelease = latestrelease,
        runtimeCompatibility = runtime,
        capabilities = capabilities,
        dependencies = dependencies,
        references = BokComponentReferences(
          catalog = catalog.uri,
          project = project.uri,
          repositoryArtifact = artifact.map(_.uri),
          releaseHistory = release.map(_.uri),
          artifacts = artifacturis,
          documentation = documentation,
          source = source,
          bok = bok
        ),
        freshness = BokComponentFreshness(
          projectVersion = projectversion,
          latestRelease = latestrelease,
          sourceCommit = sourcecommit,
          publishedAt = publishedat,
          releaseCurrent = for {
            current <- projectversion
            latest <- latestrelease
          } yield current == latest
        ),
        evidence = evidence,
        provenance = BokComponentProvenance(sourceref, sourcerepository, sourcepath, sourcecommit, manifesturi),
        warnings = warnings
      )
    }

  private def _required_document(
    name: String,
    kind: String,
    documents: Vector[ComponentDocument]
  ): Consequence[ComponentDocument] =
    Consequence.successOrPropertyNotFound(s"$kind resource for component '$name'", documents.find(_.kind == kind))

  private def _expected_name(kind: String, uri: URI): Consequence[String] = {
    val path = Paths.get(uri.getPath)
    val value =
      if (kind == "component-project-metadata")
        Option(path.getParent).flatMap(x => Option(x.getFileName)).map(_.toString)
      else
        Option(path.getFileName).map(_.toString.stripSuffix(".json"))
    Consequence.successOrPropertyNotFound(s"component identity in resource URI $uri", value.filter(_.nonEmpty))
  }

  private def _document_name(kind: String, json: Json): Consequence[String] =
    kind match {
      case "component-release-history" =>
        Consequence.successOrPropertyNotFound(
          "component release identity",
          _string(json, "project", "name").orElse(_string(json, "release", "name"))
        )
      case _ =>
        Consequence.successOrPropertyNotFound("component project identity", _string(json, "project", "name"))
    }

  private def _artifact_kind(json: Json, kind: String): Option[Json] =
    _array(json, "artifact", "kinds").find(x => _string(x, "type").contains(kind))

  private def _runtime_compatibility(
    project: Json,
    artifactkind: Option[Json]
  ): Option[BokComponentRuntimeCompatibility] = {
    val candidates = Vector(
      _focus(project, "project", "runtime", "cncf"),
      _focus(project, "runtime", "cncf"),
      _focus(project, "project", "packaging", "car", "runtime", "cncf"),
      artifactkind.flatMap(_focus(_, "runtime", "cncf"))
    ).flatten
    candidates.flatMap { value =>
      val minimum = _string(value, "minimum")
      val maximum = _string(value, "maximum")
      val excluded = _strings(value, "excluded")
      val tested = _strings(value, "tested")
      Option.when(minimum.nonEmpty || maximum.nonEmpty || excluded.nonEmpty || tested.nonEmpty)(
        BokComponentRuntimeCompatibility(minimum, maximum, excluded, tested)
      )
    }.headOption
  }

  private def _capabilities(json: Json): Vector[BokComponentCapability] = {
    val direct = (_array(json, "project", "capabilities") ++ _array(json, "capabilities")).flatMap(_capability(None, _))
    val services = (_array(json, "project", "services") ++ _array(json, "services")).flatMap { servicejson =>
      val service = _string(servicejson, "name")
      val operations = _array(servicejson, "operations").flatMap(_capability(service, _))
      service.toVector.map(x => BokComponentCapability(x, Some(x), None, _string(servicejson, "description"))) ++ operations
    }
    (direct ++ services).distinct
  }

  private def _capability(
    service: Option[String],
    json: Json
  ): Option[BokComponentCapability] =
    json.asString.filter(_.trim.nonEmpty).map { name =>
      BokComponentCapability(name.trim, service, None, None)
    }.orElse {
      val operation = _string(json, "operation").orElse(_string(json, "name"))
      operation.map { name =>
        BokComponentCapability(name, _string(json, "service").orElse(service), operation, _string(json, "description"))
      }
    }

  private def _dependencies(json: Json): Vector[BokComponentDependency] =
    (_array(json, "project", "dependencies") ++ _array(json, "dependencies")).flatMap { value =>
      value.asString.filter(_.trim.nonEmpty).map { name =>
        BokComponentDependency(name.trim, None, None)
      }.orElse {
        _string(value, "name").map { name =>
          BokComponentDependency(name, _string(value, "version"), _string(value, "kind"))
        }
      }
    }.distinct

  private def _artifact_uris(base: URI, json: Json): Vector[URI] =
    _array(json, "artifact", "files").flatMap(x => _string(x, "publicPath").orElse(_string(x, "warehousePath"))).
      map(_resolve(base, _)).distinct

  private def _latest_published_at(json: Json, latestrelease: Option[String]): Option[String] =
    latestrelease.flatMap { latest =>
      _array(json, "release", "versions").find(x => _string(x, "version").contains(latest)).
        flatMap(x => _string(x, "publishedAt").orElse(_string(x, "published_at")))
    }

  private def _versions(json: Json, path: String*): Vector[String] =
    _array(json, path: _*).flatMap { value =>
      value.asString.orElse(_string(value, "version"))
    }.map(_.trim).filter(_.nonEmpty)

  private def _parse_json(value: String, label: String): Consequence[Json] =
    parse(value).fold(
      error => Consequence.failure(s"Invalid $label JSON: ${error.message}"),
      Consequence.success
    )

  private def _required_string(json: Json, path: String*): Consequence[String] =
    Consequence.successOrPropertyNotFound(path.mkString("."), _string(json, path: _*))

  private def _string(json: Json, path: String*): Option[String] =
    _focus(json, path: _*).flatMap(_.asString).map(_.trim).filter(_.nonEmpty)

  private def _strings(json: Json, path: String*): Vector[String] =
    _array(json, path: _*).flatMap(_.asString).map(_.trim).filter(_.nonEmpty)

  private def _array(json: Json, path: String*): Vector[Json] =
    _focus(json, path: _*).flatMap(_.asArray).map(_.toVector).getOrElse(Vector.empty)

  private def _focus(json: Json, path: String*): Option[Json] =
    path.foldLeft(Option(json)) { (current, field) =>
      current.flatMap(_.hcursor.downField(field).focus)
    }

  private def _require(condition: Boolean, message: => String): Consequence[Unit] =
    if (condition)
      Consequence.unit
    else
      Consequence.failure(message)

  private def _sequence[A](values: Vector[Consequence[A]]): Consequence[Vector[A]] =
    values.foldLeft(Consequence.success(Vector.empty[A])) { (result, value) =>
      for {
        collected <- result
        element <- value
      } yield collected :+ element
    }

  private def _guard[A](message: => String)(body: => Consequence[A]): Consequence[A] =
    try {
      body
    } catch {
      case NonFatal(error) => Consequence.failure(s"$message: ${error.getMessage}")
    }

  private def _fetch_required(uri: URI, timeoutseconds: Int): Consequence[String] =
    uri.getScheme match {
      case "file" =>
        val path = Paths.get(uri)
        if (Files.isRegularFile(path))
          Consequence.success(Files.readString(path, StandardCharsets.UTF_8))
        else
          Consequence.failure(s"BoK component metadata file not found: $uri")
      case "http" | "https" =>
        SemanticHttp.get(uri.toString, timeoutseconds = timeoutseconds).flatMap { response =>
          if (response.statusCode >= 200 && response.statusCode < 300)
            Consequence.success(response.body)
          else
            Consequence.failure(s"HTTP ${response.statusCode} while fetching $uri")
        }
      case other =>
        Consequence.failure(s"Unsupported BoK component metadata URI scheme: $other")
    }

  private def _base_uri(value: String): URI = {
    val raw = URI.create(value)
    val uri =
      if (raw.getScheme == null)
        Paths.get(value).toAbsolutePath.normalize().toUri
      else
        raw
    val text = uri.toString
    if (text.endsWith("/")) uri else URI.create(text + "/")
  }

  private def _resolve(base: URI, href: String): URI =
    base.resolve(href.stripPrefix("/"))

  private final case class ManifestContract(
    sourceref: KnowledgeSourceRef,
    resources: Vector[ManifestResource]
  )

  private final case class ManifestResource(kind: String, href: String)

  private final case class ComponentDocument(
    kind: String,
    name: String,
    uri: URI,
    json: Json
  )
}
