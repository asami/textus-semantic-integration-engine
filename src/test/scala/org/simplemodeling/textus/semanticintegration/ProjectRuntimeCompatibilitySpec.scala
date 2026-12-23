package org.simplemodeling.textus.semanticintegration

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Paths

import org.scalatest.GivenWhenThen
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/*
 * @since   Jul. 16, 2026
 *  version Jul. 30, 2026
 * @version Sep.  1, 2026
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
      val buildsbt = Files.readString(Paths.get("build.sbt"), StandardCharsets.UTF_8)

      When("the current development and runtime declarations are evaluated")
      val canonicalscraperdependency = """CarDependency(
      "org.simplemodeling.textus",
      "Scraper",
      "0.1.1-SNAPSHOT"
    )"""
      val scraperdependencyiscanonical = buildsbt.contains(canonicalscraperdependency)

      Then("the development coordinate and toolchain remain explicit")
      projectyaml should include("version: \"0.2.0-SNAPSHOT\"")
      projectyaml should include("scalaVersion: \"3.3.8\"")
      projectyaml should include("cozyVersion: \"0.3.3-SNAPSHOT\"")
      val compileCoordinate = """(?m)^      - "org\.goldenport::goldenport-cncf:([^"]+)"$""".r
      val compileVersion = compileCoordinate.findFirstMatchIn(projectyaml).map(_.group(1))
        .getOrElse(fail("Missing CNCF compile dependency"))

      And("the declared CNCF runtime range remains distinct from the compile selection")
      val runtimeCncf = projectyaml.linesIterator.dropWhile(_ != "      cncf:").drop(1)
        .takeWhile(_.startsWith("        ")).toVector
      runtimeCncf should contain(s"""        minimum: "$compileVersion"""")
      runtimeCncf should contain("        tested:")
      runtimeCncf.dropWhile(_ != "        tested:").drop(1) should contain(s"""          - "$compileVersion"""")

      And("HTML interpretation is delegated to the Textus Scraper component API")
      projectyaml should not include "org.jsoup:jsoup"
      scraperdependencyiscanonical shouldBe true
      projectyaml should include("abi:\n      dependencies: []")
      projectyaml should include("test:\n      - \"org.scalatest::scalatest:3.2.19\"")
    }
  }
}
