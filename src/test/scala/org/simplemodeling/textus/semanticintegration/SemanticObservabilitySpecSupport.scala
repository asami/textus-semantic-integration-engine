package org.simplemodeling.textus.semanticintegration

/*
 * @since   Jul. 16, 2026
 * @version Jul. 16, 2026
 * @author  ASAMI, Tomoharu
 */
private[semanticintegration] object SemanticObservabilitySpecSupport {
  private val _monitor = new AnyRef

  def exclusive[A](body: => A): A = _monitor.synchronized(body)
}
