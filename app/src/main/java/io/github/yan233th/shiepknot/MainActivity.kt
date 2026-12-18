package io.github.yan233th.shiepknot

import android.Manifest
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.VpnService
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.yan233th.shiepknot.config.AppSettings
import io.github.yan233th.shiepknot.model.ConnectionConfig
import io.github.yan233th.shiepknot.model.ConnectionValidator
import io.github.yan233th.shiepknot.runtime.TunnelPhase
import io.github.yan233th.shiepknot.runtime.TunnelSnapshot
import io.github.yan233th.shiepknot.runtime.tunnelState
import io.github.yan233th.shiepknot.ui.MainDestination
import io.github.yan233th.shiepknot.ui.ScheduleViewModel
import io.github.yan233th.shiepknot.ui.ShiepKnotApp
import io.github.yan233th.shiepknot.ui.theme.ShiepKnotTheme
import io.github.yan233th.shiepknot.vpn.TunnelService

class MainActivity : ComponentActivity() {
    private val settings by lazy { AppSettings(applicationContext) }
    private val schedule by viewModels<ScheduleViewModel>()

    private var destination by mutableStateOf(MainDestination.HOME)
    private var pendingStart: ConnectionConfig? = null

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {
        prepareVpnPermission()
    }

    private val vpnPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            launchTunnelService()
        } else {
            pendingStart = null
            Toast.makeText(this, R.string.vpn_permission_denied, Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        destination = savedInstanceState?.getString(STATE_DESTINATION)
            ?.let { name -> runCatching { MainDestination.valueOf(name) }.getOrNull() }
            ?: MainDestination.HOME
        updateSystemBarIcons(destination)

        setContent {
            ShiepKnotTheme {
                val snapshot = tunnelState.snapshots.collectAsStateWithLifecycle().value
                ShiepKnotApp(
                    destination = destination,
                    snapshot = snapshot,
                    logs = tunnelState.logs,
                    readProfile = { settings.readProfile() },
                    readPassword = { settings.readPassword(it) },
                    onDestinationSelected = ::showDestination,
                    onVpnToggle = { handleVpnToggle(snapshot) },
                    schedule = { schedule },
                    onSync = { monday ->
                        schedule.sync(settings, monday) { tunnelState.snapshots.value.campusProxy }
                    },
                    onSaveSettings = ::saveSettings,
                    campusProxy = { tunnelState.snapshots.value.campusProxy },
                )
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(STATE_DESTINATION, destination.name)
        super.onSaveInstanceState(outState)
    }

    private fun showDestination(next: MainDestination) {
        destination = next
        updateSystemBarIcons(next)
    }

    private fun updateSystemBarIcons(current: MainDestination) {
        val darkTheme = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
            Configuration.UI_MODE_NIGHT_YES
        val useDarkSystemBarIcons = current != MainDestination.LOGS && !darkTheme
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = useDarkSystemBarIcons
            isAppearanceLightNavigationBars = useDarkSystemBarIcons
        }
    }

    private fun handleVpnToggle(snapshot: TunnelSnapshot) {
        if (pendingStart != null || snapshot != tunnelState.snapshots.value) return
        when (snapshot.phase) {
            TunnelPhase.STARTING, TunnelPhase.RUNNING -> startService(TunnelService.stopIntent(this))
            TunnelPhase.STOPPED, TunnelPhase.FAILED -> beginStart()
            TunnelPhase.STOPPING -> Unit
        }
    }

    private fun beginStart() {
        val config = requireConfigOrGuide() ?: return
        pendingStart = config
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            prepareVpnPermission()
        }
    }

    private fun prepareVpnPermission() {
        if (pendingStart == null) {
            pendingStart = requireConfigOrGuide() ?: return
        }
        val prepareIntent = VpnService.prepare(this)
        if (prepareIntent == null) {
            launchTunnelService()
        } else {
            vpnPermissionLauncher.launch(prepareIntent)
        }
    }

    private fun launchTunnelService() {
        val config = pendingStart ?: requireConfigOrGuide() ?: return
        pendingStart = null
        try {
            tunnelState.submit(config, getString(R.string.status_detail_starting)) {
                checkNotNull(startForegroundService(TunnelService.startIntent(this)))
            }
        } catch (_: IllegalStateException) {
            Toast.makeText(this, R.string.start_failed, Toast.LENGTH_SHORT).show()
        } catch (_: SecurityException) {
            Toast.makeText(this, R.string.vpn_permission_denied, Toast.LENGTH_SHORT).show()
        }
    }

    private fun requireConfigOrGuide(): ConnectionConfig? {
        val validation = ConnectionValidator.forVpn(settings.readProfile())
        validation.onFailure { error ->
            Toast.makeText(
                this,
                error.message ?: getString(R.string.configure_first),
                Toast.LENGTH_SHORT,
            ).show()
            showDestination(MainDestination.SETTINGS)
            return null
        }
        return validation.getOrThrow()
    }

    private fun saveSettings(server: String, username: String, password: String?): ConnectionConfig? {
        return try {
            val config = settings.save(server, username, password)
            if (password != null) schedule.cancelSync()
            Toast.makeText(this, R.string.settings_saved, Toast.LENGTH_SHORT).show()
            config
        } catch (error: IllegalArgumentException) {
            Toast.makeText(this, error.message, Toast.LENGTH_SHORT).show()
            null
        } catch (_: Exception) {
            Toast.makeText(this, R.string.credential_save_failed, Toast.LENGTH_SHORT).show()
            null
        }
    }

    private companion object {
        const val STATE_DESTINATION = "destination"
    }
}
