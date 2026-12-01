package umbrix.ui.launcher

import umbrix.core.diagnostics.ForensicErrorReportGenerator
import umbrix.ui.error.WorkstationErrorHandler
import umbrix.ui.search.buildHighlightedLine
import umbrix.ui.search.extractSearchNeedles
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WorkstationErrorHandlerTest {

  @Test
  fun testNonFatalExceptionRecordedAndSetsActiveError() {
    WorkstationErrorHandler.activeError = null

    val syntheticException = IllegalStateException("FocusRequester is not initialized")
    val report = WorkstationErrorHandler.reportException(syntheticException)

    assertFalse(report.isFatal())
    assertEquals("java.lang.IllegalStateException", report.exceptionClassName())
    assertEquals("FocusRequester is not initialized", report.errorMessage())
    assertNotNull(WorkstationErrorHandler.activeError)
    assertEquals(report.reportId(), WorkstationErrorHandler.activeError?.reportId())

    // Verify dismissal
    WorkstationErrorHandler.activeError = null
    assertNull(WorkstationErrorHandler.activeError)
  }

  @Test
  fun testFatalErrorDistinctionGuards() {
    val oom = OutOfMemoryError("Simulated heap exhaustion")
    assertTrue(ForensicErrorReportGenerator.isFatal(oom))

    val normalException = IllegalArgumentException("Bad input")
    assertFalse(ForensicErrorReportGenerator.isFatal(normalException))
  }

  @Test
  fun testExtractSearchNeedles() {
    // Plain literal mode (default): preserves parentheses, quotes, and words like "and" literally
    assertEquals(listOf("timeout"), extractSearchNeedles("timeout"))
    assertEquals(listOf("("), extractSearchNeedles("("))
    assertEquals(listOf("fn(arg)"), extractSearchNeedles("fn(arg)"))
    assertEquals(listOf("securities and"), extractSearchNeedles("securities and"))
    assertEquals(listOf("added to"), extractSearchNeedles("added to"))

    // Regex mode: preserves raw regex pattern including parentheses
    assertEquals(listOf("(foo|bar)"), extractSearchNeedles("(foo|bar)", isRegex = true))

    // Query DSL mode: parses boolean operators and field filters
    val needles2 = extractSearchNeedles("level:ERROR AND timeout", isQueryMode = true)
    assertEquals(listOf("ERROR", "timeout"), needles2)

    val needles3 = extractSearchNeedles("\"database deadlock\"", isQueryMode = true)
    assertEquals(listOf("database deadlock"), needles3)

    val phraseNeedles = extractSearchNeedles("added to", isQueryMode = true)
    assertEquals(listOf("added to"), phraseNeedles)

    val multiWordAnd = extractSearchNeedles("level:ERROR AND added to", isQueryMode = true)
    assertEquals(listOf("ERROR", "added to"), multiWordAnd)

    val orPhrases = extractSearchNeedles("added to OR deleted from", isQueryMode = true)
    assertEquals(listOf("added to", "deleted from"), orPhrases)

    val empty = extractSearchNeedles("   ")
    assertTrue(empty.isEmpty())
  }

  @Test
  fun testBuildHighlightedLine() {
    val rawText = "2026-09-22 ERROR Database deadlock detected in table orders"
    val needles = listOf("deadlock", "orders")

    val annotated = buildHighlightedLine(rawText, needles, isMatch = true, isActiveMatch = false)
    assertEquals(rawText, annotated.text)
    // Span styles should have 2 highlight spans
    assertEquals(2, annotated.spanStyles.size)
    assertEquals(rawText.indexOf("deadlock"), annotated.spanStyles[0].start)
    assertEquals(rawText.indexOf("deadlock") + "deadlock".length, annotated.spanStyles[0].end)
    assertEquals(rawText.indexOf("orders"), annotated.spanStyles[1].start)
    assertEquals(rawText.indexOf("orders") + "orders".length, annotated.spanStyles[1].end)

    // Non match should return unstyled annotated string
    val nonMatch = buildHighlightedLine(rawText, needles, isMatch = false, isActiveMatch = false)
    assertTrue(nonMatch.spanStyles.isEmpty())
  }

  @Test
  fun testShuttingDownSuppressesActiveErrorMutation() {
    WorkstationErrorHandler.activeError = null
    WorkstationErrorHandler.isShuttingDown = true

    val exception = RuntimeException("Teardown event on disposed window")
    val report = WorkstationErrorHandler.reportException(exception)

    assertNotNull(report)
    assertNull(WorkstationErrorHandler.activeError, "When isShuttingDown is true, activeError should not be mutated")

    // Reset
    WorkstationErrorHandler.isShuttingDown = false
  }

  @Test
  fun testInstallAndUninstallRestoresPreviousHandler() {
    val dummyHandler = Thread.UncaughtExceptionHandler { _, _ -> }
    Thread.setDefaultUncaughtExceptionHandler(dummyHandler)

    WorkstationErrorHandler.install()
    val installedHandler = Thread.getDefaultUncaughtExceptionHandler()
    assertTrue(installedHandler != dummyHandler)

    WorkstationErrorHandler.uninstall()
    val restoredHandler = Thread.getDefaultUncaughtExceptionHandler()
    assertEquals(dummyHandler, restoredHandler)
    assertTrue(WorkstationErrorHandler.isShuttingDown)

    // Reset
    WorkstationErrorHandler.isShuttingDown = false
    Thread.setDefaultUncaughtExceptionHandler(null)
  }
}
