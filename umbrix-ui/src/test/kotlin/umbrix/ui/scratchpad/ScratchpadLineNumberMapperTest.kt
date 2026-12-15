package umbrix.ui.scratchpad

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import kotlin.test.Test
import kotlin.test.assertEquals

class ScratchpadLineNumberMapperTest {

    @Test
    fun normalizeLineEndingsConvertsCrLfAndBareCrWhilePreservingSelection() {
        val pasted = TextFieldValue(
            text = "line1\r\nline2\rline3\r\n",
            selection = TextRange(7, 13) // "line2\r"
        )
        val normalized = ScratchpadLineNumberMapper.normalizeLineEndings(pasted)
        assertEquals("line1\nline2\nline3\n", normalized.text)
        assertEquals(TextRange(6, 12), normalized.selection)
    }

    @Test
    fun normalizeLineEndingsReturnsSameInstanceWhenAlreadyLf() {
        val clean = TextFieldValue("alpha\nbeta\ngamma", selection = TextRange(5, 10))
        val normalized = ScratchpadLineNumberMapper.normalizeLineEndings(clean)
        assertEquals(clean, normalized)
    }

    @Test
    fun buildVisualGutterTextPadsSoftWrappedLogicalLines() {
        val gutter = ScratchpadLineNumberMapper.buildVisualGutterText(
            logicalLineNumbers = listOf(1, 2, 3, 4),
            visualLineCounts = listOf(1, 3, 1, 2)
        )
        assertEquals("1\n2\n\n\n3\n4\n", gutter)
    }

    @Test
    fun buildVisualGutterTextSupportsSparseFilteredLineNumbers() {
        val gutter = ScratchpadLineNumberMapper.buildVisualGutterText(
            logicalLineNumbers = listOf(10, 42, 99),
            visualLineCounts = listOf(2, 1, 3)
        )
        assertEquals("10\n\n42\n99\n\n", gutter)
    }
}
