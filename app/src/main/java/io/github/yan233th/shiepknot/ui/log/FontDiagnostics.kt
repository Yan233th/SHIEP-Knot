package io.github.yan233th.shiepknot.ui.log

import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer

/**
 * Runtime probe for which face Logs actually resolve to.
 * Platform [FontFamily.Monospace] is only a name — this prints the Typeface
 * Android/Compose pick, plus an i/W width check (equal ⇒ mono metrics).
 */
object FontDiagnostics {
    const val TAG = "ShiepFont"

    fun platformReport(): String {
        val lines = ArrayList<String>(16)
        lines += "sdk=${Build.VERSION.SDK_INT} ${Build.MANUFACTURER}/${Build.MODEL}"

        fun describe(label: String, tf: Typeface?) {
            if (tf == null) {
                lines += "$label: null"
                return
            }
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = tf
                textSize = 40f
            }
            val wi = paint.measureText("i")
            val wW = paint.measureText("W")
            val mono = kotlin.math.abs(wi - wW) < 0.5f
            lines += "$label: $tf"
            lines += "  style=${tf.style} bold=${tf.isBold} italic=${tf.isItalic}"
            lines += "  measure i=${"%.2f".format(wi)} W=${"%.2f".format(wW)} monoLikely=$mono"
        }

        describe("Typeface.MONOSPACE", Typeface.MONOSPACE)
        describe("Typeface.create(monospace)", Typeface.create("monospace", Typeface.NORMAL))
        describe("Typeface.DEFAULT", Typeface.DEFAULT)
        describe("Typeface.SANS_SERIF", Typeface.SANS_SERIF)

        if (Build.VERSION.SDK_INT >= 29) {
            val monoFiles = android.graphics.fonts.SystemFonts.getAvailableFonts()
                .mapNotNull { font -> font.file?.name }
                .filter { name ->
                    name.contains("mono", ignoreCase = true) ||
                        name.contains("Mono", ignoreCase = false)
                }
                .distinct()
                .sorted()
            lines += if (monoFiles.isEmpty()) {
                "SystemFonts mono-ish files: (none matched)"
            } else {
                "SystemFonts mono-ish files: ${monoFiles.joinToString()}"
            }
        }

        return lines.joinToString("\n")
    }

    fun logPlatform() {
        platformReport().lineSequence().forEach { Log.i(TAG, it) }
    }
}

/**
 * Compose-side resolve + text measure for the style Logs actually use.
 * Must run in composition (needs [LocalFontFamilyResolver] / text measurer).
 */
@Composable
fun rememberLogFontProbe(logTextStyle: TextStyle): String {
    val resolver = LocalFontFamilyResolver.current
    val measurer = rememberTextMeasurer()

    return remember(logTextStyle, resolver, measurer) {
        val lines = ArrayList<String>(12)
        try {
            val state = resolver.resolve(
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Normal,
                fontStyle = FontStyle.Normal,
                fontSynthesis = FontSynthesis.None,
            )
            val resolved = state.value
            lines += "Compose resolve(Monospace/Normal): ${resolved?.javaClass?.name} $resolved"
            if (resolved is Typeface) {
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    typeface = resolved
                    textSize = 40f
                }
                val wi = paint.measureText("i")
                val wW = paint.measureText("W")
                lines += "  Typeface=$resolved"
                lines += "  paint i=${"%.2f".format(wi)} W=${"%.2f".format(wW)} " +
                    "monoLikely=${kotlin.math.abs(wi - wW) < 0.5f}"
            }
        } catch (t: Throwable) {
            lines += "Compose resolve failed: ${t.javaClass.simpleName}: ${t.message}"
        }

        val mi = measurer.measure(text = "iiiiiiiiii", style = logTextStyle)
        val mW = measurer.measure(text = "WWWWWWWWWW", style = logTextStyle)
        val monoUi = mi.size.width == mW.size.width
        lines += "Compose measure style=logMono: " +
            "10×i width=${mi.size.width} 10×W width=${mW.size.width} monoLikely=$monoUi"

        val report = lines.joinToString("\n")
        report.lineSequence().forEach { Log.i(FontDiagnostics.TAG, it) }
        report
    }
}
