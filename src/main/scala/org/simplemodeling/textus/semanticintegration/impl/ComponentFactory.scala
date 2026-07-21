package org.simplemodeling.textus.semanticintegration.impl

import java.time.{Duration, Instant}
import scala.collection.mutable

import org.goldenport.Consequence
import org.goldenport.cncf.action.{ActionCall, ProviderBehaviorFeaturePart}
import org.goldenport.cncf.component.{Component, ComponentCreate}
import org.goldenport.cncf.context.ExecutionContext
import org.goldenport.cncf.information.{
  Information,
  InformationAuthorityResolutionRequest,
  InformationPublicationResult,
  InformationPublicationStatus,
  InformationPublicationRequest,
  InformationSpace
}
import org.goldenport.cncf.knowledge.{KnowledgeRecordCodec, KnowledgeWorkingSet, KnowledgeWorkingSetSnapshot}
import org.goldenport.cncf.servicecontainer.ServiceContainerDiagnostics
import org.goldenport.cncf.subsystem.Subsystem
import org.goldenport.cncf.unitofwork.ExecUowM
import org.goldenport.protocol.operation.OperationResponse
import org.goldenport.record.Record
import org.goldenport.record.io.RecordEncoder
import io.circe.{Json, JsonObject}
import io.circe.parser.parse
import org.simplemodeling.model.value.NominalScalar
import org.simplemodeling.textus.semanticintegration.{SemanticIntegrationEngineComponent, SemanticIntegrationPrimaryComponent}
import org.simplemodeling.textus.semanticintegration.SemanticIntegrationEngineComponent.InformationImportService
import org.simplemodeling.textus.semanticintegration.SemanticIntegrationEngineComponent.KnowledgeFederationService
import org.simplemodeling.textus.semanticintegration.SemanticIntegrationEngineComponent.KnowledgeStoreAdminService
import org.simplemodeling.textus.semanticintegration.SemanticIntegrationEngineComponent.McpService
import org.simplemodeling.textus.semanticintegration.SemanticIntegrationEngineComponent.SemanticRetrievalService
import org.simplemodeling.textus.semanticintegration.runtime.{
  BokKnowledgeSourceProjection,
  BokKnowledgeSourceReader,
  BokKnowledgeSourceReadResult,
  BokComponentCatalog,
  BokComponentLookupResult,
  BokComponentKnowledgeProjection,
  BokComponentMetadataReader,
  BokComponentProfile,
  BokComponentProviderProjection,
  BokComponentProviderPublisher,
  BokComponentPublicationResult,
  BokComponentSearchFilters,
  BokComponentSearchResult,
  BokTermCatalog,
  BokTermHtmlNormalizer,
  BokTermGrounding,
  BokTermInference,
  BokTermMatch,
  BokTermProviderProjection,
  BokTermProviderPublisher,
  BokTermPublicationResult,
  BokTermRelationship,
  BokTermSearchResult,
  BokTermStatement,
  FusekiInitializationConfig,
  FusekiStoreInitializer,
  FederatedAssertion,
  FederatedDocument,
  FederatedEvidence,
  FederationDatasetReplacement,
  FederationDatasetResult,
  HtmlSiteIndexConfig,
  HtmlSiteIndexer,
  InformationKnowledgeEngineProvider,
  KnowledgeMaterializationResult,
  KnowledgeFederationRuntime,
  KnowledgeProjection,
  SemanticChunk,
  SemanticHttp,
  SemanticIntegrationRuntime,
  SemanticManagedServiceRuntime,
  SemanticRuntimeConfig,
  SemanticSource
}
import org.simplemodeling.textus.semanticintegration.runtime.spi.{
  ProviderAuthentication,
  ProviderExecutionControl,
  ProviderInvocation,
  RdfConcept,
  SemanticChunkingParameters,
  SemanticChunkingPolicy,
  SemanticEmbeddingParameters,
  SemanticEmbeddingPolicy,
  SemanticIndexingCapacityPolicy,
  SemanticIndexingParameters,
  SemanticProviderCapacityParameters,
  SemanticProviderCapacityPolicy,
  SemanticRebuildExecutionParameters,
  SemanticRebuildExecutionPolicy,
  SemanticRetrievalPolicy,
  VectorDataset,
  VectorDocument
}
import org.simplemodeling.textus.scraper.api.TextusScraperApi

/*
 * @since   May. 15, 2026
 *  version Jun. 28, 2026
 * @version Jul. 21, 2026
 * @author  ASAMI, Tomoharu
 */
final class ComponentFactory private[semanticintegration] (
  config: SemanticRuntimeConfig,
  scraperOverride: Option[TextusScraperApi]
) extends SemanticIntegrationEngineComponent.Factory {
  def this() = this(SemanticRuntimeConfig(), None)
  private[semanticintegration] def this(config: SemanticRuntimeConfig) = this(config, None)
  private[semanticintegration] def this(scraper: TextusScraperApi) = this(SemanticRuntimeConfig(), Some(scraper))

  private val _config = config
  private lazy val _runtime = SemanticIntegrationRuntime.create(_config)
  private val _provider_runtimes = mutable.Map.empty[SemanticRuntimeConfig, SemanticIntegrationRuntime]
  private val _federation_runtimes = mutable.Map.empty[SemanticIntegrationRuntime, KnowledgeFederationRuntime]
  private val _component_catalog = new BokComponentCatalog()
  private val _term_catalog = new BokTermCatalog()
  private val _missing_provider_config = "\u0000"
  private val _default_site_dataset_id = "urn:textus:sie:simplemodeling-site"
  private val _runtime_configuration_keys = Vector(
    "textus.sie.rdf-db",
    "textus.sie.vector-db",
    "textus.sie.fuseki.endpoint",
    "textus.sie.fuseki.dataset",
    "textus.sie.fuseki.service.mode",
    "textus.sie.fuseki.service.image",
    "textus.sie.fuseki.service.volume-name",
    "textus.sie.fuseki.service.startup-timeout-seconds",
    "textus.sie.chroma.endpoint",
    "textus.sie.chroma.collection",
    "textus.sie.chroma.service.mode",
    "textus.sie.chroma.service.image",
    "textus.sie.chroma.service.volume-name",
    "textus.sie.chroma.service.startup-timeout-seconds",
    "textus.sie.provider.timeout-seconds",
    "textus.sie.provider.max-retries",
    "textus.sie.provider.initial-backoff-millis",
    "textus.sie.provider.max-backoff-millis",
    "textus.sie.provider.circuit-failure-threshold",
    "textus.sie.provider.circuit-open-millis",
    "textus.sie.embedding.protocol-version",
    "textus.sie.embedding.model",
    "textus.sie.embedding.dimensions",
    "textus.sie.embedding.request-batch-size",
    "textus.sie.embedding.timeout-seconds",
    "textus.sie.fuseki.authentication.scheme",
    "textus.sie.fuseki.authentication.credential-reference",
    "textus.sie.chroma.authentication.scheme",
    "textus.sie.chroma.authentication.credential-reference"
  )

  private trait ProviderActionCallSupport extends ProviderBehaviorFeaturePart {
    self: ActionCall.Core.Holder =>

    protected final def provider_runtime_c: Consequence[SemanticIntegrationRuntime] =
      resolveProviderRuntimeC(
        _provider_runtime_properties,
        execution_context,
        core.component.flatMap(_.subsystem)
      )

    protected final def provider_runtime_for_chroma(
      endpoint: String,
      collection: String
    ): SemanticIntegrationRuntime =
      _runtime_for_provider_configuration(_provider_runtime_properties ++ Map(
        "textus.sie.vector-db" -> "chroma",
        "textus.sie.chroma.endpoint" -> endpoint,
        "textus.sie.chroma.collection" -> collection,
        "textus.sie.chroma.service.mode" -> "external"
      ))

    protected final def provider_invocation: ProviderInvocation =
      ProviderInvocation(
        new ProviderExecutionControl {
          def currentInstant: Instant = current_instant

          def awaitDelay(duration: Duration): Consequence[Unit] =
            await_delay(duration)

          override def resolveChunking(
            requestedChunkSize: Option[Int],
            requestedOverlap: Option[Int],
            configured: SemanticChunkingPolicy
          ): Consequence[SemanticChunkingParameters] = {
            val defaults = SemanticChunkingPolicy.default
            for {
              defaultchunksize <- _provider_config_int(
                "textus.sie.chunking.default-size",
                defaults.defaultChunkSize
              )
              defaultoverlap <- _provider_config_int(
                "textus.sie.chunking.default-overlap",
                defaults.defaultOverlap
              )
              maximumchunksize <- _provider_config_int(
                "textus.sie.chunking.maximum-size",
                defaults.maximumChunkSize
              )
              maximumoverlap <- _provider_config_int(
                "textus.sie.chunking.maximum-overlap",
                defaults.maximumOverlap
              )
              policy <- SemanticChunkingPolicy.create(
                defaultchunksize,
                defaultoverlap,
                maximumchunksize,
                maximumoverlap
              )
              chunking <- policy.resolve(requestedChunkSize, requestedOverlap)
            } yield chunking
          }

          override def resolveIndexingCapacity(
            chunking: SemanticChunkingParameters,
            content: Option[String],
            configured: SemanticIndexingCapacityPolicy
          ): Consequence[SemanticIndexingParameters] =
            for {
              maximumdocumentcharacters <- _provider_config_int(
                "textus.sie.indexing.maximum-document-characters",
                SemanticIndexingCapacityPolicy.default.maximumDocumentCharacters
              )
              maximumchunksperdocument <- _provider_config_int(
                "textus.sie.indexing.maximum-chunks-per-document",
                SemanticIndexingCapacityPolicy.default.maximumChunksPerDocument
              )
              policy <- SemanticIndexingCapacityPolicy.create(
                maximumdocumentcharacters,
                maximumchunksperdocument
              )
              indexing <- policy.resolve(chunking, content)
            } yield indexing

          override def resolveProviderCapacity(
            configured: SemanticProviderCapacityPolicy
          ): Consequence[SemanticProviderCapacityParameters] =
            for {
              maximumdocumentsperdataset <- _provider_config_int(
                "textus.sie.indexing.maximum-documents-per-dataset",
                SemanticProviderCapacityPolicy.default.maximumDocumentsPerDataset
              )
              maximumchunksperdataset <- _provider_config_int(
                "textus.sie.indexing.maximum-chunks-per-dataset",
                SemanticProviderCapacityPolicy.default.maximumChunksPerDataset
              )
              maximumproviderdocuments <- _provider_config_int(
                "textus.sie.indexing.maximum-provider-documents",
                SemanticProviderCapacityPolicy.default.maximumProviderDocuments
              )
              maximumproviderchunks <- _provider_config_int(
                "textus.sie.indexing.maximum-provider-chunks",
                SemanticProviderCapacityPolicy.default.maximumProviderChunks
              )
              policy <- SemanticProviderCapacityPolicy.create(
                maximumdocumentsperdataset,
                maximumchunksperdataset,
                maximumproviderdocuments,
                maximumproviderchunks
              )
            } yield policy.parameters

          override def resolveRebuildExecution(
            configured: SemanticRebuildExecutionPolicy
          ): Consequence[SemanticRebuildExecutionParameters] =
            for {
              batchsize <- _provider_config_int(
                "textus.sie.rebuild.batch-size",
                SemanticRebuildExecutionPolicy.default.batchSize
              )
              maximumconcurrentjobs <- _provider_config_int(
                "textus.sie.rebuild.maximum-concurrent-jobs",
                SemanticRebuildExecutionPolicy.default.maximumConcurrentJobs
              )
              policy <- SemanticRebuildExecutionPolicy.create(
                batchsize,
                maximumconcurrentjobs
              )
            } yield policy.parameters

          override def resolveEmbedding(
            configured: SemanticEmbeddingPolicy
          ): Consequence[SemanticEmbeddingParameters] =
            for {
              protocolversion <- Consequence.fromOption(
                _provider_config("textus.sie.embedding.protocol-version")
                  .orElse(Some(SemanticEmbeddingPolicy.default.protocolVersion)),
                "textus.sie.embedding.protocol-version is required"
              )
              model <- Consequence.fromOption(
                _provider_config("textus.sie.embedding.model")
                  .orElse(Some(SemanticEmbeddingPolicy.default.model)),
                "textus.sie.embedding.model is required"
              )
              dimensions <- _provider_config_int(
                "textus.sie.embedding.dimensions",
                SemanticEmbeddingPolicy.default.dimensions
              )
              requestbatchsize <- _provider_config_int(
                "textus.sie.embedding.request-batch-size",
                SemanticEmbeddingPolicy.default.requestBatchSize
              )
              timeoutseconds <- _provider_config_int(
                "textus.sie.embedding.timeout-seconds",
                SemanticEmbeddingPolicy.default.timeoutSeconds
              )
              policy <- SemanticEmbeddingPolicy.create(
                protocolversion,
                model,
                dimensions,
                requestbatchsize,
                timeoutseconds
              )
            } yield policy.parameters

          override def resolveRetrievalLimit(
            requested: Option[Int],
            configured: SemanticRetrievalPolicy
          ): Consequence[Int] = {
            val defaults = SemanticRetrievalPolicy.default
            for {
              defaultlimit <- _provider_config_int(
                "textus.sie.retrieval.default-limit",
                defaults.defaultLimit
              )
              maximumlimit <- _provider_config_int(
                "textus.sie.retrieval.maximum-limit",
                defaults.maximumLimit
              )
              policy <- SemanticRetrievalPolicy.create(defaultlimit, maximumlimit)
            } yield policy.effectiveLimit(requested)
          }

          override def resolveAuthentication(
            providername: String,
            configured: Option[ProviderAuthentication]
          ): Consequence[Option[ProviderAuthentication]] = {
            val prefix = s"textus.sie.$providername.authentication"
            ProviderAuthentication.createOptional(
              _provider_config(s"$prefix.scheme"),
              _provider_config(s"$prefix.credential-reference")
            )
          }

          override def resolveCredential(configkey: String): Consequence[String] =
            Consequence.fromOption(
              Option(provider_config_string(configkey, "")).filter(_.nonEmpty),
              "Provider authentication credential is unavailable"
            )
        },
        execution_context
      )

    private def _provider_config(key: String): Option[String] =
      Option(provider_config_string(key, _missing_provider_config))
        .filterNot(_ == _missing_provider_config)

    private def _provider_runtime_properties: Map[String, String] =
      _runtime_configuration_keys.flatMap { key =>
        _provider_config(key).map(key -> _)
      }.toMap

    private def _provider_config_int(
      key: String,
      default: Int
    ): Consequence[Int] =
      _provider_config(key) match {
        case None => Consequence.success(default)
        case Some(value) => Consequence.fromOption(
          value.toIntOption,
          s"$key must be an integer"
        )
      }
  }

  override val SemanticRetrieval: SemanticIntegrationEngineComponent.SemanticRetrievalServiceFactory =
    SemanticRetrievalServiceFactoryImpl()

  override val KnowledgeFederation: SemanticIntegrationEngineComponent.KnowledgeFederationServiceFactory =
    KnowledgeFederationServiceFactoryImpl()

  override val Mcp: SemanticIntegrationEngineComponent.McpServiceFactory =
    McpServiceFactoryImpl()

  override val KnowledgeStoreAdmin: SemanticIntegrationEngineComponent.KnowledgeStoreAdminServiceFactory =
    KnowledgeStoreAdminServiceFactoryImpl()

  override val InformationImport: SemanticIntegrationEngineComponent.InformationImportServiceFactory =
    InformationImportServiceFactoryImpl()

  override protected def create_Component(params: ComponentCreate): Component =
    createUninitializedComponent()

  private[semanticintegration] def createUninitializedComponent(): Component =
    new SemanticIntegrationPrimaryComponent

  private final class SemanticRetrievalServiceFactoryImpl
    extends SemanticIntegrationEngineComponent.SemanticRetrievalServiceFactory {
    import SemanticRetrievalService.*

    override def createRegisterSourceActionCall(
      core: ActionCall.Core,
      action: RegisterSourceRequest
    ): RegisterSourceActionCall =
      RegisterSourceActionCallImpl(core, action)

    override def createIndexDocumentActionCall(
      core: ActionCall.Core,
      action: IndexDocumentRequest
    ): IndexDocumentActionCall =
      IndexDocumentActionCallImpl(core, action)

    override def createQueryActionCall(
      core: ActionCall.Core,
      action: SemanticQueryRequest
    ): QueryActionCall =
      QueryActionCallImpl(core, action)

    override def createExplainActionCall(
      core: ActionCall.Core,
      action: ExplainEntityRequest
    ): ExplainActionCall =
      ExplainActionCallImpl(core, action)

    override def createRebuildActionCall(
      core: ActionCall.Core,
      action: RebuildIndexRequest
    ): RebuildActionCall =
      RebuildActionCallImpl(core, action)

    override def createGetRebuildStatusActionCall(
      core: ActionCall.Core,
      action: RebuildJobStatusRequest
    ): GetRebuildStatusActionCall =
      GetRebuildStatusActionCallImpl(core, action)

    override def createCancelRebuildActionCall(
      core: ActionCall.Core,
      action: CancelRebuildRequest
    ): CancelRebuildActionCall =
      CancelRebuildActionCallImpl(core, action)

    override def createRetryRebuildActionCall(
      core: ActionCall.Core,
      action: RetryRebuildRequest
    ): RetryRebuildActionCall =
      RetryRebuildActionCallImpl(core, action)

    override def createStatusActionCall(
      core: ActionCall.Core,
      action: RuntimeStatusRequest
    ): StatusActionCall =
      StatusActionCallImpl(core, action)

    override def createSearchTermsActionCall(
      core: ActionCall.Core,
      action: BokTermSearchRequest
    ): SearchTermsActionCall =
      SearchTermsActionCallImpl(core, action)

    override def createExplainTermActionCall(
      core: ActionCall.Core,
      action: BokTermExplainRequest
    ): ExplainTermActionCall =
      ExplainTermActionCallImpl(core, action)

    override def createSearchComponentReferencesActionCall(
      core: ActionCall.Core,
      action: ComponentReferenceSearchRequest
    ): SearchComponentReferencesActionCall =
      SearchComponentReferencesActionCallImpl(core, action)

    override def createGetComponentReferenceActionCall(
      core: ActionCall.Core,
      action: ComponentReferenceLookupRequest
    ): GetComponentReferenceActionCall =
      GetComponentReferenceActionCallImpl(core, action)
  }

  private final class McpServiceFactoryImpl
    extends SemanticIntegrationEngineComponent.McpServiceFactory {
    import McpService.*

    override def createInitializeActionCall(
      core: ActionCall.Core,
      action: McpInitializeRequest
    ): InitializeActionCall =
      McpInitializeActionCallImpl(core, action)

    override def createListToolsActionCall(
      core: ActionCall.Core,
      action: McpListToolsRequest
    ): ListToolsActionCall =
      McpListToolsActionCallImpl(core, action)

    override def createCallToolActionCall(
      core: ActionCall.Core,
      action: McpToolCallRequest
    ): CallToolActionCall =
      McpCallToolActionCallImpl(core, action)
  }

  private final class KnowledgeFederationServiceFactoryImpl
    extends SemanticIntegrationEngineComponent.KnowledgeFederationServiceFactory {
    import KnowledgeFederationService.*

    override def createReplaceDatasetActionCall(
      core: ActionCall.Core,
      action: FederationDatasetReplacementRequest
    ): ReplaceDatasetActionCall =
      ReplaceFederationDatasetActionCallImpl(core, action)

    override def createRemoveDatasetActionCall(
      core: ActionCall.Core,
      action: FederationDatasetRemovalRequest
    ): RemoveDatasetActionCall =
      RemoveFederationDatasetActionCallImpl(core, action)

    override def createInspectDatasetActionCall(
      core: ActionCall.Core,
      action: FederationDatasetInspectionRequest
    ): InspectDatasetActionCall =
      InspectFederationDatasetActionCallImpl(core, action)

    override def createQueryDatasetActionCall(
      core: ActionCall.Core,
      action: FederationDatasetQueryRequest
    ): QueryDatasetActionCall =
      QueryFederationDatasetActionCallImpl(core, action)
  }

  private final class KnowledgeStoreAdminServiceFactoryImpl
    extends SemanticIntegrationEngineComponent.KnowledgeStoreAdminServiceFactory {
    import KnowledgeStoreAdminService.*

    override def createInitializeFusekiActionCall(
      core: ActionCall.Core,
      action: FusekiInitializationRequest
    ): InitializeFusekiActionCall =
      InitializeFusekiActionCallImpl(core, action)

    override def createInitializeChromaActionCall(
      core: ActionCall.Core,
      action: ChromaInitializationRequest
    ): InitializeChromaActionCall =
      InitializeChromaActionCallImpl(core, action)

    override def createRebuildChromaActionCall(
      core: ActionCall.Core,
      action: ChromaRebuildRequest
    ): RebuildChromaActionCall =
      RebuildChromaActionCallImpl(core, action)

    override def createIndexHtmlSiteActionCall(
      core: ActionCall.Core,
      action: HtmlSiteIndexRequest
    ): IndexHtmlSiteActionCall =
      IndexHtmlSiteActionCallImpl(core, action)

    override def createIngestBokKnowledgeSourceActionCall(
      core: ActionCall.Core,
      action: BokKnowledgeSourceIngestionRequest
    ): IngestBokKnowledgeSourceActionCall =
      IngestBokKnowledgeSourceActionCallImpl(core, action)
  }

  private final class InformationImportServiceFactoryImpl
    extends SemanticIntegrationEngineComponent.InformationImportServiceFactory {
    import InformationImportService.*

    override def createRunPaperFlowActionCall(
      core: ActionCall.Core,
      action: PaperFlowRequest
    ): RunPaperFlowActionCall =
      RunPaperFlowActionCallImpl(core, action)
  }

  private final case class RegisterSourceActionCallImpl(
    core: ActionCall.Core,
    override val action: SemanticRetrievalService.RegisterSourceRequest
  ) extends SemanticRetrievalService.RegisterSourceActionCall with ProviderActionCallSupport {
    protected def build_Program: ExecUowM[OperationResponse] =
      exec_from {
        val sourceid = _required_string(action.record, "sourceId")
        val source = SemanticSource(
          sourceId = sourceid,
          title = _optional_string(action.record, "title"),
          uri = _optional_string(action.record, "uri"),
          content = _required_string(action.record, "content"),
          mediaType = _optional_string(action.record, "mediaType"),
          metadata = _optional_string(action.record, "metadata")
        )
        provider_runtime_c.flatMap(_.registerSource(provider_invocation, source)).map { status =>
          OperationResponse(Record.dataAuto(
            "sourceId" -> sourceid,
            "status" -> status
          ))
        }
      }
  }

  private final case class ReplaceFederationDatasetActionCallImpl(
    core: ActionCall.Core,
    override val action: KnowledgeFederationService.FederationDatasetReplacementRequest
  ) extends KnowledgeFederationService.ReplaceDatasetActionCall with ProviderActionCallSupport {
    protected def build_Program: ExecUowM[OperationResponse] =
      exec_from {
        for {
          replacement <- _federation_replacement(action.record)
          runtime <- provider_runtime_c
          result <- _federation_runtime(runtime).replaceDataset(
            provider_invocation,
            replacement
          )
        } yield OperationResponse(_federation_response_record(result))
      }
  }

  private final case class RemoveFederationDatasetActionCallImpl(
    core: ActionCall.Core,
    override val action: KnowledgeFederationService.FederationDatasetRemovalRequest
  ) extends KnowledgeFederationService.RemoveDatasetActionCall with ProviderActionCallSupport {
    protected def build_Program: ExecUowM[OperationResponse] =
      exec_from {
        provider_runtime_c.flatMap { runtime =>
          _federation_runtime(runtime).removeDataset(
            provider_invocation,
            _required_string(action.record, "datasetId"),
            _required_string(action.record, "sourceId")
          )
        }.map(x => OperationResponse(_federation_response_record(x)))
      }
  }

  private final case class InspectFederationDatasetActionCallImpl(
    core: ActionCall.Core,
    override val action: KnowledgeFederationService.FederationDatasetInspectionRequest
  ) extends KnowledgeFederationService.InspectDatasetActionCall with ProviderActionCallSupport {
    protected def build_Program: ExecUowM[OperationResponse] =
      exec_from {
        provider_runtime_c.flatMap { runtime =>
          _federation_runtime(runtime).inspectDataset(
            provider_invocation,
            _required_string(action.record, "datasetId"),
            _required_string(action.record, "sourceId")
          )
        }.map(x => OperationResponse(_federation_response_record(x)))
      }
  }

  private final case class QueryFederationDatasetActionCallImpl(
    core: ActionCall.Core,
    override val action: KnowledgeFederationService.FederationDatasetQueryRequest
  ) extends KnowledgeFederationService.QueryDatasetActionCall with ProviderActionCallSupport {
    protected def build_Program: ExecUowM[OperationResponse] =
      exec_from {
        provider_runtime_c.flatMap(_.query(
          provider_invocation,
          text = _required_string(action.record, "text"),
          sourceid = Some(_required_string(action.record, "sourceId")),
          limit = _optional_int(action.record, "limit")
        )).map { result =>
          OperationResponse(Record.dataAuto(
            "results" -> result.results.map { candidate =>
              Record.dataAuto(
                "documentId" -> candidate.documentId,
                "sourceId" -> candidate.sourceId,
                "score" -> candidate.score,
                "metadata" -> candidate.metadata
              )
            }
          ))
        }
      }
  }

  private final case class IndexDocumentActionCallImpl(
    core: ActionCall.Core,
    override val action: SemanticRetrievalService.IndexDocumentRequest
  ) extends SemanticRetrievalService.IndexDocumentActionCall with ProviderActionCallSupport {
    protected def build_Program: ExecUowM[OperationResponse] =
      exec_from {
        provider_runtime_c.flatMap(_.indexDocument(
            provider_invocation,
            sourceid = _required_string(action.record, "sourceId"),
            documentid = _optional_string(action.record, "documentId"),
            title = _optional_string(action.record, "title"),
            uri = _optional_string(action.record, "uri"),
            content = _optional_string(action.record, "content"),
            chunksize = _optional_int(action.record, "chunkSize"),
            overlap = _optional_int(action.record, "overlap"),
            metadata = _optional_string(action.record, "metadata")
          )).map { result =>
          OperationResponse(Record.dataAuto(
            "documentId" -> result.documentId,
            "chunkCount" -> result.chunkCount,
            "status" -> result.status
          ))
        }
      }
  }

  private final case class QueryActionCallImpl(
    core: ActionCall.Core,
    override val action: SemanticRetrievalService.SemanticQueryRequest
  ) extends SemanticRetrievalService.QueryActionCall with ProviderActionCallSupport {
    protected def build_Program: ExecUowM[OperationResponse] =
      exec_from {
        val query = _required_string(action.record, "text")
        provider_runtime_c.flatMap(_.query(
            provider_invocation,
            text = query,
            sourceid = _optional_string(action.record, "sourceId"),
            limit = _optional_int(action.record, "limit")
          )).flatMap { result =>
          val knowledge = KnowledgeProjection.query(query, result)(using core.executionContext)
          _materialize_knowledge(core, action.record, knowledge).map { status =>
            OperationResponse(_query_response_record(
              query,
              result.results,
              result.rdfResults,
              Some(knowledge),
              status,
              includerdf = _include_rdf(action.record),
              includeknowledgeframe = _include_knowledge_frame(action.record)
            ))
          }
        }
      }
  }

  private final case class ExplainActionCallImpl(
    core: ActionCall.Core,
    override val action: SemanticRetrievalService.ExplainEntityRequest
  ) extends SemanticRetrievalService.ExplainActionCall with ProviderActionCallSupport {
    protected def build_Program: ExecUowM[OperationResponse] =
      exec_from {
        val entitytype = _required_string(action.record, "entityType")
        val id = _required_string(action.record, "id")
        val query = s"$entitytype $id"
        provider_runtime_c.flatMap(_.explain(
            provider_invocation,
            entitytype,
            id,
            _optional_int(action.record, "limit")
          )).flatMap { result =>
          val knowledge = KnowledgeProjection.explain(query, result)(using core.executionContext)
          _materialize_knowledge(core, action.record, knowledge).map { status =>
            OperationResponse(_query_response_record(
              query,
              result,
              Vector.empty,
              Some(knowledge),
              status,
              includerdf = false,
              includeknowledgeframe = _include_knowledge_frame(action.record)
            ))
          }
        }
      }
  }

  private final case class RebuildActionCallImpl(
    core: ActionCall.Core,
    override val action: SemanticRetrievalService.RebuildIndexRequest
  ) extends SemanticRetrievalService.RebuildActionCall with ProviderActionCallSupport {
    protected def build_Program: ExecUowM[OperationResponse] =
      exec_from {
        provider_runtime_c.map { runtime =>
          val result = runtime.rebuild(
            provider_invocation,
            sourceid = _optional_string(action.record, "sourceId"),
            chunksize = _optional_int(action.record, "chunkSize"),
            overlap = _optional_int(action.record, "overlap")
          )
          OperationResponse(Record.dataAuto(
            "jobId" -> result.jobId,
            "status" -> result.status,
            "processedCount" -> result.processedCount
          ))
        }
      }
  }

  private final case class GetRebuildStatusActionCallImpl(
    core: ActionCall.Core,
    override val action: SemanticRetrievalService.RebuildJobStatusRequest
  ) extends SemanticRetrievalService.GetRebuildStatusActionCall with ProviderActionCallSupport {
    protected def build_Program: ExecUowM[OperationResponse] =
      exec_from {
        provider_runtime_c.map { runtime =>
          val result = runtime.getRebuildStatus(
            provider_invocation,
            _required_string(action.record, "jobId")
          )
          OperationResponse(_job_result_record(result))
        }
      }
  }

  private final case class CancelRebuildActionCallImpl(
    core: ActionCall.Core,
    override val action: SemanticRetrievalService.CancelRebuildRequest
  ) extends SemanticRetrievalService.CancelRebuildActionCall with ProviderActionCallSupport {
    protected def build_Program: ExecUowM[OperationResponse] =
      exec_from {
        provider_runtime_c.map { runtime =>
          val result = runtime.cancelRebuild(
            provider_invocation,
            _required_string(action.record, "jobId")
          )
          OperationResponse(_job_result_record(result))
        }
      }
  }

  private final case class RetryRebuildActionCallImpl(
    core: ActionCall.Core,
    override val action: SemanticRetrievalService.RetryRebuildRequest
  ) extends SemanticRetrievalService.RetryRebuildActionCall with ProviderActionCallSupport {
    protected def build_Program: ExecUowM[OperationResponse] =
      exec_from {
        provider_runtime_c.map { runtime =>
          val result = runtime.retryRebuild(
            provider_invocation,
            _required_string(action.record, "jobId")
          )
          OperationResponse(_job_result_record(result))
        }
      }
  }

  private final case class StatusActionCallImpl(
    core: ActionCall.Core,
    override val action: SemanticRetrievalService.RuntimeStatusRequest
  ) extends SemanticRetrievalService.StatusActionCall with ProviderActionCallSupport {
    protected def build_Program: ExecUowM[OperationResponse] =
      exec_from {
        provider_runtime_c.map { runtime =>
          val status = runtime.status(
            provider_invocation,
            _optional_string(action.record, "detail")
          )
          OperationResponse(Record.dataAuto(
            "overall" -> status.overall,
            "graph" -> status.graph,
            "vector" -> status.vector,
            "embedding" -> status.embedding,
            "detail" -> status.detail,
            "knowledgeSpaceState" -> core.component.map(_.knowledgeSpace.status.state.label).getOrElse("unavailable"),
            "knowledgeCounts" -> core.component.map(x => _knowledge_counts_record(x.knowledgeSpace.counts)).getOrElse(Record.dataAuto())
          ))
        }
      }
  }

  private final case class SearchTermsActionCallImpl(
    core: ActionCall.Core,
    override val action: SemanticRetrievalService.BokTermSearchRequest
  ) extends SemanticRetrievalService.SearchTermsActionCall with ProviderActionCallSupport {
    protected def build_Program: ExecUowM[OperationResponse] =
      exec_from {
        val query = _required_string(action.record, "query")
        provider_runtime_c.flatMap { runtime =>
          _term_catalog.searchTerms(
            runtime,
            query,
            _optional_string(action.record, "category"),
            _optional_int(action.record, "limit").getOrElse(10)
          )
        }.map(result => OperationResponse(_term_search_response_record(result)))
      }
  }

  private final case class ExplainTermActionCallImpl(
    core: ActionCall.Core,
    override val action: SemanticRetrievalService.BokTermExplainRequest
  ) extends SemanticRetrievalService.ExplainTermActionCall {
    protected def build_Program: ExecUowM[OperationResponse] =
      exec_from {
        val result = _term_catalog.explainTerm(_required_string(action.record, "term"))
        Consequence.success(OperationResponse(_term_search_response_record(result)))
      }
  }

  private final case class SearchComponentReferencesActionCallImpl(
    core: ActionCall.Core,
    override val action: SemanticRetrievalService.ComponentReferenceSearchRequest
  ) extends SemanticRetrievalService.SearchComponentReferencesActionCall with ProviderActionCallSupport {
    protected def build_Program: ExecUowM[OperationResponse] =
      exec_from {
        val query = _required_string(action.record, "query")
        provider_runtime_c.flatMap { runtime =>
          _component_catalog.searchComponents(
            runtime,
            query,
            BokComponentSearchFilters(kind = _optional_string(action.record, "kind")),
            _optional_int(action.record, "limit").getOrElse(10)
          )
        }.map(result => OperationResponse(_component_reference_search_record(query, result)))
      }
  }

  private final case class GetComponentReferenceActionCallImpl(
    core: ActionCall.Core,
    override val action: SemanticRetrievalService.ComponentReferenceLookupRequest
  ) extends SemanticRetrievalService.GetComponentReferenceActionCall {
    protected def build_Program: ExecUowM[OperationResponse] =
      exec_from {
        val result = _component_catalog.getComponent(
          _required_string(action.record, "name"),
          _optional_string(action.record, "version"),
          _optional_string(action.record, "kind")
        )
        Consequence.success(OperationResponse(_component_reference_lookup_record(result)))
      }
  }

  private final case class McpInitializeActionCallImpl(
    core: ActionCall.Core,
    override val action: McpService.McpInitializeRequest
  ) extends McpService.InitializeActionCall {
    protected def build_Program: ExecUowM[OperationResponse] =
      exec_from {
        val protocolversion = _optional_string(action.record, "protocolVersion")
          .getOrElse("2024-11-05")
        Consequence.success(OperationResponse(Record.dataAuto(
          "protocolVersion" -> protocolversion,
          "serverName" -> "textus-semantic-integration-engine",
          "serverVersion" -> _implementation_version,
          "capabilities" -> """{"tools":true}"""
        )))
      }
  }

  private final case class McpListToolsActionCallImpl(
    core: ActionCall.Core,
    override val action: McpService.McpListToolsRequest
  ) extends McpService.ListToolsActionCall {
    protected def build_Program: ExecUowM[OperationResponse] =
      exec_from {
        Consequence.success(OperationResponse(Record.dataAuto(
          "tools" -> _mcp_tools.map { tool =>
            Record.dataAuto(
              "name" -> tool.name,
              "description" -> tool.description,
              "inputSchema" -> tool.inputSchema
            )
          }
        )))
      }
  }

  private final case class McpCallToolActionCallImpl(
    core: ActionCall.Core,
    override val action: McpService.McpToolCallRequest
  ) extends McpService.CallToolActionCall with ProviderActionCallSupport {
    protected def build_Program: ExecUowM[OperationResponse] =
      exec_from {
        val name = _required_string(action.record, "name")
        _parse_arguments(_optional_string(action.record, "arguments")).toOption match {
          case Some(a) => provider_runtime_c.map { runtime =>
            OperationResponse(_call_mcp_tool(core, provider_invocation, runtime, name, a))
          }
          case None => Consequence.success(OperationResponse(_mcp_error(name, "invalid arguments")))
        }
      }
  }

  private final case class InitializeFusekiActionCallImpl(
    core: ActionCall.Core,
    override val action: KnowledgeStoreAdminService.FusekiInitializationRequest
  ) extends KnowledgeStoreAdminService.InitializeFusekiActionCall {
    protected def build_Program: ExecUowM[OperationResponse] =
      exec_from {
        val endpoint = _optional_string(action.record, "endpoint").getOrElse(_config.fusekiEndpoint)
        val dataset = _optional_string(action.record, "dataset").getOrElse(_config.fusekiDataset)
        val siteurl = _optional_string(action.record, "siteJsonldUrl")
          .getOrElse("https://www.simplemodeling.org/site.jsonld")
        FusekiStoreInitializer.initialize(FusekiInitializationConfig(
          endpoint = endpoint,
          dataset = dataset,
          datasetId = _optional_string(action.record, "datasetId")
            .getOrElse(_default_site_dataset_id),
          siteJsonldUrl = siteurl,
          ontologyBaseUrl = _optional_string(action.record, "ontologyBaseUrl"),
          ontologyPaths = _string_vector(action.record, "ontologyPaths"),
          skipIfNotEmpty = _optional_boolean(action.record, "skipIfNotEmpty").getOrElse(true),
          timeoutSeconds = _config.timeoutSeconds
        ), core.executionContext).map(result => OperationResponse(_job_result_record(result)))
      }
  }

  private final case class InitializeChromaActionCallImpl(
    core: ActionCall.Core,
    override val action: KnowledgeStoreAdminService.ChromaInitializationRequest
  ) extends KnowledgeStoreAdminService.InitializeChromaActionCall with ProviderActionCallSupport {
    protected def build_Program: ExecUowM[OperationResponse] =
      exec_from {
        val endpoint = _optional_string(action.record, "endpoint").getOrElse(_config.chromaEndpoint)
        val collection = _optional_string(action.record, "collection").getOrElse(_config.chromaCollection)
        val mode = _optional_string(action.record, "mode").getOrElse("auto")
        val sourcekind = _optional_string(action.record, "sourceKind").getOrElse("simplemodeling-site")
        val datasetid = _optional_string(action.record, "datasetId")
          .getOrElse(_default_site_dataset_id)
        val sourceurl = _optional_string(action.record, "sourceUrl")
          .getOrElse("https://www.simplemodeling.org/site.jsonld")
        val runtime = provider_runtime_for_chroma(endpoint, collection)
        runtime.resolveChunking(
          provider_invocation,
          _optional_int(action.record, "chunkSize"),
          _optional_int(action.record, "overlap")
        ).flatMap { chunking =>
          _fetch_text(sourceurl, core.executionContext).flatMap { content =>
            runtime.resolveIndexing(
              provider_invocation,
              Some(content),
              Some(chunking.chunkSize),
              Some(chunking.overlap)
            ).flatMap { indexing =>
              val source = SemanticSource(
                sourceId = sourcekind,
                title = Some(sourcekind),
                uri = Some(sourceurl),
                content = content,
                mediaType = Some("application/ld+json"),
                metadata = Some(s"endpoint=$endpoint;collection=$collection;mode=$mode")
              )
              for {
                _ <- runtime.registerSource(provider_invocation, source)
                result <- runtime.replaceVectorDataset(
                  provider_invocation,
                  VectorDataset(datasetid, Vector(VectorDocument(
                    documentId = sourcekind,
                    title = Some(sourcekind),
                    uri = Some(sourceurl),
                    content = content,
                    metadata = Some(s"sourceKind=$sourcekind")
                  ))),
                  Some(indexing.chunkSize),
                  Some(indexing.overlap)
                )
                inventory <- runtime.inspectVectorDataset(provider_invocation, datasetid)
                _ <- if (
                  inventory.recordIds == Vector(sourcekind) &&
                    inventory.recordCount == 1
                )
                  Consequence.success(())
                else
                  Consequence.stateInvalid(
                    "Chroma initialization inventory does not exactly match the source document"
                  )
              } yield OperationResponse(_job_result_record(
                core.executionContext,
                "initialize-chroma",
                s"${result.status}:endpoint=$endpoint collection=$collection datasetId=$datasetid mode=$mode",
                inventory.recordCount
              ))
            }
          }
        }
      }
  }

  private final case class RebuildChromaActionCallImpl(
    core: ActionCall.Core,
    override val action: KnowledgeStoreAdminService.ChromaRebuildRequest
  ) extends KnowledgeStoreAdminService.RebuildChromaActionCall with ProviderActionCallSupport {
    protected def build_Program: ExecUowM[OperationResponse] =
      exec_from {
        val endpoint = _optional_string(action.record, "endpoint").getOrElse(_config.chromaEndpoint)
        val collection = _optional_string(action.record, "collection").getOrElse(_config.chromaCollection)
        val sourcekind = _optional_string(action.record, "sourceKind").getOrElse("simplemodeling-site")
        val result = provider_runtime_for_chroma(endpoint, collection).rebuild(
          provider_invocation,
          sourceid = Some(sourcekind),
          chunksize = _optional_int(action.record, "chunkSize"),
          overlap = _optional_int(action.record, "overlap")
        )
        Consequence.success(OperationResponse(_job_result_record(
          core.executionContext,
          result.jobId,
          s"${result.status}:endpoint=$endpoint collection=$collection sourceKind=$sourcekind",
          result.processedCount
        )))
      }
  }

  private final case class IndexHtmlSiteActionCallImpl(
    core: ActionCall.Core,
    override val action: KnowledgeStoreAdminService.HtmlSiteIndexRequest
  ) extends KnowledgeStoreAdminService.IndexHtmlSiteActionCall with ProviderActionCallSupport {
    protected def build_Program: ExecUowM[OperationResponse] =
      exec_from {
        given ExecutionContext = core.executionContext
        _textus_scraper(core).flatMap { scraper =>
          provider_runtime_c.flatMap { runtime =>
            HtmlSiteIndexer.index_controlled(runtime, HtmlSiteIndexConfig(
              siteJsonldUrl = _required_string(action.record, "siteJsonldUrl"),
              datasetId = _optional_string(action.record, "datasetId").getOrElse("urn:textus:sie:html-site"),
              pageLimit = _optional_int(action.record, "pageLimit").getOrElse(100),
              timeoutSeconds = _config.timeoutSeconds
            ), provider_invocation, scraper)
          }.map(result => OperationResponse(_job_result_record(result)))
        }
      }
  }

  private final case class IngestBokKnowledgeSourceActionCallImpl(
    core: ActionCall.Core,
    override val action: KnowledgeStoreAdminService.BokKnowledgeSourceIngestionRequest
  ) extends KnowledgeStoreAdminService.IngestBokKnowledgeSourceActionCall with ProviderActionCallSupport {
    protected def build_Program: ExecUowM[OperationResponse] =
      exec_from {
        provider_runtime_c.flatMap { runtime =>
          _ingest_bok_knowledge_source(core, action.record, runtime)
        }.map(OperationResponse(_))
      }
  }

  private final case class RunPaperFlowActionCallImpl(
    core: ActionCall.Core,
    override val action: InformationImportService.PaperFlowRequest
  ) extends InformationImportService.RunPaperFlowActionCall with ProviderActionCallSupport {
    protected def build_Program: ExecUowM[OperationResponse] =
      exec_from {
        core.component match {
          case Some(component) =>
            given ExecutionContext = core.executionContext
            val information = component.informationSpace
            val record = _paper_record(action.record)
            for {
              runtime <- provider_runtime_c
              provider = new InformationKnowledgeEngineProvider(runtime, core.executionContext)
              registered <- information.registerInformation("paper", Vector(record))
              imported <- Consequence.fromOption(
                registered.headOption,
                "paper flow information was not created"
              )
              validated <- information.validateInformation(imported.id)
              selectedcount <- _resolve_paper_candidate(provider, information, validated, action.record)
              ready <- information.validateInformation(validated.id)
              confirmed <- information.confirmInformation(ready.id)
              publication <- _publish_information(provider, information, confirmed)
              publicationstate <- _record_publication_result(component, action.record, information, confirmed, publication)
            } yield {
              val finalInformation = information.getInformation(confirmed.id).getOrElse(confirmed)
              OperationResponse(Record.dataAuto(
                "informationId" -> finalInformation.id.print,
                "publicationKey" -> publicationstate._2.publicationKey,
                "informationState" -> finalInformation.state.label,
                "publicationState" -> publicationstate._2.state.label,
                "selectedCandidateCount" -> selectedcount,
                "knowledgeFrameId" -> publicationstate._2.knowledgeFrameId.map(_.print),
                "knowledgeSpaceState" -> publicationstate._1,
                "knowledgeCounts" -> _knowledge_counts_record(component.knowledgeSpace.counts),
                "rdfStatus" -> publication.status.state.label,
                "vectorStatus" -> publication.status.state.label
              ))
            }
          case None =>
            Consequence.failure("InformationImport.runPaperFlow requires a component context")
        }
      }
  }

  private def _query_response_record(
    query: String,
    chunks: Vector[SemanticChunk],
    rdfconcepts: Vector[RdfConcept],
    knowledge: Option[KnowledgeMaterializationResult],
    knowledgestatus: String,
    includerdf: Boolean,
    includeknowledgeframe: Boolean
  ): Record =
    Record.dataAuto(
      "query" -> query,
      "results" -> chunks.map { chunk =>
        Record.dataAuto(
          "id" -> chunk.id,
          "documentId" -> chunk.documentId,
          "sourceId" -> chunk.sourceId,
          "text" -> chunk.text,
          "score" -> chunk.score,
          "metadata" -> chunk.metadata
        )
      },
      "rdfResults" -> (if (includerdf) rdfconcepts.map(_rdf_concept_record) else Vector.empty),
      "knowledgeFrameId" -> knowledge.map(_.frameId.print),
      "knowledgeSpaceState" -> knowledgestatus,
      "knowledgeCounts" -> knowledge.map(x => _knowledge_counts_record(x.counts)).getOrElse(Record.dataAuto()),
      "knowledgeFrame" -> knowledge.flatMap(x => Option.when(includeknowledgeframe)(_knowledge_frame_json_string(x)))
    )

  private def _term_search_response_record(result: BokTermSearchResult): Record =
    Record.dataAuto(
      "status" -> result.status,
      "query" -> result.query,
      "results" -> result.results.map { matched =>
        val grounding = matched.grounding
        Record.dataAuto(
          "id" -> grounding.id,
          "title" -> grounding.title,
          "definition" -> grounding.definition,
          "category" -> grounding.category,
          "termType" -> grounding.termType,
          "datasetId" -> matched.datasetId,
          "matchKind" -> matched.matchKind,
          "score" -> matched.score,
          "rationale" -> matched.rationale,
          "evidenceUri" -> _term_evidence_uri(grounding)
        )
      },
      "warnings" -> result.warnings
    )

  private def _term_evidence_uri(grounding: BokTermGrounding): String =
    grounding.evidence.headOption.map(_.uri)
      .orElse(grounding.sourceLinks.publicUri)
      .orElse(grounding.sourceLinks.sourceUri)
      .getOrElse(grounding.sourceLinks.termsUri)

  private def _component_reference_search_record(
    query: String,
    result: BokComponentSearchResult
  ): Record =
    Record.dataAuto(
      "status" -> result.status,
      "query" -> query,
      "results" -> result.results.map { matched =>
        Record.dataAuto(
          "reference" -> _component_reference_record(matched.profile, Some(matched.datasetId)),
          "matchKind" -> matched.matchKind,
          "score" -> matched.score,
          "rationale" -> matched.rationale
        )
      }
    )

  private def _component_reference_lookup_record(result: BokComponentLookupResult): Record =
    Record.dataAuto(
      "status" -> result.status,
      "reference" -> result.profile.map(_component_reference_record(_, result.datasetId))
    )

  private def _component_reference_record(
    profile: BokComponentProfile,
    sourceid: Option[String]
  ): Record =
    Record.dataAuto(
      "sourceId" -> sourceid,
      "organization" -> profile.organization,
      "name" -> profile.name,
      "title" -> profile.title,
      "kind" -> profile.kind,
      "version" -> profile.latestRelease.orElse(profile.versions.headOption),
      "evidenceUri" -> profile.references.catalog.toString
    )

  private case class McpToolDescriptor(
    name: String,
    description: String,
    inputSchema: String
  )

  private val _mcp_tools: Vector[McpToolDescriptor] =
    Vector(
      McpToolDescriptor(
        "sie.query",
        "Search semantic context with natural-language text.",
        """{"type":"object","required":["text"],"properties":{"text":{"type":"string"},"sourceId":{"type":"string"},"limit":{"type":"integer"},"includeRdf":{"type":"boolean"},"includeKnowledgeFrame":{"type":"boolean"},"registerKnowledgeSpace":{"type":"boolean"}}}"""
      ),
      McpToolDescriptor(
        "sie.explain",
        "Retrieve context useful for explaining a specific entity identity.",
        """{"type":"object","required":["entityType","id"],"properties":{"entityType":{"type":"string"},"id":{"type":"string"},"limit":{"type":"integer"},"includeKnowledgeFrame":{"type":"boolean"},"registerKnowledgeSpace":{"type":"boolean"}}}"""
      ),
      McpToolDescriptor(
        "sie.status",
        "Report semantic integration runtime readiness.",
        """{"type":"object","properties":{"detail":{"type":"string"}}}"""
      ),
      McpToolDescriptor(
        "sie.registerSource",
        "Register or replace source content.",
        """{"type":"object","required":["sourceId","content"],"properties":{"sourceId":{"type":"string"},"title":{"type":"string"},"uri":{"type":"string"},"content":{"type":"string"},"mediaType":{"type":"string"},"metadata":{"type":"string"}}}"""
      ),
      McpToolDescriptor(
        "sie.indexDocument",
        "Index source content as semantic document chunks.",
        """{"type":"object","required":["sourceId"],"properties":{"sourceId":{"type":"string"},"documentId":{"type":"string"},"title":{"type":"string"},"uri":{"type":"string"},"content":{"type":"string"},"chunkSize":{"type":"integer"},"overlap":{"type":"integer"},"metadata":{"type":"string"}}}"""
      ),
      McpToolDescriptor(
        "sie.rebuild",
        "Rebuild the semantic index for all sources or a scoped source.",
        """{"type":"object","properties":{"sourceId":{"type":"string"},"chunkSize":{"type":"integer"},"overlap":{"type":"integer"}}}"""
      ),
      McpToolDescriptor(
        "sie.ingestBokKnowledgeSource",
        "Read BoK glossary and CAR/SAR metadata, materialize KnowledgeNodes, and replace provider datasets.",
        """{"type":"object","required":["baseUri"],"properties":{"baseUri":{"type":"string"},"registerKnowledgeSpace":{"type":"boolean"},"includeKnowledgeFrame":{"type":"boolean"}}}"""
      ),
      McpToolDescriptor(
        "sie.searchTerms",
        "Search curated BoK terminology by identity, label, alias, definition, category, and related terms.",
        """{"type":"object","required":["query"],"properties":{"query":{"type":"string"},"category":{"type":"string"},"limit":{"type":"integer"}}}"""
      ),
      McpToolDescriptor(
        "sie.explainTerm",
        "Return one evidence-bearing curated BoK term definition or an explicit ambiguity, conflict, insufficient-evidence, or no-match state.",
        """{"type":"object","required":["term"],"properties":{"term":{"type":"string"}}}"""
      ),
      McpToolDescriptor(
        "sie.searchComponentReferences",
        "Search BoK-managed CAR and SAR existence references for CBD catalog handoff.",
        """{"type":"object","required":["query"],"properties":{"query":{"type":"string"},"kind":{"type":"string"},"limit":{"type":"integer"}}}"""
      ),
      McpToolDescriptor(
        "sie.getComponentReference",
        "Return one BoK-managed CAR or SAR existence reference for CBD catalog handoff.",
        """{"type":"object","required":["name"],"properties":{"name":{"type":"string"},"version":{"type":"string"},"kind":{"type":"string"}}}"""
      )
    )

  private def _parse_arguments(arguments: Option[String]): Consequence[JsonObject] =
    arguments match {
      case Some(value) =>
        parse(value).fold(
          error => Consequence.failure(error.getMessage),
          json =>
            json.asObject
              .map(Consequence.success)
              .getOrElse(Consequence.failure("arguments must be a JSON object"))
        )
      case None =>
        Consequence.success(JsonObject.empty)
    }

  private def _call_mcp_tool(
    core: ActionCall.Core,
    invocation: ProviderInvocation,
    runtime: SemanticIntegrationRuntime,
    name: String,
    args: JsonObject
  ): Record =
    name match {
      case "sie.query" =>
        _json_string(args, "text") match {
          case Some(text) =>
            _mcp_call_result(name) {
              runtime.query(
                invocation,
                text,
                _json_string(args, "sourceId"),
                _json_int(args, "limit")
              ).flatMap { result =>
                val options = _mcp_options_record(args)
                val knowledge = KnowledgeProjection.query(text, result)(using core.executionContext)
                _materialize_knowledge(core, options, knowledge).map { status =>
                  _mcp_success(name, _query_json(
                    query = text,
                    chunks = result.results,
                    rdfconcepts = result.rdfResults,
                    knowledge = Some(knowledge),
                    knowledgestatus = status,
                    includerdf = _include_rdf(options),
                    includeknowledgeframe = _include_knowledge_frame(options)
                  ).noSpaces)
                }
              }
            }
          case None =>
            _mcp_error(name, "missing text")
        }
      case "sie.explain" =>
        (_json_string(args, "entityType"), _json_string(args, "id")) match {
          case (Some(entitytype), Some(id)) =>
            _mcp_call_result(name) {
              runtime.explain(
                invocation,
                entitytype,
                id,
                _json_int(args, "limit")
              ).flatMap { result =>
                val options = _mcp_options_record(args)
                val query = s"$entitytype $id"
                val knowledge = KnowledgeProjection.explain(query, result)(using core.executionContext)
                _materialize_knowledge(core, options, knowledge).map { status =>
                  _mcp_success(name, _query_json(
                    query = query,
                    chunks = result,
                    rdfconcepts = Vector.empty,
                    knowledge = Some(knowledge),
                    knowledgestatus = status,
                    includerdf = false,
                    includeknowledgeframe = _include_knowledge_frame(options)
                  ).noSpaces)
                }
              }
            }
          case _ =>
            _mcp_error(name, "missing entityType or id")
        }
      case "sie.status" =>
        val status = runtime.status(invocation, _json_string(args, "detail"))
        _mcp_success(name, Json.obj(
          "overall" -> Json.fromString(status.overall),
          "graph" -> Json.fromString(status.graph),
          "vector" -> Json.fromString(status.vector),
          "embedding" -> Json.fromString(status.embedding),
          "detail" -> status.detail.map(Json.fromString).getOrElse(Json.Null),
          "knowledgeSpaceState" -> Json.fromString(core.component.map(_.knowledgeSpace.status.state.label).getOrElse("unavailable")),
          "knowledgeCounts" -> core.component.map(x => _knowledge_counts_json(x.knowledgeSpace.counts)).getOrElse(Json.obj())
        ).noSpaces)
      case "sie.registerSource" =>
        (_json_string(args, "sourceId"), _json_string(args, "content")) match {
          case (Some(sourceid), Some(content)) =>
            val source = SemanticSource(
              sourceId = sourceid,
              title = _json_string(args, "title"),
              uri = _json_string(args, "uri"),
              content = content,
              mediaType = _json_string(args, "mediaType"),
              metadata = _json_string(args, "metadata")
            )
            runtime.registerSource(invocation, source).toOption match {
              case Some(status) =>
                _mcp_success(name, Json.obj(
                  "sourceId" -> Json.fromString(sourceid),
                  "status" -> Json.fromString(status)
                ).noSpaces)
              case None =>
                _mcp_error(name, "source registration failed")
            }
          case _ =>
            _mcp_error(name, "missing sourceId or content")
        }
      case "sie.indexDocument" =>
        _json_string(args, "sourceId") match {
          case Some(sourceid) =>
            runtime.indexDocument(
              invocation,
              sourceid = sourceid,
              documentid = _json_string(args, "documentId"),
              title = _json_string(args, "title"),
              uri = _json_string(args, "uri"),
              content = _json_string(args, "content"),
              chunksize = _json_int(args, "chunkSize"),
              overlap = _json_int(args, "overlap"),
              metadata = _json_string(args, "metadata")
            ).toOption match {
              case Some(result) =>
                _mcp_success(name, Json.obj(
                  "documentId" -> Json.fromString(result.documentId),
                  "chunkCount" -> Json.fromInt(result.chunkCount),
                  "status" -> Json.fromString(result.status)
                ).noSpaces)
              case None =>
                _mcp_error(name, "document indexing failed")
            }
          case None =>
            _mcp_error(name, "missing sourceId")
        }
      case "sie.rebuild" =>
        val result = runtime.rebuild(
          invocation,
          sourceid = _json_string(args, "sourceId"),
          chunksize = _json_int(args, "chunkSize"),
          overlap = _json_int(args, "overlap")
        )
        _mcp_success(name, Json.obj(
          "jobId" -> Json.fromString(result.jobId),
          "status" -> Json.fromString(result.status),
          "processedCount" -> Json.fromInt(result.processedCount)
        ).noSpaces)
      case "sie.ingestBokKnowledgeSource" =>
        _json_string(args, "baseUri") match {
          case Some(baseuri) =>
            _mcp_call_result(name) {
              val record = Record.dataAuto(
                "baseUri" -> baseuri,
                "includeKnowledgeFrame" -> _json_boolean(args, "includeKnowledgeFrame").getOrElse(false),
                "registerKnowledgeSpace" -> _json_boolean(args, "registerKnowledgeSpace").getOrElse(true)
              )
              _ingest_bok_knowledge_source_result(core, record, runtime).map { result =>
                _mcp_success(name, _bok_ingestion_json(result, _include_knowledge_frame(record)).noSpaces)
              }
            }
          case None =>
            _mcp_error(name, "missing baseUri")
        }
      case "sie.searchTerms" =>
        _json_string(args, "query").filter(_.trim.nonEmpty) match {
          case Some(query) =>
            _mcp_call_result(name) {
              _term_catalog.searchTerms(
                runtime,
                query,
                _json_string(args, "category"),
                _json_int(args, "limit").getOrElse(10)
              ).map(result => _mcp_success(name, _term_search_json(result).noSpaces))
            }
          case None =>
            _mcp_error(name, "missing query")
        }
      case "sie.explainTerm" =>
        _json_string(args, "term").filter(_.trim.nonEmpty) match {
          case Some(term) =>
            _mcp_success(name, _term_search_json(_term_catalog.explainTerm(term)).noSpaces)
          case None =>
            _mcp_error(name, "missing term")
        }
      case "sie.searchComponentReferences" =>
        _json_string(args, "query").filter(_.trim.nonEmpty) match {
          case Some(query) =>
            _mcp_call_result(name) {
              _component_catalog.searchComponents(
                runtime,
                query,
                BokComponentSearchFilters(kind = _json_string(args, "kind")),
                _json_int(args, "limit").getOrElse(10)
              ).map(result => _mcp_success(name, _component_reference_search_json(result, query).noSpaces))
            }
          case None =>
            _mcp_error(name, "missing query")
        }
      case "sie.getComponentReference" =>
        _json_string(args, "name").filter(_.trim.nonEmpty) match {
          case Some(componentname) =>
            _mcp_success(
              name,
              _component_reference_lookup_json(
                _component_catalog.getComponent(
                  componentname,
                  _json_string(args, "version"),
                  _json_string(args, "kind")
                )
              ).noSpaces
            )
          case None =>
            _mcp_error(name, "missing name")
        }
      case other =>
        _mcp_error(other, s"unknown MCP tool: $other")
    }

  private def _ingest_bok_knowledge_source(
    core: ActionCall.Core,
    record: Record,
    runtime: SemanticIntegrationRuntime
  ): Consequence[Record] =
    _ingest_bok_knowledge_source_result(core, record, runtime).map { result =>
      _bok_ingestion_response_record(result, _include_knowledge_frame(record))
    }

  private def _textus_scraper(
    core: ActionCall.Core
  )(using ExecutionContext): Consequence[TextusScraperApi] =
    scraperOverride match {
      case Some(scraper) => Consequence.success(scraper)
      case None =>
        core.component match {
          case Some(component: SemanticIntegrationPrimaryComponent) => component.textusScraper()
          case _ => Consequence.serviceUnavailable(
            "TextusScraperApi socket is not available on the Semantic Integration component"
          )
        }
    }

  private def _ingest_bok_knowledge_source_result(
    core: ActionCall.Core,
    record: Record,
    runtime: SemanticIntegrationRuntime
  ): Consequence[BokIngestionResult] = {
    val baseuri = _required_string(record, "baseUri")
    given ExecutionContext = core.executionContext
    for {
      component <- core.component match {
        case Some(x) => Consequence.success(x)
        case None => Consequence.serviceUnavailable("Semantic Integration component is unavailable")
      }
      scraper <- _textus_scraper(core)
      rawread <- BokKnowledgeSourceReader.read(core.executionContext, baseuri)
      read <- BokTermHtmlNormalizer.normalize(rawread, scraper)
      profiles <- read.manifestUri match {
        case Some(_) => BokComponentMetadataReader.read(core.executionContext, baseuri)
        case None => Consequence.success(Vector.empty[BokComponentProfile])
      }
      observedat = core.executionContext.clock.instant()
      termknowledge = BokKnowledgeSourceProjection.materialize(read, observedat = observedat)
      componentknowledge = BokComponentKnowledgeProjection.materialize(profiles, read.sourceRef, read.baseUri, observedat = observedat)
      knowledge = termknowledge.append(componentknowledge)
      _ <- KnowledgeWorkingSet.load(knowledge.snapshot)(using core.executionContext).map(_ => ())
      componentdatasetid = BokComponentProviderProjection.datasetId(read.sourceRef)
      componentpublication <- BokComponentProviderPublisher.replace(runtime, componentdatasetid, profiles, componentknowledge)
      _ = _component_catalog.commitVectorDataset(componentpublication, profiles)
      termdatasetid = BokTermProviderProjection.datasetId(read.sourceRef)
      termpublication <- BokTermProviderPublisher.replace(runtime, termdatasetid, read, termknowledge)
      _ = _term_catalog.commitVectorDataset(termpublication, read, observedat = observedat)
      knowledgestate <- _materialize_knowledge(core, record, knowledge)
    } yield BokIngestionResult(read, profiles, knowledge, componentpublication, termpublication, knowledgestate)
  }

  private final case class BokIngestionResult(
    read: BokKnowledgeSourceReadResult,
    profiles: Vector[BokComponentProfile],
    knowledge: KnowledgeMaterializationResult,
    componentpublication: BokComponentPublicationResult,
    termpublication: BokTermPublicationResult,
    knowledgespacestate: String
  )

  private def _bok_ingestion_response_record(
    result: BokIngestionResult,
    includeknowledgeframe: Boolean
  ): Record =
    Record.dataAuto(
      "knowledgeFrameId" -> result.knowledge.frameId.print,
      "knowledgeSpaceState" -> result.knowledgespacestate,
      "termCount" -> result.read.terms.size,
      "componentCount" -> result.profiles.size,
      "warningCount" -> _bok_warning_count(result),
      "componentDatasetId" -> result.componentpublication.datasetId,
      "componentProviderPublicationState" -> result.componentpublication.providerPublicationState,
      "termDatasetId" -> result.termpublication.datasetId,
      "termProviderPublicationState" -> result.termpublication.providerPublicationState,
      "providerPublicationState" -> result.componentpublication.providerPublicationState,
      "overallProviderPublicationState" -> _provider_publication_state(result),
      "rdfPublicationStatus" -> result.componentpublication.rdf.status,
      "vectorPublicationStatus" -> result.componentpublication.vector.status,
      "rdfPublicationError" -> result.componentpublication.rdf.error,
      "vectorPublicationError" -> result.componentpublication.vector.error,
      "termRdfPublicationStatus" -> result.termpublication.rdf.status,
      "termVectorPublicationStatus" -> result.termpublication.vector.status,
      "termRdfPublicationError" -> result.termpublication.rdf.error,
      "termVectorPublicationError" -> result.termpublication.vector.error,
      "knowledgeCounts" -> _knowledge_counts_record(result.knowledge.counts),
      "knowledgeFrame" -> Option.when(includeknowledgeframe)(_knowledge_frame_json_string(result.knowledge))
    )

  private def _bok_ingestion_json(
    result: BokIngestionResult,
    includeknowledgeframe: Boolean
  ): Json = {
    val base = Vector(
      "knowledgeFrameId" -> Json.fromString(result.knowledge.frameId.print),
      "knowledgeSpaceState" -> Json.fromString(result.knowledgespacestate),
      "termCount" -> Json.fromInt(result.read.terms.size),
      "componentCount" -> Json.fromInt(result.profiles.size),
      "warningCount" -> Json.fromInt(_bok_warning_count(result)),
      "componentDatasetId" -> Json.fromString(result.componentpublication.datasetId),
      "componentProviderPublicationState" -> Json.fromString(result.componentpublication.providerPublicationState),
      "termDatasetId" -> Json.fromString(result.termpublication.datasetId),
      "termProviderPublicationState" -> Json.fromString(result.termpublication.providerPublicationState),
      "providerPublicationState" -> Json.fromString(result.componentpublication.providerPublicationState),
      "overallProviderPublicationState" -> Json.fromString(_provider_publication_state(result)),
      "rdfPublicationStatus" -> Json.fromString(result.componentpublication.rdf.status),
      "vectorPublicationStatus" -> Json.fromString(result.componentpublication.vector.status),
      "rdfPublicationError" -> result.componentpublication.rdf.error.map(Json.fromString).getOrElse(Json.Null),
      "vectorPublicationError" -> result.componentpublication.vector.error.map(Json.fromString).getOrElse(Json.Null),
      "termRdfPublicationStatus" -> Json.fromString(result.termpublication.rdf.status),
      "termVectorPublicationStatus" -> Json.fromString(result.termpublication.vector.status),
      "termRdfPublicationError" -> result.termpublication.rdf.error.map(Json.fromString).getOrElse(Json.Null),
      "termVectorPublicationError" -> result.termpublication.vector.error.map(Json.fromString).getOrElse(Json.Null),
      "knowledgeCounts" -> _knowledge_counts_json(result.knowledge.counts)
    )
    Json.obj((base ++ Option.when(includeknowledgeframe)(
      "knowledgeFrame" -> Json.fromString(_knowledge_frame_json_string(result.knowledge))
    )): _*)
  }

  private def _bok_warning_count(result: BokIngestionResult): Int =
    result.read.warnings.size + result.profiles.map(_.warnings.size).sum

  private def _provider_publication_state(result: BokIngestionResult): String =
    if (result.componentpublication.isComplete && result.termpublication.isComplete)
      "complete"
    else
      "degraded"

  private def _query_json(
    query: String,
    chunks: Vector[SemanticChunk],
    rdfconcepts: Vector[RdfConcept],
    knowledge: Option[KnowledgeMaterializationResult] = None,
    knowledgestatus: String = "",
    includerdf: Boolean = true,
    includeknowledgeframe: Boolean = false
  ): Json = {
    val base = Vector(
      "query" -> Json.fromString(query),
      "results" -> Json.fromValues(chunks.map { chunk =>
        Json.obj(
          "id" -> Json.fromString(chunk.id),
          "documentId" -> Json.fromString(chunk.documentId),
          "sourceId" -> Json.fromString(chunk.sourceId),
          "text" -> Json.fromString(chunk.text),
          "score" -> chunk.score.map(Json.fromDoubleOrNull).getOrElse(Json.Null),
          "metadata" -> chunk.metadata.map(Json.fromString).getOrElse(Json.Null)
        )
      }),
      "rdfResults" -> (if (includerdf) Json.fromValues(rdfconcepts.map { concept =>
        Json.obj(
          "id" -> Json.fromString(concept.id),
          "label" -> Json.fromString(concept.label),
          "description" -> concept.description.map(Json.fromString).getOrElse(Json.Null),
          "entityType" -> concept.entityType.map(Json.fromString).getOrElse(Json.Null),
          "metadata" -> concept.metadata.map(Json.fromString).getOrElse(Json.Null)
        )
      }) else Json.arr())
    )
    val knowledgefields = knowledge.toVector.flatMap { value =>
      Vector(
        "knowledgeFrameId" -> Json.fromString(value.frameId.print),
        "knowledgeSpaceState" -> Json.fromString(knowledgestatus),
        "knowledgeCounts" -> _knowledge_counts_json(value.counts)
      ) ++
        Option.when(includeknowledgeframe)(
          "knowledgeFrame" -> Json.fromString(_knowledge_frame_json_string(value))
        )
    }
    Json.obj((base ++ knowledgefields): _*)
  }

  private def _materialize_knowledge(
    core: ActionCall.Core,
    record: Record,
    knowledge: KnowledgeMaterializationResult
  ): Consequence[String] =
    if (!_register_knowledge_space(record))
      Consequence.success("frame_only")
    else
      core.component match {
        case Some(component) =>
          component.knowledgeSpace.replace(knowledge.snapshot)(using core.executionContext)
            .map(_.state.label)
        case None =>
          Consequence.success("unavailable")
      }

  private def _store_publication_snapshot(
    component: Component,
    record: Record,
    snapshot: Option[KnowledgeWorkingSetSnapshot]
  )(using ExecutionContext): Consequence[String] =
    if (!_register_knowledge_space(record))
      Consequence.success("frame_only")
    else
      snapshot match {
        case Some(value) => component.knowledgeSpace.replace(value).map(_.state.label)
        case None => Consequence.success(component.knowledgeSpace.status.state.label)
      }

  private def _publish_information(
    provider: InformationKnowledgeEngineProvider,
    information: InformationSpace,
    targetInformation: Information
  )(using ExecutionContext): Consequence[InformationPublicationResult] =
    provider.publishInformation(InformationPublicationRequest(targetInformation, target = "textus-sie")).recoverWith { conclusion =>
      information.failInformationPublication(
        targetInformation.id,
        "textus-sie",
        Some(conclusion.show),
        None
      )
      Consequence.Failure(conclusion)
    }

  private def _record_publication_result(
    component: Component,
    record: Record,
    information: InformationSpace,
    targetInformation: Information,
    publication: InformationPublicationResult
  )(using ExecutionContext): Consequence[(String, InformationPublicationStatus)] =
    _store_publication_snapshot(component, record, publication.snapshot) match {
      case Consequence.Success(knowledgestate) =>
        information.publishInformation(
          targetInformation.id,
          "textus-sie",
          publication.status.message,
          publication.status.knowledgeFrameId
        ).map(status => (knowledgestate, status))
      case Consequence.Failure(conclusion) =>
        information.failInformationPublication(
          targetInformation.id,
          "textus-sie",
          Some(s"knowledge-space materialization failed: ${conclusion.show}"),
          publication.status.knowledgeFrameId
        ).flatMap(_ => Consequence.Failure(conclusion))
    }

  private def _paper_record(record: Record): Record =
    Record.dataAuto(
      "title" -> _required_string(record, "title"),
      "authors" -> _optional_string(record, "authors"),
      "publicationIdentity" -> _optional_string(record, "publicationIdentity"),
      "abstract" -> _optional_string(record, "abstract"),
      "keywords" -> _optional_string(record, "keywords")
    )

  private def _resolve_paper_candidate(
    provider: InformationKnowledgeEngineProvider,
    information: InformationSpace,
    sourceInformation: Information,
    options: Record
  )(using ExecutionContext): Consequence[Int] = {
    val resolvevalue = _optional_string(options, "resolveValue").getOrElse("KnowledgeSpace")
    provider.resolveAuthority(InformationAuthorityResolutionRequest(sourceInformation, "paper", resolvevalue, limit = 1)).flatMap { result =>
      result.candidates.headOption match {
        case Some(candidate) =>
          for {
            stored <- information.addResolutionCandidate(
              sourceInformation.id,
              candidate.fieldPath,
              candidate.label,
              candidate.binding,
              candidate.confidence,
              candidate.evidence
            )
            _ <- information.selectResolutionCandidate(sourceInformation.id, stored.candidateKey)
          } yield 1
        case None =>
          Consequence.success(0)
      }
    }
  }

  private def _register_knowledge_space(record: Record): Boolean =
    record.getBoolean("registerKnowledgeSpace")
      .orElse(record.getBoolean("registerKnowledge"))
      .getOrElse(true)

  private def _include_rdf(record: Record): Boolean =
    record.getBoolean("includeRdf").getOrElse(true)

  private def _include_knowledge_frame(record: Record): Boolean =
    record.getBoolean("includeKnowledgeFrame").getOrElse(false)

  private def _rdf_concept_record(concept: RdfConcept): Record =
    Record.dataAuto(
      "id" -> concept.id,
      "label" -> concept.label,
      "description" -> concept.description,
      "entityType" -> concept.entityType,
      "metadata" -> concept.metadata
    )

  private def _knowledge_frame_record(knowledge: KnowledgeMaterializationResult): Record =
    Record.dataAuto(
      "frameId" -> knowledge.frameId.print,
      "frame" -> knowledge.snapshot.frames.headOption.map(KnowledgeRecordCodec.toRecord),
      "nodes" -> knowledge.snapshot.nodes.map(KnowledgeRecordCodec.toRecord),
      "relationships" -> knowledge.snapshot.relationships.map(KnowledgeRecordCodec.toRecord),
      "facts" -> knowledge.snapshot.facts.map(KnowledgeRecordCodec.toRecord),
      "evidence" -> knowledge.snapshot.evidence.map(KnowledgeRecordCodec.toRecord),
      "provenance" -> knowledge.snapshot.provenance.map(KnowledgeRecordCodec.toRecord)
    )

  private def _knowledge_frame_json_string(knowledge: KnowledgeMaterializationResult): String =
    RecordEncoder.json(_knowledge_frame_record(knowledge))

  private def _knowledge_counts_record(counts: org.goldenport.cncf.knowledge.KnowledgeWorkingSetCounts): Record =
    Record.dataAuto(
      "nodeCount" -> counts.nodeCount,
      "relationshipCount" -> counts.relationshipCount,
      "evidenceCount" -> counts.evidenceCount,
      "provenanceCount" -> counts.provenanceCount,
      "externalIdentifierCount" -> counts.externalIdentifierCount,
      "frameCount" -> counts.frameCount,
      "factCount" -> counts.factCount,
      "entityBindingCount" -> counts.entityBindingCount,
      "tagBindingCount" -> counts.tagBindingCount
    )

  private def _knowledge_counts_json(counts: org.goldenport.cncf.knowledge.KnowledgeWorkingSetCounts): Json =
    Json.obj(
      "nodeCount" -> Json.fromInt(counts.nodeCount),
      "relationshipCount" -> Json.fromInt(counts.relationshipCount),
      "evidenceCount" -> Json.fromInt(counts.evidenceCount),
      "provenanceCount" -> Json.fromInt(counts.provenanceCount),
      "externalIdentifierCount" -> Json.fromInt(counts.externalIdentifierCount),
      "frameCount" -> Json.fromInt(counts.frameCount),
      "factCount" -> Json.fromInt(counts.factCount),
      "entityBindingCount" -> Json.fromInt(counts.entityBindingCount),
      "tagBindingCount" -> Json.fromInt(counts.tagBindingCount)
    )

  private def _component_reference_search_json(
    result: BokComponentSearchResult,
    query: String
  ): Json =
    Json.obj(
      "status" -> Json.fromString(result.status),
      "query" -> Json.fromString(query),
      "resultCount" -> Json.fromInt(result.results.size),
      "results" -> Json.fromValues(result.results.map { matched =>
        Json.obj(
          "reference" -> _component_reference_json(matched.profile, Some(matched.datasetId)),
          "matchKind" -> Json.fromString(matched.matchKind),
          "score" -> Json.fromDoubleOrNull(matched.score),
          "rationale" -> Json.fromString(matched.rationale)
        )
      })
    )

  private def _component_reference_lookup_json(result: BokComponentLookupResult): Json =
    Json.obj(
      "status" -> Json.fromString(result.status),
      "reference" -> result.profile
        .map(_component_reference_json(_, result.datasetId))
        .getOrElse(Json.Null)
    )

  private def _component_reference_json(
    profile: BokComponentProfile,
    sourceid: Option[String]
  ): Json =
    Json.obj(
      "sourceId" -> sourceid.map(Json.fromString).getOrElse(Json.Null),
      "catalogId" -> Json.Null,
      "organization" -> profile.organization.map(Json.fromString).getOrElse(Json.Null),
      "name" -> Json.fromString(profile.name),
      "title" -> Json.fromString(profile.title),
      "kind" -> Json.fromString(profile.kind),
      "version" -> profile.latestRelease.orElse(profile.versions.headOption).map(Json.fromString).getOrElse(Json.Null),
      "evidenceUri" -> Json.fromString(profile.references.catalog.toString)
    )

  private def _term_search_json(result: BokTermSearchResult): Json =
    Json.obj(
      "status" -> Json.fromString(result.status),
      "query" -> Json.fromString(result.query),
      "resultCount" -> Json.fromInt(result.results.size),
      "warnings" -> Json.fromValues(result.warnings.map(Json.fromString)),
      "groundingContext" -> _term_grounding_context_json(result),
      "results" -> Json.fromValues(result.results.map(_term_match_json))
    )

  private def _term_grounding_context_json(result: BokTermSearchResult): Json =
    Json.obj(
      "policy" -> Json.fromString(
        "Use curatedStatements as BoK base knowledge. Treat inferredRelationships as retrieval candidates, not curated facts."
      ),
      "curatedStatements" -> Json.fromValues(result.results.flatMap { matched =>
        matched.grounding.curatedStatements.map { statement =>
          _term_statement_json(statement).deepMerge(Json.obj(
            "termId" -> Json.fromString(matched.grounding.id),
            "label" -> Json.fromString(matched.grounding.title)
          ))
        }
      }),
      "inferredRelationships" -> Json.fromValues(result.results.flatMap { matched =>
        matched.grounding.inferredRelationships.map { inference =>
          _term_inference_json(inference).deepMerge(Json.obj(
            "termId" -> Json.fromString(matched.grounding.id),
            "label" -> Json.fromString(matched.grounding.title)
          ))
        }
      })
    )

  private def _term_match_json(result: BokTermMatch): Json =
    Json.obj(
      "datasetId" -> Json.fromString(result.datasetId),
      "matchKind" -> Json.fromString(result.matchKind),
      "score" -> Json.fromDoubleOrNull(result.score),
      "rationale" -> Json.fromString(result.rationale),
      "term" -> _term_grounding_json(result.grounding)
    )

  private def _term_grounding_json(grounding: BokTermGrounding): Json =
    Json.obj(
      "identity" -> Json.obj(
        "id" -> Json.fromString(grounding.id),
        "slug" -> Json.fromString(grounding.slug),
        "title" -> Json.fromString(grounding.title),
        "reading" -> grounding.reading.map(Json.fromString).getOrElse(Json.Null)
      ),
      "category" -> grounding.category.map(Json.fromString).getOrElse(Json.Null),
      "termType" -> Json.fromString(grounding.termType),
      "definition" -> Json.fromString(grounding.definition),
      "summary" -> grounding.summary.map(Json.fromString).getOrElse(Json.Null),
      "aliases" -> Json.fromValues(grounding.aliases.map(Json.fromString)),
      "curatedStatements" -> Json.fromValues(grounding.curatedStatements.map(_term_statement_json)),
      "relationships" -> Json.obj(
        "curated" -> Json.fromValues(grounding.curatedRelationships.map(_term_relationship_json)),
        "inferred" -> Json.fromValues(grounding.inferredRelationships.map(_term_inference_json))
      ),
      "sourceLinks" -> Json.obj(
        "sourcePath" -> Json.fromString(grounding.sourceLinks.sourcePath),
        "publicPath" -> Json.fromString(grounding.sourceLinks.publicPath),
        "sourceUri" -> grounding.sourceLinks.sourceUri.map(Json.fromString).getOrElse(Json.Null),
        "publicUri" -> grounding.sourceLinks.publicUri.map(Json.fromString).getOrElse(Json.Null),
        "termsUri" -> Json.fromString(grounding.sourceLinks.termsUri),
        "manifestUri" -> grounding.sourceLinks.manifestUri.map(Json.fromString).getOrElse(Json.Null)
      ),
      "evidence" -> Json.fromValues(grounding.evidence.map { evidence =>
        Json.obj(
          "kind" -> Json.fromString(evidence.kind),
          "uri" -> Json.fromString(evidence.uri),
          "summary" -> evidence.summary.map(Json.fromString).getOrElse(Json.Null)
        )
      }),
      "provenance" -> Json.obj(
        "sourceKind" -> Json.fromString(grounding.provenance.sourceKind),
        "sourceValue" -> Json.fromString(grounding.provenance.sourceValue),
        "sourceUri" -> grounding.provenance.sourceUri.map(Json.fromString).getOrElse(Json.Null),
        "manifestUri" -> grounding.provenance.manifestUri.map(Json.fromString).getOrElse(Json.Null)
      ),
      "freshness" -> Json.obj(
        "state" -> Json.fromString(grounding.freshness.state),
        "observedAt" -> Json.fromString(grounding.freshness.observedAt),
        "sourceUri" -> Json.fromString(grounding.freshness.sourceUri)
      ),
      "warnings" -> Json.fromValues(grounding.warnings.map(Json.fromString))
    )

  private def _term_statement_json(statement: BokTermStatement): Json =
    Json.obj(
      "kind" -> Json.fromString(statement.kind),
      "predicate" -> Json.fromString(statement.predicate),
      "value" -> Json.fromString(statement.value),
      "source" -> Json.fromString(statement.source)
    )

  private def _term_relationship_json(relationship: BokTermRelationship): Json =
    Json.obj(
      "kind" -> Json.fromString(relationship.kind),
      "relation" -> Json.fromString(relationship.relation),
      "title" -> Json.fromString(relationship.title),
      "target" -> Json.fromString(relationship.target),
      "predicate" -> relationship.predicate.map(Json.fromString).getOrElse(Json.Null),
      "direction" -> relationship.direction.map(Json.fromString).getOrElse(Json.Null)
    )

  private def _term_inference_json(inference: BokTermInference): Json =
    Json.obj(
      "kind" -> Json.fromString(inference.kind),
      "basis" -> Json.fromString(inference.basis),
      "score" -> Json.fromDoubleOrNull(inference.score),
      "rationale" -> Json.fromString(inference.rationale)
    )

  private def _mcp_options_record(args: JsonObject): Record =
    Record.dataAuto(
      "includeRdf" -> _json_boolean(args, "includeRdf").getOrElse(true),
      "includeKnowledgeFrame" -> _json_boolean(args, "includeKnowledgeFrame").getOrElse(false),
      "registerKnowledgeSpace" -> _json_boolean(args, "registerKnowledgeSpace").getOrElse(true)
    )

  private def _mcp_call_result(
    name: String
  )(
    consequence: Consequence[Record]
  ): Record =
    consequence match {
      case Consequence.Success(record) => record
      case Consequence.Failure(conclusion) => _mcp_error(name, conclusion.show)
    }

  private def _mcp_success(name: String, content: String): Record =
    Record.dataAuto(
      "name" -> name,
      "content" -> content,
      "isError" -> "false"
    )

  private def _mcp_error(name: String, message: String): Record =
    Record.dataAuto(
      "name" -> name,
      "content" -> Json.obj("error" -> Json.fromString(message)).noSpaces,
      "isError" -> "true"
    )

  private def _job_result_record(
    executioncontext: ExecutionContext,
    prefix: String,
    status: String,
    processedcount: Int
  ): Record =
    Record.dataAuto(
      "jobId" -> s"$prefix-${executioncontext.clock.instant().toEpochMilli}",
      "status" -> status,
      "processedCount" -> processedcount
    )

  private def _job_result_record(result: org.simplemodeling.textus.semanticintegration.runtime.JobResult): Record =
    Record.dataAuto(
      "jobId" -> result.jobId,
      "status" -> result.status,
      "processedCount" -> result.processedCount
    )

  private def _json_string(args: JsonObject, key: String): Option[String] =
    args(key).flatMap(_.asString).map(_.trim).filter(_.nonEmpty)

  private def _json_int(args: JsonObject, key: String): Option[Int] =
    args(key).flatMap(_.asNumber).flatMap(_.toInt)

  private def _json_boolean(args: JsonObject, key: String): Option[Boolean] =
    args(key).flatMap(_.asBoolean)

  private def _required_string(record: Record, key: String): String =
    _optional_string(record, key).getOrElse("")

  private def _optional_string(record: Record, key: String): Option[String] =
    record.getAny(key)
      .flatMap(_external_string)
      .orElse(record.getString(key))
      .map(_.trim)
      .filter(_.nonEmpty)

  private def _external_string(value: Any): Option[String] =
    value match {
      case null => None
      case value: String => Some(value)
      case value: NominalScalar => Option(value.value).map(_.toString)
      case value: Json => value.asString.orElse(Some(value.noSpaces))
      case value: Option[?] => value.flatMap(_external_string)
      case _ => None
    }

  private def _optional_int(record: Record, key: String): Option[Int] =
    record.getInt(key)

  private def _optional_boolean(record: Record, key: String): Option[Boolean] =
    record.getBoolean(key).orElse(record.getString(key).map(_.trim.toLowerCase).flatMap {
      case "true" | "yes" | "on" | "1" => Some(true)
      case "false" | "no" | "off" | "0" => Some(false)
      case _ => None
    })

  private def _string_vector(record: Record, key: String): Vector[String] =
    record.getStringVector(key).getOrElse(
      _optional_string(record, key).toVector.flatMap { value =>
        value.split("[,\n]").toVector.map(_.trim).filter(_.nonEmpty)
      }
    )

  private def _federation_replacement(
    record: Record
  ): Consequence[FederationDatasetReplacement] =
    for {
      documents <- _record_values(record, "documents").flatMap(
        _traverse_records(_, _federated_document)
      )
      assertions <- _record_values(record, "assertions").flatMap(
        _traverse_records(_, _federated_assertion)
      )
      evidence <- _record_values(record, "evidence").flatMap(
        _traverse_records(_, _federated_evidence)
      )
    } yield FederationDatasetReplacement(
      _required_string(record, "datasetId"),
      _required_string(record, "sourceId"),
      _required_string(record, "generation"),
      documents,
      assertions,
      evidence
    )

  private def _record_values(
    record: Record,
    key: String
  ): Consequence[Vector[Record]] =
    record.getVector(key).getOrElse(Vector.empty).foldLeft(
      Consequence.success(Vector.empty[Record])
    ) { (z, value) =>
      z.flatMap { records =>
        value match {
          case x: Record => Consequence.success(records :+ x)
          case _ => Consequence.stateInvalid(
            s"Federation $key must contain structured records"
          )
        }
      }
    }

  private def _traverse_records[A](
    records: Vector[Record],
    f: Record => Consequence[A]
  ): Consequence[Vector[A]] =
    records.foldLeft(Consequence.success(Vector.empty[A])) { (z, record) =>
      z.flatMap(xs => f(record).map(xs :+ _))
    }

  private def _federated_document(record: Record): Consequence[FederatedDocument] =
    Consequence.success(FederatedDocument(
      _required_string(record, "id"),
      _required_string(record, "sourceId"),
      _optional_string(record, "title"),
      _optional_string(record, "uri"),
      _required_string(record, "content"),
      _optional_string(record, "mediaType"),
      _optional_string(record, "metadata"),
      _string_vector(record, "evidenceIds")
    ))

  private def _federated_assertion(record: Record): Consequence[FederatedAssertion] =
    Consequence.success(FederatedAssertion(
      _required_string(record, "id"),
      _required_string(record, "subject"),
      _required_string(record, "predicate"),
      _required_string(record, "objectValue"),
      _optional_string(record, "objectType"),
      _optional_string(record, "metadata"),
      _string_vector(record, "evidenceIds")
    ))

  private def _federated_evidence(record: Record): Consequence[FederatedEvidence] =
    Consequence.success(FederatedEvidence(
      _required_string(record, "id"),
      _required_string(record, "uri"),
      _optional_string(record, "sourceVersion"),
      _optional_string(record, "observedAt"),
      _optional_string(record, "freshness")
    ))

  private def _federation_response_record(result: FederationDatasetResult): Record =
    Record.dataAuto(
      "datasetId" -> result.datasetId,
      "sourceId" -> result.sourceId,
      "generation" -> result.generation,
      "state" -> result.state,
      "documentCount" -> result.documentCount,
      "assertionCount" -> result.assertionCount,
      "evidenceCount" -> result.evidenceCount,
      "rdfStatus" -> result.rdfStatus,
      "vectorStatus" -> result.vectorStatus,
      "failedProviders" -> result.failedProviders,
      "detail" -> result.detail
    )

  private def _federation_runtime(
    runtime: SemanticIntegrationRuntime
  ): KnowledgeFederationRuntime = this.synchronized {
    _federation_runtimes.getOrElseUpdate(runtime, KnowledgeFederationRuntime(runtime))
  }

  private def _runtime_for_provider_configuration(
    properties: Map[String, String]
  ): SemanticIntegrationRuntime = {
    val runtimeconfig =
      if (properties.isEmpty) _config
      else SemanticRuntimeConfig.load(properties)
    if (_is_in_memory_provider_configuration(runtimeconfig))
      _runtime
    else
      this.synchronized {
        _provider_runtimes.getOrElseUpdate(
          runtimeconfig,
          SemanticIntegrationRuntime.create(runtimeconfig)
        )
      }
  }

  private[semanticintegration] def resolveProviderRuntimeC(
    properties: Map[String, String],
    executioncontext: ExecutionContext,
    subsystem: Option[Subsystem]
  ): Consequence[SemanticIntegrationRuntime] = {
    val runtimeconfigc = Consequence.fromTry(scala.util.Try(
      if (properties.isEmpty) _config
      else SemanticRuntimeConfig.load(properties)
    ))
    runtimeconfigc.flatMap { runtimeconfig =>
      given ExecutionContext = executioncontext
      val managedruntime = SemanticManagedServiceRuntime.create { serviceid =>
        subsystem
          .map(_.serviceContainerRuntimeC(serviceid))
          .getOrElse(ServiceContainerDiagnostics.gatewayUnavailableC(serviceid))
      }
      managedruntime.resolveC(runtimeconfig).map(_cached_provider_runtime)
    }
  }

  private def _cached_provider_runtime(
    runtimeconfig: SemanticRuntimeConfig
  ): SemanticIntegrationRuntime =
    if (_is_in_memory_provider_configuration(runtimeconfig))
      _runtime
    else
      this.synchronized {
        _provider_runtimes.getOrElseUpdate(
          runtimeconfig,
          SemanticIntegrationRuntime.create(runtimeconfig)
        )
      }

  private def _is_in_memory_provider_configuration(
    runtimeconfig: SemanticRuntimeConfig
  ): Boolean =
    _is_in_memory_provider(runtimeconfig.rdfDb) &&
      _is_in_memory_provider(runtimeconfig.vectorDb)

  private def _is_in_memory_provider(value: String): Boolean =
    Set("in-memory", "memory", "in-memory-rdf", "in-memory-vector").contains(
      value.trim.toLowerCase(java.util.Locale.ROOT)
    )

  private def _fetch_text(
    url: String,
    executioncontext: ExecutionContext
  ): Consequence[String] =
    SemanticHttp.get(
      url,
      timeoutseconds = _config.timeoutSeconds,
      executioncontext = Some(executioncontext)
    ).flatMap(_.requireSuccess(url))

  private def _implementation_version: String =
    Option(getClass.getPackage.getImplementationVersion).getOrElse("development")
}
