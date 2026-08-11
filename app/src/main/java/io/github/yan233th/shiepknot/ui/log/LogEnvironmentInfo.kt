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
 * Logs environment probe — mid-size diagnostics (not a one-liner, not 80 lines).
 */
object LogEnvironmentInfo {
    const val TAG = "ShiepFont"

    data class Metrics(val i: Float, val w: Float) {
        val monoLikely: Boolean get() = kotlin.math.abs(i - w) < 0.5f
        fun short(): String =
            "i=${"%.0f".format(i)}/W=${"%.0f".format(w)} " +
                if (monoLikely) "mono" else "prop"
    }

    data class Snapshot(
        val versionName: String,
        val versionCode: Long,
        val debuggable: Boolean,
        val minSdk: Int,
        val targetSdk: Int,
        val packageName: String,
        val abis: String,
        val hevPresent: Boolean,
        val deviceLabel: String,
        val sdk: Int,
        val release: String,
        val display: String,
        val locale: String,
        val monoLabel: String,
        val monoSource: String,
        val monoMetrics: Metrics,
        val aliasMetrics: Metrics,
        val composeOk: Boolean,
        val composeIW: Int,
        val composeWW: Int,
        /** Compact candidate lines: "DroidSansMono ACTIVE mono" / "CutiveMono ok" / "Roboto missing" */
        val candidateSummary: List<String>,
        val bufferMax: Int,
        val bufferUsed: Int,
        val lineEstimate: Int,
        val sessionId: Long,
        val phase: TunnelPhase,
        val detail: String,
    ) {
        private val bufPct: Int
            get() = if (bufferMax > 0) ((bufferUsed * 100L) / bufferMax).toInt() else 0

        /** ~3 lines when collapsed. */
        fun summaryText(): String = buildString {
            appendLine("$deviceLabel · API $sdk · v$versionName")
            appendLine(
                "typeface $monoLabel · ${if (monoMetrics.monoLikely) "mono" else "BAD"} · " +
                    "alias ${if (aliasMetrics.monoLikely) "ok" else "BROKEN"}",
            )
            append(
                "${phase.name.lowercase(Locale.US)} · " +
                    "buf $bufferUsed/$bufferMax ($bufPct%) · " +
                    if (composeOk) "compose mono" else "compose BAD",
            )
        }

        /**
         * Expanded body: aim ~18–22 lines of high-signal fields.
         * (Previous dump was ~80+; collapsed was ~1.5 — this is the middle.)
         */
        fun detailText(): String = buildString {
            fun line(s: String) {
                appendLine(s)
            }

            line("app      $packageName")
            line("version  $versionName ($versionCode)  ${if (debuggable) "debug" else "release"}")
            line("sdk      min=$minSdk target=$targetSdk device=$sdk (Android $release)")
            line("abi      $abis")
            line("hev.so   ${if (hevPresent) "present" else "MISSING"}")
            line("device   $deviceLabel")
            line("display  $display  locale=$locale")
            line("typeface $monoLabel")
            line("source   $monoSource")
            line("metrics  active ${monoMetrics.short()} · alias ${aliasMetrics.short()}")
            line(
                "compose  10×i=${composeIW}px 10×W=${composeWW}px " +
                    if (composeOk) "mono" else "PROPORTIONAL",
            )
            line("phase    ${phase.name.lowercase(Locale.US)}  session=${if (sessionId == 0L) "—" else sessionId}")
            if (detail.isNotBlank()) {
                line("detail   ${detail.take(120)}${if (detail.length > 120) "…" else ""}")
            }
            line("buffer   $bufferUsed / $bufferMax chars ($bufPct%) · ~$lineEstimate lines · RAM only")
            line("fonts    ${candidateSummary.joinToString(" · ")}")
            line("glyphs   iiiiiiiiii")
            append("         WWWWWWWWWW")
        }

        fun logToLogcat() {
            Log.i(TAG, "── Log environment ──")
            detailText().lineSequence().forEach { Log.i(TAG, it) }
        }
    }

    fun measure(tf: Typeface): Metrics {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = tf
            textSize = 40f
        }
        return Metrics(p.measureText("i"), p.measureText("W"))
    }

    fun platformPartial(context: Context): PlatformPartial {
        val pkg = context.packageName
        val appInfo = context.applicationInfo
        val pInfo = runCatching {
            if (Build.VERSION.SDK_INT >= 33) {
                context.packageManager.getPackageInfo(
                    pkg,
                    android.content.pm.PackageManager.PackageInfoFlags.of(0),
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(pkg, 0)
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

        val chosen = SystemMono.resolution
        val activePath = chosen.source.removePrefix("file:")
        val candidates = SystemMono.candidatePaths.mapNotNull { path ->
            val file = File(path)
            val name = file.name.removeSuffix(".ttf").removeSuffix(".otf")
            when {
                !file.isFile -> null // skip missing to keep the list short
                else -> {
                    val tf = runCatching { Typeface.createFromFile(file) }.getOrNull()
                    when {
                        tf == null -> "$name open-fail"
                        !SystemMono.isMonoMetrics(tf) -> "$name prop"
                        path == activePath -> "$name ACTIVE"
                        else -> "$name ok"
                    }
                }
            }
        }.distinct()

        // Always mention missing first-choice if absent
        val droid = File("/system/fonts/DroidSansMono.ttf")
        val extraMissing = if (!droid.isFile) listOf("DroidSansMono missing") else emptyList()

        val dm = context.resources.displayMetrics
        val hev = File(appInfo.nativeLibraryDir, "libhev-socks5-tunnel.so").isFile

        return PlatformPartial(
            versionName = pInfo?.versionName ?: "?",
            versionCode = versionCode,
            debuggable = (appInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0,
            minSdk = appInfo.minSdkVersion,
            targetSdk = appInfo.targetSdkVersion,
            packageName = pkg,
            abis = Build.SUPPORTED_ABIS?.joinToString().orEmpty(),
            hevPresent = hev,
            deviceLabel = listOf(Build.BRAND, Build.MODEL)
                .filter { !it.isNullOrBlank() }
                .joinToString(" ")
                .ifBlank { "unknown" },
            sdk = Build.VERSION.SDK_INT,
            release = Build.VERSION.RELEASE.orEmpty(),
            display = "${dm.widthPixels}x${dm.heightPixels} ${dm.densityDpi}dpi",
            locale = Locale.getDefault().toLanguageTag(),
            monoLabel = when {
                chosen.source.startsWith("file:") -> File(activePath).name
                else -> "MONOSPACE"
            },
            monoSource = chosen.source,
            monoMetrics = measure(chosen.typeface),
            aliasMetrics = measure(Typeface.MONOSPACE),
            candidateSummary = (candidates + extraMissing).ifEmpty { listOf("(no mono files)") },
            bufferMax = RollingLog.DEFAULT_MAX_CHARS,
        )
    }

    data class PlatformPartial(
        val versionName: String,
        val versionCode: Long,
        val debuggable: Boolean,
        val minSdk: Int,
        val targetSdk: Int,
        val packageName: String,
        val abis: String,
        val hevPresent: Boolean,
        val deviceLabel: String,
        val sdk: Int,
        val release: String,
        val display: String,
        val locale: String,
        val monoLabel: String,
        val monoSource: String,
        val monoMetrics: Metrics,
        val aliasMetrics: Metrics,
        val candidateSummary: List<String>,
        val bufferMax: Int,
    )
}

@Composable
fun rememberLogEnvironmentInfo(
    logTextStyle: TextStyle,
    logText: String,
    sessionId: Long,
    tunnelPhase: TunnelPhase,
    tunnelDetail: String,
): LogEnvironmentInfo.Snapshot {
    val context = LocalContext.current
    val resolver = LocalFontFamilyResolver.current
    val measurer = rememberTextMeasurer()
    val logFamily = SystemMono.fontFamily
    val partial = remember(context.applicationContext) {
        LogEnvironmentInfo.platformPartial(context.applicationContext)
    }

    val compose = remember(logTextStyle, resolver, measurer, logFamily) {
        val mi = measurer.measure("iiiiiiiiii", logTextStyle)
        val mW = measurer.measure("WWWWWWWWWW", logTextStyle)
        runCatching {
            resolver.resolve(
                fontFamily = logFamily,
                fontWeight = FontWeight.Normal,
                fontStyle = FontStyle.Normal,
                fontSynthesis = FontSynthesis.None,
            ).value
        }
        Triple(mi.size.width, mW.size.width, mi.size.width == mW.size.width)
    }

    val used = logText.length
    val lines = if (logText.isEmpty()) 0 else 1 + logText.count { it == '\n' }

    val snapshot = remember(
        partial, compose, used, lines, sessionId, tunnelPhase, tunnelDetail,
    ) {
        val (iw, ww, ok) = compose
        LogEnvironmentInfo.Snapshot(
            versionName = partial.versionName,
            versionCode = partial.versionCode,
            debuggable = partial.debuggable,
            minSdk = partial.minSdk,
            targetSdk = partial.targetSdk,
            packageName = partial.packageName,
            abis = partial.abis,
            hevPresent = partial.hevPresent,
            deviceLabel = partial.deviceLabel,
            sdk = partial.sdk,
            release = partial.release,
            display = partial.display,
            locale = partial.locale,
            monoLabel = partial.monoLabel,
            monoSource = partial.monoSource,
            monoMetrics = partial.monoMetrics,
            aliasMetrics = partial.aliasMetrics,
            composeOk = ok,
            composeIW = iw,
            composeWW = ww,
            candidateSummary = partial.candidateSummary,
            bufferMax = partial.bufferMax,
            bufferUsed = used,
            lineEstimate = lines,
            sessionId = sessionId,
            phase = tunnelPhase,
            detail = tunnelDetail,
        )
    }

    LaunchedEffect(partial.monoSource, partial.sdk, compose) {
        snapshot.logToLogcat()
    }

    return snapshot
}
