import org.goldenport.cozy.CozyPlugin.autoImport._
import sbt.Keys.*

val scala3Version = "3.3.7"
def sampleVersion(envname: String, filename: String, fallback: String): String =
  sys.env.get(envname)
    .orElse {
      sys.env.get("CNCF_SAMPLES_ROOT").flatMap { root =>
        val versionfile = file(root) / "versions" / filename
        if (versionfile.isFile)
          Some(IO.read(versionfile).trim).filter(_.nonEmpty)
        else
          None
      }
    }
    .getOrElse(fallback)

val cncfversion = sampleVersion("CNCF_VERSION", "cncf-version.conf", "0.4.13-SNAPSHOT")

lazy val cozyBundleFactoryClassName = settingKey[Option[String]]("Optional Component.BundleFactory implementation class for ServiceLoader discovery.")

lazy val root = project
  .in(file("."))
  .enablePlugins(org.goldenport.cozy.CozyPlugin)
  .settings(
    organization := "org.textus",
    name := "textus-semantic-integration-engine",
    version := "0.1.2-SNAPSHOT",

    scalaVersion := scala3Version,
    useCoursier := false,

    resolvers += "SimpleModeling Maven Repository" at "https://www.simplemodeling.org/repository/maven",

    libraryDependencies ++= Seq(
      "org.goldenport" %% "goldenport-cncf" % cncfversion,
      "org.scalatest" %% "scalatest" % "3.2.10" % "test"
    ),

    cozyGeneratorBackend := "cozy",
    cozyDelegateProjectDir := None,
    cozyDelegateCommand := Seq("cozy"),
    cozyCncfVersion := cncfversion,
    cozyManifestMetadata ++= Map(
      "component" -> "textus-semantic-integration-engine",
      "boundedContext" -> "knowledge",
      "domain" -> "semantic-integration"
    ),

    Compile / sourceGenerators += Def.task {
      val out = (Compile / sourceManaged).value / "org" / "simplemodeling" / "textus" / "semanticintegration" / "meta" / "BuildVersion.scala"
      val content =
        "package org.simplemodeling.textus.semanticintegration.meta\n\nobject BuildVersion {\n" +
          "  val name: String = \"" + name.value + "\"\n" +
          "  val version: String = \"" + version.value + "\"\n" +
          "  val scalaVersion: String = \"" + scalaVersion.value + "\"\n" +
          "}\n"
      IO.createDirectory(out.getParentFile)
      IO.write(out, content)
      Seq(out)
    }.taskValue,

    cozyBundleFactoryClassName := {
      val source = baseDirectory.value / "src" / "main" / "scala" / "org" / "simplemodeling" / "textus" / "semanticintegration" / "impl" / "ComponentFactory.scala"
      if (source.isFile) Some("org.simplemodeling.textus.semanticintegration.impl.ComponentFactory") else None
    },

    Compile / resourceGenerators += Def.task {
      cozyBundleFactoryClassName.value.map { classname =>
        val out = (Compile / resourceManaged).value / "META-INF" / "services" / "org.goldenport.cncf.component.Component$BundleFactory"
        IO.createDirectory(out.getParentFile)
        IO.write(out, classname + "\n")
        out
      }.toSeq
    }.taskValue
  )
