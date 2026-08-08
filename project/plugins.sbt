ThisBuild / externalResolvers := Seq(
  Resolver.defaultLocal,
  "SimpleModeling Maven Repository" at "https://www.simplemodeling.org/repository/maven",
  Resolver.mavenCentral,
  Resolver.sbtPluginRepo("releases")
)

addSbtPlugin("org.goldenport" % "sbt-cozy" % "0.1.20-SNAPSHOT")
