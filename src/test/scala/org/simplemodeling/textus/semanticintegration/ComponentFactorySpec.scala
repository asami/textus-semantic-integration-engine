package org.simplemodeling.textus.semanticintegration

import java.net.InetSocketAddress
import java.time.Instant
import java.util.concurrent.atomic.AtomicReference
import com.sun.net.httpserver.{HttpExchange, HttpHandler, HttpServer}

import cats.~>
import org.goldenport.Consequence
import org.goldenport.cncf.action.ActionCall
import org.goldenport.cncf.component.{ComponentCreate, ComponentOrigin}
import org.goldenport.cncf.config.ResolvedParameters
import org.goldenport.cncf.context.{ExecutionContext, RuntimeContext}
import org.goldenport.cncf.http.HttpDriverFactory
import org.goldenport.cncf.mcp.McpToolCatalog
import org.goldenport.cncf.subsystem.DefaultSubsystemFactory
import org.goldenport.cncf.testutil.RuntimeBindingAdmissionFixture
import org.goldenport.cncf.unitofwork.{UnitOfWork, UnitOfWorkInterpreter, UnitOfWorkOp}
import org.goldenport.record.Record
import org.goldenport.record.io.RecordEncoder
import org.goldenport.protocol.operation.OperationResponse
import org.goldenport.protocol.Property
import io.circe.Json
import io.circe.parser.parse
import org.scalatest.GivenWhenThen
import org.scalatest.wordspec.AnyWordSpec
import org.simplemodeling.textus.semanticintegration.runtime.SemanticRuntimeConfig
import org.simplemodeling.textus.scraper.datatype.{ScrapeUrl, ScrapedHtml, ScrapedText, ScrapedTitle}
import org.simplemodeling.textus.scraper.value.{FetchPageRequest, FetchPageResult, SelectDomElementsRequest, SelectDomElementsResult}

/*
 * @since   May. 18, 2026
 *  version Jun. 28, 2026
 *  version Jul. 21, 2026
 *  version Aug.  8, 2026
 * @version Sep.  7, 2026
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
        val queryready = component.isMcpReady("SemanticRetrieval", "query")
        val explainready = component.isMcpReady("SemanticRetrieval", "explain")
        val statusready = component.isMcpReady("SemanticRetrieval", "status")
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

        Then("generic knowledge reads are published while mutation and the legacy facade stay private")
        queryready shouldBe true
        explainready shouldBe true
        statusready shouldBe true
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

      "project only generic SIE knowledge tools" in {
        Given("an initialized SIE component")
        val subsystem = DefaultSubsystemFactory.default(Some("server"))
        val component = new impl.ComponentFactory().create(
          ComponentCreate(subsystem, ComponentOrigin.Repository("sie-mcp-spec"))
        ).primary

        When("CNCF projects the component MCP catalog")
        val tools = McpToolCatalog.toolsForComponent(component)
        val names = tools.map(_.name).toSet

        Then("only provider-neutral semantic reads are visible")
        names shouldBe Set(
          "org.simplemodeling.textus.SemanticIntegrationEngine.SemanticRetrieval.query",
          "org.simplemodeling.textus.SemanticIntegrationEngine.SemanticRetrieval.explain",
          "org.simplemodeling.textus.SemanticIntegrationEngine.SemanticRetrieval.status"
        )
        tools.map(x => x.name -> x.description).toMap shouldBe Map(
          "org.simplemodeling.textus.SemanticIntegrationEngine.SemanticRetrieval.query" -> "Search semantic context with natural-language text.",
          "org.simplemodeling.textus.SemanticIntegrationEngine.SemanticRetrieval.explain" -> "Retrieve context useful for explaining a specific entity identity.",
          "org.simplemodeling.textus.SemanticIntegrationEngine.SemanticRetrieval.status" -> "Report graph, vector, embedding, and overall runtime readiness."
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

        try ProviderHttpTestSupport.loopback(Vector(server.endpoint), Vector("GET", "POST")) { httpcontext =>
          val factory = new impl.ComponentFactory(config)
          val component = SemanticIntegrationEngineComponent()
          val execution = httpcontext
          RuntimeBindingAdmissionFixture.withResolvedParameters(execution, ResolvedParameters.fromFrameworkProperties(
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
        RuntimeBindingAdmissionFixture.withResolvedParameters(execution, ResolvedParameters.fromFrameworkProperties(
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
        RuntimeBindingAdmissionFixture.withResolvedParameters(execution, ResolvedParameters.fromFrameworkProperties(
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
        RuntimeBindingAdmissionFixture.withResolvedParameters(execution, ResolvedParameters.fromFrameworkProperties(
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
        RuntimeBindingAdmissionFixture.withResolvedParameters(execution, ResolvedParameters.fromFrameworkProperties(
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
        RuntimeBindingAdmissionFixture.withResolvedParameters(execution, ResolvedParameters.fromFrameworkProperties(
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
        RuntimeBindingAdmissionFixture.withResolvedParameters(execution, ResolvedParameters.fromFrameworkProperties(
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
        names.exists(_.endsWith(".ingestBokKnowledgeSource")) shouldBe false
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

        try ProviderHttpTestSupport.loopback(Vector(server.endpoint), Vector("GET", "POST")) { httpcontext =>
          When("indexHtmlSite is executed explicitly")
          val core = ActionCall.Core(action, httpcontext, Some(component), None)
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
        try ProviderHttpTestSupport.loopback(Vector(server.endpoint), Vector("GET", "POST")) { httpcontext =>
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
            httpcontext,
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
        try ProviderHttpTestSupport.loopback(Vector(server.endpoint), Vector("GET", "POST")) { httpcontext =>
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
            httpcontext,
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
        try ProviderHttpTestSupport.loopback(Vector(server.endpoint), Vector("GET", "POST")) { httpcontext =>
          val factory = new impl.ComponentFactory()
          val execution = httpcontext
          RuntimeBindingAdmissionFixture.withResolvedParameters(execution, ResolvedParameters.fromFrameworkProperties(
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
        try ProviderHttpTestSupport.loopback(Vector(server.endpoint), Vector("GET", "POST")) { httpcontext =>
          val factory = new impl.ComponentFactory()
          val execution = httpcontext
          RuntimeBindingAdmissionFixture.withResolvedParameters(execution, ResolvedParameters.fromFrameworkProperties(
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
        try ProviderHttpTestSupport.loopback(Vector(server.endpoint), Vector("GET", "POST")) { httpcontext =>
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
            httpcontext,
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
        try ProviderHttpTestSupport.loopback(Vector(server.endpoint), Vector("GET", "POST")) { httpcontext =>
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
            httpcontext,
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
        try ProviderHttpTestSupport.loopback(Vector(server.endpoint), Vector("GET", "POST")) { httpcontext =>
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
            httpcontext,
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
        val component = factory.create(
          ComponentCreate(
            DefaultSubsystemFactory.default(Some("server")),
            ComponentOrigin.Repository("sie-paper-flow-disabled")
          )
        ).primary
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
        Then("the paper flow succeeds")
        withClue(response.display) {
          response.isSuccess shouldBe true
        }
        val record =
          response.toOption
            .get
            .asInstanceOf[OperationResponse.RecordResponse].record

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
        val component = factory.create(
          ComponentCreate(
            DefaultSubsystemFactory.default(Some("server")),
            ComponentOrigin.Repository("sie-paper-flow-default")
          )
        ).primary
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
        Then("the paper flow succeeds")
        withClue(response.display) {
          response.isSuccess shouldBe true
        }
        val record =
          response.toOption
            .get
            .asInstanceOf[OperationResponse.RecordResponse].record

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
      core = RuntimeContext.core(
        name = "component-factory-http-test",
        parent = Some(_base.scope),
        observabilitycontext = _base.observability,
        httpdriveroption = Some(HttpDriverFactory.default)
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

}
