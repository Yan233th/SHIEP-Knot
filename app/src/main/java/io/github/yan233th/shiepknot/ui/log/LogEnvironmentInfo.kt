package io.github.yan233th.shiepknot.ui.log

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
import io.github.yan233th.shiepknot.runtime.RollingLog
import io.github.yan233th.shiepknot.ui.theme.SystemMono
import java.io.File

/**
 * Formal Logs environment probe: typeface resolution, metrics, buffer policy.
 * Not session Pipeline output — diagnostic metadata for the Logs destination.
 */
object LogEnvironmentInfo {
    const val TAG = "ShiepFont"

    data class Snapshot(
        val manufacturer: String,
        val model: String,
        val sdk: Int,
        /** Full SystemMono source (`file:…` or `alias:…`). */
        val monoSource: String,
        /** Short label for UI (file basename or `MONOSPACE`). */
        val monoLabel: String,
        val monoMetricsOk: Boolean,
        /** Platform [Typeface.MONOSPACE] metrics (often wrong on some OEMs). */
        val aliasMetricsOk: Boolean,
        /** Compose text measure of log style (10×i vs 10×W). */
        val composeMetricsOk: Boolean,
        val composeIWidth: Int,
        val composeWWidth: Int,
        /** Candidate system mono files that exist, are readable, and pass mono metrics. */
        val availableMonoFiles: List<String>,
        val bufferMaxChars: Int,
    ) {
        val deviceLabel: String
            get() = listOf(manufacturer, model).filter { it.isNotBlank() }.joinToString(" ")
                .ifBlank { "unknown device" }

        val aliasBroken: Boolean get() = !aliasMetricsOk

        /** One-line summary for collapsed chrome. */
        fun summaryLine(): String {
            val mono = if (monoMetricsOk) "mono ok" else "mono bad"
            val alias = if (aliasBroken) "alias broken" else "alias ok"
            return "typeface $monoLabel · $mono · $alias · API $sdk · $deviceLabel"
        }

        /** Multi-line detail for expanded panel (English, key=value-ish). */
        fun detailText(): String = buildString {
            appendLine("device     $deviceLabel")
            appendLine("api        $sdk")
            appendLine("typeface   $monoLabel")
            appendLine("source     $monoSource")
            appendLine("metrics    ${if (monoMetricsOk) "monospace" else "proportional"}")
            appendLine(
                "alias      Typeface.MONOSPACE " +
                    if (aliasMetricsOk) "monospace" else "proportional (ignored)",
            )
            appendLine(
                "compose    10×i=${composeIWidth}px 10×W=${composeWWidth}px " +
                    if (composeMetricsOk) "monospace" else "proportional",
            )
            appendLine(
                "buffer     ${bufferMaxChars / 1024} KiB RAM · not on disk",
            )
            appendLine(
                "candidates " +
                    if (availableMonoFiles.isEmpty()) "(none)"
                    else availableMonoFiles.joinToString(),
            )
            appendLine("glyphs     iiiiiiiiii")
            append("           WWWWWWWWWW")
        }

        fun logToLogcat() {
            Log.i(TAG, summaryLine())
            detailText().lineSequence().forEach { Log.i(TAG, it) }
        }
    }

    fun platformPartial(): PlatformPartial {
        val aliasOk = SystemMono.isMonoMetrics(Typeface.MONOSPACE)
        val chosen = SystemMono.resolution
        val available = SystemMono.candidatePaths.mapNotNull { path ->
            val file = File(path)
            if (!file.isFile || !file.canRead()) return@mapNotNull null
            val tf = runCatching { Typeface.createFromFile(file) }.getOrNull()
                ?: return@mapNotNull null
            if (!SystemMono.isMonoMetrics(tf)) return@mapNotNull null
            file.name
        }.distinct()

        return PlatformPartial(
            manufacturer = Build.MANUFACTURER.orEmpty(),
            model = Build.MODEL.orEmpty(),
            sdk = Build.VERSION.SDK_INT,
            monoSource = chosen.source,
            monoLabel = sourceLabel(chosen.source),
            monoMetricsOk = chosen.monoLikely,
            aliasMetricsOk = aliasOk,
            availableMonoFiles = available,
            bufferMaxChars = RollingLog.DEFAULT_MAX_CHARS,
        )
    }

    private fun sourceLabel(source: String): String = when {
        source.startsWith("file:") -> File(source.removePrefix("file:")).name
        source.startsWith("alias:") -> source.removePrefix("alias:").substringAfterLast('.')
        else -> source
    }

    data class PlatformPartial(
        val manufacturer: String,
        val model: String,
        val sdk: Int,
        val monoSource: String,
        val monoLabel: String,
        val monoMetricsOk: Boolean,
        val aliasMetricsOk: Boolean,
        val availableMonoFiles: List<String>,
        val bufferMaxChars: Int,
    )
}

/**
 * Completes [LogEnvironmentInfo.Snapshot] with Compose measure results.
 */
@Composable
fun rememberLogEnvironmentInfo(logTextStyle: TextStyle): LogEnvironmentInfo.Snapshot {
    val resolver = LocalFontFamilyResolver.current
    val measurer = rememberTextMeasurer()
    val logFamily = SystemMono.fontFamily
    val partial = remember { LogEnvironmentInfo.platformPartial() }

    return remember(logTextStyle, resolver, measurer, logFamily, partial) {
        val mi10 = measurer.measure(text = "iiiiiiiiii", style = logTextStyle)
        val mW10 = measurer.measure(text = "WWWWWWWWWW", style = logTextStyle)
        val composeOk = mi10.size.width == mW10.size.width

        // Touch resolver so OEM bugs surface in logcat if resolve throws.
        runCatching {
            resolver.resolve(
                fontFamily = logFamily,
                fontWeight = FontWeight.Normal,
                fontStyle = FontStyle.Normal,
                fontSynthesis = FontSynthesis.None,
            ).value
        }

        LogEnvironmentInfo.Snapshot(
            manufacturer = partial.manufacturer,
            model = partial.model,
            sdk = partial.sdk,
            monoSource = partial.monoSource,
            monoLabel = partial.monoLabel,
            monoMetricsOk = partial.monoMetricsOk,
            aliasMetricsOk = partial.aliasMetricsOk,
            composeMetricsOk = composeOk,
            composeIWidth = mi10.size.width,
            composeWWidth = mW10.size.width,
            availableMonoFiles = partial.availableMonoFiles,
            bufferMaxChars = partial.bufferMaxChars,
        ).also { it.logToLogcat() }
    }
}
