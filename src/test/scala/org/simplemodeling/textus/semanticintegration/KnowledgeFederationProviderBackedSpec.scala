package org.simplemodeling.textus.semanticintegration

import cats.~>
import org.goldenport.Consequence
import org.goldenport.cncf.action.ActionCall
import org.goldenport.cncf.context.{ExecutionContext, RuntimeContext}
import org.goldenport.cncf.http.HttpDriverFactory
import org.goldenport.cncf.testutil.RuntimeBindingAdmissionFixture
import org.goldenport.cncf.unitofwork.{UnitOfWork, UnitOfWorkInterpreter, UnitOfWorkOp}
import org.goldenport.protocol.operation.OperationResponse
import org.goldenport.record.Record
import org.scalatest.GivenWhenThen
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import org.simplemodeling.textus.semanticintegration.SemanticIntegrationEngineComponent.{
  KnowledgeFederationService,
  SemanticRetrievalService
}
import org.simplemodeling.textus.semanticintegration.runtime.SemanticRuntimeConfig

/*
 * @since   Jul. 21, 2026
 *  version Jul. 21, 2026
 * @version Aug.  8, 2026
 * @author  ASAMI, Tomoharu
 */
final class KnowledgeFederationProviderBackedSpec
  extends AnyWordSpec
  with Matchers
  with GivenWhenThen {
  private val _dataset_id = "urn:test:sie:phase6:provider-backed"
  private val _source_id = "phase6-provider-backed-source"
  private val _entity_id = "urn:example:provider-backed-federation"

  "The generic knowledge federation component contract" should {
    "preserve provider-neutral behavior with Fuseki and Chroma providers" in {
      Given("the explicitly enabled KS-14 provider-backed test profile")
      if (!sys.env.get("TEXTUS_SIE_PROVIDER_BACKED_TEST").contains("true"))
        cancel("Set TEXTUS_SIE_PROVIDER_BACKED_TEST=true to run the KS-14 provider-backed contract")
      val config = SemanticRuntimeConfig(
        rdfDb = "fuseki",
        vectorDb = "chroma",
        fusekiEndpoint = sys.env.getOrElse(
          "TEXTUS_SIE_FUSEKI_ENDPOINT",
          "http://127.0.0.1:9030"
        ),
        fusekiDataset = sys.env.getOrElse("TEXTUS_SIE_FUSEKI_DATASET", "ds"),
        chromaEndpoint = sys.env.getOrElse(
          "TEXTUS_SIE_CHROMA_ENDPOINT",
          "http://127.0.0.1:8081"
        ),
        chromaCollection = sys.env.getOrElse(
          "TEXTUS_SIE_CHROMA_COLLECTION",
          "phase6-federation"
        )
      )
      val execution = new HttpExecution().context
      val component = SemanticIntegrationEngineComponent()
      val initialfactory = new impl.ComponentFactory(config)

      _remove(initialfactory, component, execution)
      try {
        When("a non-BoK source generation is published through the generated service")
        val replaced = _replace(initialfactory, component, execution)

        Then("the public result describes logical state without provider protocol details")
        replaced.getString("state") shouldBe Some("complete")
        replaced.getInt("documentCount") shouldBe Some(1)
        replaced.getInt("assertionCount") shouldBe Some(1)
        replaced.getInt("evidenceCount") shouldBe Some(1)
        replaced.getString("rdfStatus") shouldBe Some("ready")
        replaced.getString("vectorStatus") shouldBe Some("ready")

        When("a fresh component runtime inspects and retrieves the persisted generation")
        val restartedfactory = new impl.ComponentFactory(config)
        val inspected = _inspect(restartedfactory, component, execution)
        val queried = _query(restartedfactory, component, execution)
        val explained = _explain(restartedfactory, component, execution)
        val status = _status(restartedfactory, component, execution)

        Then("the same generic identities evidence and health are observable after restart")
        inspected.getString("state") shouldBe Some("complete")
        inspected.getString("generation") shouldBe Some("generation-1")
        _results(queried) should have size 1
        _results(queried).head.getString("sourceId") shouldBe Some(_source_id)
        _results(queried).head.getString("metadata").get should include(
          "https://example.com/provider-backed-federation"
        )
        _results(explained) should not be empty
        _results(explained).head.getString("text").get should include(_entity_id)
        status.getString("overall") shouldBe Some("healthy")

        When("the vector rebuild runs and the source-owned generation is removed")
        val rebuilt = _rebuild(restartedfactory, component, execution)
        val queriedafterrebuild = _query(restartedfactory, component, execution)
        val removed = _remove(restartedfactory, component, execution)
        val absent = _inspect(new impl.ComponentFactory(config), component, execution)

        Then("rebuild preserves the federation dataset and removal clears both projections")
        rebuilt.getString("status") shouldBe Some("completed")
        _results(queriedafterrebuild) should have size 1
        removed.getString("state") shouldBe Some("complete")
        absent.getString("state") shouldBe Some("absent")
      } finally {
        _remove(new impl.ComponentFactory(config), component, execution)
      }
    }
  }

  private def _replace(
    factory: impl.ComponentFactory,
    component: SemanticIntegrationEngineComponent,
    execution: ExecutionContext
  ): Record = {
    val request = KnowledgeFederationService.FederationDatasetReplacementRequest.unsafeForTest(
      null,
      Record.dataAuto(
        "datasetId" -> _dataset_id,
        "sourceId" -> _source_id,
        "generation" -> "generation-1",
        "documents" -> Vector(Record.dataAuto(
          "id" -> "document-1",
          "sourceId" -> _source_id,
          "title" -> "Provider-backed Federation",
          "uri" -> "https://example.com/provider-backed-federation",
          "content" -> "A generic federation contract preserves source evidence across providers.",
          "mediaType" -> "text/plain",
          "metadata" -> "{\"category\":\"architecture\"}",
          "evidenceIds" -> Vector("evidence-1")
        )),
        "assertions" -> Vector(Record.dataAuto(
          "id" -> "assertion-1",
          "subject" -> _entity_id,
          "predicate" -> "urn:example:preserves",
          "objectValue" -> "Curated evidence with a <literal> marker.",
          "objectType" -> "literal",
          "evidenceIds" -> Vector("evidence-1")
        )),
        "evidence" -> Vector(Record.dataAuto(
          "id" -> "evidence-1",
          "uri" -> "https://example.com/provider-backed-federation",
          "sourceVersion" -> "1",
          "observedAt" -> "2026-07-21T00:00:00Z",
          "freshness" -> "current"
        ))
      )
    )
    _record(factory.KnowledgeFederation.createReplaceDatasetActionCall(
      ActionCall.Core(request, execution, Some(component), None),
      request
    ))
  }

  private def _inspect(
    factory: impl.ComponentFactory,
    component: SemanticIntegrationEngineComponent,
    execution: ExecutionContext
  ): Record = {
    val request = KnowledgeFederationService.FederationDatasetInspectionRequest.unsafeForTest(
      null,
      Record.dataAuto("datasetId" -> _dataset_id, "sourceId" -> _source_id)
    )
    _record(factory.KnowledgeFederation.createInspectDatasetActionCall(
      ActionCall.Core(request, execution, Some(component), None),
      request
    ))
  }

  private def _remove(
    factory: impl.ComponentFactory,
    component: SemanticIntegrationEngineComponent,
    execution: ExecutionContext
  ): Record = {
    val request = KnowledgeFederationService.FederationDatasetRemovalRequest.unsafeForTest(
      null,
      Record.dataAuto("datasetId" -> _dataset_id, "sourceId" -> _source_id)
    )
    _record(factory.KnowledgeFederation.createRemoveDatasetActionCall(
      ActionCall.Core(request, execution, Some(component), None),
      request
    ))
  }

  private def _query(
    factory: impl.ComponentFactory,
    component: SemanticIntegrationEngineComponent,
    execution: ExecutionContext
  ): Record = {
    val request = SemanticRetrievalService.SemanticQueryRequest.unsafeForTest(
      null,
      Record.dataAuto(
        "text" -> "generic federation source evidence",
        "sourceId" -> _source_id,
        "limit" -> 3
      )
    )
    _record(factory.SemanticRetrieval.createQueryActionCall(
      ActionCall.Core(request, execution, Some(component), None),
      request
    ))
  }

  private def _explain(
    factory: impl.ComponentFactory,
    component: SemanticIntegrationEngineComponent,
    execution: ExecutionContext
  ): Record = {
    val request = SemanticRetrievalService.ExplainEntityRequest.unsafeForTest(
      null,
      Record.dataAuto("entityType" -> "architecture", "id" -> _entity_id, "limit" -> 3)
    )
    _record(factory.SemanticRetrieval.createExplainActionCall(
      ActionCall.Core(request, execution, Some(component), None),
      request
    ))
  }

  private def _rebuild(
    factory: impl.ComponentFactory,
    component: SemanticIntegrationEngineComponent,
    execution: ExecutionContext
  ): Record = {
    val request = SemanticRetrievalService.RebuildIndexRequest.unsafeForTest(
      null,
      Record.dataAuto("sourceId" -> _source_id)
    )
    _record(factory.SemanticRetrieval.createRebuildActionCall(
      ActionCall.Core(request, execution, Some(component), None),
      request
    ))
  }

  private def _status(
    factory: impl.ComponentFactory,
    component: SemanticIntegrationEngineComponent,
    execution: ExecutionContext
  ): Record = {
    val request = SemanticRetrievalService.RuntimeStatusRequest.unsafeForTest(
      null,
      Record.dataAuto()
    )
    _record(factory.SemanticRetrieval.createStatusActionCall(
      ActionCall.Core(request, execution, Some(component), None),
      request
    ))
  }

  private def _record(call: ActionCall): Record =
    call.execute().toOption.get
      .asInstanceOf[OperationResponse.RecordResponse]
      .record

  private def _results(record: Record): Vector[Record] =
    record.getVector("results").get.collect { case x: Record => x }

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
        name = "knowledge-federation-provider-backed-spec",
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
      token = "knowledge-federation-provider-backed-spec"
    )
  }
}
