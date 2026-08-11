package io.github.yan233th.shiepknot.ui.theme

import android.graphics.Paint
import android.graphics.Typeface
import android.util.Log
import androidx.compose.ui.text.font.FontFamily
import java.io.File

/**
 * Resolve a **real** monospaced [Typeface] without shipping a font in the APK.
 *
 * Some OEMs (observed: OnePlus ColorOS, SDK 36) map the platform name
 * `"monospace"` / [Typeface.MONOSPACE] to a **proportional** face, while still
 * shipping [DroidSansMono.ttf] under `/system/fonts`. Prefer loading that file
 * (and a few common fallbacks) and only then fall back to the platform alias.
 */
object SystemMono {
    private const val TAG = "ShiepFont"

    /** Candidate absolute paths; first readable file with mono metrics wins. */
    val candidatePaths: List<String> = listOf(
        "/system/fonts/DroidSansMono.ttf",
        "/system/fonts/CutiveMono.ttf",
        "/system/fonts/RobotoMono-Regular.ttf",
        "/system/fonts/RobotoMono.ttf",
        "/system/product/fonts/DroidSansMono.ttf",
        "/product/fonts/DroidSansMono.ttf",
    )

    data class Resolution(
        /** Null only on host JVM unit tests with no Typeface stubs. */
        val typeface: Typeface?,
        val fontFamily: FontFamily,
        /** Human-readable source for diagnostics. */
        val source: String,
        val monoLikely: Boolean,
    )

    val resolution: Resolution by lazy { resolve() }

    val fontFamily: FontFamily get() = resolution.fontFamily

    fun resolve(): Resolution {
        for (path in candidatePaths) {
            val file = File(path)
            if (!file.isFile || !file.canRead()) continue
            val tf = runCatching { Typeface.createFromFile(file) }.getOrNull() ?: continue
            val mono = runCatching { isMonoMetrics(tf) }.getOrDefault(false)
            if (!mono) {
                Log.w(TAG, "system font file not mono metrics: $path")
                continue
            }
            Log.i(TAG, "Logs mono from file: $path")
            return Resolution(
                typeface = tf,
                fontFamily = FontFamily(tf),
                source = "file:$path",
                monoLikely = true,
            )
        }

        val alias = Typeface.MONOSPACE ?: Typeface.DEFAULT
        if (alias == null) {
            // Host unit tests: Android Typeface stubs are null.
            return Resolution(
                typeface = null,
                fontFamily = FontFamily.Monospace,
                source = "host:FontFamily.Monospace",
                monoLikely = false,
            )
        }
        val mono = runCatching { isMonoMetrics(alias) }.getOrDefault(false)
        Log.w(
            TAG,
            "Logs mono fallback Typeface.MONOSPACE monoLikely=$mono " +
                "(no usable system mono file among ${candidatePaths.size} candidates)",
        )
        return Resolution(
            typeface = alias,
            fontFamily = FontFamily.Monospace,
            source = "alias:Typeface.MONOSPACE",
            monoLikely = mono,
        )
    }

    fun isMonoMetrics(typeface: Typeface, textSize: Float = 40f): Boolean {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.typeface = typeface
            this.textSize = textSize
        }
        val wi = paint.measureText("i")
        val wW = paint.measureText("W")
        return kotlin.math.abs(wi - wW) < 0.5f
    }

    fun measureLine(typeface: Typeface, textSize: Float = 40f): String {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.typeface = typeface
            this.textSize = textSize
        }
        val wi = paint.measureText("i")
        val wW = paint.measureText("W")
        return "i=${"%.2f".format(wi)} W=${"%.2f".format(wW)} " +
            "monoLikely=${kotlin.math.abs(wi - wW) < 0.5f}"
    }
}
