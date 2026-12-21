package umbrix.ui.screen

import org.roaringbitmap.longlong.Roaring64NavigableMap
import umbrix.core.session.LogSession
import umbrix.core.view.FilteredLineView
import umbrix.ui.selection.TextPosition
import umbrix.ui.state.WorkspaceTab
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TabCopyClipboardTest {

    private fun withTempSession(content: String, block: (LogSession, WorkspaceTab) -> Unit) {
        val tempFile = Files.createTempFile("umbrix-copy-test-", ".log")
        Files.writeString(tempFile, content)
        val session = LogSession.open(tempFile, false)
        try {
            val tab = WorkspaceTab(session = session, filePath = tempFile.toAbsolutePath().toString())
            block(session, tab)
        } finally {
            session.close()
            Files.deleteIfExists(tempFile)
        }
    }

    @Test
    fun singleLinePartialSelectionCopiesSubstring() {
        val content = "2026-01-01 INFO alpha beta gamma\n2026-01-01 ERROR delta epsilon\n"
        withTempSession(content) { _, tab ->
            tab.selectionState.startPosition = TextPosition(lineIndex = 0L, charOffset = 11)
            tab.selectionState.endPosition = TextPosition(lineIndex = 0L, charOffset = 21)

            val written = mutableListOf<String>()
            var statusMessage: String? = null
            val copied = MainScreenTabCoordinator.copyTabSelectionOrLineToClipboard(
                tab = tab,
                onStatusMessage = { statusMessage = it },
                clipboardWriter = { written.add(it) }
            )

            assertTrue(copied)
            assertEquals(listOf("INFO alpha"), written)
            assertEquals("Copied 10 characters to clipboard.", statusMessage)
        }
    }

    @Test
    fun multiLineSelectionCopiesAcrossLines() {
        val content = "2026-01-01 INFO alpha beta gamma\n2026-01-01 ERROR delta epsilon\n"
        withTempSession(content) { _, tab ->
            tab.selectionState.startPosition = TextPosition(lineIndex = 0L, charOffset = 16)
            tab.selectionState.endPosition = TextPosition(lineIndex = 1L, charOffset = 16)

            val written = mutableListOf<String>()
            val copied = MainScreenTabCoordinator.copyTabSelectionOrLineToClipboard(
                tab = tab,
                clipboardWriter = { written.add(it) }
            )

            assertTrue(copied)
            assertEquals(listOf("alpha beta gamma\n2026-01-01 ERROR"), written)
        }
    }

    @Test
    fun selectedLineFallbackCopiesFullLineWhenNoDragSelection() {
        val content = "2026-01-01 INFO alpha beta gamma\n2026-01-01 ERROR delta epsilon\n"
        withTempSession(content) { _, tab ->
            tab.selectionState.clearSelection()
            tab.selectedLineIndex = 1L

            val written = mutableListOf<String>()
            var statusMessage: String? = null
            val copied = MainScreenTabCoordinator.copyTabSelectionOrLineToClipboard(
                tab = tab,
                onStatusMessage = { statusMessage = it },
                clipboardWriter = { written.add(it) }
            )

            assertTrue(copied)
            assertEquals(listOf("2026-01-01 ERROR delta epsilon"), written)
            assertEquals("Copied line 2 to clipboard.", statusMessage)
        }
    }

    @Test
    fun noSelectionAndNoSelectedLineReturnsFalseWithoutClipboardWrite() {
        val content = "2026-01-01 INFO alpha\n"
        withTempSession(content) { _, tab ->
            tab.selectionState.clearSelection()
            tab.selectedLineIndex = null

            val written = mutableListOf<String>()
            val copied = MainScreenTabCoordinator.copyTabSelectionOrLineToClipboard(
                tab = tab,
                clipboardWriter = { written.add(it) }
            )

            assertFalse(copied)
            assertTrue(written.isEmpty())
        }
    }

    @Test
    fun filteredViewSelectionResolvesFilteredVirtualRows() {
        val content = "INFO zero\nERROR one\nINFO two\nERROR three\n"
        withTempSession(content) { _, tab ->
            val matchingLines = Roaring64NavigableMap()
            matchingLines.addLong(1L)
            matchingLines.addLong(3L)
            val filteredView = FilteredLineView(matchingLines, null)

            tab.selectionState.startPosition = TextPosition(lineIndex = 0L, charOffset = 0)
            tab.selectionState.endPosition = TextPosition(lineIndex = 1L, charOffset = 11)

            val written = mutableListOf<String>()
            val copied = MainScreenTabCoordinator.copyTabSelectionOrLineToClipboard(
                tab = tab,
                activeFilteredView = filteredView,
                clipboardWriter = { written.add(it) }
            )

            assertTrue(copied)
            assertEquals(listOf("ERROR one\nERROR three"), written)
        }
    }
}
