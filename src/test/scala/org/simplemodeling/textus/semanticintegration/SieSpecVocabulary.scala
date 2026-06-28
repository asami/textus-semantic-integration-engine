package org.simplemodeling.textus.semanticintegration

import org.goldenport.cncf.test.CncfSpecVocabulary
import org.goldenport.record.Record
import org.scalatest.matchers.{MatchResult, Matcher}

/*
 * @since   Jun. 28, 2026
 * @version Jun. 28, 2026
 * @author  ASAMI, Tomoharu
 */
trait SieSpecVocabulary extends CncfSpecVocabulary {
  protected final def be_frame_only_knowledge_space: Matcher[Record] = Matcher { actual =>
    val value = actual.getString("knowledgeSpaceState")
    MatchResult(
      value.contains("frame_only"),
      s"""SIE response knowledgeSpaceState was ${value.getOrElse("<missing>")} instead of frame_only""",
      "SIE response knowledgeSpaceState was frame_only"
    )
  }

  protected final def be_ready_knowledge_space: Matcher[Record] = Matcher { actual =>
    val value = actual.getString("knowledgeSpaceState")
    MatchResult(
      value.contains("ready"),
      s"""SIE response knowledgeSpaceState was ${value.getOrElse("<missing>")} instead of ready""",
      "SIE response knowledgeSpaceState was ready"
    )
  }

  protected final def have_published_information: Matcher[Record] = Matcher { actual =>
    val value = actual.getString("informationState")
    MatchResult(
      value.contains("Published"),
      s"""SIE response informationState was ${value.getOrElse("<missing>")} instead of Published""",
      "SIE response informationState was Published"
    )
  }
}
