import org.goldenport.cozy.CozyPlugin.autoImport._
import org.goldenport.cozy.CozyProjectIdentityEvidence
import sbt.Keys.*

lazy val projectIdentityEvidence = settingKey[CozyProjectIdentityEvidence]("Admitted project.yaml component identity evidence")

lazy val root = project
  .in(file("."))
  .enablePlugins(org.goldenport.cozy.CozyPlugin)
  .settings(
    projectIdentityEvidence := SemanticIntegrationProjectYamlBuild.admitted(
      cozyProjectMetadata.value,
      scalaBinaryVersion.value
    ),
    organization := SemanticIntegrationProjectYamlBuild.organization(projectIdentityEvidence.value),
    moduleName := SemanticIntegrationProjectYamlBuild.moduleName(projectIdentityEvidence.value),
    name := moduleName.value,
    version := SemanticIntegrationProjectYamlBuild.version(projectIdentityEvidence.value),
    scalaVersion := SemanticIntegrationProjectYamlBuild.requiredValue(cozyProjectMetadata.value, "build.scalaVersion"),
    useCoursier := false,
    (Test / test / testOptions) += Tests.Argument(TestFrameworks.ScalaTest, "-l", "org.scalatest.tags.Slow"),

    resolvers += "SimpleModeling Maven Repository" at "https://www.simplemodeling.org/repository/maven",
    libraryDependencies ++= SemanticIntegrationProjectYamlBuild.dependencies(cozyProjectMetadata.value),

    cozyGeneratorBackend := "cozy",
    cozyTargetDir := (Compile / sourceManaged).value / "scala",
    cozyCarDependencies += CarDependency(
      "org.simplemodeling.textus",
      "Scraper",
      "0.1.1-SNAPSHOT"
    ),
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
    cozyCarName := SemanticIntegrationProjectYamlBuild.carBaseName(projectIdentityEvidence.value),
    cozyManifestMetadata ++=
      cozyProjectMetadata.value.mapUnder("packaging.car.manifest_metadata") ++
        SemanticIntegrationProjectYamlBuild.manifestMetadata(projectIdentityEvidence.value)
  )
