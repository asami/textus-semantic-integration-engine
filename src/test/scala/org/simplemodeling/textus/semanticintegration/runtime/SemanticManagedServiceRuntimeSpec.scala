package org.simplemodeling.textus.semanticintegration.runtime

import org.goldenport.Consequence
import org.goldenport.cncf.servicecontainer.{
  ServiceContainerCleanupOutcome,
  ServiceContainerCleanupPolicy,
  ServiceContainerDefinition,
  ServiceContainerEndpoint,
  ServiceContainerId,
  ServiceContainerRegistryKey,
  ServiceContainerPersistence,
  ServiceContainerReadinessProbe,
  ServiceContainerResolution,
  ServiceContainerReusePolicy,
  ServiceContainerRuntime
}
import org.scalacheck.{Gen, Prop, Test}
import org.scalatest.GivenWhenThen
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/*
 * @since   Jul. 20, 2026
 * @version Jul. 20, 2026
 * @author  ASAMI, Tomoharu
 */
final class SemanticManagedServiceRuntimeSpec
  extends AnyWordSpec
  with Matchers
  with GivenWhenThen {
  "SIE managed provider service resolution" should {
    "leave external endpoints untouched without requesting a lifecycle runtime" in {
      Given("external provider ownership and explicit deployment endpoints")
      var runtimerequests = 0
      val resolver = SemanticManagedServiceRuntime.create { _ =>
        runtimerequests += 1
        Consequence.failure("lifecycle runtime must not be requested")
      }
      val config = SemanticRuntimeConfig(
        rdfDb = "fuseki",
        vectorDb = "chroma",
        fusekiEndpoint = "http://fuseki.example:3030",
        chromaEndpoint = "http://vector.example:8081"
      )

      When("the provider configuration is resolved")
      val result = resolver.resolveC(config)

      Then("the configured endpoints remain authoritative and lifecycle is untouched")
      result.toOption shouldBe Some(config)
      runtimerequests shouldBe 0
    }

    "resolve both managed providers through typed component-owned definitions" in {
      Given("managed Fuseki and vector provider declarations")
      val runtime = new RecordingRuntime(Map(
        "textus-sie-fuseki" -> "http://127.0.0.1:19030",
        "textus-sie-vector" -> "http://127.0.0.1:18081"
      ))
      val resolver = SemanticManagedServiceRuntime.create(_ => Consequence.success(runtime))
      val config = _managed_config()

      When("the combined provider configuration is resolved")
      val result = resolver.resolveC(config)

      Then("both resolved endpoints replace only endpoint fields")
      result.toOption.map(_.fusekiEndpoint) shouldBe Some("http://127.0.0.1:19030")
      result.toOption.map(_.chromaEndpoint) shouldBe Some("http://127.0.0.1:18081")
      result.toOption.map(_.fusekiDataset) shouldBe Some(config.fusekiDataset)
      result.toOption.map(_.chromaCollection) shouldBe Some(config.chromaCollection)

      And("the runtime receives the provider-owned lifecycle contract")
      runtime.definitions.map(_.serviceId.print) shouldBe Vector(
        "textus-sie-fuseki",
        "textus-sie-vector"
      )
      val definitions = runtime.definitions.collect {
        case x: ServiceContainerDefinition.RuntimeOwned => x
      }
      definitions.map(_.owner.print).distinct shouldBe Vector(
        "component-runtime:textus-semantic-integration-engine"
      )
      definitions.map(_.cleanupPolicy).distinct shouldBe Vector(ServiceContainerCleanupPolicy.Stop)
      definitions.map(_.reusePolicy).distinct shouldBe Vector(ServiceContainerReusePolicy.CreateOrReuse)
      definitions.map(_.image.print) shouldBe Vector(
        "stain/jena-fuseki:4.8.0",
        "textus/sie-embedding:0.2.0"
      )
      definitions.flatMap(_.ports.map(x => x.name.print -> x.containerPort)) shouldBe Vector(
        "fuseki-api" -> 3030,
        "vector-api" -> 8081
      )
      definitions.map(_.readiness.probe).collect {
        case x: ServiceContainerReadinessProbe.Http => x.path
      } shouldBe Vector("/$/ping", "/api/v1/heartbeat")
      definitions.map(_.persistence).collect {
        case x: ServiceContainerPersistence.NamedVolumes =>
          x.volumes.map(volume => volume.name.print -> volume.target.print)
      } shouldBe Vector(
        Vector("textus-sie-fuseki" -> "/fuseki/databases"),
        Vector("textus-sie-vector" -> "/data")
      )
    }

    "preserve deterministic managed resolution across repeated requests" in {
      Given("one convergent lifecycle runtime")
      val runtime = new RecordingRuntime(Map(
        "textus-sie-fuseki" -> "http://127.0.0.1:19030",
        "textus-sie-vector" -> "http://127.0.0.1:18081"
      ))
      val resolver = SemanticManagedServiceRuntime.create(_ => Consequence.success(runtime))

      When("the same provider definition is resolved repeatedly")
      val result = resolver.resolveC(_managed_config()).flatMap { first =>
        resolver.resolveC(_managed_config()).map(second => first -> second)
      }

      Then("the effective provider configuration remains identical")
      result.toOption should not be empty
      result.toOption.map { case (first, second) => first shouldBe second }
      runtime.definitions.size shouldBe 4
    }

    "return a structured failure before provider use when lifecycle is unavailable" in {
      Given("managed ownership without an installed lifecycle runtime")
      val resolver = SemanticManagedServiceRuntime.create { _ =>
        Consequence.serviceUnavailable("service-container runtime is unavailable")
      }

      When("the provider configuration is resolved")
      val result = resolver.resolveC(_managed_config())

      Then("resolution fails without producing a provider configuration")
      result.isFaillure shouldBe true
      result.toOption shouldBe None
    }

    "reject invalid managed service settings before requesting lifecycle" in {
      Given("invalid mode, missing image, and non-positive timeout settings")
      var runtimerequests = 0
      val resolver = SemanticManagedServiceRuntime.create { _ =>
        runtimerequests += 1
        Consequence.failure("lifecycle runtime must not be requested")
      }

      When("each invalid provider declaration is resolved")
      val invalidmode = resolver.resolveC(_managed_config().copy(fusekiServiceMode = "automatic"))
      val missingimage = resolver.resolveC(_managed_config().copy(fusekiServiceImage = None))
      val invalidtimeout = resolver.resolveC(
        _managed_config().copy(fusekiServiceStartupTimeoutSeconds = 0L)
      )

      Then("each declaration fails before lifecycle or provider construction")
      invalidmode.toOption shouldBe None
      missingimage.toOption shouldBe None
      invalidtimeout.toOption shouldBe None
      runtimerequests shouldBe 0
    }

    "preserve non-endpoint provider policy for every positive startup timeout" in {
      Given("generated positive startup timeout values")
      val runtime = new RecordingRuntime(Map(
        "textus-sie-fuseki" -> "http://127.0.0.1:19030",
        "textus-sie-vector" -> "http://127.0.0.1:18081"
      ))
      val resolver = SemanticManagedServiceRuntime.create(_ => Consequence.success(runtime))
      val property = Prop.forAll(Gen.chooseNum(1L, 3600L)) { timeout =>
        val config = _managed_config().copy(
          fusekiServiceStartupTimeoutSeconds = timeout,
          chromaServiceStartupTimeoutSeconds = timeout
        )
        resolver.resolveC(config).toOption.exists { resolved =>
          resolved.fusekiDataset == config.fusekiDataset &&
            resolved.chromaCollection == config.chromaCollection &&
            resolved.embeddingModel == config.embeddingModel
        }
      }

      When("the managed definition is resolved across the generated range")
      val result = Test.check(Test.Parameters.default.withMinSuccessfulTests(40), property)

      Then("all unrelated semantic provider policy remains unchanged")
      result.passed shouldBe true
    }
  }

  private def _managed_config(): SemanticRuntimeConfig =
    SemanticRuntimeConfig(
      rdfDb = "fuseki",
      vectorDb = "chroma",
      fusekiDataset = "knowledge",
      chromaCollection = "knowledge-vector",
      fusekiServiceMode = "managed",
      fusekiServiceImage = Some("stain/jena-fuseki:4.8.0"),
      chromaServiceMode = "managed",
      chromaServiceImage = Some("textus/sie-embedding:0.2.0")
    )

  private final class RecordingRuntime(
    endpoints: Map[String, String]
  ) extends ServiceContainerRuntime {
    private var _definitions = Vector.empty[ServiceContainerDefinition]

    def definitions: Vector[ServiceContainerDefinition] = _definitions

    def resolveC(
      definition: ServiceContainerDefinition
    ): Consequence[ServiceContainerResolution] = {
      _definitions = _definitions :+ definition
      for {
        endpointtext <- Consequence.fromOption(
          endpoints.get(definition.serviceId.print),
          s"missing endpoint for ${definition.serviceId.print}"
        )
        endpoint <- ServiceContainerEndpoint.parseC(endpointtext)
      } yield ServiceContainerResolution.External(definition.serviceId, endpoint)
    }

    def stopC(
      key: ServiceContainerRegistryKey
    ): Consequence[ServiceContainerCleanupOutcome] =
      Consequence.failure("stop is not used by this specification")

    def restartC(
      key: ServiceContainerRegistryKey
    ): Consequence[ServiceContainerResolution.RuntimeOwned] =
      Consequence.failure("restart is not used by this specification")

    def removeC(
      key: ServiceContainerRegistryKey
    ): Consequence[ServiceContainerCleanupOutcome] =
      Consequence.failure("remove is not used by this specification")

    def shutdownC(): Consequence[Vector[ServiceContainerCleanupOutcome]] =
      Consequence.success(Vector.empty)
  }
}
