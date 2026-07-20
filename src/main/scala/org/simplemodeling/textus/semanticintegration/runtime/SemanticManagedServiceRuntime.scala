package org.simplemodeling.textus.semanticintegration.runtime

import org.goldenport.Consequence
import org.goldenport.cncf.servicecontainer.{
  ServiceContainerCleanupPolicy,
  ServiceContainerDefinition,
  ServiceContainerId,
  ServiceContainerImage,
  ServiceContainerOwner,
  ServiceContainerOwnerId,
  ServiceContainerOwnerKind,
  ServiceContainerPersistence,
  ServiceContainerPort,
  ServiceContainerPortName,
  ServiceContainerReadinessPolicy,
  ServiceContainerReadinessProbe,
  ServiceContainerReusePolicy,
  ServiceContainerRuntime,
  ServiceContainerMountPath,
  ServiceContainerVolume,
  ServiceContainerVolumeName
}

/*
 * @since   Jul. 20, 2026
 * @version Jul. 20, 2026
 * @author  ASAMI, Tomoharu
 */
private[semanticintegration] final class SemanticManagedServiceRuntime private (
  runtimeresolver: ServiceContainerId => Consequence[ServiceContainerRuntime]
) {
  import SemanticManagedServiceRuntime.*

  def resolveC(
    config: SemanticRuntimeConfig
  ): Consequence[SemanticRuntimeConfig] =
    for {
      _ <- _validate_mode_c("textus.sie.fuseki.service.mode", config.fusekiServiceMode)
      _ <- _validate_mode_c("textus.sie.chroma.service.mode", config.chromaServiceMode)
      _ <- _timeout_millis_c(
        config.fusekiServiceStartupTimeoutSeconds,
        "textus.sie.fuseki.service"
      )
      _ <- _timeout_millis_c(
        config.chromaServiceStartupTimeoutSeconds,
        "textus.sie.chroma.service"
      )
      fusekiendpoint <- _resolve_fuseki_c(config)
      chromaendpoint <- _resolve_chroma_c(config)
    } yield config.copy(
      fusekiEndpoint = fusekiendpoint.getOrElse(config.fusekiEndpoint),
      chromaEndpoint = chromaendpoint.getOrElse(config.chromaEndpoint)
    )

  private def _resolve_fuseki_c(
    config: SemanticRuntimeConfig
  ): Consequence[Option[String]] =
    if (_is_provider(config.rdfDb, "fuseki") && _is_managed(config.fusekiServiceMode))
      _resolve_service_c(
        FUSEKI_SERVICE_ID,
        config.fusekiServiceImage,
        config.fusekiServiceVolumeName,
        "/fuseki/databases",
        FUSEKI_PORT_NAME,
        3030,
        "/$/ping",
        config.fusekiServiceStartupTimeoutSeconds,
        "textus.sie.fuseki.service"
      ).map(x => Some(x))
    else
      Consequence.success(None)

  private def _resolve_chroma_c(
    config: SemanticRuntimeConfig
  ): Consequence[Option[String]] =
    if (_is_provider(config.vectorDb, "chroma") && _is_managed(config.chromaServiceMode))
      _resolve_service_c(
        VECTOR_SERVICE_ID,
        config.chromaServiceImage,
        config.chromaServiceVolumeName,
        "/data",
        VECTOR_PORT_NAME,
        8081,
        "/api/v1/heartbeat",
        config.chromaServiceStartupTimeoutSeconds,
        "textus.sie.chroma.service"
      ).map(x => Some(x))
    else
      Consequence.success(None)

  private def _resolve_service_c(
    serviceidtext: String,
    image: Option[String],
    volumenametext: String,
    volumetargettext: String,
    portnametext: String,
    containerport: Int,
    readinesspath: String,
    timeoutseconds: Long,
    policy: String
  ): Consequence[String] =
    for {
      serviceid <- ServiceContainerId.parseC(serviceidtext)
      imagevalue <- image
        .map(Consequence.success)
        .getOrElse(Consequence.argumentMissing(s"$policy.image"))
      serviceimage <- ServiceContainerImage.parseC(imagevalue)
      ownerid <- ServiceContainerOwnerId.parseC(OWNER_ID)
      portname <- ServiceContainerPortName.parseC(portnametext)
      port <- ServiceContainerPort.createC(portname, containerport)
      probe <- ServiceContainerReadinessProbe.httpC(portname, readinesspath)
      timeoutmillis <- _timeout_millis_c(timeoutseconds, policy)
      readiness <- ServiceContainerReadinessPolicy.createC(probe, timeoutmillis, 1000L)
      volumename <- ServiceContainerVolumeName.parseC(volumenametext)
      volumetarget <- ServiceContainerMountPath.parseC(volumetargettext)
      volume <- ServiceContainerVolume.createC(volumename, volumetarget)
      persistence <- ServiceContainerPersistence.namedVolumesC(Vector(volume))
      definition <- ServiceContainerDefinition.runtimeOwnedC(
        serviceid,
        ServiceContainerOwner(ServiceContainerOwnerKind.ComponentRuntime, ownerid),
        serviceimage,
        Vector(port),
        readiness,
        persistence,
        ServiceContainerReusePolicy.CreateOrReuse,
        ServiceContainerCleanupPolicy.Stop
      )
      runtime <- runtimeresolver(serviceid)
      resolution <- runtime.resolveC(definition)
    } yield resolution.endpoint.print

  private def _timeout_millis_c(
    timeoutseconds: Long,
    policy: String
  ): Consequence[Long] =
    if (timeoutseconds <= 0L || timeoutseconds > Long.MaxValue / 1000L)
      Consequence.argumentPolicyViolation(
        "startupTimeoutSeconds",
        policy,
        "positive integral seconds representable as milliseconds",
        timeoutseconds
      )
    else
      Consequence.success(timeoutseconds * 1000L)

  private def _validate_mode_c(
    parameter: String,
    value: String
  ): Consequence[Unit] =
    _normalize(value) match {
      case "external" | "managed" => Consequence.success(())
      case _ => Consequence.argumentInvalid(parameter, "external or managed", value)
    }

  private def _is_managed(value: String): Boolean =
    _normalize(value) == "managed"

  private def _is_provider(value: String, expected: String): Boolean =
    _normalize(value) == expected

  private def _normalize(value: String): String =
    Option(value).map(_.trim.toLowerCase(java.util.Locale.ROOT)).getOrElse("")
}

private[semanticintegration] object SemanticManagedServiceRuntime {
  private val OWNER_ID = "textus-semantic-integration-engine"
  private val FUSEKI_SERVICE_ID = "textus-sie-fuseki"
  private val VECTOR_SERVICE_ID = "textus-sie-vector"
  private val FUSEKI_PORT_NAME = "fuseki-api"
  private val VECTOR_PORT_NAME = "vector-api"

  private[semanticintegration] def create(
    runtimeresolver: ServiceContainerId => Consequence[ServiceContainerRuntime]
  ): SemanticManagedServiceRuntime =
    new SemanticManagedServiceRuntime(runtimeresolver)
}
