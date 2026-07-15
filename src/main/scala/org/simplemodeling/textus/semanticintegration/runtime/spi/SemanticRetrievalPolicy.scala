package org.simplemodeling.textus.semanticintegration.runtime.spi

import org.goldenport.Consequence

/*
 * @since   Jul. 16, 2026
 * @version Jul. 16, 2026
 * @author  ASAMI, Tomoharu
 */
final class SemanticRetrievalPolicy private (
  val defaultLimit: Int,
  val maximumLimit: Int
) {
  def effectiveLimit(requested: Option[Int]): Int =
    requested.getOrElse(defaultLimit).max(0).min(maximumLimit)
}

object SemanticRetrievalPolicy {
  val MIN_DEFAULT_LIMIT = 0
  val MIN_MAXIMUM_LIMIT = 1
  val MAX_MAXIMUM_LIMIT = 1000

  val default: SemanticRetrievalPolicy =
    _create(defaultlimit = 10, maximumlimit = 100)

  def create(
    defaultLimit: Int,
    maximumLimit: Int
  ): Consequence[SemanticRetrievalPolicy] = {
    val errors = Vector(
      Option.when(defaultLimit < MIN_DEFAULT_LIMIT)(
        s"defaultLimit must be at least $MIN_DEFAULT_LIMIT: $defaultLimit"
      ),
      Option.when(maximumLimit < MIN_MAXIMUM_LIMIT || maximumLimit > MAX_MAXIMUM_LIMIT)(
        s"maximumLimit must be between $MIN_MAXIMUM_LIMIT and $MAX_MAXIMUM_LIMIT: $maximumLimit"
      ),
      Option.when(defaultLimit > maximumLimit)(
        "defaultLimit must be less than or equal to maximumLimit"
      )
    ).flatten

    if (errors.isEmpty)
      Consequence.success(_create(defaultLimit, maximumLimit))
    else
      Consequence.configurationInvalid(errors.mkString("; "))
  }

  private def _create(
    defaultlimit: Int,
    maximumlimit: Int
  ): SemanticRetrievalPolicy =
    new SemanticRetrievalPolicy(defaultlimit, maximumlimit)
}
