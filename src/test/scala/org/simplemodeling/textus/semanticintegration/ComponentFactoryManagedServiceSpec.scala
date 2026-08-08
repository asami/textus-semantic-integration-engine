package org.simplemodeling.textus.semanticintegration

import org.goldenport.Consequence
import org.goldenport.cncf.component.{ComponentCreate, ComponentOrigin}
import org.goldenport.cncf.context.ExecutionContext
import org.goldenport.cncf.servicecontainer.{
  ServiceContainerCleanupOutcome,
  ServiceContainerDefinition,
  ServiceContainerEndpoint,
  ServiceContainerRegistryKey,
  ServiceContainerResolution,
  ServiceContainerRuntime
}
import org.goldenport.cncf.subsystem.DefaultSubsystemFactory
import org.goldenport.cncf.testutil.RuntimeBindingAdmissionFixture
import org.scalatest.GivenWhenThen
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/*
 * @since   Jul. 20, 2026
 *  version Jul. 20, 2026
 * @version Aug.  8, 2026
 * @author  ASAMI, Tomoharu
 */
final class ComponentFactoryManagedServiceSpec
  extends AnyWordSpec
  with Matchers
  with GivenWhenThen {
  "The SIE provider ActionCall runtime boundary" should {
    "resolve managed provider endpoints through the component Subsystem runtime" in {
      Given("a component factory bound to a Subsystem with a recording lifecycle runtime")
      val subsystem = DefaultSubsystemFactory.default(Some("server"))
      val runtime = new RecordingRuntime()
      RuntimeBindingAdmissionFixture.withServiceContainerRuntime(subsystem, runtime) shouldBe subsystem
      val factory = new impl.ComponentFactory()
      factory.create(ComponentCreate(
        subsystem,
        ComponentOrigin.Repository("managed-service-provider-spec")
      ))
      val execution = ExecutionContext.create()
      val properties = Map(
        "textus.sie.rdf-db" -> "fuseki",
        "textus.sie.vector-db" -> "chroma",
        "textus.sie.fuseki.service.mode" -> "managed",
        "textus.sie.fuseki.service.image" -> "stain/jena-fuseki:4.8.0",
        "textus.sie.chroma.service.mode" -> "managed",
        "textus.sie.chroma.service.image" -> "textus/sie-embedding:0.2.0"
      )

      When("the same provider runtime boundary used by ActionCalls is resolved")
      val result = factory.resolveProviderRuntimeC(properties, execution, Some(subsystem))
      val repeated = factory.resolveProviderRuntimeC(properties, execution, Some(subsystem))

      Then("provider construction succeeds only after both managed definitions resolve")
      result.toOption should not be empty
      repeated.toOption should not be empty
      (result.toOption.get eq repeated.toOption.get) shouldBe true
      runtime.definitions.map(_.serviceId.print) shouldBe Vector(
        "textus-sie-fuseki",
        "textus-sie-vector",
        "textus-sie-fuseki",
        "textus-sie-vector"
      )
    }
  }

  private final class RecordingRuntime extends ServiceContainerRuntime {
    private var _definitions = Vector.empty[ServiceContainerDefinition]

    def definitions: Vector[ServiceContainerDefinition] = _definitions

    def resolveC(
      definition: ServiceContainerDefinition
    ): Consequence[ServiceContainerResolution] = {
      _definitions = _definitions :+ definition
      val endpointtext = definition.serviceId.print match {
        case "textus-sie-fuseki" => "http://127.0.0.1:19030"
        case "textus-sie-vector" => "http://127.0.0.1:18081"
        case _ => "invalid"
      }
      ServiceContainerEndpoint.parseC(endpointtext).map { endpoint =>
        ServiceContainerResolution.External(definition.serviceId, endpoint)
      }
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
