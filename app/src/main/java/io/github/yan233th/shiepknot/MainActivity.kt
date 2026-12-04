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
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import io.github.yan233th.shiepknot.config.AppSettings
import io.github.yan233th.shiepknot.model.ConnectionConfig
import io.github.yan233th.shiepknot.model.ConnectionValidator
import io.github.yan233th.shiepknot.runtime.StartRequestHolder
import io.github.yan233th.shiepknot.runtime.TunnelPhase
import io.github.yan233th.shiepknot.runtime.TunnelSnapshot
import io.github.yan233th.shiepknot.ui.MainDestination
import io.github.yan233th.shiepknot.ui.ShiepKnotApp
import io.github.yan233th.shiepknot.ui.theme.ShiepKnotTheme
import io.github.yan233th.shiepknot.vpn.TunnelService
import java.net.Proxy

class MainActivity : ComponentActivity() {
    private lateinit var settings: AppSettings

    private var destination by mutableStateOf(MainDestination.HOME)
    private var snapshot by mutableStateOf(
        TunnelSnapshot(
            phase = TunnelPhase.STOPPED,
            detail = "",
            logText = "",
            sessionId = 0L,
        ),
    )
    private var savedConfig by mutableStateOf(ConnectionConfig("", "", ""))
    private var pendingStart: ConnectionConfig? = null

    private var tunnelService: TunnelService? = null
    private var bound = false

    private val tunnelListener = TunnelService.TunnelListener { next ->
        runOnUiThread { snapshot = next }
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val binder = service as? TunnelService.LocalBinder ?: return
            val tunnel = binder.getService()
            tunnelService = tunnel
            bound = true
            snapshot = tunnel.addListener(tunnelListener)
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            tunnelService?.removeListener(tunnelListener)
            tunnelService = null
            bound = false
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
            StartRequestHolder.clear()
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
        applyDestinationWindowPolicy(destination)

        if (snapshot.detail.isEmpty()) {
            snapshot = snapshot.copy(detail = getString(R.string.status_detail_stopped))
        }

        setContent {
            ShiepKnotTheme {
                ShiepKnotApp(
                    destination = destination,
                    snapshot = snapshot,
                    initialConfig = savedConfig,
                    onDestinationSelected = ::showDestination,
                    onVpnToggle = ::handleVpnToggle,
                    onSaveSettings = ::saveSettings,
                    campusProxy = { tunnelService?.campusProxy() ?: Proxy.NO_PROXY },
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
        if (bound) {
            tunnelService?.removeListener(tunnelListener)
            unbindService(connection)
            bound = false
            tunnelService = null
        }
        super.onStop()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(STATE_DESTINATION, destination.name)
        super.onSaveInstanceState(outState)
    }

    private fun showDestination(next: MainDestination) {
        destination = next
        applyDestinationWindowPolicy(next)
    }

    private fun applyDestinationWindowPolicy(current: MainDestination) {
        if (current == MainDestination.SETTINGS) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }

        val darkTheme = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
            Configuration.UI_MODE_NIGHT_YES
        val useDarkSystemBarIcons = current != MainDestination.LOGS && !darkTheme
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = useDarkSystemBarIcons
            isAppearanceLightNavigationBars = useDarkSystemBarIcons
        }
    }

    private fun handleVpnToggle() {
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
        StartRequestHolder.put(config)
        startForegroundService(TunnelService.startIntent(this))
    }

    private fun requireConfigOrGuide(): ConnectionConfig? {
        val loaded = settings.load()
        val validation = ConnectionValidator.validate(
            loaded.server,
            loaded.username,
            loaded.password,
        )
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
        val validation = ConnectionValidator.validate(server, username, password)
        validation.onFailure { error ->
            Toast.makeText(this, error.message, Toast.LENGTH_SHORT).show()
            return null
        }
        val config = validation.getOrThrow()
        return try {
            settings.save(config)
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
