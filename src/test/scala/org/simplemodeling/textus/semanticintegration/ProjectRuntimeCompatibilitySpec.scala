package org.simplemodeling.textus.semanticintegration

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Paths

import org.scalatest.GivenWhenThen
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/*
 * @since   Jul. 16, 2026
 * @version Jul. 16, 2026
 * @author  ASAMI, Tomoharu
 */
final class ProjectRuntimeCompatibilitySpec
    extends AnyWordSpec
    with GivenWhenThen
    with Matchers {
  "Project runtime compatibility" should {
    "separate development toolchain, CNCF runtime, and component-local dependencies" in {
      Given("the canonical project metadata")
      val projectpath = Paths.get("project.yaml")
      val projectyaml = Files.readString(projectpath, StandardCharsets.UTF_8)

      When("the current development and runtime declarations are evaluated")

      Then("the development coordinate and toolchain remain explicit")
      projectyaml should include("version: \"0.2.0-SNAPSHOT\"")
      projectyaml should include("scalaVersion: \"3.3.8\"")
      projectyaml should include("cozyVersion: \"0.3.0-SNAPSHOT\"")
      projectyaml should include("org.goldenport::goldenport-cncf:0.5.1-SNAPSHOT")

      And("the declared CNCF runtime range remains distinct from the compile selection")
      projectyaml should include("minimum: \"0.5.1-SNAPSHOT\"")
      projectyaml should include("- \"0.5.1-SNAPSHOT\"")

      And("only jsoup is a component-local runtime dependency")
      val localdependencies = projectyaml
        .split("    dependencies:\\n      local:\\n", 2)
        .lift(1)
        .toVector
        .flatMap(_.linesIterator.collect {
          case line if line.startsWith("        - ") => line.trim.stripPrefix("- ").stripPrefix("\"").stripSuffix("\"")
        })
      localdependencies shouldBe Vector("org.jsoup:jsoup:1.18.1")
      projectyaml should include("abi:\n      dependencies: []")
      projectyaml should include("test:\n      - \"org.scalatest::scalatest:3.2.10\"")
    }
  }
}
