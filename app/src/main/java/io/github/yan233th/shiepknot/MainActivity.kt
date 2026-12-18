package io.github.yan233th.shiepknot

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.VpnService
import android.os.Bundle
import android.os.IBinder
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
import io.github.yan233th.shiepknot.config.AppSettings
import io.github.yan233th.shiepknot.model.CampusAccount
import io.github.yan233th.shiepknot.model.ConnectionConfig
import io.github.yan233th.shiepknot.model.ConnectionValidator
import io.github.yan233th.shiepknot.runtime.StartRequestHolder
import io.github.yan233th.shiepknot.runtime.TunnelPhase
import io.github.yan233th.shiepknot.runtime.TunnelSnapshot
import io.github.yan233th.shiepknot.ui.MainDestination
import io.github.yan233th.shiepknot.ui.ScheduleViewModel
import io.github.yan233th.shiepknot.ui.ShiepKnotApp
import io.github.yan233th.shiepknot.ui.theme.ShiepKnotTheme
import io.github.yan233th.shiepknot.vpn.TunnelService
import kotlinx.coroutines.flow.emptyFlow

class MainActivity : ComponentActivity() {
    private lateinit var settings: AppSettings
    private val schedule by viewModels<ScheduleViewModel>()

    private var destination by mutableStateOf(MainDestination.HOME)
    private var snapshot by mutableStateOf(
        TunnelSnapshot(
            phase = TunnelPhase.STOPPED,
            detail = "",
            sessionId = 0L,
        ),
    )
    private var savedConfig by mutableStateOf(ConnectionConfig("", CampusAccount("", "")))
    private var pendingStart: ConnectionConfig? = null

    private var tunnelService by mutableStateOf<TunnelService?>(null)

    private val tunnelListener = TunnelService.TunnelListener { next ->
        snapshot = next
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val binder = service as? TunnelService.LocalBinder ?: return
            val tunnel = binder.getService()
            tunnelService = tunnel
            snapshot = tunnel.addListener(tunnelListener)
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            tunnelService?.removeListener(tunnelListener)
            tunnelService = null
        }
    }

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
        settings = AppSettings(this)
        savedConfig = settings.load()
        destination = savedInstanceState?.getString(STATE_DESTINATION)
            ?.let { name -> runCatching { MainDestination.valueOf(name) }.getOrNull() }
            ?: MainDestination.HOME
        updateSystemBarIcons(destination)

        if (snapshot.detail.isEmpty()) {
            snapshot = snapshot.copy(detail = getString(R.string.status_detail_stopped))
        }

        setContent {
            ShiepKnotTheme {
                ShiepKnotApp(
                    destination = destination,
                    snapshot = snapshot,
                    logs = tunnelService?.logs ?: emptyFlow(),
                    initialConfig = savedConfig,
                    onDestinationSelected = ::showDestination,
                    onVpnToggle = ::handleVpnToggle,
                    schedule = { schedule },
                    onSync = { monday ->
                        tunnelService?.let { schedule.sync(savedConfig.account, monday, it::campusProxy) }
                    },
                    onSaveSettings = ::saveSettings,
                    campusProxy = {
                        snapshot.campusProxy.takeUnless { tunnelService == null || StartRequestHolder.hasPending() }
                    },
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        bindService(
            Intent(this, TunnelService::class.java),
            connection,
            Context.BIND_AUTO_CREATE,
        )
    }

    override fun onStop() {
        // Pair with onStart even if onServiceConnected hasn't arrived yet.
        tunnelService?.removeListener(tunnelListener)
        tunnelService = null
        unbindService(connection)
        super.onStop()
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

    private fun handleVpnToggle() {
        if (tunnelService == null || pendingStart != null || StartRequestHolder.hasPending()) return
        val active = snapshot.phase == TunnelPhase.STARTING ||
            snapshot.phase == TunnelPhase.RUNNING ||
            snapshot.phase == TunnelPhase.STOPPING
        if (active) {
            startService(TunnelService.stopIntent(this))
            return
        }
        beginStart()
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
            StartRequestHolder.submit(config) {
                checkNotNull(startForegroundService(TunnelService.startIntent(this)))
            }
        } catch (_: IllegalStateException) {
            Toast.makeText(this, R.string.start_failed, Toast.LENGTH_SHORT).show()
        } catch (_: SecurityException) {
            Toast.makeText(this, R.string.vpn_permission_denied, Toast.LENGTH_SHORT).show()
        }
    }

    private fun requireConfigOrGuide(): ConnectionConfig? {
        val validation = ConnectionValidator.forVpn(settings.load())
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

    private fun saveSettings(server: String, username: String, password: String): ConnectionConfig? {
        val validation = ConnectionValidator.forSettings(server, username, password)
        validation.onFailure { error ->
            Toast.makeText(this, error.message, Toast.LENGTH_SHORT).show()
            return null
        }
        val config = validation.getOrThrow()
        return try {
            settings.save(config)
            if (savedConfig.account != config.account) schedule.cancelSync()
            savedConfig = config
            Toast.makeText(this, R.string.settings_saved, Toast.LENGTH_SHORT).show()
            config
        } catch (_: Exception) {
            Toast.makeText(this, R.string.credential_save_failed, Toast.LENGTH_SHORT).show()
            null
        }
    }

    private companion object {
        const val STATE_DESTINATION = "destination"
    }
}
