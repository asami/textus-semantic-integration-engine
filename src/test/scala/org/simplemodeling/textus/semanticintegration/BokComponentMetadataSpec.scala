package org.simplemodeling.textus.semanticintegration

import java.net.URI
import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, Paths}

import org.goldenport.Consequence
import org.goldenport.cncf.context.ExecutionContext
import org.goldenport.cncf.http.FakeHttpDriver
import org.goldenport.cncf.resource.{ResourceAccess, ResourceUrlPolicy, TextusUrnResourcePolicy}
import org.scalatest.GivenWhenThen
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import org.simplemodeling.textus.semanticintegration.runtime.BokComponentMetadataReader

/*
 * @since   Jul. 14, 2026
 * @version Jul. 16, 2026
 * @author  ASAMI, Tomoharu
 */
class BokComponentMetadataSpec
    extends AnyWordSpec
    with GivenWhenThen
    with Matchers {
  "BoK component metadata reader" should {
    "normalize publication resources" which {
      "join live-shaped Cozy CAR and SAR metadata with explicit optional-field warnings" in {
        Given("a KnowledgeSource manifest with current Cozy CAR and SAR publication resources")
        val root = _temp_root()
        _write_complete_component(root, "textus-account", "car", "0.2.0")
        _write_complete_component(root, "textus-runtime", "sar", "1.0.0")
        _write_manifest(root, _complete_resources("textus-account") ++ _complete_resources("textus-runtime"))

        When("SIE reads the explicit publication metadata contract")
        val profiles = BokComponentMetadataReader.read(_context(root), _reference(root)).TAKE
        val car = profiles.find(_.name == "textus-account").get
        val sar = profiles.find(_.name == "textus-runtime").get

        Then("current identity, versions, references, evidence, and unavailable enrichment are retained")
        profiles.map(_.kind).toSet shouldBe Set("car", "sar")
        car.title shouldBe "Textus Account"
        car.versions should contain allOf ("0.2.0", "0.1.0")
        car.latestRelease shouldBe Some("0.2.0")
        car.runtimeCompatibility shouldBe None
        car.capabilities shouldBe empty
        car.dependencies shouldBe empty
        car.references.artifacts should contain(
          URI.create(s"${_reference(root)}/repository/car/textus-account/0.2.0/textus-account-0.2.0.car")
        )
        car.evidence.map(_.kind).toSet shouldBe _complete_resources("textus-account").map(_._1).toSet
        car.provenance.sourceRef.value shouldBe "knowledgehub"
        car.provenance.sourceRepository shouldBe None
        car.freshness.releaseCurrent shouldBe Some(true)
        car.freshness.publishedAt shouldBe None
        car.warnings.mkString(" ") should include("no runtime compatibility metadata")
        car.warnings.mkString(" ") should include("no published capabilities")
        car.warnings.mkString(" ") should include("no published component dependencies")
        car.warnings.mkString(" ") should include("no source commit provenance")
        sar.kind shouldBe "sar"
      }

      "retain optional design enrichment when a publisher supplies it" in {
        Given("a Cozy publication resource set with explicit optional design metadata")
        val root = _temp_root()
        _write_complete_component(root, "textus-account", "car", "0.2.0", enriched = true)
        _write_manifest(root, _complete_resources("textus-account"))

        When("SIE normalizes the enriched component contract")
        val profile = BokComponentMetadataReader.read(_context(root), _reference(root)).TAKE.head

        Then("runtime, capabilities, dependencies, provenance, and publication freshness are retained")
        profile.runtimeCompatibility.flatMap(_.minimum) shouldBe Some("0.5.1-SNAPSHOT")
        profile.runtimeCompatibility.toVector.flatMap(_.tested) should contain("0.5.1-SNAPSHOT")
        profile.capabilities.map(_.name) should contain allOf ("Account", "signup", "signin")
        profile.dependencies.map(_.name) should contain("textus-session")
        profile.provenance.sourceRepository shouldBe Some("textus-account")
        profile.freshness.publishedAt shouldBe Some("2026-07-14T10:00:00Z")
        profile.warnings shouldBe empty
      }

      "preserve a partial profile with observable warnings when optional metadata is absent" in {
        Given("catalog and canonical project metadata without artifact or release records")
        val root = _temp_root()
        _write_catalog(root, "textus-minimal", "car", schema = "cozy.publish-project.v1")
        _write(
          root.resolve("metadata/projects/textus-minimal/metadata.json"),
          _project_json("textus-minimal", "car", "0.1.0", complete = false)
        )
        _write_manifest(
          root,
          Vector(
            "component-catalog-project" -> "metadata/catalog/projects/textus-minimal.json",
            "component-project-metadata" -> "metadata/projects/textus-minimal/metadata.json"
          )
        )

        When("SIE normalizes the available component metadata")
        val profile = BokComponentMetadataReader.read(_context(root), _reference(root)).TAKE.head

        Then("required identity survives and every unavailable optional layer is explicit")
        profile.name shouldBe "textus-minimal"
        profile.title shouldBe "textus-minimal"
        profile.versions should contain("0.1.0")
        profile.references.repositoryArtifact shouldBe None
        profile.references.releaseHistory shouldBe None
        profile.warnings.mkString(" ") should include("no repository artifact metadata")
        profile.warnings.mkString(" ") should include("no release history metadata")
        profile.warnings.mkString(" ") should include("no runtime compatibility metadata")
        profile.warnings.mkString(" ") should include("no published capabilities")
      }

      "retain repository CAR and SAR existence references without claiming CBD detail" in {
        Given("a KnowledgeSource manifest with generated repository component-reference indexes")
        val root = _temp_root()
        _write_reference_index(root, "car", "textus-account", "0.2.0")
        _write_reference_index(root, "sar", "nict-knowledgehub", "0.1.0-SNAPSHOT")
        _write_manifest(
          root,
          Vector(
            "component-reference-index" -> "metadata/repository/car/index.json",
            "component-reference-index" -> "metadata/repository/sar/index.json"
          )
        )

        When("SIE reads existence-only component references")
        val profiles = BokComponentMetadataReader.read(_context(root), _reference(root)).TAKE
        val car = profiles.find(x => x.kind == "car" && x.name == "textus-account").get
        val sar = profiles.find(x => x.kind == "sar" && x.name == "nict-knowledgehub").get

        Then("identity, kind, version, evidence, and ownership boundaries remain explicit")
        profiles.map(x => x.kind -> x.name).toSet shouldBe Set(
          "car" -> "textus-account",
          "sar" -> "nict-knowledgehub"
        )
        car.latestRelease shouldBe Some("0.2.0")
        sar.versions should contain("0.1.0-SNAPSHOT")
        sar.capabilities shouldBe empty
        sar.dependencies shouldBe empty
        sar.evidence.map(_.kind) shouldBe Vector("component-reference-index")
        sar.warnings.mkString(" ") should include("existence-only repository reference")
        sar.warnings.mkString(" ") should include("remain owned by CBD Support")
      }
    }

    "validate the resource contract" which {
      "reject unsupported Cozy publication schema versions" in {
        Given("a catalog resource with an unsupported schema")
        val root = _temp_root()
        _write_catalog(root, "textus-broken", "car", schema = "cozy.publish-project.v2")
        _write(
          root.resolve("metadata/projects/textus-broken/metadata.json"),
          _project_json("textus-broken", "car", "0.1.0", complete = false)
        )
        _write_manifest(
          root,
          Vector(
            "component-catalog-project" -> "metadata/catalog/projects/textus-broken.json",
            "component-project-metadata" -> "metadata/projects/textus-broken/metadata.json"
          )
        )

        When("SIE reads the component contract")
        val result = BokComponentMetadataReader.read(_context(root), _reference(root))

        Then("the unsupported schema is a deterministic structured failure")
        result should matchPattern { case Consequence.Failure(_) => }
        _failure_message(result) should include("Unsupported Cozy publication schema")
      }

      "reject resource and document identity mismatches" in {
        Given("a catalog URI whose embedded project identity names another component")
        val root = _temp_root()
        _write_catalog(root, "different-component", "car", schema = "cozy.publish-project.v1", filename = "textus-broken")
        _write(
          root.resolve("metadata/projects/textus-broken/metadata.json"),
          _project_json("textus-broken", "car", "0.1.0", complete = false)
        )
        _write_manifest(
          root,
          Vector(
            "component-catalog-project" -> "metadata/catalog/projects/textus-broken.json",
            "component-project-metadata" -> "metadata/projects/textus-broken/metadata.json"
          )
        )

        When("SIE validates the resource contract")
        val result = BokComponentMetadataReader.read(_context(root), _reference(root))

        Then("the conflicting identity is rejected before materialization")
        result should matchPattern { case Consequence.Failure(_) => }
        _failure_message(result) should include("Component identity mismatch")
      }

      "reject non-relative component resources" in {
        Given("a KnowledgeSource manifest that points outside its BoK base URI")
        val root = _temp_root()
        _write_manifest(
          root,
          Vector("component-catalog-project" -> "https://example.com/metadata/catalog/projects/external.json")
        )

        When("SIE validates the KnowledgeSource resource")
        val result = BokComponentMetadataReader.read(_context(root), _reference(root))

        Then("the resource is rejected instead of becoming an unbounded fetch")
        result should matchPattern { case Consequence.Failure(_) => }
        _failure_message(result) should include("must be relative")
      }

      "reject relative component resources that escape the BoK base" in {
        Given("a KnowledgeSource manifest that traverses above its BoK base URI")
        val root = _temp_root()
        _write_manifest(
          root,
          Vector("component-catalog-project" -> "../outside/catalog-project.json")
        )

        When("SIE validates the KnowledgeSource resource")
        val result = BokComponentMetadataReader.read(_context(root), _reference(root))

        Then("the traversal is rejected before any metadata is fetched")
        result should matchPattern { case Consequence.Failure(_) => }
        _failure_message(result) should include("must be relative to its BoK base")
      }

      "return invalid base URIs through Consequence" in {
        Given("a syntactically invalid BoK base URI")

        When("SIE starts the component metadata read")
        val result = BokComponentMetadataReader.read(ExecutionContext.create(), "http://[invalid")

        Then("the DSL returns its structured reference-format failure")
        result should matchPattern { case Consequence.Failure(_) => }
        _failure_message(result) should include("absolute URL or URN")
      }
    }
  }

  private def _context(root: Path): ExecutionContext = {
    val parent = Option(root.getParent).getOrElse(root)
    val access = ResourceAccess.standard(
      ResourceUrlPolicy(),
      TextusUrnResourcePolicy(Map("bok" -> parent)),
      FakeHttpDriver.okText("unused")
    )
    ExecutionContext.withResourceAccess(ExecutionContext.create(), access)
  }

  private def _reference(root: Path): String =
    s"urn:textus:bok:${root.getFileName}"

  private def _write_complete_component(
    root: Path,
    name: String,
    kind: String,
    version: String,
    enriched: Boolean = false
  ): Unit = {
    _write_catalog(root, name, kind, schema = "cozy.publish-project.v1")
    _write(root.resolve(s"metadata/projects/$name/metadata.json"), _project_json(name, kind, version, complete = true, enriched = enriched))
    _write(root.resolve(s"metadata/artifacts/repository/$name.json"), _artifact_json(name, kind, version, enriched))
    _write(root.resolve(s"metadata/releases/$name.json"), _release_json(name, version, enriched))
  }

  private def _write_catalog(
    root: Path,
    name: String,
    kind: String,
    schema: String,
    filename: String = ""
  ): Unit = {
    val basename = if (filename.isEmpty) name else filename
    _write(
      root.resolve(s"metadata/catalog/projects/$basename.json"),
      s"""{
         |  "schema": "$schema",
         |  "type": "catalog-project",
         |  "project": {
         |    "name": "$name",
         |    "title": "${_title(name)}",
         |    "kind": "$kind",
         |    "metadata": "metadata/projects/$name/metadata"
         |  }
         |}
         |""".stripMargin
    )
  }

  private def _project_json(
    name: String,
    kind: String,
    version: String,
    complete: Boolean,
    enriched: Boolean = false
  ): String = {
    val descriptive =
      if (complete)
        s""",
           |    "title": "${_title(name)}",
           |    "organization": "org.textus",
           |    "summary": "Reusable $kind component.",
           |    "description": "Provides reusable design capabilities.",
           |    "scalaVersion": "3.3.8",
           |    "sbtVersion": "1.9.7",
           |    "buildSettings": {
           |      "cozyPlugin": true,
           |      "cozyPackaging": "$kind",
           |      "cncfVersion": "0.5.1-SNAPSHOT",
           |      "cncfDependency": true,
           |      "sbtCozyPlugin": true
           |    }""".stripMargin
      else
        ""
    val design =
      if (enriched)
        s""",
           |    "documentation": "docs/$name/index.html",
           |    "source": "source/$name",
           |    "runtime": {
           |      "cncf": {"minimum": "0.5.1-SNAPSHOT", "maximum": "0.5.x", "excluded": [], "tested": ["0.5.1-SNAPSHOT"]}
           |    },
           |    "services": [
           |      {"name": "Account", "description": "Account service", "operations": ["signup", "signin"]}
           |    ],
           |    "dependencies": [
           |      {"name": "textus-session", "version": "0.1.0", "kind": "car"}
           |    ]""".stripMargin
      else
        ""
    val provenance =
      if (enriched)
        s"""  "sourceRepository": "$name",
           |  "sourcePath": ".",
           |  "sourceCommit": "0123456789abcdef",
           |""".stripMargin
      else
        ""
    s"""{
       |  "schema": "cozy.publish-project.v1",
       |  "type": "project-metadata",
       |$provenance
       |  "project": {
       |    "name": "$name",
       |    "kind": "$kind",
       |    "version": "$version"$descriptive$design
       |  },
       |  "publication": {"path": "components/textus/$name"}
       |}
       |""".stripMargin
  }

  private def _artifact_json(name: String, kind: String, version: String, enriched: Boolean): String = {
    val runtime =
      if (enriched)
        """,
          |        "runtime": {"cncf": {"minimum": "0.5.1-SNAPSHOT", "tested": ["0.5.1-SNAPSHOT"]}}""".stripMargin
      else
        ""
    s"""{
       |  "schema": "cozy.publish-project.v1",
       |  "type": "repository-artifact",
       |  "project": {"name": "$name", "kind": "$kind"},
       |  "artifact": {
       |    "kinds": [
       |      {
       |        "type": "$kind",
       |        "versions": ["$version", "0.1.0"],
       |        "latestRelease": "$version"$runtime
       |      }
       |    ],
       |    "files": [
       |      {"type": "$kind", "version": "$version", "publicPath": "repository/$kind/$name/$version/$name-$version.$kind"}
       |    ]
       |  }
       |}
       |""".stripMargin
  }

  private def _release_json(name: String, version: String, enriched: Boolean): String = {
    val latestpublished = if (enriched) ", \"publishedAt\": \"2026-07-14T10:00:00Z\"" else ""
    val previouspublished = if (enriched) ", \"publishedAt\": \"2026-06-01T10:00:00Z\"" else ""
    s"""{
       |  "schema": "cozy.publish-project.v1",
       |  "type": "release-history",
       |  "project": {"name": "$name"},
       |  "release": {
       |    "name": "$name",
       |    "latest": "$version",
       |    "versions": [
       |      {"version": "$version"$latestpublished, "artifacts": []},
       |      {"version": "0.1.0"$previouspublished, "artifacts": []}
       |    ]
       |  }
       |}
       |""".stripMargin
  }

  private def _write_manifest(
    root: Path,
    resources: Vector[(String, String)]
  ): Unit = {
    val resourcejson = resources.map { case (kind, href) =>
      s"""    {"kind": "$kind", "href": "$href", "mediaType": "application/json"}"""
    }.mkString(",\n")
    _write(
      root.resolve("metadata/cncf/knowledge-source.json"),
      s"""{
         |  "schemaVersion": "cncf.knowledge-source.v1",
         |  "kind": "bok-site",
         |  "id": "knowledgehub",
         |  "sourceRef": {"kind": "bok-site", "value": "knowledgehub", "uri": "https://example.com/knowledgehub/"},
         |  "resources": [
         |$resourcejson
         |  ]
         |}
         |""".stripMargin
    )
  }

  private def _complete_resources(name: String): Vector[(String, String)] =
    Vector(
      "component-catalog-project" -> s"metadata/catalog/projects/$name.json",
      "component-project-metadata" -> s"metadata/projects/$name/metadata.json",
      "component-repository-artifact" -> s"metadata/artifacts/repository/$name.json",
      "component-release-history" -> s"metadata/releases/$name.json"
    )

  private def _write_reference_index(
    root: Path,
    kind: String,
    name: String,
    version: String
  ): Unit =
    _write(
      root.resolve(s"metadata/repository/$kind/index.json"),
      s"""{
         |  "schemaVersion": "cncf.component-reference-index.v1",
         |  "kind": "$kind",
         |  "entries": [
         |    {
         |      "name": "$name",
         |      "title": "$name",
         |      "kind": "$kind",
         |      "recommended": "$version",
         |      "source_path": "repository/catalog/$kind/$name.yaml",
         |      "public_path": "repository/$kind/$name/index.html",
         |      "versions": [
         |        {
         |          "version": "$version",
         |          "channel": "snapshot",
         |          "status": "active",
         |          "file": "repository/$kind/$name/$version/$name-$version.$kind"
         |        }
         |      ]
         |    }
         |  ]
         |}
         |""".stripMargin
    )

  private def _title(name: String): String =
    name.split("-").map(_.capitalize).mkString(" ")

  private def _failure_message[A](result: Consequence[A]): String =
    result match {
      case Consequence.Failure(conclusion) => conclusion.display
      case _ => ""
    }

  private def _temp_root(): Path = {
    val parent = Paths.get("target", "test-work", "bok-component-metadata")
    Files.createDirectories(parent)
    Files.createTempDirectory(parent, "component-publication-")
  }

  private def _write(path: Path, content: String): Unit = {
    Files.createDirectories(path.getParent)
    Files.writeString(path, content, StandardCharsets.UTF_8)
  }
}
