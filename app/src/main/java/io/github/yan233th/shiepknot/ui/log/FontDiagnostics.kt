package io.github.yan233th.shiepknot.ui.log

import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import io.github.yan233th.shiepknot.ui.theme.SystemMono
import java.io.File

/**
 * Runtime probe for which face Logs actually resolve to.
 * Platform [androidx.compose.ui.text.font.FontFamily.Monospace] is only a name —
 * some OEMs map it to proportional metrics; [SystemMono] loads a system file instead.
 */
object FontDiagnostics {
    const val TAG = "ShiepFont"

    fun platformReport(): String {
        val lines = ArrayList<String>(24)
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

        for (path in SystemMono.candidatePaths) {
            val file = File(path)
            if (!file.isFile) {
                lines += "file $path: missing"
                continue
            }
            if (!file.canRead()) {
                lines += "file $path: unreadable"
                continue
            }
            val tf = runCatching { Typeface.createFromFile(file) }.getOrNull()
            if (tf == null) {
                lines += "file $path: createFromFile failed"
                continue
            }
            lines += "file $path: ok ${SystemMono.measureLine(tf)}"
        }

        val chosen = SystemMono.resolution
        lines += "SystemMono.source=${chosen.source} monoLikely=${chosen.monoLikely}"
        lines += "  ${SystemMono.measureLine(chosen.typeface)}"

        if (Build.VERSION.SDK_INT >= 29) {
            val monoFiles = android.graphics.fonts.SystemFonts.getAvailableFonts()
                .mapNotNull { font -> font.file?.name }
                .filter { name -> name.contains("mono", ignoreCase = true) }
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
    val logFamily = SystemMono.fontFamily

    return remember(logTextStyle, resolver, measurer, logFamily) {
        val lines = ArrayList<String>(12)
        try {
            val state = resolver.resolve(
                fontFamily = logFamily,
                fontWeight = FontWeight.Normal,
                fontStyle = FontStyle.Normal,
                fontSynthesis = FontSynthesis.None,
            )
            val resolved = state.value
            lines += "Compose resolve(SystemMono): ${resolved?.javaClass?.name} $resolved"
            if (resolved is Typeface) {
                lines += "  ${SystemMono.measureLine(resolved)}"
            }
        } catch (t: Throwable) {
            lines += "Compose resolve failed: ${t.javaClass.simpleName}: ${t.message}"
        }

        val mi10 = measurer.measure(text = "iiiiiiiiii", style = logTextStyle)
        val mW10 = measurer.measure(text = "WWWWWWWWWW", style = logTextStyle)
        val monoUi = mi10.size.width == mW10.size.width
        lines += "Compose measure style=logMono: " +
            "10×i width=${mi10.size.width} 10×W width=${mW10.size.width} monoLikely=$monoUi"

        val report = lines.joinToString("\n")
        report.lineSequence().forEach { Log.i(FontDiagnostics.TAG, it) }
        report
    }
}
