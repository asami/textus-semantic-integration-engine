package org.simplemodeling.textus.semanticintegration

import java.net.URI
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets
import java.time.Instant
import com.sun.net.httpserver.{HttpExchange, HttpHandler, HttpServer}

import org.goldenport.Consequence
import org.goldenport.cncf.context.ExecutionContext
import org.goldenport.cncf.knowledge.KnowledgeSourceRef
import org.goldenport.record.Record
import org.scalatest.GivenWhenThen
import org.scalatest.wordspec.AnyWordSpec
import org.simplemodeling.textus.semanticintegration.runtime.{
  BokGlossaryTerm,
  BokKnowledgeSourceProjection,
  BokKnowledgeSourceReadResult,
  BokTermHtmlNormalizer,
  BokTermCatalog,
  BokTermProviderProjection,
  BokTermProviderPublisher,
  BokTermPublicationResult,
  BokTermQuality,
  BokTermReference,
  SemanticIntegrationRuntime
}
import org.simplemodeling.textus.scraper.value.{SelectDomElementsRequest, SelectDomElementsResult}
import org.simplemodeling.textus.semanticintegration.runtime.spi.{
  ChromaVectorDbConfig,
  ChromaVectorDbProvider,
  InMemoryRdfDbProvider,
  InMemoryVectorDbProvider,
  ProviderMutationResult
}

/*
 * @since   Jul. 14, 2026
 * @version Jul. 16, 2026
 * @author  ASAMI, Tomoharu
 */
class BokTermRetrievalSpec extends AnyWordSpec with GivenWhenThen with SieSpecVocabulary {
  "BoK term catalog" should {
    "publish and retrieve curated terminology through provider boundaries" which {
      "keeps exact curated grounding separate from semantic inference" in {
        Given("one glossary term with aliases, related references, evidence, and provenance")
        val runtime = _runtime()
        val read = _read(Vector(_term(
          id = "architecture:runtime",
          title = "Runtime",
          definition = "<p>Runtime executes a component in its operating environment.</p>",
          aliases = Vector("Execution Runtime"),
          termrefs = Vector(BokTermReference("Runtime Article", "architecture/runtime-article.html", "related"))
        )))
        val knowledge = BokKnowledgeSourceProjection.materialize(read)
        val datasetid = BokTermProviderProjection.datasetId(read.sourceRef)

        When("the term dataset is replaced and committed to the typed catalog")
        val publication = BokTermProviderPublisher.replace(runtime, datasetid, read, knowledge).TAKE
        val catalog = new BokTermCatalog()
        val committed = catalog.commitVectorDataset(
          publication,
          read,
          Instant.parse("2026-07-14T08:00:00Z")
        )
        val exact = catalog.searchTerms(runtime, "Execution Runtime", Some("architecture"), 10).TAKE
        val candidate = catalog.searchTerms(runtime, "Runtime Article", None, 10).TAKE
        val filtered = catalog.searchTerms(runtime, "Runtime", Some("security"), 10).TAKE

        Then("both providers and the typed catalog expose the same term generation")
        publication.providerPublicationState shouldBe "complete"
        publication.rdf.status shouldBe "replaced"
        publication.vector.status shouldBe "replaced"
        committed shouldBe true

        And("the exact result contains only curated grounding with freshness and evidence")
        exact.status shouldBe "matched"
        exact.results.head.matchKind shouldBe "exact"
        exact.results.head.grounding.definition should include("operating environment")
        exact.results.head.grounding.curatedStatements.map(_.kind).distinct shouldBe Vector("curated")
        exact.results.head.grounding.curatedRelationships.map(_.kind) should contain("term")
        exact.results.head.grounding.inferredRelationships shouldBe empty
        exact.results.head.grounding.evidence.map(_.kind) should contain("glossary-term")
        exact.results.head.grounding.provenance.sourceValue shouldBe "knowledgehub"
        exact.results.head.grounding.freshness.state shouldBe "observed-at-ingestion"

        And("the semantic result is a candidate whose inference is not promoted to a curated fact")
        candidate.status shouldBe "matched"
        candidate.results.head.matchKind shouldBe "candidate"
        candidate.results.head.grounding.curatedStatements should not be empty
        candidate.results.head.grounding.inferredRelationships.map(_.basis) shouldBe Vector("vector-db-spi")

        And("an incompatible category produces an explicit no-match")
        filtered.status shouldBe "no-match"
        filtered.results shouldBe empty
      }

      "uses only visible body text for term definitions and Vector documents" in {
        Given("a glossary term whose HTML includes style and JSON-LD metadata before its visible body")
        val definition =
          """<html>
            |<head>
            |  <style>.hidden-sentinel { display: none; }</style>
            |  <script type="application/ld+json">
            |    {"@type":"Article","headline":null,"metadataSentinel":"non-visible-json-ld"}
            |  </script>
            |</head>
            |<body><article><p>Embedding maps content into a semantic vector space.</p></article></body>
            |</html>""".stripMargin
        val scraper = new TextusScraperApiStub {
          override def selectDomElements(
            request: SelectDomElementsRequest
          )(using ExecutionContext): Consequence[SelectDomElementsResult] = {
            request.body.value shouldBe definition
            Consequence.success(SelectDomElementsResult(
              Vector(Record.dataAuto("definition" -> "Embedding maps content into a semantic vector space.")),
              Vector.empty
            ))
          }
        }
        val read = BokTermHtmlNormalizer.normalize(
          _read(Vector(_term("technology:embedding", "Embedding", definition))),
          scraper
        )(using ExecutionContext.create()).TAKE
        val term = read.terms.head
        val catalog = new BokTermCatalog()
        catalog.replaceDataset("urn:test:visible-term-definition", read)

        When("the term is projected into exact grounding and a Vector provider document")
        val plaintext = BokTermProviderProjection.plainDefinition(term)
        val grounding = catalog.explainTerm("Embedding").results.head.grounding
        val vectortext = BokTermProviderProjection
          .vectorDataset("urn:test:visible-term-definition", read)
          .documents
          .head
          .content

        Then("only the visible article text is retained on every projection path")
        plaintext shouldBe "Embedding maps content into a semantic vector space."
        grounding.definition shouldBe plaintext
        grounding.evidence.flatMap(_.summary) should contain(plaintext)
        vectortext should include(plaintext)

        And("non-visible style and JSON-LD metadata do not enter grounding or retrieval content")
        val projectedtext = Vector(plaintext, grounding.definition, vectortext).mkString(" ")
        projectedtext should not include "hidden-sentinel"
        projectedtext should not include "non-visible-json-ld"
        projectedtext should not include "headline"
        projectedtext should not include "null"
      }

      "rejects an unqualified nearest neighbour returned by Chroma" in {
        Given("a Chroma-shaped response whose unrelated term candidate has a low score")
        val read = _read(Vector(_term(
          "architecture:runtime",
          "Runtime",
          "<p>Runtime executes a component.</p>"
        )))
        val term = read.terms.head
        val datasetid = BokTermProviderProjection.datasetId(read.sourceRef)
        val documentid = BokTermProviderProjection.documentId(term)
        val server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/", new HttpHandler {
          override def handle(exchange: HttpExchange): Unit =
            _send(exchange, 200, EmbeddingSpecSupport.compatibleResponse(
              s"""{"results":[{"id":"nearest-1","documentId":"$documentid","sourceId":"$datasetid","text":"unrelated nearest neighbour","score":0.4}]}"""
            ))
        })
        server.start()
        val endpoint = s"http://127.0.0.1:${server.getAddress.getPort}"
        val runtime = new SemanticIntegrationRuntime(
          new InMemoryRdfDbProvider(),
          new ChromaVectorDbProvider(ChromaVectorDbConfig(endpoint, "terms", 2))
        )
        val catalog = new BokTermCatalog()
        catalog.replaceDataset(datasetid, read)

        try {
          When("an unrelated design term is searched")
          val result = catalog.searchTerms(runtime, "quantum teleportation", None, 10).TAKE

          Then("the low-score nearest neighbour remains an explicit no-match")
          result.status shouldBe "no-match"
          result.results shouldBe empty
        } finally {
          server.stop(0)
        }
      }

      "deduplicates multiple provider chunks for one long term definition" in {
        Given("one term whose searchable definition spans several Vector provider chunks")
        val runtime = _runtime()
        val definition = Vector.fill(180)("semantic execution context").mkString(" ")
        val read = _read(Vector(_term(
          "architecture:long-runtime",
          "Long Runtime",
          s"<p>$definition</p>"
        )))
        val knowledge = BokKnowledgeSourceProjection.materialize(read)
        val datasetid = BokTermProviderProjection.datasetId(read.sourceRef)
        val publication = BokTermProviderPublisher.replace(runtime, datasetid, read, knowledge).TAKE
        val catalog = new BokTermCatalog()
        catalog.commitVectorDataset(publication, read) shouldBe true

        When("a phrase present in multiple chunks is searched")
        val result = catalog.searchTerms(runtime, "semantic execution", None, 10).TAKE

        Then("the term is returned once without a false ambiguity state")
        result.status shouldBe "matched"
        result.results.map(_.grounding.id) shouldBe Vector("architecture:long-runtime")
      }

      "continues provider retrieval until the requested number of distinct terms is available" in {
        Given("one long definition that occupies the initial provider window and one additional matching term")
        val runtime = _runtime()
        val longdefinition = Vector.fill(300)("semantic execution context").mkString(" ")
        val read = _read(Vector(
          _term("architecture:long-runtime", "Long Runtime", s"<p>$longdefinition</p>"),
          _term("architecture:short-runtime", "Short Runtime", "<p>Semantic execution context.</p>")
        ))
        val knowledge = BokKnowledgeSourceProjection.materialize(read)
        val datasetid = BokTermProviderProjection.datasetId(read.sourceRef)
        val publication = BokTermProviderPublisher.replace(runtime, datasetid, read, knowledge).TAKE
        val catalog = new BokTermCatalog()
        catalog.commitVectorDataset(publication, read) shouldBe true

        When("two distinct terms are requested")
        val result = catalog.searchTerms(runtime, "semantic execution context", None, 2).TAKE

        Then("provider chunk duplication does not starve the second term")
        result.results.map(_.grounding.id).toSet shouldBe Set(
          "architecture:long-runtime",
          "architecture:short-runtime"
        )
      }

      "preserves distinct term identity across punctuation and rejects duplicate canonical ids" in {
        Given("two distinct punctuation-bearing ids and one invalid source containing a duplicate id")
        val runtime = _runtime()
        val distinct = _read(Vector(
          _term("architecture:runtime", "Colon Runtime", "<p>Colon identity evidence.</p>"),
          _term("architecture-runtime", "Dash Runtime", "<p>Dash identity evidence.</p>")
        ))
        val duplicate = _read(Vector(
          _term("architecture:runtime", "Runtime A", "<p>Definition A.</p>"),
          _term("architecture:runtime", "Runtime B", "<p>Definition B.</p>")
        ))
        val distinctknowledge = BokKnowledgeSourceProjection.materialize(distinct)
        val duplicateknowledge = BokKnowledgeSourceProjection.materialize(duplicate)
        val datasetid = BokTermProviderProjection.datasetId(distinct.sourceRef)

        When("the distinct source is published and the duplicate source is offered for replacement")
        val publication = BokTermProviderPublisher.replace(runtime, datasetid, distinct, distinctknowledge).TAKE
        val catalog = new BokTermCatalog()
        catalog.commitVectorDataset(publication, distinct) shouldBe true
        val result = catalog.searchTerms(runtime, "colon identity evidence", None, 1).TAKE
        val duplicatepublication = BokTermProviderPublisher.replace(runtime, datasetid, duplicate, duplicateknowledge)

        Then("Vector ids remain collision-free and duplicate canonical ids fail before replacement")
        BokTermProviderProjection.documentId(distinct.terms(0)) should not be
          BokTermProviderProjection.documentId(distinct.terms(1))
        result.results.head.grounding.id shouldBe "architecture:runtime"
        _failure_message(duplicatepublication) should include("ids must be unique")
      }
    }

    "classify unreliable grounding states" which {
      "distinguishes ambiguity, conflict, insufficient evidence, and no-match" in {
        Given("conflicting definitions, equivalent aliases, and one term without a usable definition")
        val catalog = new BokTermCatalog()
        val conflicts = Vector(
          _term("runtime:a", "Runtime", "<p>Runtime definition A.</p>", aliases = Vector("Execution Context")),
          _term("runtime:b", "Runtime", "<p>Runtime definition B.</p>", aliases = Vector("Execution Context"))
        )
        val ambiguous = Vector(
          _term("platform:a", "Platform A", "<p>Shared platform definition.</p>", aliases = Vector("Platform")),
          _term("platform:b", "Platform B", "<p>Shared platform definition.</p>", aliases = Vector("Platform"))
        )
        val insufficient = _term("empty:definition", "Empty Definition", "<p> </p>")
        catalog.replaceDataset("urn:test:conflicts", _read(conflicts))
        catalog.replaceDataset("urn:test:ambiguity", _read(ambiguous))
        catalog.replaceDataset("urn:test:insufficient", _read(Vector(insufficient)))

        When("the shared labels, empty definition, and unknown identity are explained")
        val conflict = catalog.explainTerm("Runtime")
        val limitedconflict = catalog.searchTerms(_runtime(), "Runtime", None, 1).TAKE
        val ambiguity = catalog.explainTerm("Platform")
        val weak = catalog.explainTerm("Empty Definition")
        val missing = catalog.explainTerm("Missing Term")

        Then("every unreliable state remains explicit without synthesized knowledge")
        conflict.status shouldBe "conflict"
        conflict.results.map(_.grounding.definition).distinct should have size 2
        limitedconflict.status shouldBe "conflict"
        limitedconflict.results should have size 1
        ambiguity.status shouldBe "ambiguous"
        ambiguity.results.map(_.grounding.definition).distinct should have size 1
        weak.status shouldBe "insufficient-evidence"
        weak.results.head.grounding.curatedStatements.exists(_.predicate == "definition") shouldBe false
        missing.status shouldBe "no-match"
        missing.results shouldBe empty
      }

      "retains the previous typed generation after a degraded Vector replacement" in {
        Given("a current term and a replacement whose Vector publication failed")
        val catalog = new BokTermCatalog()
        val datasetid = "urn:test:term-generation"
        val current = _read(Vector(_term("runtime:current", "Runtime", "<p>Current definition.</p>")))
        val replacement = _read(Vector(_term("runtime:replacement", "Runtime", "<p>Replacement definition.</p>")))
        catalog.replaceDataset(datasetid, current)
        val degraded = BokTermPublicationResult(
          datasetId = datasetid,
          rdf = ProviderMutationResult(datasetid, "replaced", 1),
          vector = ProviderMutationResult(datasetid, "failed", 0, Some("vector unavailable")),
          termCount = 1,
          providerPublicationState = "degraded"
        )

        When("the failed generation is offered to the typed catalog")
        val committed = catalog.commitVectorDataset(degraded, replacement)
        val result = catalog.explainTerm("Runtime")

        Then("the catalog remains paired with the previous Vector generation")
        committed shouldBe false
        result.status shouldBe "matched"
        result.results.head.grounding.id shouldBe "runtime:current"
        result.results.head.grounding.definition shouldBe "Current definition."
      }

      "rejects source links outside the BoK base as grounding evidence" in {
        Given("a curated definition whose source and public paths escape the BoK base")
        val unsafe = _term("runtime:unsafe", "Unsafe Runtime", "<p>Curated definition.</p>").copy(
          sourcePath = "../outside/runtime.dox",
          publicPath = "https://outside.example/runtime.html"
        )
        val catalog = new BokTermCatalog()
        catalog.replaceDataset("urn:test:unsafe-links", _read(Vector(unsafe)))

        When("the term is explained")
        val result = catalog.explainTerm("Unsafe Runtime")

        Then("the links are withheld and the result is classified as insufficient evidence")
        result.status shouldBe "insufficient-evidence"
        result.results.head.grounding.sourceLinks.sourceUri shouldBe None
        result.results.head.grounding.sourceLinks.publicUri shouldBe None
        result.warnings.exists(_.contains("outside its BoK base")) shouldBe true
      }
    }
  }

  private def _runtime(): SemanticIntegrationRuntime =
    new SemanticIntegrationRuntime(
      new InMemoryRdfDbProvider(),
      new InMemoryVectorDbProvider()
    )

  private def _read(terms: Vector[BokGlossaryTerm]): BokKnowledgeSourceReadResult =
    BokKnowledgeSourceReadResult(
      baseUri = URI.create("https://example.com/knowledgehub/"),
      sourceRef = KnowledgeSourceRef("bok-site", "knowledgehub", Some("https://example.com/knowledgehub/")),
      termsUri = URI.create("https://example.com/knowledgehub/metadata/glossary/terms.json"),
      terms = terms,
      warnings = Vector.empty,
      manifestUri = Some(URI.create("https://example.com/knowledgehub/metadata/cncf/knowledge-source.json"))
    )

  private def _term(
    id: String,
    title: String,
    definition: String,
    aliases: Vector[String] = Vector.empty,
    termrefs: Vector[BokTermReference] = Vector.empty
  ): BokGlossaryTerm =
    BokGlossaryTerm(
      id = id,
      slug = id.split(":").last,
      title = title,
      reading = None,
      category = Some("architecture"),
      sourcePath = s"glossary/architecture/${id.replace(':', '-')}.dox",
      publicPath = s"glossary/architecture/${id.replace(':', '-')}.html",
      definitionHtml = definition,
      summary = Some(s"$title summary."),
      aliases = aliases,
      termType = "concept",
      event = None,
      actor = None,
      role = None,
      articleRefs = Vector.empty,
      termRefs = termrefs,
      rdfRefs = Vector.empty,
      videoRefs = Vector.empty,
      quality = BokTermQuality(),
      definitionText = Some(definition.stripPrefix("<p>").stripSuffix("</p>"))
    )

  private def _send(
    exchange: HttpExchange,
    status: Int,
    body: String
  ): Unit = {
    val bytes = body.getBytes(StandardCharsets.UTF_8)
    exchange.getResponseHeaders.add("Content-Type", "application/json")
    exchange.sendResponseHeaders(status, bytes.length)
    val out = exchange.getResponseBody
    try {
      out.write(bytes)
    } finally {
      out.close()
    }
  }

  private def _failure_message[A](result: Consequence[A]): String =
    result match {
      case Consequence.Failure(conclusion) => conclusion.display
      case Consequence.Success(_) => ""
    }
}
