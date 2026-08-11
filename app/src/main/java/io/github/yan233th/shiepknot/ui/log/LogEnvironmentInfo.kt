package io.github.yan233th.shiepknot.ui.log

import android.content.Context
import android.content.pm.ApplicationInfo
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import io.github.yan233th.shiepknot.runtime.RollingLog
import io.github.yan233th.shiepknot.runtime.TunnelPhase
import io.github.yan233th.shiepknot.ui.theme.SystemMono
import java.io.File
import java.util.Locale

/**
 * Formal Logs environment probe: app, device, typeface, buffer, session meta.
 * Not Pipeline session output — diagnostic metadata for the Logs destination.
 */
object LogEnvironmentInfo {
    const val TAG = "ShiepFont"

    data class Metrics(
        val i: Float,
        val w: Float,
    ) {
        val monoLikely: Boolean get() = kotlin.math.abs(i - w) < 0.5f
        fun label(): String =
            "i=${"%.1f".format(i)} W=${"%.1f".format(w)} " +
                if (monoLikely) "monospace" else "proportional"
    }

    data class Candidate(
        val path: String,
        val name: String,
        val status: String,
    )

    data class Snapshot(
        val packageName: String,
        val versionName: String,
        val versionCode: Long,
        val debuggable: Boolean,
        val abis: List<String>,
        val manufacturer: String,
        val model: String,
        val device: String,
        val sdk: Int,
        val release: String,
        val densityDpi: Int,
        val density: Float,
        val locale: String,
        val monoSource: String,
        val monoLabel: String,
        val monoMetrics: Metrics,
        val aliasMetrics: Metrics,
        val composeMetricsOk: Boolean,
        val composeIWidth: Int,
        val composeWWidth: Int,
        val candidates: List<Candidate>,
        val bufferMaxChars: Int,
        val bufferUsedChars: Int,
        val sessionId: Long,
        val tunnelPhase: TunnelPhase,
        val logLineEstimate: Int,
    ) {
        val deviceLabel: String
            get() = listOf(manufacturer, model).filter { it.isNotBlank() }.joinToString(" ")
                .ifBlank { "unknown device" }

        val monoMetricsOk: Boolean get() = monoMetrics.monoLikely
        val aliasBroken: Boolean get() = !aliasMetrics.monoLikely

        fun summaryLine(): String {
            val mono = if (monoMetricsOk) "mono ok" else "mono bad"
            val alias = if (aliasBroken) "alias broken" else "alias ok"
            val bufPct = if (bufferMaxChars > 0) {
                (bufferUsedChars * 100L / bufferMaxChars).toInt()
            } else {
                0
            }
            return "typeface $monoLabel · $mono · $alias · buf $bufPct% · API $sdk · $deviceLabel"
        }

        fun detailText(): String = buildString {
            appendLine("── app ──")
            appendLine("package    $packageName")
            appendLine("version    $versionName ($versionCode)")
            appendLine("build      ${if (debuggable) "debuggable" else "release"}")
            appendLine(
                "abi        " +
                    if (abis.isEmpty()) "(unknown)" else abis.joinToString(),
            )
            appendLine()
            appendLine("── device ──")
            appendLine("name       $deviceLabel")
            appendLine("device     $device")
            appendLine("api        $sdk (Android $release)")
            appendLine("density    ${densityDpi}dpi · ${"%.2f".format(density)}x")
            appendLine("locale     $locale")
            appendLine()
            appendLine("── typeface ──")
            appendLine("active     $monoLabel")
            appendLine("source     $monoSource")
            appendLine("metrics    ${monoMetrics.label()}")
            appendLine(
                "alias      Typeface.MONOSPACE ${aliasMetrics.label()}" +
                    if (aliasBroken) " · ignored" else "",
            )
            appendLine(
                "compose    10×i=${composeIWidth}px 10×W=${composeWWidth}px " +
                    if (composeMetricsOk) "monospace" else "proportional",
            )
            appendLine()
            appendLine("── session ──")
            appendLine("phase      ${tunnelPhase.name.lowercase(Locale.US)}")
            appendLine("session    ${if (sessionId == 0L) "—" else sessionId}")
            appendLine(
                "buffer     $bufferUsedChars / $bufferMaxChars chars " +
                    "(${bufferMaxChars / 1024} KiB cap · RAM · not on disk)",
            )
            appendLine("lines      ~$logLineEstimate (approx)")
            appendLine()
            appendLine("── candidates ──")
            if (candidates.isEmpty()) {
                appendLine("(none configured)")
            } else {
                for (c in candidates) {
                    appendLine("${c.name.padEnd(22)} ${c.status}")
                }
            }
            appendLine()
            appendLine("── glyphs ──")
            appendLine("iiiiiiiiii")
            append("WWWWWWWWWW")
        }

        fun logToLogcat() {
            Log.i(TAG, summaryLine())
            detailText().lineSequence().forEach { Log.i(TAG, it) }
        }
    }

    fun measureTypeface(tf: Typeface, textSize: Float = 40f): Metrics {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = tf
            this.textSize = textSize
        }
        return Metrics(paint.measureText("i"), paint.measureText("W"))
    }

    fun platformPartial(context: Context): PlatformPartial {
        val pm = context.packageManager
        val pkg = context.packageName
        val pInfo = runCatching {
            if (Build.VERSION.SDK_INT >= 33) {
                pm.getPackageInfo(pkg, android.content.pm.PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(pkg, 0)
            }
        }.getOrNull()

        val versionCode = when {
            pInfo == null -> 0L
            Build.VERSION.SDK_INT >= 28 -> pInfo.longVersionCode
            else -> {
                @Suppress("DEPRECATION")
                pInfo.versionCode.toLong()
            }
        }
        val debuggable =
            (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0

        val aliasMetrics = measureTypeface(Typeface.MONOSPACE)
        val chosen = SystemMono.resolution
        val monoMetrics = measureTypeface(chosen.typeface)
        val activePath = chosen.source.removePrefix("file:")

        val candidates = SystemMono.candidatePaths.map { path ->
            val file = File(path)
            // Disambiguate same basenames under /system vs /product.
            val name = path
                .removePrefix("/system/fonts/")
                .removePrefix("/system/product/fonts/")
                .removePrefix("/product/fonts/")
                .let { short -> if (short == path) file.name else short }
            val status = when {
                !file.isFile -> "missing"
                !file.canRead() -> "unreadable"
                else -> {
                    val tf = runCatching { Typeface.createFromFile(file) }.getOrNull()
                    when {
                        tf == null -> "open failed"
                        !SystemMono.isMonoMetrics(tf) -> "proportional"
                        path == activePath -> "ok mono · active"
                        else -> "ok mono"
                    }
                }
            }
            Candidate(path = path, name = name, status = status)
        }

        val dm = context.resources.displayMetrics

        return PlatformPartial(
            packageName = pkg,
            versionName = pInfo?.versionName ?: "?",
            versionCode = versionCode,
            debuggable = debuggable,
            abis = Build.SUPPORTED_ABIS?.toList().orEmpty(),
            manufacturer = Build.MANUFACTURER.orEmpty(),
            model = Build.MODEL.orEmpty(),
            device = Build.DEVICE.orEmpty(),
            sdk = Build.VERSION.SDK_INT,
            release = Build.VERSION.RELEASE.orEmpty(),
            densityDpi = dm.densityDpi,
            density = dm.density,
            monoSource = chosen.source,
            monoLabel = sourceLabel(chosen.source),
            monoMetrics = monoMetrics,
            aliasMetrics = aliasMetrics,
            candidates = candidates,
            bufferMaxChars = RollingLog.DEFAULT_MAX_CHARS,
        )
    }

    private fun sourceLabel(source: String): String = when {
        source.startsWith("file:") -> File(source.removePrefix("file:")).name
        source.startsWith("alias:") -> source.removePrefix("alias:").substringAfterLast('.')
        else -> source
    }

    data class PlatformPartial(
        val packageName: String,
        val versionName: String,
        val versionCode: Long,
        val debuggable: Boolean,
        val abis: List<String>,
        val manufacturer: String,
        val model: String,
        val device: String,
        val sdk: Int,
        val release: String,
        val densityDpi: Int,
        val density: Float,
        val monoSource: String,
        val monoLabel: String,
        val monoMetrics: Metrics,
        val aliasMetrics: Metrics,
        val candidates: List<Candidate>,
        val bufferMaxChars: Int,
    )
}

/**
 * Completes [LogEnvironmentInfo.Snapshot] with Compose measure + live buffer/session.
 */
@Composable
fun rememberLogEnvironmentInfo(
    logTextStyle: TextStyle,
    logText: String,
    sessionId: Long,
    tunnelPhase: TunnelPhase,
): LogEnvironmentInfo.Snapshot {
    val context = LocalContext.current
    val resolver = LocalFontFamilyResolver.current
    val measurer = rememberTextMeasurer()
    val logFamily = SystemMono.fontFamily
    val partial = remember(context.applicationContext) {
        LogEnvironmentInfo.platformPartial(context.applicationContext)
    }

    val composePart = remember(logTextStyle, resolver, measurer, logFamily) {
        val mi10 = measurer.measure(text = "iiiiiiiiii", style = logTextStyle)
        val mW10 = measurer.measure(text = "WWWWWWWWWW", style = logTextStyle)
        runCatching {
            resolver.resolve(
                fontFamily = logFamily,
                fontWeight = FontWeight.Normal,
                fontStyle = FontStyle.Normal,
                fontSynthesis = FontSynthesis.None,
            ).value
        }
        Triple(mi10.size.width, mW10.size.width, mi10.size.width == mW10.size.width)
    }

    val bufferUsed = logText.length
    val lineEstimate = if (logText.isEmpty()) {
        0
    } else {
        1 + logText.count { it == '\n' }
    }
    val locale = remember { Locale.getDefault().toLanguageTag() }

    val snapshot = remember(
        partial,
        composePart,
        bufferUsed,
        lineEstimate,
        sessionId,
        tunnelPhase,
        locale,
    ) {
        val (iW, wW, composeOk) = composePart
        LogEnvironmentInfo.Snapshot(
            packageName = partial.packageName,
            versionName = partial.versionName,
            versionCode = partial.versionCode,
            debuggable = partial.debuggable,
            abis = partial.abis,
            manufacturer = partial.manufacturer,
            model = partial.model,
            device = partial.device,
            sdk = partial.sdk,
            release = partial.release,
            densityDpi = partial.densityDpi,
            density = partial.density,
            locale = locale,
            monoSource = partial.monoSource,
            monoLabel = partial.monoLabel,
            monoMetrics = partial.monoMetrics,
            aliasMetrics = partial.aliasMetrics,
            composeMetricsOk = composeOk,
            composeIWidth = iW,
            composeWWidth = wW,
            candidates = partial.candidates,
            bufferMaxChars = partial.bufferMaxChars,
            bufferUsedChars = bufferUsed,
            sessionId = sessionId,
            tunnelPhase = tunnelPhase,
            logLineEstimate = lineEstimate,
        )
    }

    // Identity fields only — avoid spamming logcat on every buffer append.
    LaunchedEffect(partial.monoSource, partial.sdk, composePart) {
        snapshot.logToLogcat()
    }

    return snapshot
}
