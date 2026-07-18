package org.simplemodeling.textus.semanticintegration.runtime

import org.goldenport.Consequence
import org.goldenport.cncf.context.ExecutionContext
import org.simplemodeling.textus.scraper.api.TextusScraperApi
import org.simplemodeling.textus.scraper.datatype.{CssSelector, ScrapedFieldName, ScrapedHtml}
import org.simplemodeling.textus.scraper.value.{DomProjection, DomProjectionSource, SelectDomElementsRequest}

/*
 * HTML interpretation belongs to Textus Scraper. SIE only maps the normalized
 * visible text into its knowledge projection.
 *
 * @since   Jul. 19, 2026
 * @version Jul. 19, 2026
 * @author  ASAMI, Tomoharu
 */
object BokTermHtmlNormalizer {
  def normalize(
    read: BokKnowledgeSourceReadResult,
    scraper: TextusScraperApi
  )(using ExecutionContext): Consequence[BokKnowledgeSourceReadResult] =
    _sequence(read.terms.map(_normalize(_, scraper))).map(terms => read.copy(terms = terms))

  private def _normalize(
    term: BokGlossaryTerm,
    scraper: TextusScraperApi
  )(using ExecutionContext): Consequence[BokGlossaryTerm] =
    scraper.selectDomElements(SelectDomElementsRequest(
      body = ScrapedHtml(term.definitionHtml),
      base_url = None,
      selector = CssSelector("body"),
      projections = Vector(DomProjection(
        field_name = ScrapedFieldName("definition"),
        source = DomProjectionSource.text,
        selector = None,
        attribute_name = None,
        stop_selector = None,
        max_elements = Some(1),
        max_chars = None
      )),
      offset = None,
      limit = Some(1)
    )).map { result =>
      val definition = result.elements.headOption.flatMap(_.getString("definition"))
      term.copy(definitionText = definition.map(_.trim).filter(_.nonEmpty))
    }

  private def _sequence[A](values: Vector[Consequence[A]]): Consequence[Vector[A]] =
    values.foldLeft(Consequence.success(Vector.empty[A])) { (z, consequence) =>
      for {
        xs <- z
        x <- consequence
      } yield xs :+ x
    }
}
