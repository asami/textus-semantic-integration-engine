package org.simplemodeling.textus.semanticintegration

import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, Paths}
import java.time.{Clock, Instant, ZoneOffset}
import java.util.concurrent.atomic.AtomicReference
import com.sun.net.httpserver.{HttpExchange, HttpHandler, HttpServer}

import cats.~>
import org.goldenport.Consequence
import org.goldenport.cncf.action.ActionCall
import org.goldenport.cncf.component.{Component, ComponentCreate, ComponentOrigin}
import org.goldenport.cncf.config.ResolvedParameters
import org.goldenport.cncf.context.{ExecutionContext, RuntimeContext}
import org.goldenport.cncf.http.{FakeHttpDriver, HttpDriverFactory}
import org.goldenport.cncf.mcp.{McpJsonRpcAdapter, McpToolCatalog}
import org.goldenport.cncf.resource.{ResourceAccess, ResourceUrlPolicy, TextusUrnResourcePolicy}
import org.goldenport.cncf.subsystem.DefaultSubsystemFactory
import org.goldenport.cncf.unitofwork.{UnitOfWork, UnitOfWorkInterpreter, UnitOfWorkOp}
import org.goldenport.record.Record
import org.goldenport.record.io.RecordEncoder
import org.goldenport.protocol.operation.OperationResponse
import org.goldenport.protocol.Property
import io.circe.{Json, JsonObject}
import io.circe.parser.parse
import org.scalatest.GivenWhenThen
import org.scalatest.wordspec.AnyWordSpec
import org.simplemodeling.textus.semanticintegration.runtime.SemanticRuntimeConfig
import org.simplemodeling.textus.scraper.datatype.{ScrapeUrl, ScrapedHtml, ScrapedText, ScrapedTitle}
import org.simplemodeling.textus.scraper.value.{FetchPageRequest, FetchPageResult, SelectDomElementsRequest, SelectDomElementsResult}

/*
 * @since   May. 18, 2026
 *  version Jun. 28, 2026
 * @version Jul. 21, 2026
 * @author  ASAMI, Tomoharu
 */
class ComponentFactorySpec extends AnyWordSpec with GivenWhenThen with SieSpecVocabulary {
  private val _textus_scraper = new TextusScraperApiStub {
    override def fetchPage(
      request: FetchPageRequest
    )(using ExecutionContext): Consequence[FetchPageResult] =
      Consequence.success(FetchPageResult(
        url = Some(ScrapeUrl.create(request.url.value)),
        status = Some(200),
        title = Some(ScrapedTitle.create("Runtime provider documentation")),
        text = Some(ScrapedText.create("Runtime provider documentation.")),
        body = Some(ScrapedHtml.create("<html><body><article>Runtime provider documentation.</article></body></html>")),
        links = Vector.empty
      ))

    override def selectDomElements(
      request: SelectDomElementsRequest
    )(using ExecutionContext): Consequence[SelectDomElementsResult] = {
      val body = request.body.value
      val fixturetext =
        if (body.startsWith("<p>") && body.endsWith("</p>"))
          body.substring(3, body.length - 4)
        else
          body
      Consequence.success(SelectDomElementsResult(
        elements = Vector(Record.dataAuto("definition" -> fixturetext)),
        diagnostics = Vector.empty
      ))
    }
  }

  private def _scraper_factory(): impl.ComponentFactory =
    new impl.ComponentFactory(_textus_scraper)

  "Component factory surface" should {
    "expose generated service accessors" which {
      "expose a primary factory" in {
        Given("a freshly constructed component factory")
        val factory = new impl.ComponentFactory()

        When("the primary factory is requested")
        val primary = factory.primaryFactory

        Then("the generated component exposes a usable primary factory")
        primary should not be null
      }

      "expose separate semantic retrieval and MCP services" in {
        Given("a freshly constructed component factory")
        val factory = new impl.ComponentFactory()

        When("the generated service accessors are used")
        val semanticretrieval = factory.SemanticRetrieval
        val knowledgefederation = factory.KnowledgeFederation
        val mcp = factory.Mcp
        val knowledgestoreadmin = factory.KnowledgeStoreAdmin
        val informationimport = factory.InformationImport

        Then("each SIE service boundary is available independently")
        semanticretrieval should not be null
        knowledgefederation should not be null
        mcp should not be null
        knowledgestoreadmin should not be null
        informationimport should not be null
      }

      "publish only read-only SIE knowledge operations through CNCF MCP" in {
        Given("the component instance constructed by the handwritten factory")
        val component = new impl.ComponentFactory().createUninitializedComponent()

        When("the operation-level MCP policy is evaluated")
        val termready = component.isMcpReady("SemanticRetrieval", "searchTerms")
        val referenceready = component.isMcpReady("SemanticRetrieval", "searchComponentReferences")
        val mutationready = component.isMcpReady("SemanticRetrieval", "registerSource")
        val federationready = Vector(
          "replaceDataset",
          "removeDataset",
          "inspectDataset"
        ).map(component.isMcpReady("KnowledgeFederation", _))
        val lifecyclereadiness = Vector(
          "getRebuildStatus",
          "cancelRebuild",
          "retryRebuild"
        ).map(component.isMcpReady("SemanticRetrieval", _))
        val facadeready = component.isMcpReady("Mcp", "callTool")

        Then("knowledge reads are published while mutation and the legacy facade stay private")
        termready shouldBe true
        referenceready shouldBe true
        mutationready shouldBe false
        all(federationready) shouldBe false
        all(lifecyclereadiness) shouldBe false
        facadeready shouldBe false
      }

      "publish provider-neutral rebuild lifecycle definitions" in {
        Given("the generated SemanticRetrieval service")
        val component = SemanticIntegrationEngineComponent()

        When("operation definitions are inspected")
        val names = component.operationDefinitions.map(_.name).toSet

        Then("status cancellation and retry are generated from CML")
        names should contain_operation("getRebuildStatus")
        names should contain_operation("cancelRebuild")
        names should contain_operation("retryRebuild")
      }

      "publish a provider-neutral federation lifecycle as component operations" in {
        import SemanticIntegrationEngineComponent.KnowledgeFederationService.*

        Given("one complete non-BoK source generation and an in-memory component runtime")
        val factory = new impl.ComponentFactory()
        val component = SemanticIntegrationEngineComponent()
        val execution = new HttpExecution().context
        val datasetid = "urn:test:federation:documentation"
        val sourceid = "documentation-source"
        val replacement = FederationDatasetReplacementRequest.unsafeForTest(
          null,
          Record.dataAuto(
            "datasetId" -> datasetid,
            "sourceId" -> sourceid,
            "generation" -> "generation-1",
            "documents" -> Vector(Record.dataAuto(
              "id" -> "document-1",
              "sourceId" -> sourceid,
              "title" -> "Federation Runtime",
              "uri" -> "https://example.com/federation-runtime",
              "content" -> "A federation runtime isolates domain knowledge from storage providers.",
              "mediaType" -> "text/plain",
              "metadata" -> "{\"category\":\"architecture\"}",
              "evidenceIds" -> Vector("evidence-1")
            )),
            "assertions" -> Vector(Record.dataAuto(
              "id" -> "assertion-1",
              "subject" -> "urn:example:federation-runtime",
              "predicate" -> "urn:example:isolates",
              "objectValue" -> "urn:example:provider",
              "evidenceIds" -> Vector("evidence-1")
            )),
            "evidence" -> Vector(Record.dataAuto(
              "id" -> "evidence-1",
              "uri" -> "https://example.com/federation-runtime",
              "sourceVersion" -> "1"
            ))
          )
        )
        val replacecore = ActionCall.Core(replacement, execution, Some(component), None)

        When("the generated replacement ActionCall executes and the dataset is inspected")
        val replaced = factory.KnowledgeFederation
          .createReplaceDatasetActionCall(replacecore, replacement)
          .execute()
          .toOption
          .get
          .asInstanceOf[OperationResponse.RecordResponse]
          .record
        val inspection = FederationDatasetInspectionRequest.unsafeForTest(
          null,
          Record.dataAuto("datasetId" -> datasetid, "sourceId" -> sourceid)
        )
        val inspectcore = ActionCall.Core(inspection, execution, Some(component), None)
        val inspected = factory.KnowledgeFederation
          .createInspectDatasetActionCall(inspectcore, inspection)
          .execute()
          .toOption
          .get
          .asInstanceOf[OperationResponse.RecordResponse]
          .record

        Then("the generated component boundary reports provider-neutral ownership and counts")
        replaced.getString("state") shouldBe Some("complete")
        replaced.getInt("documentCount") shouldBe Some(1)
        replaced.getInt("assertionCount") shouldBe Some(1)
        replaced.getInt("evidenceCount") shouldBe Some(1)
        inspected.getString("generation") shouldBe Some("generation-1")
        inspected.getString("rdfStatus") shouldBe Some("ready")
        inspected.getString("vectorStatus") shouldBe Some("ready")

        When("generic retrieval is scoped by the domain source identity")
        val query = SemanticIntegrationEngineComponent.SemanticRetrievalService.SemanticQueryRequest
          .unsafeForTest(
            null,
            Record.dataAuto(
              "text" -> "isolates storage providers",
              "sourceId" -> sourceid,
              "limit" -> 3
            )
          )
        val querycore = ActionCall.Core(query, execution, Some(component), None)
        val queried = factory.SemanticRetrieval
          .createQueryActionCall(querycore, query)
          .execute()
          .toOption
          .get
          .asInstanceOf[OperationResponse.RecordResponse]
          .record
        val chunks = queried.getVector("results").get.collect { case x: Record => x }

        Then("retrieval preserves source identity and attributable evidence metadata")
        chunks should have size 1
        chunks.head.getString("sourceId") shouldBe Some(sourceid)
        chunks.head.getString("metadata").get should include("https://example.com/federation-runtime")

        When("the generated removal ActionCall removes the same owned dataset")
        val removal = FederationDatasetRemovalRequest.unsafeForTest(
          null,
          Record.dataAuto("datasetId" -> datasetid, "sourceId" -> sourceid)
        )
        val removecore = ActionCall.Core(removal, execution, Some(component), None)
        val removed = factory.KnowledgeFederation
          .createRemoveDatasetActionCall(removecore, removal)
          .execute()
          .toOption
          .get
          .asInstanceOf[OperationResponse.RecordResponse]
          .record

        Then("both provider projections are removed without publishing an MCP tool")
        removed.getString("state") shouldBe Some("complete")
        component.isMcpReady("KnowledgeFederation", "replaceDataset") shouldBe false
        component.isMcpReady("KnowledgeFederation", "removeDataset") shouldBe false
        component.isMcpReady("KnowledgeFederation", "inspectDataset") shouldBe false
      }

      "preserve optional assertion types across the generated federation API boundary" in {
        import SemanticIntegrationEngineComponent.KnowledgeFederationService.*

        Given("a generated-style assertion record containing an optional unsupported object type")
        val factory = new impl.ComponentFactory()
        val component = SemanticIntegrationEngineComponent()
        val execution = new HttpExecution().context
        val replacement = FederationDatasetReplacementRequest.unsafeForTest(
          null,
          Record.dataAuto(
            "datasetId" -> "urn:test:federation:optional-object-type",
            "sourceId" -> "optional-object-type-source",
            "generation" -> "generation-1",
            "documents" -> Vector.empty,
            "assertions" -> Vector(Record.dataAuto(
              "id" -> "assertion-1",
              "subject" -> "urn:example:subject",
              "predicate" -> "urn:example:predicate",
              "objectValue" -> "value",
              "objectType" -> Some("unsupported"),
              "evidenceIds" -> Vector.empty
            )),
            "evidence" -> Vector.empty
          )
        )
        val core = ActionCall.Core(replacement, execution, Some(component), None)

        When("the handwritten action adapter validates the generated request")
        val result = factory.KnowledgeFederation
          .createReplaceDatasetActionCall(core, replacement)
          .execute()

        Then("the optional wrapper is unwrapped instead of silently defaulting to an IRI")
        result should matchPattern { case Consequence.Failure(_) => }
        val failure = result match {
          case Consequence.Failure(conclusion) => conclusion.display
          case Consequence.Success(_) => fail("Expected unsupported assertion object type to fail")
        }
        failure should include("Unsupported federation assertion object type")
      }

      "project SIE knowledge tools separately from CBD detail tools" in {
        Given("an initialized SIE component")
        val subsystem = DefaultSubsystemFactory.default(Some("server"))
        val component = new impl.ComponentFactory().create(
          ComponentCreate(subsystem, ComponentOrigin.Repository("sie-mcp-spec"))
        ).primary

        When("CNCF projects the component MCP catalog")
        val tools = McpToolCatalog.toolsForComponent(component)
        val names = tools.map(_.name).toSet

        Then("only semantic and BoK knowledge reads are visible")
        names shouldBe Set(
          "SemanticIntegrationEngine.SemanticRetrieval.query",
          "SemanticIntegrationEngine.SemanticRetrieval.explain",
          "SemanticIntegrationEngine.SemanticRetrieval.status",
          "SemanticIntegrationEngine.SemanticRetrieval.searchTerms",
          "SemanticIntegrationEngine.SemanticRetrieval.explainTerm",
          "SemanticIntegrationEngine.SemanticRetrieval.searchComponentReferences",
          "SemanticIntegrationEngine.SemanticRetrieval.getComponentReference"
        )
        tools.map(x => x.name -> x.description).toMap shouldBe Map(
          "SemanticIntegrationEngine.SemanticRetrieval.query" -> "Search semantic context with natural-language text.",
          "SemanticIntegrationEngine.SemanticRetrieval.explain" -> "Retrieve context useful for explaining a specific entity identity.",
          "SemanticIntegrationEngine.SemanticRetrieval.status" -> "Report graph, vector, embedding, and overall runtime readiness.",
          "SemanticIntegrationEngine.SemanticRetrieval.searchTerms" -> "Search curated BoK terminology for knowledge grounding.",
          "SemanticIntegrationEngine.SemanticRetrieval.explainTerm" -> "Return one evidence-bearing curated BoK term or an explicit no-match state.",
          "SemanticIntegrationEngine.SemanticRetrieval.searchComponentReferences" -> "Search CAR and SAR existence records managed as BoK knowledge. Detailed CBD usage and compatibility guidance is provided by textus-cbd-support.",
          "SemanticIntegrationEngine.SemanticRetrieval.getComponentReference" -> "Return one CAR or SAR existence reference suitable for handoff to textus-cbd-support. Pass the kind returned by search when CAR and SAR share a name and version."
        )
        all(names) should not include "CbdRetrieval"
      }

      "wire MCP tool calls to handwritten runtime-backed actions" in {
        import SemanticIntegrationEngineComponent.McpService.*

        Given("an MCP callTool action targeting the handwritten status tool")
        val factory = new impl.ComponentFactory()
        val action = McpToolCallRequest.unsafeForTest(
          null,
          Record.dataAuto(
            "name" -> "sie.status",
            "arguments" -> """{"detail":"summary"}"""
          )
        )
        val core =
          ActionCall.Core(action, null.asInstanceOf[ExecutionContext], None, None)

        When("the generated MCP service creates an action call")
        val call = factory.Mcp.createCallToolActionCall(core, action)

        Then("it routes to the handwritten runtime-backed action implementation")
        call.getClass.getName should include("McpCallToolActionCallImpl")
      }

      "route provider work through the ActionCall execution context" in {
        import SemanticIntegrationEngineComponent.SemanticRetrievalService.*

        Given("a Chroma-compatible endpoint that omits its rebuild job identifier")
        val requestedpath = new AtomicReference[String]()
        val requestapikey = new AtomicReference[String]()
        val requestbody = new AtomicReference[String]()
        val server = _server { exchange =>
          requestedpath.set(exchange.getRequestURI.getPath)
          requestapikey.set(exchange.getRequestHeaders.getFirst("X-Api-Key"))
          requestbody.set(new String(exchange.getRequestBody.readAllBytes(), "UTF-8"))
          _send(exchange, 200, EmbeddingSpecSupport.compatibleResponse(
            """{"status":"accepted","processedCount":0}""",
            model = "action-model-v1",
            dimensions = 384,
            requestbatchsize = 48,
            timeoutseconds = 12
          ))
        }
        val config = SemanticRuntimeConfig(
          vectorDb = "chroma",
          chromaEndpoint = server.endpoint,
          chromaCollection = "action-call-spec"
        )

        try {
          val factory = new impl.ComponentFactory(config)
          val component = SemanticIntegrationEngineComponent()
          val execution = new HttpExecution().context
          execution.runtime.setResolvedParameters(ResolvedParameters.fromFrameworkProperties(
            List(Property(
              "textus.sie.chroma.authentication.scheme",
              "api-key",
              None
            ), Property(
              "textus.sie.chroma.authentication.credential-reference",
              "config-key/textus.sie.provider-secret.chroma",
              None
            ), Property(
              "textus.sie.provider-secret.chroma",
              "action-call-secret",
              None
            ), Property(
              "textus.sie.rebuild.batch-size",
              "17",
              None
            ), Property(
              "textus.sie.rebuild.maximum-concurrent-jobs",
              "2",
              None
            ), Property(
              "textus.sie.embedding.model",
              "action-model-v1",
              None
            ), Property(
              "textus.sie.embedding.dimensions",
              "384",
              None
            ), Property(
              "textus.sie.embedding.request-batch-size",
              "48",
              None
            ), Property(
              "textus.sie.embedding.timeout-seconds",
              "12",
              None
            )),
            "provider",
            None
          ))
          val action = RebuildIndexRequest.unsafeForTest(
            null,
            Record.dataAuto()
          )
          val core = ActionCall.Core(
            action,
            execution,
            Some(component),
            None
          )

          When("the generated SemanticRetrieval rebuild ActionCall is executed")
          val response = factory.SemanticRetrieval
            .createRebuildActionCall(core, action)
            .execute()
            .toOption
            .get
          val record = response.asInstanceOf[OperationResponse.RecordResponse].record

          Then("the controlled CNCF identifier path supplies the missing provider job identifier")
          record.getString("jobId").get should fullyMatch regex "chroma-[0-9a-f]{32}"
          record.getString("status") shouldBe Some("accepted")
          requestedpath.get shouldBe "/api/v1/collections/action-call-spec/rebuild"
          requestapikey.get shouldBe "action-call-secret"
          requestbody.get should include("\"batchSize\":17")
          requestbody.get should include("\"maximumConcurrentJobs\":2")
          requestbody.get should include("\"model\":\"action-model-v1\"")
          requestbody.get should include("\"dimensions\":384")
          requestbody.get should include("\"requestBatchSize\":48")
          requestbody.get should include("\"timeoutSeconds\":12")
        } finally {
          server.close()
        }
      }

      "cap an oversized retrieval request with the ActionCall execution context" in {
        import SemanticIntegrationEngineComponent.SemanticRetrievalService.*

        Given("an ActionCall maximum below its requested limit")
        val factory = new impl.ComponentFactory()
        val component = SemanticIntegrationEngineComponent()
        val execution = ExecutionContext.withFrameworkCallTreeEnabled(
          new HttpExecution().context,
          enabled = true
        )
        execution.runtime.setResolvedParameters(ResolvedParameters.fromFrameworkProperties(
          List(Property(
            "textus.sie.retrieval.default-limit",
            "0",
            None
          ), Property(
            "textus.sie.retrieval.maximum-limit",
            "1",
            None
          )),
          "provider",
          None
        ))
        val action = ExplainEntityRequest.unsafeForTest(
          null,
          Record.dataAuto(
            "entityType" -> "Component",
            "id" -> "SemanticIntegrationEngine",
            "limit" -> 50
          )
        )
        val core = ActionCall.Core(
          action,
          execution,
          Some(component),
          None
        )

        When("the generated explanation ActionCall exceeds the execution maximum")
        val response = factory.SemanticRetrieval
          .createExplainActionCall(core, action)
          .execute()
          .toOption
          .get
        val calltree = execution.observability.callTreeContext.build()
          .getOrElse(fail("calltree missing"))
          .toRecord
          .print
        val responsejson = parse(RecordEncoder.json(
          response.asInstanceOf[OperationResponse.RecordResponse].record
        )).toOption.get

        Then("the CNCF maximum caps both provider work and the public result")
        calltree should include("operation=explain")
        calltree should include("limit=1")
        calltree should include("result_count=1")
        responsejson.hcursor.downField("results").focus.flatMap(_.asArray).map(_.size) shouldBe Some(1)
      }

      "use fixed component retrieval defaults when ActionCall configuration is absent" in {
        import SemanticIntegrationEngineComponent.SemanticRetrievalService.*

        Given("standalone runtime limits that differ from the component defaults")
        val factory = new impl.ComponentFactory(SemanticRuntimeConfig(
          retrievalDefaultLimit = 7,
          retrievalMaximumLimit = 8
        ))
        val component = SemanticIntegrationEngineComponent()
        val execution = ExecutionContext.withFrameworkCallTreeEnabled(
          new HttpExecution().context,
          enabled = true
        )
        val action = ExplainEntityRequest.unsafeForTest(
          null,
          Record.dataAuto(
            "entityType" -> "Component",
            "id" -> "SemanticIntegrationEngine"
          )
        )
        val core = ActionCall.Core(action, execution, Some(component), None)

        When("the ActionCall omits retrieval configuration and request limit")
        val response = factory.SemanticRetrieval
          .createExplainActionCall(core, action)
          .execute()
        val calltree = execution.observability.callTreeContext.build()
          .getOrElse(fail("calltree missing"))
          .toRecord
          .print

        Then("the component default is independent from standalone configuration")
        response.isSuccess shouldBe true
        calltree should include("limit=10")
      }

      "reject malformed retrieval bounds from the ActionCall execution context" in {
        import SemanticIntegrationEngineComponent.SemanticRetrievalService.*

        Given("a non-integer execution maximum")
        val factory = new impl.ComponentFactory()
        val component = SemanticIntegrationEngineComponent()
        val execution = new HttpExecution().context
        execution.runtime.setResolvedParameters(ResolvedParameters.fromFrameworkProperties(
          List(Property(
            "textus.sie.retrieval.maximum-limit",
            "not-an-integer",
            None
          )),
          "provider",
          None
        ))
        val action = ExplainEntityRequest.unsafeForTest(
          null,
          Record.dataAuto(
            "entityType" -> "Component",
            "id" -> "SemanticIntegrationEngine"
          )
        )
        val core = ActionCall.Core(action, execution, Some(component), None)

        When("the generated explanation ActionCall resolves retrieval policy")
        val response = factory.SemanticRetrieval
          .createExplainActionCall(core, action)
          .execute()

        Then("configuration fails before provider work")
        response.isSuccess shouldBe false
      }

      "reject index chunking above the ActionCall execution maximum" in {
        import SemanticIntegrationEngineComponent.SemanticRetrievalService.*

        Given("an ActionCall chunk-size request above its execution policy")
        val factory = new impl.ComponentFactory()
        val component = SemanticIntegrationEngineComponent()
        val execution = new HttpExecution().context
        execution.runtime.setResolvedParameters(ResolvedParameters.fromFrameworkProperties(
          List(
            Property("textus.sie.chunking.default-size", "100", None),
            Property("textus.sie.chunking.default-overlap", "10", None),
            Property("textus.sie.chunking.maximum-size", "100", None),
            Property("textus.sie.chunking.maximum-overlap", "20", None)
          ),
          "provider",
          None
        ))
        val action = IndexDocumentRequest.unsafeForTest(
          null,
          Record.dataAuto(
            "sourceId" -> "bounded-source",
            "content" -> List.fill(20)("semantic").mkString(" "),
            "chunkSize" -> 120,
            "overlap" -> 10
          )
        )
        val core = ActionCall.Core(action, execution, Some(component), None)

        When("the generated index ActionCall resolves chunking policy")
        val response = factory.SemanticRetrieval
          .createIndexDocumentActionCall(core, action)
          .execute()

        Then("configuration rejects the request before Vector provider work")
        response.isSuccess shouldBe false
      }

      "use fixed component chunking defaults when ActionCall configuration is absent" in {
        import SemanticIntegrationEngineComponent.SemanticRetrievalService.*

        Given("standalone chunking defaults smaller than the component defaults")
        val factory = new impl.ComponentFactory(SemanticRuntimeConfig(
          chunkingDefaultSize = 100,
          chunkingDefaultOverlap = 0,
          chunkingMaximumSize = 1000,
          chunkingMaximumOverlap = 200
        ))
        val component = SemanticIntegrationEngineComponent()
        val execution = new HttpExecution().context
        val action = IndexDocumentRequest.unsafeForTest(
          null,
          Record.dataAuto(
            "sourceId" -> "component-default-source",
            "content" -> List.fill(50)("semantic").mkString(" ")
          )
        )
        val core = ActionCall.Core(action, execution, Some(component), None)

        When("the generated index ActionCall omits chunking parameters")
        val response = factory.SemanticRetrieval
          .createIndexDocumentActionCall(core, action)
          .execute()
          .toOption
          .get
        val record = response.asInstanceOf[OperationResponse.RecordResponse].record

        Then("the fixed 800-character component default produces one chunk")
        record.getInt("chunkCount") shouldBe Some(1)
      }

      "reject document capacity above the ActionCall execution maximum" in {
        import SemanticIntegrationEngineComponent.SemanticRetrievalService.*

        Given("an index request above its execution document-size policy")
        val factory = new impl.ComponentFactory()
        val execution = new HttpExecution().context
        execution.runtime.setResolvedParameters(ResolvedParameters.fromFrameworkProperties(
          List(
            Property("textus.sie.indexing.maximum-document-characters", "100", None),
            Property("textus.sie.indexing.maximum-chunks-per-document", "10", None)
          ),
          "provider",
          None
        ))
        val action = IndexDocumentRequest.unsafeForTest(
          null,
          Record.dataAuto(
            "sourceId" -> "capacity-source",
            "content" -> ("x" * 101)
          )
        )
        val core = ActionCall.Core(
          action,
          execution,
          Some(SemanticIntegrationEngineComponent()),
          None
        )

        When("the generated index ActionCall resolves indexing capacity")
        val response = factory.SemanticRetrieval
          .createIndexDocumentActionCall(core, action)
          .execute()

        Then("the oversized document fails before Vector provider work")
        response.isSuccess shouldBe false
      }

      "reject registered-source chunk capacity through the ActionCall execution policy" in {
        import SemanticIntegrationEngineComponent.SemanticRetrievalService.*

        Given("a registered source whose requested chunking exceeds the execution chunk maximum")
        val factory = new impl.ComponentFactory()
        val execution = new HttpExecution().context
        execution.runtime.setResolvedParameters(ResolvedParameters.fromFrameworkProperties(
          List(
            Property("textus.sie.chunking.default-size", "80", None),
            Property("textus.sie.chunking.default-overlap", "79", None),
            Property("textus.sie.chunking.maximum-size", "80", None),
            Property("textus.sie.chunking.maximum-overlap", "79", None),
            Property("textus.sie.indexing.maximum-document-characters", "100", None),
            Property("textus.sie.indexing.maximum-chunks-per-document", "10", None)
          ),
          "provider",
          None
        ))
        val component = SemanticIntegrationEngineComponent()
        val registeraction = RegisterSourceRequest.unsafeForTest(
          null,
          Record.dataAuto(
            "sourceId" -> "registered-capacity-source",
            "content" -> ("x" * 11)
          )
        )
        val registercore = ActionCall.Core(
          registeraction,
          execution,
          Some(component),
          None
        )
        factory.SemanticRetrieval
          .createRegisterSourceActionCall(registercore, registeraction)
          .execute()
          .isSuccess shouldBe true
        val indexaction = IndexDocumentRequest.unsafeForTest(
          null,
          Record.dataAuto("sourceId" -> "registered-capacity-source")
        )
        val indexcore = ActionCall.Core(
          indexaction,
          execution,
          Some(component),
          None
        )

        When("the registered source is indexed without repeating inline content")
        val response = factory.SemanticRetrieval
          .createIndexDocumentActionCall(indexcore, indexaction)
          .execute()

        Then("the Vector provider revalidates the resolved source before mutation")
        response.isSuccess shouldBe false
      }

      "reject provider document capacity through the ActionCall execution policy" in {
        import SemanticIntegrationEngineComponent.SemanticRetrievalService.*

        Given("two source documents and an execution policy admitting only one")
        val factory = new impl.ComponentFactory()
        val execution = new HttpExecution().context
        execution.runtime.setResolvedParameters(ResolvedParameters.fromFrameworkProperties(
          List(
            Property("textus.sie.indexing.maximum-documents-per-dataset", "1", None),
            Property("textus.sie.indexing.maximum-chunks-per-dataset", "10", None),
            Property("textus.sie.indexing.maximum-provider-documents", "1", None),
            Property("textus.sie.indexing.maximum-provider-chunks", "10", None)
          ),
          "provider",
          None
        ))
        val component = SemanticIntegrationEngineComponent()

        def _index_(sourceid: String): Boolean = {
          val action = IndexDocumentRequest.unsafeForTest(
            null,
            Record.dataAuto(
              "sourceId" -> sourceid,
              "content" -> "bounded provider document"
            )
          )
          val core = ActionCall.Core(action, execution, Some(component), None)
          factory.SemanticRetrieval
            .createIndexDocumentActionCall(core, action)
            .execute()
            .isSuccess
        }

        When("both documents are indexed through generated ActionCalls")
        val first = _index_("provider-capacity-1")
        val second = _index_("provider-capacity-2")

        Then("the second mutation is rejected by the CNCF-resolved provider maximum")
        first shouldBe true
        second shouldBe false
      }
    }
  }

  "CNCF MCP terminology grounding" should {
    "preserve ambiguity and no-match through the public JSON-RPC adapter" in {
      import SemanticIntegrationEngineComponent.KnowledgeStoreAdminService.*

      Given("two curated BoK terms sharing one alias and definition")
      val root = _demo_bok_root()
      val subsystem = DefaultSubsystemFactory.default(Some("server"))
      val factory = _scraper_factory()
      val bundle = factory.create(
        ComponentCreate(subsystem, ComponentOrigin.Repository("sie-term-mcp-scenario"))
      )
      val component = bundle.primary
      val ingestionresponse = _ingest_bok_knowledge_source(factory, component, root)
      subsystem.add(bundle)
      val adapter = new McpJsonRpcAdapter(subsystem)

      When("the public MCP catalog and terminology tools are called")
      val listed = _mcp_envelope_json(
        adapter,
        Json.obj(
          "jsonrpc" -> Json.fromString("2.0"),
          "id" -> Json.fromString("term-list"),
          "method" -> Json.fromString("tools/list"),
          "params" -> Json.obj()
        )
      )
      val toolnames = listed.hcursor.downField("result").downField("tools").focus
        .flatMap(_.asArray)
        .getOrElse(Vector.empty)
        .flatMap(_.hcursor.get[String]("name").toOption)
      val search = _mcp_call_json(
        adapter,
        "SemanticIntegrationEngine.SemanticRetrieval.searchTerms",
        JsonObject("query" -> Json.fromString("Shared curated platform definition"))
      )
      val explanation = _mcp_call_json(
        adapter,
        "SemanticIntegrationEngine.SemanticRetrieval.explainTerm",
        JsonObject("term" -> Json.fromString("Platform"))
      )
      val missing = _mcp_call_json(
        adapter,
        "SemanticIntegrationEngine.SemanticRetrieval.explainTerm",
        JsonObject("term" -> Json.fromString("Missing Platform"))
      )

      Then("ingestion remains private and both ambiguous results retain curated evidence")
      ingestionresponse.record should have_record_int_value("termCount", 3)
      toolnames should contain("SemanticIntegrationEngine.SemanticRetrieval.searchTerms")
      toolnames should contain("SemanticIntegrationEngine.SemanticRetrieval.explainTerm")
      all(toolnames) should not include "KnowledgeStoreAdmin"
      search.hcursor.get[String]("status").toOption shouldBe Some("ambiguous")
      val searchresults = search.hcursor.downField("results").focus.flatMap(_.asArray)
        .getOrElse(fail("MCP term search results are missing"))
      searchresults should have size 2
      searchresults.foreach { result =>
        result.hcursor.get[String]("match_kind").toOption shouldBe Some("candidate")
        result.hcursor.get[String]("rationale").toOption
          .exists(_.contains("inferred")) shouldBe true
        result.hcursor.get[String]("evidence_uri").toOption should not be empty
      }
      explanation.hcursor.get[String]("status").toOption shouldBe Some("ambiguous")
      val explanationresults = explanation.hcursor.downField("results").focus.flatMap(_.asArray)
        .getOrElse(fail("MCP term explanation results are missing"))
      explanationresults should have size 2
      explanationresults.foreach { result =>
        result.hcursor.get[String]("match_kind").toOption shouldBe Some("exact")
        result.hcursor.get[String]("definition").toOption shouldBe
          Some("Shared curated platform definition.")
        result.hcursor.get[String]("evidence_uri").toOption should not be empty
      }
      explanation.hcursor.downField("warnings").downArray.as[String].toOption
        .exists(_.contains("select an explicit term identity")) shouldBe true

      And("an unknown term remains an explicit no-match without generated grounding")
      missing.hcursor.get[String]("status").toOption shouldBe Some("no-match")
      missing.hcursor.downField("results").focus.flatMap(_.asArray).getOrElse(Vector.empty) shouldBe empty
      missing.noSpaces should not include "Shared curated platform definition"
    }
  }

  "CNCF MCP component references" should {
    "return CAR and SAR existence records through the public JSON-RPC adapter" in {
      Given("BoK metadata for one reusable CAR and one reusable SAR")
      val root = _demo_bok_root()
      val subsystem = DefaultSubsystemFactory.default(Some("server"))
      val factory = _scraper_factory()
      val bundle = factory.create(
        ComponentCreate(subsystem, ComponentOrigin.Repository("sie-component-mcp-scenario"))
      )
      val component = bundle.primary
      val ingestionresponse = _ingest_bok_knowledge_source(factory, component, root)
      subsystem.add(bundle)
      val adapter = new McpJsonRpcAdapter(subsystem)

      When("component reference tools are listed and called through public MCP")
      val listed = _mcp_envelope_json(
        adapter,
        Json.obj(
          "jsonrpc" -> Json.fromString("2.0"),
          "id" -> Json.fromString("component-list"),
          "method" -> Json.fromString("tools/list"),
          "params" -> Json.obj()
        )
      )
      val toolnames = listed.hcursor.downField("result").downField("tools").focus
        .flatMap(_.asArray)
        .getOrElse(Vector.empty)
        .flatMap(_.hcursor.get[String]("name").toOption)
      val carsearch = _mcp_call_json(
        adapter,
        "SemanticIntegrationEngine.SemanticRetrieval.searchComponentReferences",
        JsonObject(
          "query" -> Json.fromString("signup"),
          "kind" -> Json.fromString("car")
        )
      )
      val sarsearch = _mcp_call_json(
        adapter,
        "SemanticIntegrationEngine.SemanticRetrieval.searchComponentReferences",
        JsonObject(
          "query" -> Json.fromString("executeWorkflow"),
          "kind" -> Json.fromString("sar")
        )
      )
      val lookup = _mcp_call_json(
        adapter,
        "SemanticIntegrationEngine.SemanticRetrieval.getComponentReference",
        JsonObject(
          "name" -> Json.fromString("textus-account"),
          "version" -> Json.fromString("0.2.0"),
          "kind" -> Json.fromString("car")
        )
      )
      val wrongkindlookup = _mcp_call_json(
        adapter,
        "SemanticIntegrationEngine.SemanticRetrieval.getComponentReference",
        JsonObject(
          "name" -> Json.fromString("textus-account"),
          "version" -> Json.fromString("0.2.0"),
          "kind" -> Json.fromString("sar")
        )
      )

      Then("only reference operations expose identities, versions, rationale, and evidence")
      ingestionresponse.record should have_record_int_value("componentCount", 2)
      toolnames should contain("SemanticIntegrationEngine.SemanticRetrieval.searchComponentReferences")
      toolnames should contain("SemanticIntegrationEngine.SemanticRetrieval.getComponentReference")
      all(toolnames) should not include "KnowledgeStoreAdmin"
      toolnames should not contain "SemanticIntegrationEngine.SemanticRetrieval.searchComponents"
      toolnames should not contain "SemanticIntegrationEngine.SemanticRetrieval.getComponent"
      toolnames should not contain "SemanticIntegrationEngine.SemanticRetrieval.recommendComponents"
      carsearch.hcursor.get[String]("status").toOption shouldBe Some("matched")
      carsearch.hcursor.downField("results").focus.flatMap(_.asArray).map(_.size) shouldBe Some(1)
      val carmatch = carsearch.hcursor.downField("results").downArray
      carmatch.get[String]("match_kind").toOption shouldBe Some("exact")
      carmatch.get[String]("rationale").toOption should not be empty
      val carreference = carmatch.downField("reference")
      carreference.get[String]("name").toOption shouldBe Some("textus-account")
      carreference.get[String]("kind").toOption shouldBe Some("car")
      carreference.get[String]("version").toOption shouldBe Some("0.2.0")
      carreference.get[String]("evidence_uri").toOption should not be empty
      carreference.downField("dependencies").focus shouldBe None
      carreference.downField("capabilities").focus shouldBe None
      sarsearch.hcursor.get[String]("status").toOption shouldBe Some("matched")
      sarsearch.hcursor.downField("results").focus.flatMap(_.asArray).map(_.size) shouldBe Some(1)
      val sarmatch = sarsearch.hcursor.downField("results").downArray
      sarmatch.get[String]("match_kind").toOption shouldBe Some("exact")
      sarmatch.get[String]("rationale").toOption should not be empty
      val sarreference = sarmatch.downField("reference")
      sarreference.get[String]("name").toOption shouldBe Some("textus-runtime")
      sarreference.get[String]("kind").toOption shouldBe Some("sar")
      sarreference.get[String]("version").toOption shouldBe Some("1.0.0")
      sarreference.get[String]("evidence_uri").toOption should not be empty
      lookup.hcursor.get[String]("status").toOption shouldBe Some("matched")
      lookup.hcursor.downField("reference").get[String]("name").toOption shouldBe
        Some("textus-account")
      lookup.hcursor.downField("reference").get[String]("kind").toOption shouldBe Some("car")
      lookup.hcursor.downField("reference").get[String]("evidence_uri").toOption should not be empty
      wrongkindlookup.hcursor.get[String]("status").toOption shouldBe Some("no-match")
      wrongkindlookup.hcursor.downField("reference").focus.forall(_.isNull) shouldBe true
    }
  }

  "MCP service" should {
    "support query and status tools" which {
      "return a KnowledgeFrame without registering KnowledgeSpace" in {
        import SemanticIntegrationEngineComponent.McpService.*

        Given("an MCP query request that asks for a frame-only KnowledgeFrame")
        val factory = new impl.ComponentFactory()
        val component = SemanticIntegrationEngineComponent()
        val action = McpToolCallRequest.unsafeForTest(
          null,
          Record.dataAuto(
            "name" -> "sie.query",
            "arguments" -> """{"text":"semantic retrieval","includeKnowledgeFrame":true,"registerKnowledgeSpace":false}"""
          )
        )
        val core = ActionCall.Core(
          action,
          ExecutionContext.create(),
          Some(component),
          None
        )

        When("the MCP callTool action is executed")
        val response = factory.Mcp
          .createCallToolActionCall(core, action)
          .execute()
          .toOption
          .get
        val record =
          response.asInstanceOf[OperationResponse.RecordResponse].record
        val json = json_content(record)

        Then("the response contains a KnowledgeFrame and leaves KnowledgeSpace unchanged")
        json should have_json_string_value("knowledgeSpaceState", "frame_only")
        json should have_json_string("knowledgeFrame")
        component.knowledgeSpace.counts.frameCount shouldBe 0
      }

      "report KnowledgeSpace state and counts" in {
        import SemanticIntegrationEngineComponent.McpService.*

        Given("an MCP status request for a fresh component")
        val factory = new impl.ComponentFactory()
        val component = SemanticIntegrationEngineComponent()
        val action = McpToolCallRequest.unsafeForTest(
          null,
          Record.dataAuto(
            "name" -> "sie.status",
            "arguments" -> """{"detail":"summary"}"""
          )
        )
        val core = ActionCall.Core(
          action,
          ExecutionContext.create(),
          Some(component),
          None
        )

        When("the MCP status tool is executed")
        val response = factory.Mcp
          .createCallToolActionCall(core, action)
          .execute()
          .toOption
          .get
        val record =
          response.asInstanceOf[OperationResponse.RecordResponse].record
        val json = json_content(record)

        Then("the status response reports KnowledgeSpace state and node counts")
        json should have_json_string("knowledgeSpaceState")
        json should have_json_nested_int("knowledgeCounts", "nodeCount")
      }

      "publish MCP operation definitions" in {
        Given("the generated SIE component")
        val component = SemanticIntegrationEngineComponent()

        When("operation definitions are inspected")
        val names = component.operationDefinitions.map(_.name).toSet

        Then("MCP initialize, listTools, and callTool operations are present")
        names should contain_operation("initialize")
        names should contain_operation("listTools")
        names should contain_operation("callTool")
      }
    }

    "publish the BoK KnowledgeSource ingestion tool" which {
      "is advertised and returns a frame-only ingestion result" in {
        import SemanticIntegrationEngineComponent.McpService.*

        Given("a manifest-backed BoK KnowledgeSource and MCP service")
        val root = _bok_root(withmanifest = true)
        val factory = _scraper_factory()
        val component = SemanticIntegrationEngineComponent()

        When("MCP tools are listed")
        val listaction =
          McpListToolsRequest.unsafeForTest(null, Record.dataAuto())
        val listcore = ActionCall.Core(
          listaction,
          ExecutionContext.create(),
          Some(component),
          None
        )
        val listresponse = factory.Mcp
          .createListToolsActionCall(listcore, listaction)
          .execute()
          .toOption
          .get
        val listjson = parse(
          RecordEncoder.json(
            listresponse.asInstanceOf[OperationResponse.RecordResponse].record
          )
        ).toOption.get

        Then("the BoK ingestion tool is advertised")
        listjson should advertise_mcp_tool("sie.ingestBokKnowledgeSource")

        When("the BoK ingestion tool is called with frame-only output")
        val action = McpToolCallRequest.unsafeForTest(
          null,
          Record.dataAuto(
            "name" -> "sie.ingestBokKnowledgeSource",
            "arguments" -> s"""{"baseUri":"${_bok_reference(root)}","registerKnowledgeSpace":false,"includeKnowledgeFrame":true}"""
          )
        )
        val core = ActionCall.Core(
          action,
          _bok_context(root),
          Some(component),
          None
        )
        val response = factory.Mcp
          .createCallToolActionCall(core, action)
          .execute()
          .toOption
          .get
        val record =
          response.asInstanceOf[OperationResponse.RecordResponse].record
        val json = json_content(record)

        Then("the MCP response contains the ingested KnowledgeFrame summary")
        json should have_json_string_value("knowledgeSpaceState", "frame_only")
        json should have_json_int_value("termCount", 1)
        json should have_json_int_value("warningCount", 0)
        json should have_json_string("knowledgeFrame")
      }
    }

    "publish BoK component existence references" which {
      "ingests CAR and SAR profiles and returns reference-only handoff records through MCP" in {
        import SemanticIntegrationEngineComponent.McpService.*

        Given("an MCP service and BoK metadata for one CAR and one SAR")
        val root = _demo_bok_root()
        val factory = _scraper_factory()
        val component = SemanticIntegrationEngineComponent()

        def _call_(toolname: String, arguments: String) = {
          val action = McpToolCallRequest.unsafeForTest(
            null,
            Record.dataAuto("name" -> toolname, "arguments" -> arguments)
          )
          val core = ActionCall.Core(
            action,
            _bok_context(root),
            Some(component),
            None
          )
          val response = factory.Mcp
            .createCallToolActionCall(core, action)
            .execute()
            .toOption
            .get
          json_content(response.asInstanceOf[OperationResponse.RecordResponse].record)
        }

        When("the CAR and SAR metadata are ingested through MCP")
        val ingestion = _call_(
          "sie.ingestBokKnowledgeSource",
          s"""{"baseUri":"${_bok_reference(root)}"}"""
        )

        Then("both reusable component profiles are published")
        ingestion should have_json_int_value("componentCount", 2)

        When("the MCP tool catalog is listed")
        val listaction = McpListToolsRequest.unsafeForTest(null, Record.dataAuto())
        val listcore = ActionCall.Core(
          listaction,
          ExecutionContext.create(),
          Some(component),
          None
        )
        val listresponse = factory.Mcp
          .createListToolsActionCall(listcore, listaction)
          .execute()
          .toOption
          .get
        val listjson = parse(RecordEncoder.json(
          listresponse.asInstanceOf[OperationResponse.RecordResponse].record
        )).toOption.get

        Then("only the two reference-only component tools are advertised")
        listjson should advertise_mcp_tool("sie.searchComponentReferences")
        listjson should advertise_mcp_tool("sie.getComponentReference")
        listjson should not(advertise_mcp_tool("sie.searchComponents"))
        listjson should not(advertise_mcp_tool("sie.getComponent"))
        listjson should not(advertise_mcp_tool("sie.recommendComponents"))

        When("the exact signup capability is searched as a CAR existence record")
        val search = _call_(
          "sie.searchComponentReferences",
          """{"query":"signup","kind":"car"}"""
        )

        Then("the result contains identity and evidence without CBD usage detail")
        search.hcursor.get[String]("status").toOption shouldBe Some("matched")
        search.hcursor.downField("results").downArray.get[String]("matchKind").toOption shouldBe Some("exact")
        val reference = search.hcursor.downField("results").downArray.downField("reference")
        reference.get[String]("name").toOption shouldBe Some("textus-account")
        reference.get[String]("kind").toOption shouldBe Some("car")
        reference.get[String]("version").toOption shouldBe Some("0.2.0")
        reference.get[String]("evidenceUri").toOption should not be empty
        reference.downField("dependencies").focus shouldBe None
        reference.downField("capabilities").focus shouldBe None
        reference.downField("runtimeCompatibility").focus shouldBe None

        When("the exact workflow capability is searched as a SAR")
        val sarsearch = _call_(
          "sie.searchComponentReferences",
          """{"query":"executeWorkflow","kind":"sar"}"""
        )

        Then("the SAR existence record uses the same ComponentReference contract")
        sarsearch.hcursor.get[String]("status").toOption shouldBe Some("matched")
        sarsearch.hcursor.downField("results").downArray.get[String]("matchKind").toOption shouldBe Some("exact")
        sarsearch.hcursor.downField("results").downArray.downField("reference")
          .get[String]("kind").toOption shouldBe Some("sar")
        sarsearch.hcursor.downField("results").downArray.downField("reference")
          .get[String]("name").toOption shouldBe Some("textus-runtime")
        sarsearch.hcursor.downField("results").downArray.downField("reference")
          .get[String]("version").toOption shouldBe Some("1.0.0")

        When("the exact component reference is requested")
        val detail = _call_(
          "sie.getComponentReference",
          """{"name":"textus-account","version":"0.2.0","kind":"car"}"""
        )
        val wrongkinddetail = _call_(
          "sie.getComponentReference",
          """{"name":"textus-account","version":"0.2.0","kind":"sar"}"""
        )

        Then("the result remains a reference and delegates usage understanding to CBD support")
        detail.hcursor.get[String]("status").toOption shouldBe Some("matched")
        detail.hcursor.downField("reference").get[String]("name").toOption shouldBe Some("textus-account")
        detail.hcursor.downField("reference").get[String]("version").toOption shouldBe Some("0.2.0")
        detail.hcursor.downField("reference").get[String]("kind").toOption shouldBe Some("car")
        detail.hcursor.downField("reference").downField("dependencies").focus shouldBe None

        And("the kind discriminator is preserved by the legacy MCP facade")
        wrongkinddetail.hcursor.get[String]("status").toOption shouldBe Some("no-match")
        wrongkinddetail.hcursor.downField("reference").focus.exists(_.isNull) shouldBe true

        When("an unavailable component is requested")
        val missingdetail = _call_("sie.getComponentReference", """{"name":"missing-component"}""")

        Then("the operation returns no-match without a synthetic reference")
        missingdetail.hcursor.get[String]("status").toOption shouldBe Some("no-match")
        missingdetail.hcursor.downField("reference").focus.exists(_.isNull) shouldBe true
      }
    }

    "publish BoK terminology grounding tools" which {
      "searches, explains, combines, and refuses unsupported grounding through MCP" in {
        import SemanticIntegrationEngineComponent.McpService.*

        Given("an MCP service with one ingested glossary term and reusable component")
        val root = _demo_bok_root()
        val factory = _scraper_factory()
        val component = SemanticIntegrationEngineComponent()

        def _call_(toolname: String, arguments: String) = {
          val action = McpToolCallRequest.unsafeForTest(
            null,
            Record.dataAuto("name" -> toolname, "arguments" -> arguments)
          )
          val core = ActionCall.Core(
            action,
            _bok_context(root),
            Some(component),
            None
          )
          val response = factory.Mcp
            .createCallToolActionCall(core, action)
            .execute()
            .toOption
            .get
          json_content(response.asInstanceOf[OperationResponse.RecordResponse].record)
        }

        _call_(
          "sie.ingestBokKnowledgeSource",
          s"""{"baseUri":"${_bok_reference(root)}"}"""
        )

        When("the MCP tool catalog is listed")
        val listaction = McpListToolsRequest.unsafeForTest(null, Record.dataAuto())
        val listcore = ActionCall.Core(
          listaction,
          ExecutionContext.create(),
          Some(component),
          None
        )
        val listresponse = factory.Mcp
          .createListToolsActionCall(listcore, listaction)
          .execute()
          .toOption
          .get
        val listjson = parse(RecordEncoder.json(
          listresponse.asInstanceOf[OperationResponse.RecordResponse].record
        )).toOption.get

        Then("term search and explanation contracts are advertised")
        listjson should advertise_mcp_tool("sie.searchTerms")
        listjson should advertise_mcp_tool("sie.explainTerm")

        When("an alias is searched and its canonical term is explained")
        val exact = _call_(
          "sie.searchTerms",
          """{"query":"Execution Runtime","category":"architecture"}"""
        )
        val explanation = _call_(
          "sie.explainTerm",
          """{"term":"architecture:runtime"}"""
        )

        Then("the response carries compact curated grounding, evidence, provenance, sources, and freshness")
        exact.hcursor.get[String]("status").toOption shouldBe Some("matched")
        exact.hcursor.downField("results").downArray.get[String]("matchKind").toOption shouldBe Some("exact")
        exact.hcursor.downField("groundingContext").downField("curatedStatements")
          .focus.flatMap(_.asArray) should not be empty
        exact.hcursor.downField("groundingContext").downField("inferredRelationships")
          .focus.flatMap(_.asArray) shouldBe Some(Vector.empty)
        explanation.hcursor.downField("results").downArray.downField("term")
          .get[String]("definition").toOption.exists(_.contains("SmartDox metadata")) shouldBe true
        explanation.hcursor.downField("results").downArray.downField("term")
          .downField("relationships").downField("curated").focus.flatMap(_.asArray) should not be empty
        explanation.hcursor.downField("results").downArray.downField("term")
          .downField("evidence").downArray.get[String]("kind").toOption shouldBe Some("glossary-term")
        explanation.hcursor.downField("results").downArray.downField("term")
          .downField("provenance").get[String]("sourceValue").toOption shouldBe Some("knowledgehub")
        explanation.hcursor.downField("results").downArray.downField("term")
          .downField("freshness").get[String]("state").toOption shouldBe Some("observed-at-ingestion")

        When("a definition phrase is searched semantically")
        val candidate = _call_(
          "sie.searchTerms",
          """{"query":"SmartDox metadata"}"""
        )

        Then("the provider candidate is isolated from curated statements as an inferred relationship")
        candidate.hcursor.get[String]("status").toOption shouldBe Some("matched")
        candidate.hcursor.downField("results").downArray.get[String]("matchKind").toOption shouldBe Some("candidate")
        candidate.hcursor.downField("groundingContext").downField("curatedStatements")
          .focus.flatMap(_.asArray) should not be empty
        candidate.hcursor.downField("groundingContext").downField("inferredRelationships")
          .downArray.get[String]("basis").toOption shouldBe Some("vector-db-spi")

        When("the same design request uses terminology grounding and component reference discovery")
        val componentreferences = _call_(
          "sie.searchComponentReferences",
          """{"query":"signup","kind":"car"}"""
        )

        Then("term grounding and component existence retain independent evidence")
        componentreferences.hcursor.get[String]("status").toOption shouldBe Some("matched")
        componentreferences.hcursor.downField("results").downArray.downField("reference")
          .get[String]("evidenceUri").toOption should not be empty
        explanation.hcursor.downField("results").downArray.downField("term")
          .downField("evidence").focus.flatMap(_.asArray) should not be empty

        When("an unknown term is explained")
        val missing = _call_("sie.explainTerm", """{"term":"missing-term"}""")

        Then("MCP returns no-match without a generated definition")
        missing.hcursor.get[String]("status").toOption shouldBe Some("no-match")
        missing.hcursor.get[Int]("resultCount").toOption shouldBe Some(0)
        missing.hcursor.downField("groundingContext").downField("curatedStatements")
          .focus.flatMap(_.asArray) shouldBe Some(Vector.empty)
      }
    }
  }

  "KnowledgeStoreAdmin service" should {
    "publish operation definitions" which {
      "publish knowledge store admin operation definitions" in {
        Given("the generated SIE component")
        val component = SemanticIntegrationEngineComponent()

        When("operation definitions are inspected")
        val names = component.operationDefinitions.map(_.name).toSet

        Then("the KnowledgeStoreAdmin maintenance commands are present")
        names should contain_operation("initializeFuseki")
        names should contain_operation("initializeChroma")
        names should contain_operation("rebuildChroma")
        names should contain_operation("indexHtmlSite")
        names should contain_operation("ingestBokKnowledgeSource")
      }
    }

    "index optional HTML site documents" which {
      "runs only through the explicit administration command" in {
        import SemanticIntegrationEngineComponent.KnowledgeStoreAdminService.*

        Given("a same-origin site manifest and one rendered HTML page")
        val server = _server { exchange =>
          val endpoint = s"http://127.0.0.1:${exchange.getLocalAddress.getPort}"
          exchange.getRequestURI.getPath match {
            case "/site.jsonld" =>
              _send(exchange, 200, s"""{"@graph":[{"@id":"$endpoint/runtime.html"}]}""")
            case "/runtime.html" =>
              _send(exchange, 200, "<html><body><article>Runtime provider documentation.</article></body></html>")
            case _ => _send(exchange, 404, "missing")
          }
        }
        val factory = _scraper_factory()
        val component = SemanticIntegrationEngineComponent()
        val action = HtmlSiteIndexRequest.unsafeForTest(
          null,
          Record.dataAuto(
            "siteJsonldUrl" -> s"${server.endpoint}/site.jsonld",
            "datasetId" -> "urn:test:admin-html-site",
            "pageLimit" -> 10
          )
        )
        val core = ActionCall.Core(action, new HttpExecution().context, Some(component), None)

        try {
          When("indexHtmlSite is executed explicitly")
          val response = factory.KnowledgeStoreAdmin
            .createIndexHtmlSiteActionCall(core, action)
            .execute()
            .toOption
            .get
          val record = response.asInstanceOf[OperationResponse.RecordResponse].record

          Then("the administration result reports one indexed HTML document")
          record should have_record_string_containing("jobId", "index-html-site")
          record should have_record_string_containing("status", "indexed")
          record should have_record_int_value("processedCount", 1)
        } finally {
          server.close()
        }
      }
    }

    "ingest BoK KnowledgeSource metadata" which {
      "materializes manifest-backed BoK metadata" in {
        import SemanticIntegrationEngineComponent.KnowledgeStoreAdminService.*

        Given("a BoK KnowledgeSource with an explicit CNCF manifest")
        val root = _bok_root(withmanifest = true)
        val observedat = Instant.parse("2031-02-03T04:05:06Z")
        val factory = _scraper_factory()
        val component = SemanticIntegrationEngineComponent()
        val action = BokKnowledgeSourceIngestionRequest.unsafeForTest(
          null,
          Record.dataAuto(
            "baseUri" -> _bok_reference(root),
            "registerKnowledgeSpace" -> false,
            "includeKnowledgeFrame" -> true
          )
        )
        val core = ActionCall.Core(
          action,
          _bok_context(root, Clock.fixed(observedat, ZoneOffset.UTC)),
          Some(component),
          None
        )

        When("ingestBokKnowledgeSource is executed without registering KnowledgeSpace")
        val response = factory.KnowledgeStoreAdmin
          .createIngestBokKnowledgeSourceActionCall(core, action)
          .execute()
          .toOption
          .get
        val record =
          response.asInstanceOf[OperationResponse.RecordResponse].record

        Then("it returns a frame-only materialization summary")
        record should have_record_string_containing("knowledgeFrameId", "bok-knowledge-source-ingest")
        record should be_frame_only_knowledge_space
        record should have_record_int_value("termCount", 1)
        record should have_record_int_value("warningCount", 0)
        record should have_record_string("knowledgeFrame")
        record.getString("knowledgeFrame").get should include(observedat.toString)
        component.knowledgeSpace.counts.frameCount shouldBe 0
      }

      "materializes glossary and CAR/SAR metadata as one provider-backed snapshot" in {
        import SemanticIntegrationEngineComponent.KnowledgeStoreAdminService.*

        Given("a BoK KnowledgeSource containing glossary and reusable CAR/SAR metadata")
        val root = _demo_bok_root()
        val factory = _scraper_factory()
        val component = SemanticIntegrationEngineComponent()
        val action = BokKnowledgeSourceIngestionRequest.unsafeForTest(
          null,
          Record.dataAuto("baseUri" -> _bok_reference(root))
        )
        val core = ActionCall.Core(
          action,
          _bok_context(root),
          Some(component),
          None
        )

        When("the complete BoK source is ingested")
        val response = factory.KnowledgeStoreAdmin
          .createIngestBokKnowledgeSourceActionCall(core, action)
          .execute()
          .toOption
          .get
        val record = response.asInstanceOf[OperationResponse.RecordResponse].record

        Then("one combined snapshot and both provider replacement results are observable")
        record should have_record_int_value("termCount", 3)
        record should have_record_int_value("componentCount", 2)
        record should have_record_string_containing("componentDatasetId", "bok-components")
        record should have_record_string_containing("termDatasetId", "bok-terms")
        record should have_record_string_containing("componentProviderPublicationState", "complete")
        record should have_record_string_containing("termProviderPublicationState", "complete")
        record should have_record_string_containing("providerPublicationState", "complete")
        record should have_record_string_containing("overallProviderPublicationState", "complete")
        record should have_record_string_containing("rdfPublicationStatus", "replaced")
        record should have_record_string_containing("vectorPublicationStatus", "replaced")
        record should have_record_string_containing("termRdfPublicationStatus", "replaced")
        record should have_record_string_containing("termVectorPublicationStatus", "replaced")
        component.knowledgeSpace.status.isReady shouldBe true
        component.knowledgeSpace.counts.nodeCount should be > 3
        component.knowledgeSpace.counts.relationshipCount should be > 1
      }

      "records fallback warnings for current Cozy BoK layout" in {
        import SemanticIntegrationEngineComponent.KnowledgeStoreAdminService.*

        Given("a current Cozy BoK layout without a CNCF manifest")
        val root = _bok_root(withmanifest = false)
        val factory = _scraper_factory()
        val component = SemanticIntegrationEngineComponent()
        val action = BokKnowledgeSourceIngestionRequest.unsafeForTest(
          null,
          Record.dataAuto(
            "baseUri" -> _bok_reference(root),
            "registerKnowledgeSpace" -> false
          )
        )
        val core = ActionCall.Core(
          action,
          _bok_context(root),
          Some(component),
          None
        )

        When("BoK ingestion runs through the compatibility fallback")
        val response = factory.KnowledgeStoreAdmin
          .createIngestBokKnowledgeSourceActionCall(core, action)
          .execute()
          .toOption
          .get
        val record =
          response.asInstanceOf[OperationResponse.RecordResponse].record

        Then("the fallback succeeds and records one warning")
        record should have_record_int_value("termCount", 1)
        record should have_record_int_value("warningCount", 1)
        record should be_frame_only_knowledge_space
      }

      "fails broken terms metadata" in {
        import SemanticIntegrationEngineComponent.KnowledgeStoreAdminService.*

        Given("malformed current Cozy BoK terms metadata")
        val root = _test_work_root("sie-bok-broken-")
        _write(
          root.resolve("metadata/glossary/terms.json"),
          """{"terms":[{"id":"broken"}]}"""
        )
        val factory = _scraper_factory()
        val action = BokKnowledgeSourceIngestionRequest.unsafeForTest(
          null,
          Record.dataAuto(
            "baseUri" -> _bok_reference(root)
          )
        )
        val core = ActionCall.Core(
          action,
          _bok_context(root),
          Some(SemanticIntegrationEngineComponent()),
          None
        )

        When("BoK ingestion is executed")
        val result = factory.KnowledgeStoreAdmin
          .createIngestBokKnowledgeSourceActionCall(core, action)
          .execute()
          .toOption

        Then("the operation fails deterministically")
        result shouldBe None
      }
    }

    "initialize source-owned Chroma data" which {
      "registers a rebuild source and replaces its dataset" in {
        import SemanticIntegrationEngineComponent.KnowledgeStoreAdminService.*

        Given("a Chroma-compatible HTTP endpoint and source document")
        var sourceposts = 0
        var datasetposts = 0
        var inventoryposts = 0
        var datasetbody = ""
        val server = _server { exchange =>
          exchange.getRequestURI.getPath match {
            case path if path.endsWith("/sources") =>
              sourceposts += 1
              _send(
                exchange,
                200,
                """{"status":"registered","sourceId":"ks14"}"""
              )
            case path if path.endsWith("/datasets/replace") =>
              datasetposts += 1
              datasetbody = new String(exchange.getRequestBody.readAllBytes(), "UTF-8")
              _send(
                exchange,
                200,
                EmbeddingSpecSupport.compatibleResponse(
                  """{"datasetId":"urn:test:simplemodeling-site","recordCount":7,"status":"replaced"}"""
                )
              )
            case path if path.endsWith("/datasets/inspect") =>
              inventoryposts += 1
              _send(
                exchange,
                200,
                """{"datasetId":"urn:test:simplemodeling-site","documentIds":["ks14"],"recordCount":1}"""
              )
            case path if path.endsWith("/heartbeat") =>
              _send(exchange, 200, EmbeddingSpecSupport.compatibleHeartbeat())
            case path if path.endsWith("/site.jsonld") =>
              _send(
                exchange,
                200,
                """{"@id":"https://example.test/ks14","name":"KS14"}"""
              )
            case _ =>
              _send(exchange, 404, """{"error":"not found"}""")
          }
        }
        try {
          val factory = new impl.ComponentFactory()
          val action = ChromaInitializationRequest.unsafeForTest(
            null,
            Record.dataAuto(
              "endpoint" -> server.endpoint,
              "collection" -> "testcollection",
              "datasetId" -> "urn:test:simplemodeling-site",
              "sourceKind" -> "ks14",
              "sourceUrl" -> s"${server.endpoint}/site.jsonld",
              "chunkSize" -> 120,
              "overlap" -> 0
            )
          )
          val core = ActionCall.Core(
            action,
            new HttpExecution().context,
            Some(SemanticIntegrationEngineComponent()),
            None
          )

          When("initializeChroma is executed")
          val response = factory.KnowledgeStoreAdmin
            .createInitializeChromaActionCall(core, action)
            .execute()
            .toOption
            .get
          val record =
            response.asInstanceOf[OperationResponse.RecordResponse].record

          Then("it registers the source and replaces one exact source-owned dataset")
          sourceposts shouldBe 1
          datasetposts shouldBe 1
          inventoryposts shouldBe 1
          datasetbody should include("\"datasetId\":\"urn:test:simplemodeling-site\"")
          datasetbody should include("\"documentId\":\"ks14\"")
          record should have_record_string_containing("jobId", "initialize-chroma")
          record should have_record_string_containing("status", "replaced")
          record should have_record_string_containing("status", "datasetId=urn:test:simplemodeling-site")
          record should have_record_string_containing("status", "endpoint=" + server.endpoint)
          record should have_record_int_value("processedCount", 1)
        } finally {
          server.close()
        }
      }

      "retries a transient source registration through the ActionCall delay DSL" in {
        import SemanticIntegrationEngineComponent.KnowledgeStoreAdminService.*

        Given("a Chroma-compatible endpoint that rejects the first source registration")
        var sourceposts = 0
        val server = _server { exchange =>
          exchange.getRequestURI.getPath match {
            case path if path.endsWith("/sources") =>
              sourceposts += 1
              if (sourceposts == 1)
                _send(exchange, 503, """{"error":"temporarily unavailable"}""")
              else
                _send(
                  exchange,
                  200,
                  """{"status":"registered","sourceId":"retry-source"}"""
                )
            case path if path.endsWith("/datasets/replace") =>
              _send(
                exchange,
                200,
                EmbeddingSpecSupport.compatibleResponse(
                  """{"datasetId":"urn:test:retry-source","recordCount":1,"status":"replaced"}"""
                )
              )
            case path if path.endsWith("/datasets/inspect") =>
              _send(
                exchange,
                200,
                """{"datasetId":"urn:test:retry-source","documentIds":["retry-source"],"recordCount":1}"""
              )
            case path if path.endsWith("/retry-source.jsonld") =>
              _send(
                exchange,
                200,
                """{"@id":"https://example.test/retry-source","name":"Retry source"}"""
              )
            case _ =>
              _send(exchange, 404, """{"error":"not found"}""")
          }
        }
        try {
          val factory = new impl.ComponentFactory()
          val action = ChromaInitializationRequest.unsafeForTest(
            null,
            Record.dataAuto(
              "endpoint" -> server.endpoint,
              "collection" -> "retry-collection",
              "datasetId" -> "urn:test:retry-source",
              "sourceKind" -> "retry-source",
              "sourceUrl" -> s"${server.endpoint}/retry-source.jsonld",
              "chunkSize" -> 120,
              "overlap" -> 0
            )
          )
          val core = ActionCall.Core(
            action,
            new HttpExecution().context,
            Some(SemanticIntegrationEngineComponent()),
            None
          )

          When("initializeChroma encounters one transient source registration failure")
          val result = factory.KnowledgeStoreAdmin
            .createInitializeChromaActionCall(core, action)
            .execute()

          Then("the provider retries through the caller-owned ActionCall execution context")
          result.isSuccess shouldBe true
          sourceposts shouldBe 2
        } finally {
          server.close()
        }
      }

      "fails explicit sourceUrl fetch failures" in {
        import SemanticIntegrationEngineComponent.KnowledgeStoreAdminService.*

        Given("a Chroma initialization request with an unreachable sourceUrl")
        val factory = new impl.ComponentFactory()
        val action = ChromaInitializationRequest.unsafeForTest(
          null,
          Record.dataAuto(
            "sourceKind" -> "ks14",
            "sourceUrl" -> "http://127.0.0.1:1/missing"
          )
        )
        val core = ActionCall.Core(
          action,
          new HttpExecution().context,
          Some(SemanticIntegrationEngineComponent()),
          None
        )

        When("initializeChroma is executed")
        val result = factory.KnowledgeStoreAdmin
          .createInitializeChromaActionCall(core, action)
          .execute()
          .toOption

        Then("the operation fails instead of indexing an unknown source")
        result shouldBe None
      }

      "rejects chunking above the execution maximum before source access" in {
        import SemanticIntegrationEngineComponent.KnowledgeStoreAdminService.*

        Given("a Chroma initialization request above its execution chunking policy")
        var requests = 0
        val server = _server { exchange =>
          requests += 1
          _send(exchange, 500, """{"error":"unexpected request"}""")
        }
        try {
          val factory = new impl.ComponentFactory()
          val execution = new HttpExecution().context
          execution.runtime.setResolvedParameters(ResolvedParameters.fromFrameworkProperties(
            List(
              Property("textus.sie.chunking.default-size", "100", None),
              Property("textus.sie.chunking.default-overlap", "10", None),
              Property("textus.sie.chunking.maximum-size", "100", None),
              Property("textus.sie.chunking.maximum-overlap", "20", None)
            ),
            "provider",
            None
          ))
          val action = ChromaInitializationRequest.unsafeForTest(
            null,
            Record.dataAuto(
              "endpoint" -> server.endpoint,
              "sourceUrl" -> s"${server.endpoint}/site.jsonld",
              "chunkSize" -> 120,
              "overlap" -> 10
            )
          )
          val core = ActionCall.Core(
            action,
            execution,
            Some(SemanticIntegrationEngineComponent()),
            None
          )

          When("initializeChroma resolves the execution chunking policy")
          val response = factory.KnowledgeStoreAdmin
            .createInitializeChromaActionCall(core, action)
            .execute()

          Then("the operation fails before source fetch or provider registration")
          response.isSuccess shouldBe false
          requests shouldBe 0
        } finally {
          server.close()
        }
      }

      "rejects Chroma rebuild chunking above the execution maximum" in {
        import SemanticIntegrationEngineComponent.KnowledgeStoreAdminService.*

        Given("a Chroma rebuild request above its execution chunking policy")
        var requests = 0
        val server = _server { exchange =>
          requests += 1
          _send(exchange, 500, """{"error":"unexpected request"}""")
        }
        try {
          val factory = new impl.ComponentFactory()
          val execution = new HttpExecution().context
          execution.runtime.setResolvedParameters(ResolvedParameters.fromFrameworkProperties(
            List(
              Property("textus.sie.chunking.default-size", "100", None),
              Property("textus.sie.chunking.default-overlap", "10", None),
              Property("textus.sie.chunking.maximum-size", "100", None),
              Property("textus.sie.chunking.maximum-overlap", "20", None)
            ),
            "provider",
            None
          ))
          val action = ChromaRebuildRequest.unsafeForTest(
            null,
            Record.dataAuto(
              "endpoint" -> server.endpoint,
              "chunkSize" -> 120,
              "overlap" -> 10
            )
          )
          val core = ActionCall.Core(
            action,
            execution,
            Some(SemanticIntegrationEngineComponent()),
            None
          )

          When("rebuildChroma resolves the execution chunking policy")
          val response = factory.KnowledgeStoreAdmin
            .createRebuildChromaActionCall(core, action)
            .execute()
            .toOption
            .get
          val record = response.asInstanceOf[OperationResponse.RecordResponse].record

          Then("the rebuild is rejected before provider work")
          record should have_record_string_containing("status", "invalid")
          requests shouldBe 0
        } finally {
          server.close()
        }
      }
    }

    "initialize Fuseki graph storage" which {
      "replaces one source-owned named graph through the Graph Store protocol" in {
        import SemanticIntegrationEngineComponent.KnowledgeStoreAdminService.*

        Given("a Fuseki-compatible HTTP endpoint with an empty source-owned graph")
        var posted = 0
        var cleared = 0
        var querybody = ""
        var graphquery = ""
        val server = _server { exchange =>
          exchange.getRequestURI.getPath match {
            case "/site.jsonld" =>
              _send(
                exchange,
                200,
                """{"@id":"urn:test:simplemodeling-site","label":"SimpleModeling"}"""
              )
            case "/ds/query" =>
              querybody = new String(exchange.getRequestBody.readAllBytes(), "UTF-8")
              _send(
                exchange,
                200,
                s"""{"results":{"bindings":[{"c":{"value":"${if (posted == 0) 0 else 1}"}}]}}"""
              )
            case "/ds/update" =>
              cleared += 1
              _send(exchange, 200, """{"status":"cleared"}""")
            case "/ds/data" =>
              posted += 1
              graphquery = Option(exchange.getRequestURI.getRawQuery).getOrElse("")
              _send(exchange, 200, """{"status":"loaded"}""")
            case _ =>
              _send(exchange, 200, """{"dataset":"ds"}""")
          }
        }
        try {
          val factory = new impl.ComponentFactory()
          val action = FusekiInitializationRequest.unsafeForTest(
            null,
            Record.dataAuto(
              "endpoint" -> server.endpoint,
              "dataset" -> "ds",
              "datasetId" -> "urn:test:simplemodeling-site",
              "siteJsonldUrl" -> s"${server.endpoint}/site.jsonld",
              "skipIfNotEmpty" -> false
            )
          )
          val core = ActionCall.Core(
            action,
            new HttpExecution().context,
            Some(SemanticIntegrationEngineComponent()),
            None
          )

          When("initializeFuseki is executed")
          val response = factory.KnowledgeStoreAdmin
            .createInitializeFusekiActionCall(core, action)
            .execute()
            .toOption
            .get
          val record =
            response.asInstanceOf[OperationResponse.RecordResponse].record

          Then("it replaces and verifies the source-owned named graph")
          posted shouldBe 1
          cleared shouldBe 1
          java.net.URLDecoder.decode(querybody, "UTF-8") should include(
            "GRAPH <urn:test:simplemodeling-site>"
          )
          java.net.URLDecoder.decode(graphquery, "UTF-8") shouldBe
            "graph=urn:test:simplemodeling-site"
          record should have_record_string_containing("jobId", "initialize-fuseki")
          record should have_record_string_containing("status", "replaced")
          record should have_record_string_containing("status", "datasetId=urn:test:simplemodeling-site")
          record should have_record_int_at_least("processedCount", 1)
        } finally {
          server.close()
        }
      }

      "fails an unavailable declared source before clearing the current graph" in {
        import SemanticIntegrationEngineComponent.KnowledgeStoreAdminService.*

        Given("an empty named graph, available JSON-LD, and unavailable declared TTL source")
        var mutations = 0
        val server = _server { exchange =>
          exchange.getRequestURI.getPath match {
            case "/ds/query" =>
              _send(
                exchange,
                200,
                """{"results":{"bindings":[{"c":{"value":"0"}}]}}"""
              )
            case "/site.jsonld" =>
              _send(
                exchange,
                200,
                """{"@id":"urn:test:simplemodeling-site","label":"SimpleModeling"}"""
              )
            case "/missing.ttl" =>
              _send(exchange, 503, """{"error":"unavailable"}""")
            case _ =>
              mutations += 1
              _send(exchange, 500, """{"error":"unexpected mutation"}""")
          }
        }
        try {
          val factory = new impl.ComponentFactory()
          val action = FusekiInitializationRequest.unsafeForTest(
            null,
            Record.dataAuto(
              "endpoint" -> server.endpoint,
              "dataset" -> "ds",
              "datasetId" -> "urn:test:simplemodeling-site",
              "siteJsonldUrl" -> s"${server.endpoint}/site.jsonld",
              "ontologyPaths" -> s"${server.endpoint}/missing.ttl",
              "skipIfNotEmpty" -> false
            )
          )
          val core = ActionCall.Core(
            action,
            new HttpExecution().context,
            Some(SemanticIntegrationEngineComponent()),
            None
          )

          When("initializeFuseki prefetches every declared source")
          val result = factory.KnowledgeStoreAdmin
            .createInitializeFusekiActionCall(core, action)
            .execute()

          Then("the command fails closed without clearing or loading provider data")
          result.isSuccess shouldBe false
          mutations shouldBe 0
        } finally {
          server.close()
        }
      }

      "fails malformed count verification before provider mutation" in {
        import SemanticIntegrationEngineComponent.KnowledgeStoreAdminService.*

        Given("a Fuseki endpoint returning a malformed named-graph count")
        var mutations = 0
        val server = _server { exchange =>
          exchange.getRequestURI.getPath match {
            case "/ds/query" =>
              _send(exchange, 200, """{"results":{"bindings":[]}}""")
            case _ =>
              mutations += 1
              _send(exchange, 500, """{"error":"unexpected mutation"}""")
          }
        }
        try {
          val factory = new impl.ComponentFactory()
          val action = FusekiInitializationRequest.unsafeForTest(
            null,
            Record.dataAuto(
              "endpoint" -> server.endpoint,
              "dataset" -> "ds",
              "datasetId" -> "urn:test:simplemodeling-site",
              "siteJsonldUrl" -> s"${server.endpoint}/site.jsonld",
              "skipIfNotEmpty" -> false
            )
          )
          val core = ActionCall.Core(
            action,
            new HttpExecution().context,
            Some(SemanticIntegrationEngineComponent()),
            None
          )

          When("initializeFuseki verifies current graph state")
          val result = factory.KnowledgeStoreAdmin
            .createInitializeFusekiActionCall(core, action)
            .execute()

          Then("the malformed verification fails without provider mutation")
          result.isSuccess shouldBe false
          mutations shouldBe 0
        } finally {
          server.close()
        }
      }
    }
  }

  "InformationImport service" should {
    "publish the paper flow operation" which {
      "is published in operation definitions" in {
        Given("the generated SIE component")
        val component = SemanticIntegrationEngineComponent()

        When("operation definitions are inspected")
        val names = component.operationDefinitions.map(_.name).toSet

        Then("the paper import flow operation is present")
        names should contain_operation("runPaperFlow")
      }

      "publishes paper information without registering KnowledgeSpace when disabled" in {
        import SemanticIntegrationEngineComponent.InformationImportService.*

        Given("a paper import request with KnowledgeSpace registration disabled")
        val factory = new impl.ComponentFactory()
        val component = SemanticIntegrationEngineComponent()
        val action = PaperFlowRequest.unsafeForTest(
          null,
          Record.dataAuto(
            "title" -> "Knowledge Import Paper",
            "authors" -> "Alice Example",
            "publicationIdentity" -> "https://example.test/papers/knowledge-import",
            "abstract" -> "Knowledge import connects InformationSpace to KnowledgeSpace.",
            "keywords" -> "KnowledgeSpace, InformationSpace",
            "resolveValue" -> "KnowledgeSpace",
            "registerKnowledgeSpace" -> false
          )
        )
        val core = ActionCall.Core(
          action,
          ExecutionContext.create(),
          Some(component),
          None
        )

        When("the paper flow runs")
        val response = factory.InformationImport
          .createRunPaperFlowActionCall(core, action)
          .execute()
          .toOption
          .get
        val record =
          response.asInstanceOf[OperationResponse.RecordResponse].record

        Then("it publishes InformationSpace data without registering a KnowledgeFrame")
        record should have_published_information
        record should have_record_string_value("publicationState", "Published")
        record should have_record_int_value("selectedCandidateCount", 0)
        record should be_frame_only_knowledge_space
        component.informationSpace.counts.informationCount shouldBe 1
        component.informationSpace.counts.publicationStatusCount shouldBe 1
        component.knowledgeSpace.counts.frameCount shouldBe 0
      }

      "stores published KnowledgeSpace snapshot by default" in {
        import SemanticIntegrationEngineComponent.InformationImportService.*

        Given("a paper import request with default KnowledgeSpace registration")
        val factory = new impl.ComponentFactory()
        val component = SemanticIntegrationEngineComponent()
        val action = PaperFlowRequest.unsafeForTest(
          null,
          Record.dataAuto(
            "title" -> "Knowledge Import Paper",
            "authors" -> "Alice Example",
            "publicationIdentity" -> "https://example.test/papers/knowledge-import",
            "abstract" -> "Knowledge import connects InformationSpace to KnowledgeSpace.",
            "keywords" -> "KnowledgeSpace, InformationSpace"
          )
        )
        val core = ActionCall.Core(
          action,
          ExecutionContext.create(),
          Some(component),
          None
        )

        When("the paper flow runs")
        val response = factory.InformationImport
          .createRunPaperFlowActionCall(core, action)
          .execute()
          .toOption
          .get
        val record =
          response.asInstanceOf[OperationResponse.RecordResponse].record

        Then("it stores the published KnowledgeSpace snapshot")
        record should have_published_information
        record should be_ready_knowledge_space
        record should have_record_string("knowledgeFrameId")
        component.knowledgeSpace.counts.frameCount shouldBe 1
        component.knowledgeSpace.counts.nodeCount shouldBe 1
      }
    }
  }

  private final case class TestServer(
      server: HttpServer
  ) {
    def endpoint: String =
      s"http://127.0.0.1:${server.getAddress.getPort}"

    def close(): Unit =
      server.stop(0)
  }

  private final class HttpExecution {
    private val _base = ExecutionContext.create()

    lazy val context: ExecutionContext =
      ExecutionContext.create(_runtime)

    private lazy val _unit_of_work =
      new UnitOfWork(context)

    private lazy val _interpreter = new (UnitOfWorkOp ~> Consequence) {
      def apply[A](operation: UnitOfWorkOp[A]): Consequence[A] =
        new UnitOfWorkInterpreter(_unit_of_work).interpret(operation)
    }

    private lazy val _runtime = new RuntimeContext(
      core = _base.runtime.core.copy(
        name = "component-factory-http-test",
        httpDriverOption = Some(HttpDriverFactory.default)
      ),
      unitOfWorkSupplier = () => _unit_of_work,
      unitOfWorkInterpreterFn = _interpreter,
      commitAction = unitofwork => {
        val _ = unitofwork.commit()
        ()
      },
      abortAction = unitofwork => {
        val _ = unitofwork.rollback()
        ()
      },
      disposeAction = _ => (),
      token = "component-factory-http-test"
    )
  }

  private def _server(handler: HttpExchange => Unit): TestServer = {
    val server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0)
    server.createContext(
      "/",
      new HttpHandler {
        override def handle(exchange: HttpExchange): Unit =
          handler(exchange)
      }
    )
    server.start()
    TestServer(server)
  }

  private def _send(
      exchange: HttpExchange,
      status: Int,
      body: String
  ): Unit = {
    val bytes = body.getBytes("UTF-8")
    exchange.getResponseHeaders.add("Content-Type", "application/json")
    exchange.sendResponseHeaders(status, bytes.length)
    val out = exchange.getResponseBody
    try {
      out.write(bytes)
    } finally {
      out.close()
    }
  }

  private def _bok_root(withmanifest: Boolean): Path = {
    val root = _test_work_root("sie-bok-component-")
    if (withmanifest)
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
    _write(root.resolve("metadata/glossary/terms.json"), _bok_terms_json)
    root
  }

  private def _demo_bok_root(): Path = {
    val root = Paths.get("demo", "knowledge-source").toAbsolutePath.normalize()
    val manifest = root.resolve("metadata/cncf/knowledge-source.json")
    if (!Files.isRegularFile(manifest))
      fail(s"Demo KnowledgeSource manifest is missing: $manifest")
    root
  }

  private def _bok_reference(root: Path): String =
    s"urn:textus:bok:${root.getFileName.toString}"

  private def _bok_context(
      root: Path,
      clock: Clock = Clock.systemUTC()
  ): ExecutionContext = {
    val parent = Option(root.getParent).getOrElse(root)
    val access = ResourceAccess.standard(
      ResourceUrlPolicy(),
      TextusUrnResourcePolicy(Map("bok" -> parent)),
      FakeHttpDriver.okText("unused")
    )
    ExecutionContext.withResourceAccess(ExecutionContext.create(clock), access)
  }

  private def _mcp_envelope_json(
      adapter: McpJsonRpcAdapter,
      request: Json
  ): Json =
    parse(adapter.handle(request.noSpaces)).fold(
      error => fail(s"MCP response is not valid JSON: ${error.getMessage}"),
      identity
    )

  private def _mcp_call_json(
      adapter: McpJsonRpcAdapter,
      toolname: String,
      arguments: JsonObject
  ): Json = {
    val envelope = _mcp_envelope_json(
      adapter,
      Json.obj(
        "jsonrpc" -> Json.fromString("2.0"),
        "id" -> Json.fromString(toolname),
        "method" -> Json.fromString("tools/call"),
        "params" -> Json.obj(
          "name" -> Json.fromString(toolname),
          "arguments" -> Json.fromJsonObject(arguments)
        )
      )
    )
    val text = envelope.hcursor.downField("result").downField("content").downArray
      .get[String]("text")
      .fold(error => fail(s"MCP result text is missing: ${error.getMessage}"), identity)
    parse(text).fold(
      error => fail(s"MCP result text is not JSON: ${error.getMessage}"),
      identity
    )
  }

  private def _ingest_bok_knowledge_source(
      factory: impl.ComponentFactory,
      component: Component,
      root: Path
  ): OperationResponse.RecordResponse = {
    import SemanticIntegrationEngineComponent.KnowledgeStoreAdminService.*

    val ingestionaction = BokKnowledgeSourceIngestionRequest.unsafeForTest(
      null,
      Record.dataAuto("baseUri" -> _bok_reference(root))
    )
    val ingestioncore = ActionCall.Core(
      ingestionaction,
      _bok_context(root),
      Some(component),
      None
    )
    factory.KnowledgeStoreAdmin
      .createIngestBokKnowledgeSourceActionCall(ingestioncore, ingestionaction)
      .execute()
      .toOption
      .get
      .asInstanceOf[OperationResponse.RecordResponse]
  }

  private def _test_work_root(prefix: String): Path = {
    val parent = Paths.get("target", "test-work", "component-factory")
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

  private val _bok_terms_json =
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
      |      "article_refs": [{"title": "Runtime Article", "path": "architecture/runtime-article.html", "relation": "article"}],
      |      "term_refs": [],
      |      "rdf_refs": [{"resource": "https://example.com/runtime-resource", "label": "runtime-resource", "predicate": "https://schema.org/about", "direction": "outgoing"}],
      |      "video_refs": [{"title": "Runtime Video", "path": "/repository/video/runtime.mp4", "relation": "video"}],
      |      "quality": {"isolated": false, "unreferenced": false, "weakly_connected": false}
      |    }
      |  ]
      |}""".stripMargin
}
