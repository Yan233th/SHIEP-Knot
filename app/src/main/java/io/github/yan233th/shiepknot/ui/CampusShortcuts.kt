package io.github.yan233th.shiepknot.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.School
import androidx.compose.ui.graphics.vector.ImageVector
import io.github.yan233th.shiepknot.R
import io.github.yan233th.shiepknot.campus.CampusWebActivity
import io.github.yan233th.shiepknot.campus.CampusWebSite
import io.github.yan233th.shiepknot.config.AppSettings
import java.net.Proxy

/** The same destination determines both the Home section and how the shortcut opens. */
internal enum class CampusShortcut(
    @param:StringRes val titleRes: Int,
    val icon: ImageVector,
    val site: CampusWebSite? = null,
    val requiresCampusNetwork: Boolean = false,
) {
    EPAY(R.string.shortcut_epay, Icons.Outlined.CreditCard, CampusWebSite.EPAY),
    ACADEMIC(R.string.shortcut_jw, Icons.Outlined.School, CampusWebSite.ACADEMIC, requiresCampusNetwork = true),
    ENERGY(R.string.shortcut_campus_host, Icons.Outlined.Bolt, CampusWebSite.ENERGY, requiresCampusNetwork = true),
    E_SHIEP(R.string.shortcut_e_shiep, Icons.Outlined.Apps),
    EHALL(R.string.shortcut_ehall, Icons.Outlined.Language);

    companion object {
        const val E_SHIEP_PACKAGE = "cn.edu.shiep.iportal"
        const val EHALL_URL = "https://ehall.shiep.edu.cn/"
        val inKnot = entries.filter { it.site != null }
        val external = entries.filter { it.site == null }
    }

    fun open(context: Context, proxy: Proxy?) {
        if (site != null) {
            if (proxy == null) return
            val account = AppSettings(context).readProfile().username
            context.startActivity(CampusWebActivity.intent(context, site, proxy, account))
            return
        }
        val launch = when (this) {
            E_SHIEP -> context.packageManager.getLaunchIntentForPackage(E_SHIEP_PACKAGE)
            EHALL -> Intent(Intent.ACTION_VIEW, Uri.parse(EHALL_URL))
            else -> return
        }
        if (launch == null) {
            Toast.makeText(context, R.string.shortcut_app_missing, Toast.LENGTH_SHORT).show()
            return
        }
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(launch)
        } catch (_: ActivityNotFoundException) {
            val message = if (this == E_SHIEP) R.string.shortcut_app_missing else R.string.shortcut_open_failed
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }
}
