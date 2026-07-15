package org.simplemodeling.textus.semanticintegration

import java.net.URI
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets
import com.sun.net.httpserver.{HttpExchange, HttpHandler, HttpServer}

import org.goldenport.cncf.knowledge.KnowledgeSourceRef
import org.scalatest.GivenWhenThen
import org.scalatest.wordspec.AnyWordSpec
import org.simplemodeling.textus.semanticintegration.runtime.{
  BokComponentCapability,
  BokComponentCatalog,
  BokComponentDependency,
  BokComponentEvidence,
  BokComponentFreshness,
  BokComponentPublicationResult,
  BokComponentProfile,
  BokComponentProvenance,
  BokComponentProviderProjection,
  BokComponentReferences,
  BokComponentRuntimeCompatibility,
  BokComponentSearchFilters,
  SemanticIntegrationRuntime
}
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
class BokComponentRetrievalSpec extends AnyWordSpec with GivenWhenThen with SieSpecVocabulary {
  "BoK component catalog" should {
    "search provider-backed component knowledge" which {
      "distinguishes exact capability and semantic candidate matches" in {
        Given("two typed component profiles published to the Vector DB provider")
        val runtime = _runtime()
        val catalog = new BokComponentCatalog()
        val datasetid = "urn:test:bok-components"
        val profiles = Vector(
          _profile("textus-account", "Textus Account", "signup", "Reusable account registration component."),
          _profile("textus-search", "Textus Search", "semantic-retrieval", "Search curated semantic context.")
        )
        runtime.replaceVectorDataset(BokComponentProviderProjection.vectorDataset(datasetid, profiles)).TAKE
        catalog.replaceDataset(datasetid, profiles)

        When("an exact capability is searched with compatible filters")
        val exact = catalog.searchComponents(
          runtime,
          "signup",
          BokComponentSearchFilters(
            kind = Some("car"),
            runtimeVersion = Some("0.5.1-SNAPSHOT"),
            componentVersion = Some("0.2.0")
          ),
          10
        ).TAKE

        Then("the exact component and stable match classification are returned")
        exact.status shouldBe "matched"
        exact.results.map(_.profile.name) shouldBe Vector("textus-account")
        exact.results.head.matchKind shouldBe "exact"
        exact.results.head.score shouldBe 1.0

        When("a design phrase is searched without an exact capability identity")
        val candidate = catalog.searchComponents(
          runtime,
          "account component",
          BokComponentSearchFilters(),
          10
        ).TAKE

        Then("the Vector DB candidate remains distinct from an exact match")
        candidate.status shouldBe "matched"
        candidate.results.head.profile.name shouldBe "textus-account"
        candidate.results.head.matchKind shouldBe "candidate"
        candidate.results.head.rationale should include("Semantic candidate")
      }

      "rejects an unqualified nearest neighbour returned by Chroma" in {
        Given("a Chroma-shaped provider response whose nearest neighbour has a low score")
        val profile = _profile("textus-account", "Textus Account", "signup", "Reusable account component.")
        val datasetid = "urn:test:chroma-threshold"
        val documentid = BokComponentProviderProjection.documentId(profile)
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
          new ChromaVectorDbProvider(ChromaVectorDbConfig(endpoint, "components", 2))
        )
        val catalog = new BokComponentCatalog()
        catalog.replaceDataset(datasetid, Vector(profile))

        try {
          When("an unrelated design requirement is searched")
          val result = catalog.searchComponents(
            runtime,
            "quantum teleportation",
            BokComponentSearchFilters(),
            10
          ).TAKE

          Then("the low-score nearest neighbour is not promoted to a component candidate")
          result.status shouldBe "no-match"
          result.results shouldBe empty
        } finally {
          server.stop(0)
        }
      }
    }

    "retrieve exact component profiles" which {
      "returns explicit matched and no-match states without fabricating versions" in {
        Given("a catalog containing one versioned component profile")
        val catalog = new BokComponentCatalog()
        val profile = _profile("textus-account", "Textus Account", "signup", "Reusable account component.")
        catalog.replaceDataset("urn:test:account", Vector(profile))

        When("the existing identity and version are requested")
        val found = catalog.getComponent("textus-account", Some("0.2.0"))

        Then("the complete typed profile is returned")
        found.status shouldBe "matched"
        found.profile.map(_.capabilities.map(_.name)) shouldBe Some(Vector("signup"))
        found.profile.flatMap(_.evidence.headOption).map(_.kind) shouldBe Some("component-project-metadata")

        When("an unavailable version is requested")
        val missing = catalog.getComponent("textus-account", Some("9.9.9"))

        Then("the result is an explicit no-match with no synthetic profile")
        missing.status shouldBe "no-match"
        missing.profile shouldBe None
      }

      "selects same-name CAR and SAR profiles with a kind-qualified identity" in {
        Given("same-name and same-version CAR and SAR profiles")
        val catalog = new BokComponentCatalog()
        val car = _profile(
          "nict-knowledgehub",
          "NICT KnowledgeHub CAR",
          "searchKnowledge",
          "Reusable knowledge-search component."
        )
        val sar = car.copy(
          title = "NICT KnowledgeHub SAR",
          kind = "sar",
          summary = Some("Deployable knowledge-search composition.")
        )
        catalog.replaceDataset("urn:test:nict-car", Vector(car))
        catalog.replaceDataset("urn:test:nict-sar", Vector(sar))

        When("each kind-qualified exact identity is requested")
        val carfound = catalog.getComponent(
          "nict-knowledgehub",
          Some("0.2.0"),
          Some("car")
        )
        val sarfound = catalog.getComponent(
          "nict-knowledgehub",
          Some("0.2.0"),
          Some("sar")
        )
        val unknownkind = catalog.getComponent(
          "nict-knowledgehub",
          Some("0.2.0"),
          Some("service")
        )

        Then("the selected profile preserves its kind and unsupported kinds remain no-match")
        carfound.profile.map(_.kind) shouldBe Some("car")
        sarfound.profile.map(_.kind) shouldBe Some("sar")
        unknownkind.status shouldBe "no-match"
        unknownkind.profile shouldBe None
      }

      "keeps the previous catalog generation until Vector publication succeeds" in {
        Given("a published component and a replacement whose Vector update failed")
        val catalog = new BokComponentCatalog()
        val datasetid = "urn:test:catalog-generation"
        val current = _profile("textus-account", "Textus Account", "signup", "Current account component.")
        val replacement = _profile("textus-account", "Textus Account", "password-reset", "Replacement account component.")
        catalog.replaceDataset(datasetid, Vector(current))
        val degraded = BokComponentPublicationResult(
          datasetId = datasetid,
          rdf = ProviderMutationResult(datasetid, "replaced", 1),
          vector = ProviderMutationResult(datasetid, "failed", 0, Some("vector unavailable")),
          componentCount = 1,
          providerPublicationState = "degraded"
        )

        When("the failed Vector publication is offered to the typed catalog")
        val committed = catalog.commitVectorDataset(degraded, Vector(replacement))

        Then("the stale Vector generation remains paired with the previous typed profile")
        committed shouldBe false
        catalog.getComponent("textus-account", None).profile
          .map(_.capabilities.map(_.name)) shouldBe Some(Vector("signup"))

        When("an idempotent retry completes the Vector replacement")
        val complete = degraded.copy(
          vector = ProviderMutationResult(datasetid, "replaced", 1),
          providerPublicationState = "complete"
        )
        val retrycommitted = catalog.commitVectorDataset(complete, Vector(replacement))

        Then("the catalog advances to the same generation as the Vector dataset")
        retrycommitted shouldBe true
        catalog.getComponent("textus-account", None).profile
          .map(_.capabilities.map(_.name)) shouldBe Some(Vector("password-reset"))
      }

      "applies qualifier-aware runtime compatibility boundaries" in {
        Given("a component requiring a final CNCF runtime with an upper bound and exclusion")
        val runtime = _runtime()
        val catalog = new BokComponentCatalog()
        val datasetid = "urn:test:runtime-versions"
        val profile = _profile("textus-account", "Textus Account", "signup", "Reusable account component.")
          .copy(runtimeCompatibility = Some(BokComponentRuntimeCompatibility(
            minimum = Some("0.5.1"),
            maximum = Some("0.6.0"),
            excluded = Vector("0.5.2-RC1"),
            tested = Vector("0.5.1", "0.5.2")
          )))
        runtime.replaceVectorDataset(BokComponentProviderProjection.vectorDataset(datasetid, Vector(profile))).TAKE
        catalog.replaceDataset(datasetid, Vector(profile))

        When("a prerelease below the minimum, an excluded qualifier, and a version above maximum are filtered")
        val prerelease = catalog.searchComponents(
          runtime,
          "signup",
          BokComponentSearchFilters(runtimeVersion = Some("0.5.1-RC1")),
          10
        ).TAKE
        val excluded = catalog.searchComponents(
          runtime,
          "signup",
          BokComponentSearchFilters(runtimeVersion = Some("0.5.2-RC1")),
          10
        ).TAKE
        val above = catalog.searchComponents(
          runtime,
          "signup",
          BokComponentSearchFilters(runtimeVersion = Some("0.6.1")),
          10
        ).TAKE
        val supported = catalog.searchComponents(
          runtime,
          "signup",
          BokComponentSearchFilters(runtimeVersion = Some("0.5.2")),
          10
        ).TAKE

        Then("only the supported final runtime returns the component")
        prerelease.status shouldBe "no-match"
        excluded.status shouldBe "no-match"
        above.status shouldBe "no-match"
        supported.status shouldBe "matched"
      }
    }

    "recommend reusable components" which {
      "ranks partial semantic candidates and returns an empty no-match result" in {
        Given("provider-backed account and search components")
        val runtime = _runtime()
        val catalog = new BokComponentCatalog()
        val datasetid = "urn:test:recommendations"
        val profiles = Vector(
          _profile("textus-account", "Textus Account", "signup", "Reusable account registration component."),
          _profile("textus-search", "Textus Search", "semantic-retrieval", "Search curated semantic context.")
        )
        runtime.replaceVectorDataset(BokComponentProviderProjection.vectorDataset(datasetid, profiles)).TAKE
        catalog.replaceDataset(datasetid, profiles)

        When("multiple design requirements partially match the account component")
        val recommendation = catalog.recommendComponents(
          runtime,
          Vector("signup", "account component"),
          BokComponentSearchFilters(capability = Some("signup")),
          10
        ).TAKE

        Then("the component is ranked as a candidate with explicit matched requirements")
        recommendation.status shouldBe "matched"
        recommendation.results.map(_.profile.name) shouldBe Vector("textus-account")
        recommendation.results.head.matchKind shouldBe "candidate"
        recommendation.results.head.matchedRequirements should contain allOf ("signup", "account component")

        When("no curated component has provider evidence for the requirement")
        val missing = catalog.recommendComponents(
          runtime,
          Vector("quantum teleportation"),
          BokComponentSearchFilters(),
          10
        ).TAKE

        Then("the catalog returns no-match instead of inventing a component")
        missing.status shouldBe "no-match"
        missing.results shouldBe empty
      }
    }
  }

  private def _profile(
    name: String,
    title: String,
    capabilityname: String,
    summary: String
  ): BokComponentProfile = {
    val base = "https://example.com/knowledgehub/metadata"
    val project = URI.create(s"$base/projects/$name/metadata.json")
    BokComponentProfile(
      name = name,
      title = title,
      summary = Some(summary),
      description = Some(s"Provides $capabilityname capability."),
      kind = "car",
      organization = Some("org.textus"),
      versions = Vector("0.2.0"),
      latestRelease = Some("0.2.0"),
      runtimeCompatibility = Some(BokComponentRuntimeCompatibility(
        minimum = Some("0.5.1-SNAPSHOT"),
        maximum = None,
        excluded = Vector.empty,
        tested = Vector("0.5.1-SNAPSHOT")
      )),
      capabilities = Vector(BokComponentCapability(
        name = capabilityname,
        service = Some(title.split(" ").last),
        operation = Some(capabilityname),
        description = Some(s"Execute $capabilityname")
      )),
      dependencies = Vector(BokComponentDependency("textus-core", Some("0.1.0"), Some("car"))),
      references = BokComponentReferences(
        catalog = URI.create(s"$base/catalog/projects/$name.json"),
        project = project,
        repositoryArtifact = None,
        releaseHistory = None,
        artifacts = Vector.empty,
        documentation = Some(URI.create(s"https://example.com/$name/")),
        source = Some(URI.create(s"https://github.com/example/$name")),
        bok = Some(URI.create("https://example.com/knowledgehub/"))
      ),
      freshness = BokComponentFreshness(
        projectVersion = Some("0.2.0"),
        latestRelease = Some("0.2.0"),
        sourceCommit = Some("0123456789abcdef"),
        publishedAt = Some("2026-07-14T10:00:00Z"),
        releaseCurrent = Some(true)
      ),
      evidence = Vector(BokComponentEvidence("component-project-metadata", project)),
      provenance = BokComponentProvenance(
        sourceRef = KnowledgeSourceRef("bok-site", "knowledgehub", None),
        sourceRepository = Some(name),
        sourcePath = Some("."),
        sourceCommit = Some("0123456789abcdef"),
        manifestUri = URI.create(s"$base/cncf/knowledge-source.json")
      ),
      warnings = Vector.empty
    )
  }

  private def _runtime(): SemanticIntegrationRuntime =
    new SemanticIntegrationRuntime(
      new InMemoryRdfDbProvider(),
      new InMemoryVectorDbProvider()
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
}
