package io.github.yan233th.shiepknot.ui.log

import android.app.ActivityManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.os.Process
import android.os.SystemClock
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/**
 * Formal Logs environment probe — richer diagnostic dump for support / OEM quirks.
 * Not Pipeline session output.
 */
object LogEnvironmentInfo {
    const val TAG = "ShiepFont"

    data class Metrics(
        val i: Float,
        val w: Float,
    ) {
        val monoLikely: Boolean get() = kotlin.math.abs(i - w) < 0.5f
        fun label(): String =
            "i=${"%.2f".format(i)} W=${"%.2f".format(w)} → " +
                if (monoLikely) "monospace" else "PROPORTIONAL"
    }

    data class Candidate(
        val path: String,
        val status: String,
        val bytes: Long?,
        val metrics: Metrics?,
    )

    data class Snapshot(
        // app
        val packageName: String,
        val versionName: String,
        val versionCode: Long,
        val debuggable: Boolean,
        val minSdk: Int,
        val targetSdk: Int,
        val installer: String,
        val sourceDir: String,
        val nativeLibraryDir: String,
        val dataDir: String,
        val firstInstallAt: String,
        val lastUpdateAt: String,
        val abisPrimary: List<String>,
        val abisSupported: List<String>,
        val hevNativePresent: Boolean,
        val hevNativePath: String?,
        // process
        val pid: Int,
        val uid: Int,
        val processName: String,
        val javaMaxMb: Long,
        val javaUsedMb: Long,
        // device
        val manufacturer: String,
        val brand: String,
        val model: String,
        val device: String,
        val product: String,
        val board: String,
        val hardware: String,
        val fingerprint: String,
        val securityPatch: String,
        val sdk: Int,
        val release: String,
        val codename: String,
        val displayPx: String,
        val densityDpi: Int,
        val density: Float,
        val scaledDensity: Float,
        val fontScale: Float,
        val locale: String,
        val timezone: String,
        val uptime: String,
        val memTotalMb: Long,
        val memAvailMb: Long,
        val lowRam: Boolean,
        // typeface
        val monoSource: String,
        val monoLabel: String,
        val monoMetrics: Metrics,
        val monoFileBytes: Long?,
        val aliasMetrics: Metrics,
        val defaultMetrics: Metrics,
        val sansMetrics: Metrics,
        val composeMetricsOk: Boolean,
        val composeIWidth: Int,
        val composeWWidth: Int,
        val logFontSizeSp: String,
        val candidates: List<Candidate>,
        val systemMonoFiles: List<String>,
        // session / buffer
        val bufferMaxChars: Int,
        val bufferUsedChars: Int,
        val sessionId: Long,
        val tunnelPhase: TunnelPhase,
        val tunnelDetail: String,
        val logLineEstimate: Int,
        val logBytesUtf8Approx: Int,
    ) {
        val deviceLabel: String
            get() = listOf(brand.ifBlank { manufacturer }, model)
                .filter { it.isNotBlank() }
                .joinToString(" ")
                .ifBlank { "unknown device" }

        val monoMetricsOk: Boolean get() = monoMetrics.monoLikely
        val aliasBroken: Boolean get() = !aliasMetrics.monoLikely

        fun summaryText(): String {
            val mono = if (monoMetricsOk) "mono ok" else "mono BAD"
            val alias = if (aliasBroken) "alias BROKEN" else "alias ok"
            val bufPct = pct(bufferUsedChars, bufferMaxChars)
            return buildString {
                appendLine("$deviceLabel · API $sdk / Android $release")
                appendLine("typeface $monoLabel · $mono · $alias")
                appendLine(
                    "session ${tunnelPhase.name.lowercase(Locale.US)} · " +
                        "buf $bufferUsedChars/$bufferMaxChars ($bufPct%) · " +
                        "v$versionName",
                )
                append("tap to expand full environment")
            }
        }

        fun detailText(): String = buildString {
            fun kv(key: String, value: String) {
                append(key.padEnd(14))
                append(value)
                append('\n')
            }

            appendLine("════════ app ════════")
            kv("package", packageName)
            kv("version", "$versionName  code=$versionCode")
            kv("sdk range", "min=$minSdk  target=$targetSdk  compile-host=device $sdk")
            kv("build", if (debuggable) "DEBUGGABLE" else "release (non-debuggable)")
            kv("installer", installer.ifBlank { "(unknown / sideload)" })
            kv("apk", sourceDir)
            kv("nativeDir", nativeLibraryDir)
            kv("dataDir", dataDir)
            kv("installed", firstInstallAt)
            kv("updated", lastUpdateAt)
            kv("abi app", abisPrimary.joinToString().ifBlank { "?" })
            kv("abi device", abisSupported.joinToString().ifBlank { "?" })
            kv(
                "hev .so",
                if (hevNativePresent) "present  ${hevNativePath.orEmpty()}"
                else "MISSING under nativeLibraryDir",
            )

            appendLine("════════ process ════════")
            kv("pid/uid", "$pid / $uid")
            kv("process", processName)
            kv("java heap", "${javaUsedMb} / ${javaMaxMb} MiB used/max")

            appendLine("════════ device ════════")
            kv("name", deviceLabel)
            kv("brand", brand)
            kv("manufacturer", manufacturer)
            kv("model", model)
            kv("device", device)
            kv("product", product)
            kv("board", board)
            kv("hardware", hardware)
            kv("fingerprint", fingerprint)
            kv("patch", securityPatch.ifBlank { "?" })
            kv("android", "$release  API $sdk  codename=$codename")
            kv("display", "$displayPx  ${densityDpi}dpi  density=${"%.2f".format(density)}  scaled=${"%.2f".format(scaledDensity)}")
            kv("fontScale", fontScale.toString())
            kv("locale", locale)
            kv("timezone", timezone)
            kv("uptime", uptime)
            kv(
                "memory",
                "${memAvailMb} / ${memTotalMb} MiB avail/total" +
                    if (lowRam) "  LOW_RAM" else "",
            )

            appendLine("════════ typeface ════════")
            kv("active", monoLabel)
            kv("source", monoSource)
            kv(
                "file size",
                monoFileBytes?.let { formatBytes(it) } ?: "(n/a — alias or unknown)",
            )
            kv("metrics", monoMetrics.label())
            kv("alias MONO", aliasMetrics.label() + if (aliasBroken) "  ← ignored by SystemMono" else "")
            kv("DEFAULT", defaultMetrics.label())
            kv("SANS", sansMetrics.label())
            kv(
                "compose",
                "10×i=${composeIWidth}px  10×W=${composeWWidth}px  " +
                    if (composeMetricsOk) "monospace" else "PROPORTIONAL",
            )
            kv("log style", logFontSizeSp)

            appendLine("── SystemMono candidates (font-level fallback order) ──")
            for ((index, c) in candidates.withIndex()) {
                val size = c.bytes?.let { formatBytes(it) } ?: "-"
                val m = c.metrics?.label() ?: "-"
                appendLine("  [${index + 1}] ${c.status}")
                appendLine("      ${c.path}")
                appendLine("      size=$size  $m")
            }

            appendLine("── system fonts matching *mono* (SystemFonts) ──")
            if (systemMonoFiles.isEmpty()) {
                appendLine("  (none reported / API < 29)")
            } else {
                for (f in systemMonoFiles) {
                    appendLine("  $f")
                }
            }

            appendLine("════════ session / logs buffer ════════")
            kv("phase", tunnelPhase.name.lowercase(Locale.US))
            kv("session", if (sessionId == 0L) "(none)" else sessionId.toString())
            kv("detail", tunnelDetail.ifBlank { "(empty)" })
            kv(
                "buffer",
                "$bufferUsedChars / $bufferMaxChars chars  " +
                    "(${formatBytes(bufferMaxChars.toLong())} cap, RAM only, not on disk)",
            )
            kv("fill", "${pct(bufferUsedChars, bufferMaxChars)}%")
            kv("lines", "~$logLineEstimate (newline count + 1 if non-empty)")
            kv("approx utf8", formatBytes(logBytesUtf8Approx.toLong()))

            appendLine("════════ glyph check (should match width if mono) ════════")
            appendLine("iiiiiiiiii")
            appendLine("WWWWWWWWWW")
            appendLine("0123456789")
            appendLine("||||||||||")
            append("lIlIlIlIlI")
        }

        fun logToLogcat() {
            Log.i(TAG, "── Log environment ──")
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
        val appInfo = context.applicationInfo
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
        val debuggable = (appInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        val installer = runCatching {
            if (Build.VERSION.SDK_INT >= 30) {
                pm.getInstallSourceInfo(pkg).installingPackageName
            } else {
                @Suppress("DEPRECATION")
                pm.getInstallerPackageName(pkg)
            }
        }.getOrNull().orEmpty()

        val df = SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US)
        val firstInstall = pInfo?.firstInstallTime?.let { df.format(Date(it)) } ?: "?"
        val lastUpdate = pInfo?.lastUpdateTime?.let { df.format(Date(it)) } ?: "?"

        val aliasMetrics = measureTypeface(Typeface.MONOSPACE)
        val defaultMetrics = measureTypeface(Typeface.DEFAULT)
        val sansMetrics = measureTypeface(Typeface.SANS_SERIF)
        val chosen = SystemMono.resolution
        val monoMetrics = measureTypeface(chosen.typeface)
        val activePath = chosen.source.removePrefix("file:")
        val monoFile = activePath.takeIf { chosen.source.startsWith("file:") }?.let { File(it) }
        val monoFileBytes = monoFile?.takeIf { it.isFile }?.length()

        val candidates = SystemMono.candidatePaths.map { path ->
            val file = File(path)
            when {
                !file.isFile -> Candidate(path, "missing", null, null)
                !file.canRead() -> Candidate(path, "unreadable", file.length(), null)
                else -> {
                    val tf = runCatching { Typeface.createFromFile(file) }.getOrNull()
                    when {
                        tf == null -> Candidate(path, "open failed", file.length(), null)
                        !SystemMono.isMonoMetrics(tf) ->
                            Candidate(path, "present but PROPORTIONAL", file.length(), measureTypeface(tf))
                        path == activePath ->
                            Candidate(path, "OK mono · ACTIVE", file.length(), measureTypeface(tf))
                        else ->
                            Candidate(path, "OK mono", file.length(), measureTypeface(tf))
                    }
                }
            }
        }

        val systemMonoFiles = if (Build.VERSION.SDK_INT >= 29) {
            android.graphics.fonts.SystemFonts.getAvailableFonts()
                .mapNotNull { font ->
                    val f = font.file ?: return@mapNotNull null
                    val name = f.name
                    if (name.contains("mono", ignoreCase = true)) {
                        "${f.absolutePath} (${formatBytes(f.length())})"
                    } else {
                        null
                    }
                }
                .distinct()
                .sorted()
        } else {
            emptyList()
        }

        val dm = context.resources.displayMetrics
        val cfg = context.resources.configuration
        val fontScale = cfg.fontScale
        val displayPx = "${dm.widthPixels}x${dm.heightPixels}"

        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        val memTotalMb = mi.totalMem / (1024 * 1024)
        val memAvailMb = mi.availMem / (1024 * 1024)

        val rt = Runtime.getRuntime()
        val javaMaxMb = rt.maxMemory() / (1024 * 1024)
        val javaUsedMb = (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024)

        val hevName = "libhev-socks5-tunnel.so"
        val hevFile = File(appInfo.nativeLibraryDir, hevName)
        val hevPresent = hevFile.isFile

        val processName = runCatching {
            if (Build.VERSION.SDK_INT >= 28) {
                Application.getProcessName()
            } else {
                pkg
            }
        }.getOrDefault(pkg)

        return PlatformPartial(
            packageName = pkg,
            versionName = pInfo?.versionName ?: "?",
            versionCode = versionCode,
            debuggable = debuggable,
            minSdk = appInfo.minSdkVersion,
            targetSdk = appInfo.targetSdkVersion,
            installer = installer.orEmpty(),
            sourceDir = appInfo.sourceDir.orEmpty(),
            nativeLibraryDir = appInfo.nativeLibraryDir.orEmpty(),
            dataDir = appInfo.dataDir.orEmpty(),
            firstInstallAt = firstInstall,
            lastUpdateAt = lastUpdate,
            abisPrimary = Build.SUPPORTED_ABIS?.toList().orEmpty(),
            abisSupported = Build.SUPPORTED_ABIS?.toList().orEmpty(),
            hevNativePresent = hevPresent,
            hevNativePath = hevFile.takeIf { it.isFile }?.absolutePath,
            pid = Process.myPid(),
            uid = Process.myUid(),
            processName = processName,
            javaMaxMb = javaMaxMb,
            javaUsedMb = javaUsedMb,
            manufacturer = Build.MANUFACTURER.orEmpty(),
            brand = Build.BRAND.orEmpty(),
            model = Build.MODEL.orEmpty(),
            device = Build.DEVICE.orEmpty(),
            product = Build.PRODUCT.orEmpty(),
            board = Build.BOARD.orEmpty(),
            hardware = Build.HARDWARE.orEmpty(),
            fingerprint = Build.FINGERPRINT.orEmpty(),
            securityPatch = Build.VERSION.SECURITY_PATCH.orEmpty(),
            sdk = Build.VERSION.SDK_INT,
            release = Build.VERSION.RELEASE.orEmpty(),
            codename = Build.VERSION.CODENAME.orEmpty(),
            displayPx = displayPx,
            densityDpi = dm.densityDpi,
            density = dm.density,
            scaledDensity = dm.scaledDensity,
            fontScale = fontScale,
            locale = Locale.getDefault().toLanguageTag(),
            timezone = TimeZone.getDefault().id,
            uptime = formatDuration(SystemClock.elapsedRealtime()),
            memTotalMb = memTotalMb,
            memAvailMb = memAvailMb,
            lowRam = mi.lowMemory,
            monoSource = chosen.source,
            monoLabel = sourceLabel(chosen.source),
            monoMetrics = monoMetrics,
            monoFileBytes = monoFileBytes,
            aliasMetrics = aliasMetrics,
            defaultMetrics = defaultMetrics,
            sansMetrics = sansMetrics,
            candidates = candidates,
            systemMonoFiles = systemMonoFiles,
            bufferMaxChars = RollingLog.DEFAULT_MAX_CHARS,
        )
    }

    private fun sourceLabel(source: String): String = when {
        source.startsWith("file:") -> File(source.removePrefix("file:")).name
        source.startsWith("alias:") -> source.removePrefix("alias:").substringAfterLast('.')
        else -> source
    }

    private fun pct(used: Int, max: Int): Int =
        if (max > 0) ((used * 100L) / max).toInt() else 0

    private fun formatBytes(n: Long): String = when {
        n < 1024 -> "$n B"
        n < 1024 * 1024 -> "${"%.1f".format(n / 1024.0)} KiB"
        else -> "${"%.2f".format(n / (1024.0 * 1024.0))} MiB"
    }

    private fun formatDuration(ms: Long): String {
        val h = TimeUnit.MILLISECONDS.toHours(ms)
        val m = TimeUnit.MILLISECONDS.toMinutes(ms) % 60
        val s = TimeUnit.MILLISECONDS.toSeconds(ms) % 60
        return "${h}h ${m}m ${s}s"
    }

    data class PlatformPartial(
        val packageName: String,
        val versionName: String,
        val versionCode: Long,
        val debuggable: Boolean,
        val minSdk: Int,
        val targetSdk: Int,
        val installer: String,
        val sourceDir: String,
        val nativeLibraryDir: String,
        val dataDir: String,
        val firstInstallAt: String,
        val lastUpdateAt: String,
        val abisPrimary: List<String>,
        val abisSupported: List<String>,
        val hevNativePresent: Boolean,
        val hevNativePath: String?,
        val pid: Int,
        val uid: Int,
        val processName: String,
        val javaMaxMb: Long,
        val javaUsedMb: Long,
        val manufacturer: String,
        val brand: String,
        val model: String,
        val device: String,
        val product: String,
        val board: String,
        val hardware: String,
        val fingerprint: String,
        val securityPatch: String,
        val sdk: Int,
        val release: String,
        val codename: String,
        val displayPx: String,
        val densityDpi: Int,
        val density: Float,
        val scaledDensity: Float,
        val fontScale: Float,
        val locale: String,
        val timezone: String,
        val uptime: String,
        val memTotalMb: Long,
        val memAvailMb: Long,
        val lowRam: Boolean,
        val monoSource: String,
        val monoLabel: String,
        val monoMetrics: Metrics,
        val monoFileBytes: Long?,
        val aliasMetrics: Metrics,
        val defaultMetrics: Metrics,
        val sansMetrics: Metrics,
        val candidates: List<Candidate>,
        val systemMonoFiles: List<String>,
        val bufferMaxChars: Int,
    )
}

// android.app.Application.getProcessName is API 28+
private object Application {
    fun getProcessName(): String = android.app.Application.getProcessName()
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
        Quad(
            mi10.size.width,
            mW10.size.width,
            mi10.size.width == mW10.size.width,
            logTextStyle.fontSize.toString(),
        )
    }

    val bufferUsed = logText.length
    val lineEstimate = if (logText.isEmpty()) 0 else 1 + logText.count { it == '\n' }
    val utf8Approx = logText.length // chars ≈ upper bound; good enough for UI

    val snapshot = remember(
        partial,
        composePart,
        bufferUsed,
        lineEstimate,
        utf8Approx,
        sessionId,
        tunnelPhase,
        tunnelDetail,
    ) {
        val (iW, wW, composeOk, fontSp) = composePart
        LogEnvironmentInfo.Snapshot(
            packageName = partial.packageName,
            versionName = partial.versionName,
            versionCode = partial.versionCode,
            debuggable = partial.debuggable,
            minSdk = partial.minSdk,
            targetSdk = partial.targetSdk,
            installer = partial.installer,
            sourceDir = partial.sourceDir,
            nativeLibraryDir = partial.nativeLibraryDir,
            dataDir = partial.dataDir,
            firstInstallAt = partial.firstInstallAt,
            lastUpdateAt = partial.lastUpdateAt,
            abisPrimary = partial.abisPrimary,
            abisSupported = partial.abisSupported,
            hevNativePresent = partial.hevNativePresent,
            hevNativePath = partial.hevNativePath,
            pid = partial.pid,
            uid = partial.uid,
            processName = partial.processName,
            javaMaxMb = partial.javaMaxMb,
            javaUsedMb = partial.javaUsedMb,
            manufacturer = partial.manufacturer,
            brand = partial.brand,
            model = partial.model,
            device = partial.device,
            product = partial.product,
            board = partial.board,
            hardware = partial.hardware,
            fingerprint = partial.fingerprint,
            securityPatch = partial.securityPatch,
            sdk = partial.sdk,
            release = partial.release,
            codename = partial.codename,
            displayPx = partial.displayPx,
            densityDpi = partial.densityDpi,
            density = partial.density,
            scaledDensity = partial.scaledDensity,
            fontScale = partial.fontScale,
            locale = partial.locale,
            timezone = partial.timezone,
            uptime = partial.uptime,
            memTotalMb = partial.memTotalMb,
            memAvailMb = partial.memAvailMb,
            lowRam = partial.lowRam,
            monoSource = partial.monoSource,
            monoLabel = partial.monoLabel,
            monoMetrics = partial.monoMetrics,
            monoFileBytes = partial.monoFileBytes,
            aliasMetrics = partial.aliasMetrics,
            defaultMetrics = partial.defaultMetrics,
            sansMetrics = partial.sansMetrics,
            composeMetricsOk = composeOk,
            composeIWidth = iW,
            composeWWidth = wW,
            logFontSizeSp = fontSp,
            candidates = partial.candidates,
            systemMonoFiles = partial.systemMonoFiles,
            bufferMaxChars = partial.bufferMaxChars,
            bufferUsedChars = bufferUsed,
            sessionId = sessionId,
            tunnelPhase = tunnelPhase,
            tunnelDetail = tunnelDetail,
            logLineEstimate = lineEstimate,
            logBytesUtf8Approx = utf8Approx,
        )
    }

    LaunchedEffect(partial.monoSource, partial.sdk, composePart.first, composePart.second) {
        snapshot.logToLogcat()
    }

    return snapshot
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
