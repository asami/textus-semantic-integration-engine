ThisBuild / externalResolvers := Seq(
  Resolver.defaultLocal,
  "SimpleModeling Maven Repository" at "https://www.simplemodeling.org/repository/maven",
  Resolver.mavenCentral,
  Resolver.sbtPluginRepo("releases")
)

addSbtPlugin("org.goldenport" % "sbt-cozy" % "1.0.0")
