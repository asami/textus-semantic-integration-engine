package org.simplemodeling.textus.semanticintegration

import org.goldenport.Consequence
import org.goldenport.cncf.context.ExecutionContext
import org.goldenport.cncf.spi.ComponentSelector
import org.simplemodeling.textus.scraper.api.TextusScraperApi

/*
 * @since   Jul. 19, 2026
 * @version Jul. 21, 2026
 * @author  ASAMI, Tomoharu
 */
final class SemanticIntegrationPrimaryComponent
  extends SemanticIntegrationEngineComponent {
  override def mcpReadyOperations: Set[String] = Set(
    "SemanticRetrieval.query",
    "SemanticRetrieval.explain",
    "SemanticRetrieval.status"
  )

  private[semanticintegration] def textusScraper(
    selector: ComponentSelector = ComponentSelector()
  )(using ExecutionContext): Consequence[TextusScraperApi] =
    scrapers(selector)
}
