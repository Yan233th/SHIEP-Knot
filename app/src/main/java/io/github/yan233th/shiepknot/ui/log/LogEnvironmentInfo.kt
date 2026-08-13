package io.github.yan233th.shiepknot.ui.log

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import io.github.yan233th.shiepknot.ui.theme.SystemMono
import java.io.File
import java.net.Inet4Address
import java.net.Inet6Address

/** Small, immutable snapshot shown before the session log. */
internal data class LogEnvironmentInfo(
    val version: String,
    val device: String,
    val network: String,
    val dns: String,
    val typeface: String,
)

private data class NetworkInfo(
    val label: String,
    val dns: String,
)

@Composable
internal fun rememberLogEnvironmentInfo(): LogEnvironmentInfo {
    val context = LocalContext.current.applicationContext
    return remember(context) { collectLogEnvironmentInfo(context) }
}

private fun collectLogEnvironmentInfo(context: Context): LogEnvironmentInfo {
    val packageInfo = runCatching {
        context.packageManager.getPackageInfo(
            context.packageName,
            android.content.pm.PackageManager.PackageInfoFlags.of(0),
        )
    }.getOrNull()
    val version = "${packageInfo?.versionName ?: "?"} (${packageInfo?.longVersionCode ?: 0L})"
    val deviceName = listOf(Build.BRAND, Build.MODEL)
        .filter { !it.isNullOrBlank() }
        .joinToString(" ")
        .ifBlank { "unknown" }
    val device = "$deviceName · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
    val source = SystemMono.resolution.source
    val typeface = if (source.startsWith("file:")) {
        File(source.removePrefix("file:")).name
    } else {
        "MONOSPACE"
    }
    val network = collectNetworkInfo(context)

    return LogEnvironmentInfo(
        version = version,
        device = device,
        network = network.label,
        dns = network.dns,
        typeface = typeface,
    )
}

private fun collectNetworkInfo(context: Context): NetworkInfo {
    val manager = context.getSystemService(ConnectivityManager::class.java)
        ?: return NetworkInfo("unknown", "ConnectivityManager unavailable")
    val activeNetwork = manager.activeNetwork
        ?: return NetworkInfo("none", "no active network")
    val capabilities = manager.getNetworkCapabilities(activeNetwork)
        ?: return NetworkInfo("none", "no active network")
    val linkProperties = manager.getLinkProperties(activeNetwork)

    val transports = buildList {
        if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) add("Wi-Fi")
        if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) add("Cellular")
        if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) add("Ethernet")
        if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) add("VPN")
        if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_BLUETOOTH)) add("Bluetooth")
        if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_USB)) add("USB")
        if (Build.VERSION.SDK_INT >= 31 &&
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_SATELLITE)
        ) {
            add("Satellite")
        }
    }
    val addresses = linkProperties?.linkAddresses.orEmpty()
    val hasIpv4 = addresses.any { it.address is Inet4Address }
    val hasIpv6 = addresses.any { it.address is Inet6Address }
    val labels = buildList {
        add(transports.ifEmpty { listOf("Other") }.joinToString("+"))
        when {
            hasIpv4 && hasIpv6 -> add("IPv4+IPv6")
            hasIpv4 -> add("IPv4")
            hasIpv6 -> add("IPv6")
        }
        add(
            if (capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)) {
                "Unmetered"
            } else {
                "Metered"
            },
        )
        if (capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) {
            add("Validated")
        }
    }
    val dns = linkProperties?.dnsServers
        .orEmpty()
        .mapNotNull { it.hostAddress }
        .distinct()
        .joinToString(" · ")
        .ifBlank { "none" }

    return NetworkInfo(
        label = labels.joinToString(" · "),
        dns = dns,
    )
}
