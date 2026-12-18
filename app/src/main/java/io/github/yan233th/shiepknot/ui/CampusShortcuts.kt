package io.github.yan233th.shiepknot.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.QrCode
import androidx.compose.ui.graphics.vector.ImageVector
import io.github.yan233th.shiepknot.R
import io.github.yan233th.shiepknot.campus.ACADEMIC_SIGN_IN_URL
import io.github.yan233th.shiepknot.campus.CampusWebActivity
import io.github.yan233th.shiepknot.campus.CampusWebSite
import io.github.yan233th.shiepknot.campus.ENERGY_URL
import java.net.Proxy

/**
 * Fixed Home shortcuts. Keep the list small and explicit — no remote catalog.
 */
enum class ShortcutTarget {
    APP,
    URL,
}

data class CampusShortcut(
    @param:StringRes val titleRes: Int,
    @param:StringRes val hintRes: Int,
    val icon: ImageVector,
    val target: ShortcutTarget,
    /** Package name when [target] is [ShortcutTarget.APP]. */
    val packageName: String? = null,
    /** http(s) URL when [target] is [ShortcutTarget.URL]. */
    val url: String? = null,
) {
    internal val site: CampusWebSite?
        get() = CampusWebSite.entries.firstOrNull { it.entry == url }
}

object CampusShortcuts {
    const val E_SHIEP_PACKAGE = "cn.edu.shiep.iportal"
    const val EHALL_URL = "https://ehall.shiep.edu.cn/"
    const val CAMPUS_HOST_URL = ENERGY_URL

    val paymentCode = CampusShortcut(
        titleRes = R.string.shortcut_payment_code,
        hintRes = R.string.shortcut_hint_web,
        icon = Icons.Outlined.QrCode,
        target = ShortcutTarget.URL,
        url = CampusWebSite.EPAY.entry,
    )

    val grid: List<CampusShortcut> = listOf(
        CampusShortcut(
            titleRes = R.string.shortcut_e_shiep,
            hintRes = R.string.shortcut_hint_app,
            icon = Icons.Outlined.Apps,
            target = ShortcutTarget.APP,
            packageName = E_SHIEP_PACKAGE,
        ),
        CampusShortcut(
            titleRes = R.string.shortcut_ehall,
            hintRes = R.string.shortcut_hint_web,
            icon = Icons.Outlined.Link,
            target = ShortcutTarget.URL,
            url = EHALL_URL,
        ),
        CampusShortcut(
            titleRes = R.string.shortcut_jw,
            hintRes = R.string.shortcut_hint_web,
            icon = Icons.Outlined.Link,
            target = ShortcutTarget.URL,
            url = ACADEMIC_SIGN_IN_URL,
        ),
        CampusShortcut(
            titleRes = R.string.shortcut_campus_host,
            hintRes = R.string.shortcut_hint_web,
            icon = Icons.Outlined.Link,
            target = ShortcutTarget.URL,
            url = CAMPUS_HOST_URL,
        ),
    )

    fun open(context: Context, shortcut: CampusShortcut, proxy: Proxy?, account: String) {
        when (shortcut.target) {
            ShortcutTarget.APP -> openApp(context, shortcut.packageName.orEmpty())
            ShortcutTarget.URL -> {
                val url = shortcut.url ?: return
                val site = shortcut.site
                if (site != null) {
                    if (proxy == null) return
                    context.startActivity(CampusWebActivity.intent(context, site, proxy, account))
                } else {
                    openUrl(context, url)
                }
            }
        }
    }

    private fun openApp(context: Context, packageName: String) {
        if (packageName.isEmpty()) return
        val launch = context.packageManager.getLaunchIntentForPackage(packageName)
        if (launch == null) {
            Toast.makeText(context, R.string.shortcut_app_missing, Toast.LENGTH_SHORT).show()
            return
        }
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(launch)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, R.string.shortcut_app_missing, Toast.LENGTH_SHORT).show()
        }
    }

    private fun openUrl(context: Context, url: String) {
        if (url.isEmpty()) return
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, R.string.shortcut_open_failed, Toast.LENGTH_SHORT).show()
        }
    }
}
