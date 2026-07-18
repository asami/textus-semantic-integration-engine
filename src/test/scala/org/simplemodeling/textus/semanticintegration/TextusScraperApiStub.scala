package org.simplemodeling.textus.semanticintegration

import org.goldenport.Consequence
import org.goldenport.cncf.context.ExecutionContext
import org.simplemodeling.textus.scraper.api.TextusScraperApi
import org.simplemodeling.textus.scraper.value.*

/*
 * @since   Jul. 19, 2026
 * @version Jul. 19, 2026
 * @author  ASAMI, Tomoharu
 */
trait TextusScraperApiStub extends TextusScraperApi {
  protected def unavailable[A]: Consequence[A] =
    Consequence.serviceUnavailable("TextusScraperApi test operation is not configured")

  def fetchPage(request: FetchPageRequest)(using ExecutionContext): Consequence[FetchPageResult] =
    unavailable

  def renderPage(request: RenderPageRequest)(using ExecutionContext): Consequence[RenderPageResult] =
    unavailable

  def navigateSite(request: NavigateSiteRequest)(using ExecutionContext): Consequence[NavigateSiteResult] =
    unavailable

  def selectDomElements(request: SelectDomElementsRequest)(using ExecutionContext): Consequence[SelectDomElementsResult] =
    unavailable

  def extractRecords(request: ExtractRecordsRequest)(using ExecutionContext): Consequence[ExtractRecordsResult] =
    unavailable

  def extractEvents(request: ExtractEventsRequest)(using ExecutionContext): Consequence[ExtractEventsResult] =
    unavailable
}
