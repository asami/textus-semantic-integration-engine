package org.simplemodeling.textus.semanticintegration.runtime

import java.net.URI

import org.goldenport.{Conclusion, Consequence}
import org.goldenport.cncf.context.ExecutionContext
import org.goldenport.cncf.resource.ResourceReference
import org.goldenport.observation.Taxonomy

/*
 * BoK resource access is intentionally mediated by CNCF ResourceAccess. This
 * keeps provider selection, read policy, and observability in ExecutionContext.
 *
 * @since   Jul. 16, 2026
 * @version Jul. 16, 2026
 * @author  ASAMI, Tomoharu
 */
private[runtime] object BokResourceAccess {
  def baseC(value: String): Consequence[ResourceReference] =
    ResourceReference.parseC(value)

  def resolveC(
    base: ResourceReference,
    relativepath: String
  ): Consequence[ResourceReference] =
    ResourceReference.resolveC(base, relativepath)

  def readC(
    context: ExecutionContext,
    reference: ResourceReference
  ): Consequence[String] =
    context.resources.readText(reference)

  def uri(reference: ResourceReference): URI =
    URI.create(reference.print)

  def isNotFound(conclusion: Conclusion): Boolean =
    conclusion.observation.taxonomy == Taxonomy.resourceNotFound

  def pathSegments(reference: ResourceReference): Vector[String] =
    reference match {
      case url: ResourceReference.Url =>
        Option(url.uri.getPath).toVector.flatMap(_.split("/")).filter(_.nonEmpty)
      case urn: ResourceReference.Urn =>
        urn.nid match {
          case "textus" =>
            urn.nss.split(":", 2).lastOption.toVector.flatMap(_.split("/")).filter(_.nonEmpty)
          case _ => Vector.empty
        }
    }
}
