package org.simplemodeling.textus.semanticintegration

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, Paths}

import org.goldenport.cncf.knowledge.{KnowledgeFrameKind, KnowledgeWorkingSet}
import org.scalatest.funspec.AnyFunSpec
import org.scalatest.matchers.should.Matchers
import org.simplemodeling.textus.semanticintegration.runtime.{
  BokKnowledgeSourceProjection,
  BokKnowledgeSourceReader
}

/*
 * @since   Jun. 28, 2026
 * @version Jun. 28, 2026
 * @author  ASAMI, Tomoharu
 */
class BokKnowledgeSourceSpec extends AnyFunSpec with Matchers {
  describe("BokKnowledgeSourceReader") {
    it(
      "reads manifest-backed file URI and projects glossary terms to KnowledgeNodes"
    ) {
      val root = _temp_root()
      _write(
        root.resolve("metadata/cncf/knowledge-source.json"),
        """{
          |  "schemaVersion": "cncf.knowledge-source.v1",
          |  "kind": "bok-site",
          |  "id": "knowledgehub",
          |  "label": "KnowledgeHub",
          |  "sourceRef": {
          |    "kind": "bok-site",
          |    "value": "knowledgehub",
          |    "uri": "https://example.com/"
          |  },
          |  "resources": [
          |    {
          |      "kind": "glossary-terms",
          |      "href": "metadata/glossary/terms.json",
          |      "mediaType": "application/json"
          |    }
          |  ]
          |}""".stripMargin
      )
      _write(root.resolve("metadata/glossary/terms.json"), _terms_json)

      val read = BokKnowledgeSourceReader.read(root.toUri.toString).TAKE
      val materialized = BokKnowledgeSourceProjection.materialize(read)
      val workingset = KnowledgeWorkingSet.load(materialized.snapshot).TAKE
      val termnode = materialized.snapshot.nodes
        .find(_.attributes.values.get("id").contains("architecture:runtime"))
        .get

      read.sourceRef.value shouldBe "knowledgehub"
      read.warnings shouldBe empty
      read.terms.map(_.id) shouldBe Vector("architecture:runtime")
      materialized.snapshot.frames.head.kind shouldBe KnowledgeFrameKind.SourceContext
      termnode.presentation.labels.default shouldBe Some("Runtime")
      termnode.sources.sourceRefs.primarySource shouldBe Some(
        org.goldenport.cncf.knowledge
          .KnowledgeSourceRef("glossary-term", "architecture:runtime")
      )
      workingset.counts.nodeCount should be >= 3
      materialized.snapshot.facts.exists(
        _.attributes.values.get("confirmed_anchor").contains("false")
      ) shouldBe true
      materialized.snapshot.relationships
        .map(_.attributes.values.getOrElse("reference_kind", ""))
        .toSet should contain allOf ("article", "video")
    }

    it("uses current Cozy BoK terms fallback when manifest is missing") {
      val root = _temp_root()
      _write(root.resolve("metadata/glossary/terms.json"), _terms_json)

      val read = BokKnowledgeSourceReader.read(root.toUri.toString).TAKE
      val materialized = BokKnowledgeSourceProjection.materialize(read)

      read.warnings.headOption.getOrElse("") should include(
        "manifest not found"
      )
      read.sourceRef.kind shouldBe "bok-site"
      materialized.snapshot.evidence.exists(
        _.kind == "bok-knowledge-source-warning"
      ) shouldBe true
      materialized.snapshot.provenance.head.attributes.values
        .get("warning_count") shouldBe Some("1")
    }

    it("accepts empty terms.json as a successful empty KnowledgeFrame") {
      val root = _temp_root()
      _write(root.resolve("metadata/glossary/terms.json"), """{"terms": []}""")

      val read = BokKnowledgeSourceReader.read(root.toUri.toString).TAKE
      val materialized = BokKnowledgeSourceProjection.materialize(read)

      read.terms shouldBe empty
      materialized.snapshot.nodes shouldBe empty
      materialized.snapshot.frames.head.attributes.values
        .get("term_count") shouldBe Some("0")
    }

    it("allows missing optional term fields") {
      val root = _temp_root()
      _write(
        root.resolve("metadata/glossary/terms.json"),
        """{
          |  "terms": [
          |    {
          |      "id": "architecture:minimal",
          |      "slug": "minimal",
          |      "title": "Minimal",
          |      "source_path": "glossary/architecture/minimal.dox",
          |      "public_path": "glossary/architecture/minimal.html",
          |      "definition_html": "<p>Minimal term.</p>"
          |    }
          |  ]
          |}""".stripMargin
      )

      val read = BokKnowledgeSourceReader.read(root.toUri.toString).TAKE
      val materialized = BokKnowledgeSourceProjection.materialize(read)

      read.terms.head.termType shouldBe "concept"
      materialized.snapshot.nodes.head.presentation.labels.default shouldBe Some(
        "Minimal"
      )
    }

    it("fails deterministically when required term fields are missing") {
      val root = _temp_root()
      _write(
        root.resolve("metadata/glossary/terms.json"),
        """{
          |  "terms": [
          |    {
          |      "id": "architecture:broken",
          |      "slug": "broken",
          |      "source_path": "glossary/architecture/broken.dox",
          |      "public_path": "glossary/architecture/broken.html",
          |      "definition_html": "<p>Broken term.</p>"
          |    }
          |  ]
          |}""".stripMargin
      )

      BokKnowledgeSourceReader
        .read(root.toUri.toString)
        .isSuccess shouldBe false
    }

    it("does not depend on rendered BoK HTML") {
      val root = _temp_root()
      _write(
        root.resolve("index.html"),
        "<html><body>Rendered BoK page</body></html>"
      )
      _write(root.resolve("metadata/glossary/terms.json"), _terms_json)

      val read = BokKnowledgeSourceReader.read(root.toUri.toString).TAKE

      read.terms.map(_.title) shouldBe Vector("Runtime")
    }
  }

  private def _temp_root(): Path =
    _test_work_root("sie-bok-knowledge-source-")

  private def _test_work_root(prefix: String): Path = {
    val parent = Paths.get("target", "test-work", "bok-knowledge-source")
    Files.createDirectories(parent)
    Files.createTempDirectory(parent, prefix)
  }

  private def _write(
      path: Path,
      content: String
  ): Unit = {
    Files.createDirectories(path.getParent)
    Files.writeString(path, content, StandardCharsets.UTF_8)
  }

  private val _terms_json =
    """{
      |  "terms": [
      |    {
      |      "id": "architecture:runtime",
      |      "slug": "runtime",
      |      "title": "Runtime",
      |      "reading": "らんたいむ",
      |      "category": "architecture",
      |      "source_path": "glossary/architecture/runtime.dox",
      |      "public_path": "glossary/architecture/runtime.html",
      |      "definition_html": "<p>Runtime definition from SmartDox metadata.</p>",
      |      "summary": "Runtime summary.",
      |      "aliases": ["Execution Runtime"],
      |      "term_type": "event",
      |      "event": {
      |        "occurred_at": "2026-06-25",
      |        "location": "KnowledgeHub",
      |        "actors": ["architecture:knowledge-owner"],
      |        "roles": ["architecture:reviewer"],
      |        "participants": ["architecture:knowledge-owner", "architecture:reviewer"],
      |        "scenarios": ["scenario:review"],
      |        "evidence": ["bib:design-patterns"],
      |        "cml_event": "knowledge.published",
      |        "cml_component": "knowledgehub",
      |        "cml_statemachine": "KnowledgeItemLifecycle"
      |      },
      |      "article_refs": [{"title": "Runtime Article", "path": "architecture/runtime-article.html", "relation": "article"}],
      |      "term_refs": [],
      |      "rdf_refs": [{"resource": "https://example.com/runtime-resource", "label": "runtime-resource", "predicate": "https://schema.org/about", "direction": "outgoing"}],
      |      "video_refs": [{"title": "Runtime Video", "path": "/repository/video/runtime.mp4", "relation": "video"}],
      |      "quality": {"isolated": false, "unreferenced": false, "weakly_connected": false}
      |    }
      |  ]
      |}""".stripMargin
}
