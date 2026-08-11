package io.github.yan233th.shiepknot.ui.log

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import io.github.yan233th.shiepknot.ui.theme.SystemMono

/**
 * Minimal SGR/ANSI renderer for Pipeline [anstream]/[anstyle] logs.
 * Supports reset, bold, basic 16 colors, and 256-color foreground (`38;5;n`).
 *
 * Spans pin [SystemMono.fontFamily] (system mono **file** when the OEM
 * `monospace` alias is proportional). ANSI bold is approximated with a
 * brighter color instead of a heavier weight (weight fallback → sans).
 */
object AnsiLog {
    private val defaultForeground = Color(0xFFD7E2DE)
    private val logFontFamily: FontFamily = SystemMono.fontFamily

    fun toAnnotatedString(
        raw: String,
        defaultColor: Color = defaultForeground,
    ): AnnotatedString {
        val lines = toAnnotatedLines(raw, defaultColor)
        if (lines.isEmpty()) return AnnotatedString("")
        if (lines.size == 1) return lines[0]
        return buildAnnotatedString {
            lines.forEachIndexed { index, line ->
                append(line)
                if (index < lines.lastIndex) append('\n')
            }
        }
    }

    /**
     * One [AnnotatedString] per visual line (SGR state carries across lines).
     * Prefer this for [androidx.compose.foundation.lazy.LazyColumn] so the Logs
     * tab does not measure a multi-megabyte single Text on every open.
     */
    fun toAnnotatedLines(
        raw: String,
        defaultColor: Color = defaultForeground,
    ): List<AnnotatedString> {
        if (raw.isEmpty()) return emptyList()

        val lines = ArrayList<AnnotatedString>(64)
        var foreground = defaultColor
        var bold = false
        var lineBuilder = AnnotatedString.Builder()

        fun style(): SpanStyle {
            val color = if (bold) brighten(foreground) else foreground
            return SpanStyle(
                color = color,
                fontFamily = logFontFamily,
                fontWeight = FontWeight.Normal,
                fontSynthesis = FontSynthesis.None,
            )
        }

        fun appendChunk(text: String) {
            if (text.isEmpty()) return
            var start = 0
            while (start < text.length) {
                val nl = text.indexOf('\n', start)
                if (nl < 0) {
                    val piece = text.substring(start)
                    lineBuilder.withStyle(style()) { append(piece) }
                    break
                }
                if (nl > start) {
                    val piece = text.substring(start, nl)
                    lineBuilder.withStyle(style()) { append(piece) }
                }
                lines.add(lineBuilder.toAnnotatedString())
                lineBuilder = AnnotatedString.Builder()
                start = nl + 1
            }
        }

        var i = 0
        while (i < raw.length) {
            val esc = raw.indexOf('\u001B', i)
            if (esc < 0) {
                appendChunk(raw.substring(i))
                break
            }
            if (esc > i) {
                appendChunk(raw.substring(i, esc))
            }
            if (esc + 1 >= raw.length || raw[esc + 1] != '[') {
                i = esc + 1
                continue
            }
            val end = raw.indexOfFirstFrom(esc + 2) { it in 'A'..'Z' || it in 'a'..'z' }
            if (end < 0) {
                appendChunk(raw.substring(esc))
                break
            }
            val finalByte = raw[end]
            val params = raw.substring(esc + 2, end)
            i = end + 1
            if (finalByte != 'm') {
                continue
            }
            applySgr(params, defaultColor) { fg, isBold, resetBold ->
                if (fg != null) foreground = fg
                if (resetBold) bold = false
                if (isBold) bold = true
            }
        }

        // Trailing partial line (common while Pipeline is still writing).
        val last = lineBuilder.toAnnotatedString()
        if (last.text.isNotEmpty() || lines.isEmpty() || raw.endsWith('\n')) {
            // If raw ends with \n, appendChunk already flushed an empty line after it only when
            // there was content before \n. A final empty line after trailing \n is optional;
            // keep a single empty row when buffer is only "\n"s handled above.
            if (last.text.isNotEmpty() || lines.isEmpty()) {
                lines.add(last)
            }
        }
        return lines
    }

    /** Mild lift for SGR bold without leaving the mono family. */
    private fun brighten(color: Color): Color {
        return Color(
            red = (color.red * 0.72f + 0.28f).coerceIn(0f, 1f),
            green = (color.green * 0.72f + 0.28f).coerceIn(0f, 1f),
            blue = (color.blue * 0.72f + 0.28f).coerceIn(0f, 1f),
            alpha = color.alpha,
        )
    }

    fun strip(raw: String): String {
        val out = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            val esc = raw.indexOf('\u001B', i)
            if (esc < 0) {
                out.append(raw, i, raw.length)
                break
            }
            if (esc > i) {
                out.append(raw, i, esc)
            }
            if (esc + 1 >= raw.length || raw[esc + 1] != '[') {
                i = esc + 1
                continue
            }
            val end = raw.indexOfFirstFrom(esc + 2) { it in 'A'..'Z' || it in 'a'..'z' }
            if (end < 0) break
            i = end + 1
        }
        return out.toString()
    }

    private inline fun applySgr(
        params: String,
        defaultColor: Color,
        apply: (fg: Color?, bold: Boolean, resetBold: Boolean) -> Unit,
    ) {
        if (params.isEmpty()) {
            apply(defaultColor, false, true)
            return
        }
        val parts = params.split(';').mapNotNull { token ->
            token.toIntOrNull()
        }
        var index = 0
        while (index < parts.size) {
            when (val code = parts[index]) {
                0 -> apply(defaultColor, false, true)
                1 -> apply(null, true, false)
                22 -> apply(null, false, true)
                39 -> apply(defaultColor, false, false)
                in 30..37 -> apply(basicForeground(code - 30, bright = false), false, false)
                in 90..97 -> apply(basicForeground(code - 90, bright = true), false, false)
                38 -> {
                    if (index + 2 < parts.size && parts[index + 1] == 5) {
                        apply(ansi256(parts[index + 2]), false, false)
                        index += 2
                    } else if (index + 4 < parts.size && parts[index + 1] == 2) {
                        apply(
                            Color(
                                red = parts[index + 2].coerceIn(0, 255) / 255f,
                                green = parts[index + 3].coerceIn(0, 255) / 255f,
                                blue = parts[index + 4].coerceIn(0, 255) / 255f,
                            ),
                            false,
                            false,
                        )
                        index += 4
                    }
                }
            }
            index++
        }
    }

    private fun basicForeground(index: Int, bright: Boolean): Color {
        val table = if (bright) {
            intArrayOf(
                0xFF7F7F7F.toInt(),
                0xFFFF6B6B.toInt(),
                0xFF69F0AE.toInt(),
                0xFFFFF176.toInt(),
                0xFF82B1FF.toInt(),
                0xFFE040FB.toInt(),
                0xFF18FFFF.toInt(),
                0xFFFFFFFF.toInt(),
            )
        } else {
            intArrayOf(
                0xFF1A1A1A.toInt(),
                0xFFE57373.toInt(),
                0xFF81C784.toInt(),
                0xFFFFD54F.toInt(),
                0xFF64B5F6.toInt(),
                0xFFBA68C8.toInt(),
                0xFF4DD0E1.toInt(),
                0xFFE0E0E0.toInt(),
            )
        }
        return Color(table[index.coerceIn(0, 7)])
    }

    private fun ansi256(code: Int): Color {
        val n = code.coerceIn(0, 255)
        if (n < 16) {
            return if (n < 8) basicForeground(n, bright = false) else basicForeground(n - 8, bright = true)
        }
        if (n >= 232) {
            val gray = (8 + (n - 232) * 10).coerceIn(0, 255)
            return Color(gray, gray, gray)
        }
        val c = n - 16
        val r = c / 36
        val g = (c % 36) / 6
        val b = c % 6
        fun level(v: Int): Int = if (v == 0) 0 else 55 + v * 40
        return Color(level(r), level(g), level(b))
    }

    private fun String.indexOfFirstFrom(start: Int, predicate: (Char) -> Boolean): Int {
        for (i in start until length) {
            if (predicate(this[i])) return i
        }
        return -1
    }
}
