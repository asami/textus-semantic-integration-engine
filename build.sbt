import org.goldenport.cozy.CozyPlugin.autoImport._
import sbt.Keys.*

val cncfVersion = settingKey[String]("CNCF runtime version declared by project.yaml.")

lazy val root = project
  .in(file("."))
  .enablePlugins(org.goldenport.cozy.CozyPlugin)
  .settings(
    organization := "org.textus",
    name := "textus-semantic-integration-engine",
    version := cozyProjectMetadata.value
      .value("project.component.version")
      .getOrElse(sys.error("project.component.version is required in project.yaml")),

    scalaVersion := "3.3.7",
    useCoursier := false,

    resolvers += "SimpleModeling Maven Repository" at "https://www.simplemodeling.org/repository/maven",

    cncfVersion := cozyProjectMetadata.value
      .value("packaging.car.runtime.cncf.minimum")
      .getOrElse(sys.error("packaging.car.runtime.cncf.minimum is required in project.yaml")),
    libraryDependencies ++= Seq(
      "org.goldenport" %% "goldenport-cncf" % cncfVersion.value,
      "org.scalatest" %% "scalatest" % "3.2.10" % Test
    ),

    cozyGeneratorBackend := "cozy",
    cozyDelegateProjectDir := None,
    cozyDelegateCommand := Seq("cozy"),
    cozyManifestMetadata ++= Map(
      "component" -> "textus-semantic-integration-engine",
      "boundedContext" -> "knowledge",
      "domain" -> "semantic-integration"
    ),

    publish := {
      val _ = cozyPublishCar.value
      ()
    },
    publishLocal := {
      val _ = cozyPublishLocalCar.value
      ()
    }
  )
