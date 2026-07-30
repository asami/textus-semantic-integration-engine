import org.goldenport.cozy.CozyPlugin.autoImport._
import sbt.Keys.*

lazy val root = project
  .in(file("."))
  .enablePlugins(org.goldenport.cozy.CozyPlugin)
  .settings(
    organization := SemanticIntegrationProjectYamlBuild.requiredValue(cozyProjectMetadata.value, "project.organization"),
    name := SemanticIntegrationProjectYamlBuild.requiredValue(cozyProjectMetadata.value, "project.name"),
    version := SemanticIntegrationProjectYamlBuild.requiredValue(cozyProjectMetadata.value, "project.component.version"),
    scalaVersion := SemanticIntegrationProjectYamlBuild.requiredValue(cozyProjectMetadata.value, "build.scalaVersion"),
    useCoursier := false,

    resolvers += "SimpleModeling Maven Repository" at "https://www.simplemodeling.org/repository/maven",
    libraryDependencies ++= SemanticIntegrationProjectYamlBuild.dependencies(cozyProjectMetadata.value),

    cozyGeneratorBackend := "cozy",
    cozyCarDependencies += CarDependency("textus-scraper", "0.1.1-SNAPSHOT"),
    cozyDelegateProjectDir := None,
    cozyDelegateCommand := Seq(
      "cozy",
      "--runtime",
      SemanticIntegrationProjectYamlBuild.requiredValue(cozyProjectMetadata.value, "build.cozyVersion")
    ),
    cozyGenerationVersionOverrides += "generation.versions.cncf" -> SemanticIntegrationProjectYamlBuild.dependencyVersion(
      cozyProjectMetadata.value,
      "org.goldenport",
      "goldenport-cncf"
    ),
    cozyManifestMetadata ++=
      cozyProjectMetadata.value.mapUnder("packaging.car.manifest_metadata") ++
        Map("component" -> SemanticIntegrationProjectYamlBuild.requiredValue(cozyProjectMetadata.value, "project.component.name"))
  )
