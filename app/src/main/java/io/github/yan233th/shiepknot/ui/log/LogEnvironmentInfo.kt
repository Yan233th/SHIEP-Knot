package io.github.yan233th.shiepknot.ui.log

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.graphics.Paint
import android.graphics.Typeface
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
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
import io.github.yan233th.shiepknot.ui.theme.SystemMono
import java.io.File
import java.util.Locale
import java.util.TimeZone

/**
 * Logs environment probe — app / device / network / typeface.
 * Sampled once when the panel is first composed (not on each log line).
 * Intentionally omits session id, buffer fill, and tunnel phase.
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
        val manufacturer: String,
        val product: String,
        val sdk: Int,
        val release: String,
        val securityPatch: String,
        val display: String,
        val locale: String,
        val timezone: String,
        val networkLabel: String,
        val networkDetail: String,
        val powerLabel: String,
        val monoLabel: String,
        val monoSource: String,
        val monoMetrics: Metrics,
        val aliasMetrics: Metrics,
        val composeOk: Boolean,
        val composeIW: Int,
        val composeWW: Int,
        val candidateSummary: List<String>,
    ) {
        /** ~3 lines when collapsed. */
        fun summaryText(): String = buildString {
            appendLine("$deviceLabel · API $sdk · v$versionName")
            appendLine("net $networkLabel · $powerLabel")
            append(
                "typeface $monoLabel · ${if (monoMetrics.monoLikely) "mono" else "BAD"} · " +
                    "alias ${if (aliasMetrics.monoLikely) "ok" else "BROKEN"}",
            )
        }

        fun detailText(): String = buildString {
            fun line(s: String) {
                appendLine(s)
            }

            line("app      $packageName")
            line("version  $versionName ($versionCode)  ${if (debuggable) "debug" else "release"}")
            line("sdk      min=$minSdk target=$targetSdk device=$sdk (Android $release)")
            if (securityPatch.isNotBlank()) {
                line("patch    $securityPatch")
            }
            line("abi      $abis")
            line("hev.so   ${if (hevPresent) "present" else "MISSING"}")
            line("device   $deviceLabel")
            line("build    $manufacturer / $product")
            line("display  $display")
            line("locale   $locale  tz=$timezone")
            line("network  $networkLabel")
            line("         $networkDetail")
            line("power    $powerLabel")
            line("typeface $monoLabel")
            line("source   $monoSource")
            line("metrics  active ${monoMetrics.short()} · alias ${aliasMetrics.short()}")
            line(
                "compose  10×i=${composeIW}px 10×W=${composeWW}px " +
                    if (composeOk) "mono" else "PROPORTIONAL",
            )
            line("fonts    ${candidateSummary.joinToString(" · ")}")
            line("glyphs   iiiiiiiiii")
            append("         WWWWWWWWWW")
        }

        fun logToLogcat() {
            Log.i(TAG, "── Log environment ──")
            detailText().lineSequence().forEach { Log.i(TAG, it) }
        }
    }

    fun measure(tf: Typeface?): Metrics {
        if (tf == null) return Metrics(0f, 0f)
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
                !file.isFile -> null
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

        val droid = File("/system/fonts/DroidSansMono.ttf")
        val extraMissing = if (!droid.isFile) listOf("DroidSansMono missing") else emptyList()

        val dm = context.resources.displayMetrics
        val hev = File(appInfo.nativeLibraryDir, "libhev-socks5-tunnel.so").isFile
        val network = describeNetwork(context)
        val power = describePower(context)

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
            manufacturer = Build.MANUFACTURER.orEmpty().ifBlank { "?" },
            product = Build.PRODUCT.orEmpty().ifBlank { "?" },
            sdk = Build.VERSION.SDK_INT,
            release = Build.VERSION.RELEASE.orEmpty(),
            securityPatch = Build.VERSION.SECURITY_PATCH.orEmpty(),
            display = "${dm.widthPixels}x${dm.heightPixels} ${dm.densityDpi}dpi",
            locale = Locale.getDefault().toLanguageTag(),
            timezone = TimeZone.getDefault().id,
            networkLabel = network.first,
            networkDetail = network.second,
            powerLabel = power,
            monoLabel = when {
                chosen.source.startsWith("file:") -> File(activePath).name
                else -> "MONOSPACE"
            },
            monoSource = chosen.source,
            monoMetrics = measure(chosen.typeface),
            aliasMetrics = measure(Typeface.MONOSPACE),
            candidateSummary = (candidates + extraMissing).ifEmpty { listOf("(no mono files)") },
        )
    }

    /**
     * @return (short label for summary, longer detail line)
     */
    private fun describeNetwork(context: Context): Pair<String, String> {
        val cm = context.getSystemService(ConnectivityManager::class.java)
            ?: return "unknown" to "ConnectivityManager unavailable"

        val network = cm.activeNetwork
        val caps = network?.let { cm.getNetworkCapabilities(it) }
        if (network == null || caps == null) {
            return "none" to "no active network"
        }

        val transports = buildList {
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) add("wifi")
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) add("cellular")
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) add("ethernet")
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) add("vpn")
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_BLUETOOTH)) add("bluetooth")
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_USB)) add("usb")
            if (Build.VERSION.SDK_INT >= 31 &&
                caps.hasTransport(NetworkCapabilities.TRANSPORT_SATELLITE)
            ) {
                add("satellite")
            }
        }
        val transportLabel = if (transports.isEmpty()) "other" else transports.joinToString("+")

        val flags = buildList {
            if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) add("internet")
            if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) add("validated")
            if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL)) {
                add("captive")
            }
            if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)) {
                add("unmetered")
            } else {
                add("metered")
            }
            if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)) {
                // NOT_VPN missing means this network is (or sits on) VPN
                add("via-vpn")
            }
        }

        val lp = runCatching { cm.getLinkProperties(network) }.getOrNull()
        val ifaces = lp?.interfaceName?.takeIf { it.isNotBlank() }
        val dns = lp?.dnsServers
            ?.mapNotNull { it.hostAddress }
            ?.take(4)
            ?.joinToString(",")
            .orEmpty()

        val short = buildString {
            append(transportLabel)
            if (flags.contains("metered")) append(" · metered")
            else if (flags.contains("unmetered")) append(" · unmetered")
            if (flags.contains("via-vpn") || transports.contains("vpn")) append(" · vpn")
        }

        val detail = buildString {
            append(flags.joinToString(" "))
            if (!ifaces.isNullOrBlank()) append("  if=$ifaces")
            if (dns.isNotBlank()) append("  dns=$dns")
        }

        return short to detail
    }

    private fun describePower(context: Context): String {
        val pm = context.getSystemService(PowerManager::class.java)
        val saver = pm?.isPowerSaveMode == true

        val batteryIntent = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()

        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else -1

        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        return buildString {
            if (pct >= 0) append("$pct%") else append("batt?")
            append(if (charging) " charging" else " on-battery")
            if (saver) append(" · power-save")
        }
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
        val manufacturer: String,
        val product: String,
        val sdk: Int,
        val release: String,
        val securityPatch: String,
        val display: String,
        val locale: String,
        val timezone: String,
        val networkLabel: String,
        val networkDetail: String,
        val powerLabel: String,
        val monoLabel: String,
        val monoSource: String,
        val monoMetrics: Metrics,
        val aliasMetrics: Metrics,
        val candidateSummary: List<String>,
    )
}

@Composable
fun rememberLogEnvironmentInfo(
    logTextStyle: TextStyle,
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

    val snapshot = remember(partial, compose) {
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
            manufacturer = partial.manufacturer,
            product = partial.product,
            sdk = partial.sdk,
            release = partial.release,
            securityPatch = partial.securityPatch,
            display = partial.display,
            locale = partial.locale,
            timezone = partial.timezone,
            networkLabel = partial.networkLabel,
            networkDetail = partial.networkDetail,
            powerLabel = partial.powerLabel,
            monoLabel = partial.monoLabel,
            monoSource = partial.monoSource,
            monoMetrics = partial.monoMetrics,
            aliasMetrics = partial.aliasMetrics,
            composeOk = ok,
            composeIW = iw,
            composeWW = ww,
            candidateSummary = partial.candidateSummary,
        )
    }

    LaunchedEffect(partial.monoSource, partial.sdk, partial.networkLabel, compose) {
        snapshot.logToLogcat()
    }

    return snapshot
}
