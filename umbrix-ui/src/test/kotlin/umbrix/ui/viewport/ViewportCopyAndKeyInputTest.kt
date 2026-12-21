package umbrix.ui.viewport

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test
import umbrix.core.session.LogSession
import umbrix.ui.screen.MainScreenTabCoordinator
import umbrix.ui.state.WorkspaceTab
import umbrix.ui.theme.UmbrixTheme
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalComposeUiApi::class, ExperimentalTestApi::class)
class ViewportCopyAndKeyInputTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun withTempTab(lineCount: Int = 10, block: (WorkspaceTab) -> Unit) {
        val tempFile = Files.createTempFile("umbrix-viewport-ui-test-", ".log")
        val content = buildString {
            for (index in 0 until lineCount) {
                append("line-")
                append(index.toString().padStart(3, '0'))
                append(" payload\n")
            }
        }
        Files.writeString(tempFile, content)
        val session = LogSession.open(tempFile, false)
        try {
            val tab = WorkspaceTab(session = session, filePath = tempFile.toAbsolutePath().toString())
            block(tab)
        } finally {
            session.close()
            Files.deleteIfExists(tempFile)
        }
    }

    @Test
    fun cmdCOnFocusedViewportCopiesAndConsumesEvent() {
        withTempTab { tab ->
            tab.selectedLineIndex = 2L
            val copiedTexts = mutableListOf<String>()
            var copyInvocations = 0
            val unhandledParentKeyEvents = mutableListOf<KeyEvent>()

            composeTestRule.setContent {
                UmbrixTheme {
                    Box(
                        modifier = Modifier
                            .size(800.dp, 400.dp)
                            .onKeyEvent { keyEvent ->
                                unhandledParentKeyEvents.add(keyEvent)
                                false
                            }
                    ) {
                        LogViewportCanvas(
                            tab = tab,
                            modifier = Modifier.size(800.dp, 400.dp),
                            onCopy = {
                                copyInvocations++
                                MainScreenTabCoordinator.copyTabSelectionOrLineToClipboard(
                                    tab = tab,
                                    clipboardWriter = { copiedTexts.add(it) }
                                )
                            }
                        )
                    }
                }
            }

            composeTestRule.onNodeWithTag("log-viewport").requestFocus()
            composeTestRule.waitForIdle()

            composeTestRule.onNodeWithTag("log-viewport").performKeyInput {
                keyDown(Key.MetaLeft)
                keyDown(Key.C)
                keyUp(Key.C)
                keyUp(Key.MetaLeft)
            }
            composeTestRule.waitForIdle()

            assertEquals(1, copyInvocations)
            assertEquals(listOf("line-002 payload"), copiedTexts)
            assertTrue(
                unhandledParentKeyEvents.none { it.key == Key.C && it.type == KeyEventType.KeyDown },
                "Expected Cmd+C KeyDown to be consumed by focused LogViewportCanvas"
            )
        }
    }

    @Test
    fun ctrlCOnFocusedViewportCopiesAndConsumesEvent() {
        withTempTab { tab ->
            tab.selectedLineIndex = 3L
            val copiedTexts = mutableListOf<String>()
            var copyInvocations = 0
            val unhandledParentKeyEvents = mutableListOf<KeyEvent>()

            composeTestRule.setContent {
                UmbrixTheme {
                    Box(
                        modifier = Modifier
                            .size(800.dp, 400.dp)
                            .onKeyEvent { keyEvent ->
                                unhandledParentKeyEvents.add(keyEvent)
                                false
                            }
                    ) {
                        LogViewportCanvas(
                            tab = tab,
                            modifier = Modifier.size(800.dp, 400.dp),
                            onCopy = {
                                copyInvocations++
                                MainScreenTabCoordinator.copyTabSelectionOrLineToClipboard(
                                    tab = tab,
                                    clipboardWriter = { copiedTexts.add(it) }
                                )
                            }
                        )
                    }
                }
            }

            composeTestRule.onNodeWithTag("log-viewport").requestFocus()
            composeTestRule.waitForIdle()

            composeTestRule.onNodeWithTag("log-viewport").performKeyInput {
                keyDown(Key.CtrlLeft)
                keyDown(Key.C)
                keyUp(Key.C)
                keyUp(Key.CtrlLeft)
            }
            composeTestRule.waitForIdle()

            assertEquals(1, copyInvocations)
            assertEquals(listOf("line-003 payload"), copiedTexts)
            assertTrue(
                unhandledParentKeyEvents.none { it.key == Key.C && it.type == KeyEventType.KeyDown },
                "Expected Ctrl+C KeyDown to be consumed by focused LogViewportCanvas"
            )
        }
    }

    @Test
    fun cmdShiftCAndCmdAltCDoNotTriggerViewportCopy() {
        withTempTab { tab ->
            tab.selectedLineIndex = 1L
            var copyInvocations = 0

            composeTestRule.setContent {
                UmbrixTheme {
                    LogViewportCanvas(
                        tab = tab,
                        modifier = Modifier.size(800.dp, 400.dp),
                        onCopy = {
                            copyInvocations++
                            true
                        }
                    )
                }
            }

            composeTestRule.onNodeWithTag("log-viewport").requestFocus()
            composeTestRule.waitForIdle()

            composeTestRule.onNodeWithTag("log-viewport").performKeyInput {
                keyDown(Key.MetaLeft)
                keyDown(Key.ShiftLeft)
                keyDown(Key.C)
                keyUp(Key.C)
                keyUp(Key.ShiftLeft)
                keyUp(Key.MetaLeft)

                keyDown(Key.MetaLeft)
                keyDown(Key.AltLeft)
                keyDown(Key.C)
                keyUp(Key.C)
                keyUp(Key.AltLeft)
                keyUp(Key.MetaLeft)
            }
            composeTestRule.waitForIdle()

            assertEquals(0, copyInvocations)
        }
    }

    @Test
    fun cmdCAndCtrlCInSiblingTextFieldDoNotTriggerViewportCopy() {
        withTempTab { tab ->
            tab.selectedLineIndex = 1L
            var viewportCopyInvocations = 0

            composeTestRule.setContent {
                UmbrixTheme {
                    var queryText by remember { mutableStateOf("ERROR timeout") }
                    Column(modifier = Modifier.size(800.dp, 450.dp)) {
                        BasicTextField(
                            value = queryText,
                            onValueChange = { queryText = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(36.dp)
                                .testTag("sibling-search-field")
                        )
                        LogViewportCanvas(
                            tab = tab,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            onCopy = {
                                viewportCopyInvocations++
                                true
                            }
                        )
                    }
                }
            }

            composeTestRule.onNodeWithTag("log-viewport").requestFocus()
            composeTestRule.onNodeWithTag("sibling-search-field").requestFocus()
            composeTestRule.waitForIdle()

            composeTestRule.onNodeWithTag("sibling-search-field").performKeyInput {
                keyDown(Key.MetaLeft)
                keyDown(Key.C)
                keyUp(Key.C)
                keyUp(Key.MetaLeft)

                keyDown(Key.CtrlLeft)
                keyDown(Key.C)
                keyUp(Key.C)
                keyUp(Key.CtrlLeft)
            }
            composeTestRule.waitForIdle()

            assertEquals(0, viewportCopyInvocations)
        }
    }

    @Test
    fun arrowAndPageKeysScrollFocusedViewport() {
        withTempTab(lineCount = 200) { tab ->
            composeTestRule.setContent {
                UmbrixTheme {
                    LogViewportCanvas(
                        tab = tab,
                        modifier = Modifier.size(800.dp, 400.dp)
                    )
                }
            }

            composeTestRule.onNodeWithTag("log-viewport").requestFocus()
            composeTestRule.waitForIdle()

            composeTestRule.onNodeWithTag("log-viewport").performKeyInput {
                pressKey(Key.DirectionDown)
            }
            composeTestRule.waitForIdle()
            assertEquals(1L, tab.topVisibleLine)

            composeTestRule.onNodeWithTag("log-viewport").performKeyInput {
                pressKey(Key.DirectionUp)
            }
            composeTestRule.waitForIdle()
            assertEquals(0L, tab.topVisibleLine)

            val expectedPageSize = tab.visibleRowCount.toLong()
            assertTrue(expectedPageSize > 0L)

            composeTestRule.onNodeWithTag("log-viewport").performKeyInput {
                pressKey(Key.PageDown)
            }
            composeTestRule.waitForIdle()
            assertEquals(expectedPageSize, tab.topVisibleLine)

            composeTestRule.onNodeWithTag("log-viewport").performKeyInput {
                pressKey(Key.PageUp)
            }
            composeTestRule.waitForIdle()
            assertEquals(0L, tab.topVisibleLine)
        }
    }
}
