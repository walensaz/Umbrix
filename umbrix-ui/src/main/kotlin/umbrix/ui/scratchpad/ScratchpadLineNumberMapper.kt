package umbrix.ui.scratchpad

import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import kotlin.math.max

/**
 * Pure line-ending normalization and visual-row gutter alignment utilities for the Scratchpad editor.
 *
 * Ensures that multi-line clipboard pastes containing CRLF/CR line endings or long soft-wrapped lines
 * keep the left-hand line-number gutter strictly aligned with each logical line's first visual row.
 */
object ScratchpadLineNumberMapper {

    /**
     * Normalizes CRLF (`\r\n`) and bare CR (`\r`) line endings to LF (`\n`) while preserving
     * selection and composition offsets accurately.
     */
    fun normalizeLineEndings(value: TextFieldValue): TextFieldValue {
        val rawText = value.text
        if (!rawText.contains('\r')) return value

        val normalized = StringBuilder(rawText.length)
        // Map each original UTF-16 index [0..rawText.length] to its normalized index
        val indexMap = IntArray(rawText.length + 1)
        var sourceIndex = 0
        var targetIndex = 0
        while (sourceIndex < rawText.length) {
            indexMap[sourceIndex] = targetIndex
            val ch = rawText[sourceIndex]
            if (ch == '\r') {
                normalized.append('\n')
                targetIndex += 1
                if (sourceIndex + 1 < rawText.length && rawText[sourceIndex + 1] == '\n') {
                    // The '\n' of a '\r\n' pair collapses into the same normalized position
                    indexMap[sourceIndex + 1] = targetIndex
                    sourceIndex += 2
                } else {
                    sourceIndex += 1
                }
            } else {
                normalized.append(ch)
                targetIndex += 1
                sourceIndex += 1
            }
        }
        indexMap[rawText.length] = targetIndex

        fun remapRange(range: TextRange): TextRange {
            val mappedStart = indexMap[range.start.coerceIn(0, rawText.length)]
            val mappedEnd = indexMap[range.end.coerceIn(0, rawText.length)]
            return TextRange(mappedStart, mappedEnd)
        }

        return value.copy(
            text = normalized.toString(),
            selection = remapRange(value.selection),
            composition = value.composition?.let { remapRange(it) }
        )
    }

    /**
     * Normalizes raw string content to LF (`\n`) line endings.
     */
    fun normalizeText(rawText: String): String {
        if (!rawText.contains('\r')) return rawText
        return rawText.replace("\r\n", "\n").replace('\r', '\n')
    }

    /**
     * Computes how many visual rows each logical line spans based on [textLayoutResult].
     * Falls back to 1 visual row per logical line when layout is unavailable or stale.
     */
    fun computeVisualLineCounts(text: String, textLayoutResult: TextLayoutResult?): List<Int> {
        val lineStarts = ScratchpadSearchController.computeLineStartOffsets(text)
        if (textLayoutResult == null || textLayoutResult.layoutInput.text.text.length != text.length) {
            return List(lineStarts.size) { 1 }
        }
        val totalVisualLines = textLayoutResult.lineCount
        if (totalVisualLines <= 0) {
            return List(lineStarts.size) { 1 }
        }

        val counts = ArrayList<Int>(lineStarts.size)
        for (i in lineStarts.indices) {
            val startOffset = lineStarts[i].coerceIn(0, text.length)
            val startVisualLine = textLayoutResult.getLineForOffset(startOffset)
            val nextStartVisualLine = if (i + 1 < lineStarts.size) {
                val nextOffset = lineStarts[i + 1].coerceIn(0, text.length)
                textLayoutResult.getLineForOffset(nextOffset)
            } else {
                totalVisualLines
            }
            counts.add(max(1, nextStartVisualLine - startVisualLine))
        }
        return counts
    }

    /**
     * Builds the gutter string with 1-based logical line numbers aligned to soft-wrapped visual rows.
     * Continuation visual rows of a wrapped logical line receive blank gutter lines.
     */
    fun buildVisualGutterText(
        logicalLineNumbers: List<Int>,
        visualLineCounts: List<Int>
    ): String {
        if (logicalLineNumbers.isEmpty()) return "1"
        val estimatedChars = logicalLineNumbers.size * 8
        val sb = StringBuilder(estimatedChars)
        for (i in logicalLineNumbers.indices) {
            if (i > 0) sb.append('\n')
            sb.append(logicalLineNumbers[i])
            val visualSpan = if (i < visualLineCounts.size) max(1, visualLineCounts[i]) else 1
            for (wrapRow in 1 until visualSpan) {
                sb.append('\n')
            }
        }
        return sb.toString()
    }
}
