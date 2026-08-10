package io.github.yan233th.shiepknot.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.net.VpnService
import android.os.Binder
import android.os.IBinder
import io.github.yan233th.shiepknot.MainActivity
import io.github.yan233th.shiepknot.R
import io.github.yan233th.shiepknot.model.ConnectionConfig
import io.github.yan233th.shiepknot.runtime.RollingLog
import io.github.yan233th.shiepknot.runtime.StartRequestHolder
import io.github.yan233th.shiepknot.runtime.TunnelPhase
import io.github.yan233th.shiepknot.runtime.TunnelSnapshot
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

/**
 * Owns tunnel lifecycle. UI binds for snapshots; it does not own processes or TUN.
 *
 * Data plane (Pipeline / split proxy / hev) is not wired yet. Start requests
 * move through Starting and then fail with a clear local reason so the shell
 * and permission path can be validated before native packaging lands.
 */
class TunnelService : VpnService() {
    private val binder = LocalBinder()
    private val listeners = CopyOnWriteArraySet<TunnelListener>()
    private val lifecycleExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "shiepknot-tunnel-lifecycle").apply { isDaemon = true }
    }
    private val log = RollingLog()
    private val sessionCounter = AtomicLong(0L)

    @Volatile
    private var snapshot = TunnelSnapshot(
        phase = TunnelPhase.STOPPED,
        detail = "",
        logText = "",
        sessionId = 0L,
    )

    private val lifecycleLock = Any()
    private var sessionActive = false
    private var stopRequested = false
    private var destroyed = false
    private var activeSessionId = 0L

    inner class LocalBinder : Binder() {
        fun getService(): TunnelService = this@TunnelService
    }

    fun interface TunnelListener {
        fun onSnapshot(snapshot: TunnelSnapshot)
    }

    override fun onBind(intent: Intent?): IBinder? {
        return if (intent?.action == SERVICE_INTERFACE) {
            // System VpnService control binder.
            super.onBind(intent)
        } else {
            binder
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        if (snapshot.detail.isEmpty()) {
            publish(
                phase = TunnelPhase.STOPPED,
                detail = getString(R.string.status_detail_stopped),
                clearLog = false,
            )
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> requestStop()
            ACTION_START -> handleStart()
            else -> Unit
        }
        return Service.START_NOT_STICKY
    }

    override fun onRevoke() {
        requestStop()
        super.onRevoke()
    }

    override fun onDestroy() {
        synchronized(lifecycleLock) {
            destroyed = true
            if (sessionActive && !stopRequested) {
                stopRequested = true
            }
        }
        lifecycleExecutor.shutdownNow()
        publish(
            phase = if (snapshot.phase == TunnelPhase.FAILED) {
                TunnelPhase.FAILED
            } else {
                TunnelPhase.STOPPED
            },
            detail = if (snapshot.phase == TunnelPhase.FAILED) {
                snapshot.detail
            } else {
                getString(R.string.status_detail_stopped)
            },
            clearLog = false,
        )
        super.onDestroy()
    }

    fun currentSnapshot(): TunnelSnapshot = snapshot

    fun addListener(listener: TunnelListener): TunnelSnapshot {
        listeners.add(listener)
        return snapshot
    }

    fun removeListener(listener: TunnelListener) {
        listeners.remove(listener)
    }

    private fun handleStart() {
        val config = StartRequestHolder.consume()
        if (config == null) {
            publish(
                phase = TunnelPhase.FAILED,
                detail = getString(R.string.start_request_expired),
                clearLog = false,
            )
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }

        val accepted = synchronized(lifecycleLock) {
            if (destroyed || sessionActive) {
                false
            } else {
                sessionActive = true
                stopRequested = false
                activeSessionId = sessionCounter.incrementAndGet()
                true
            }
        }
        if (!accepted) {
            publish(
                phase = TunnelPhase.FAILED,
                detail = getString(R.string.start_busy),
                clearLog = false,
            )
            return
        }

        startForegroundNow(getString(R.string.notification_starting))
        publish(
            phase = TunnelPhase.STARTING,
            detail = getString(R.string.status_detail_starting),
            clearLog = true,
        )
        appendLog(getString(R.string.log_session_begin, activeSessionId))
        appendLog(getString(R.string.log_config_loaded, config.server, config.username))

        lifecycleExecutor.execute {
            runSession(activeSessionId, config)
        }
    }

    private fun runSession(sessionId: Long, config: ConnectionConfig) {
        try {
            if (isStopRequested(sessionId)) return

            // Placeholder until native Pipeline + hev + split proxy are packaged.
            // Keep the failure local and honest: no fake "connected" state.
            appendLog(getString(R.string.log_data_plane_missing))
            if (isStopRequested(sessionId)) return

            publish(
                phase = TunnelPhase.FAILED,
                detail = getString(R.string.data_plane_not_ready),
                clearLog = false,
            )
            updateNotification(getString(R.string.notification_failed))
        } catch (error: Exception) {
            if (!isStopRequested(sessionId)) {
                appendLog(error.message ?: error.javaClass.simpleName)
                publish(
                    phase = TunnelPhase.FAILED,
                    detail = error.message ?: getString(R.string.start_failed),
                    clearLog = false,
                )
            }
        } finally {
            teardownSession(sessionId)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
        // config is intentionally unused beyond logging non-secret fields for now.
        // Touching password here is avoided on purpose.
        @Suppress("UNUSED_EXPRESSION")
        config.server
    }

    private fun requestStop() {
        val sessionId = synchronized(lifecycleLock) {
            if (!sessionActive) {
                return
            }
            stopRequested = true
            activeSessionId
        }
        publish(
            phase = TunnelPhase.STOPPING,
            detail = getString(R.string.status_detail_stopping),
            clearLog = false,
        )
        appendLog(getString(R.string.log_stop_requested))
        updateNotification(getString(R.string.notification_stopping))
        lifecycleExecutor.execute {
            teardownSession(sessionId)
            if (snapshot.phase != TunnelPhase.FAILED) {
                publish(
                    phase = TunnelPhase.STOPPED,
                    detail = getString(R.string.status_detail_stopped),
                    clearLog = false,
                )
            }
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun teardownSession(sessionId: Long) {
        synchronized(lifecycleLock) {
            if (activeSessionId != sessionId && sessionId != 0L) {
                return
            }
            sessionActive = false
            stopRequested = false
        }
        appendLog(getString(R.string.log_session_end, sessionId))
        // Future: stop hev, close split proxy / TUN, destroy Pipeline process.
    }

    private fun isStopRequested(sessionId: Long): Boolean {
        synchronized(lifecycleLock) {
            return destroyed || stopRequested || activeSessionId != sessionId
        }
    }

    private fun appendLog(line: String) {
        log.appendLine(line)
        val current = snapshot
        publishLocked(
            current.copy(
                logText = log.text(),
            ),
        )
    }

    private fun publish(phase: TunnelPhase, detail: String, clearLog: Boolean) {
        if (clearLog) {
            log.clear()
        }
        publishLocked(
            TunnelSnapshot(
                phase = phase,
                detail = detail,
                logText = log.text(),
                sessionId = activeSessionId,
            ),
        )
    }

    private fun publishLocked(next: TunnelSnapshot) {
        snapshot = next
        listeners.forEach { listener ->
            runCatching { listener.onSnapshot(next) }
        }
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel),
            NotificationManager.IMPORTANCE_LOW,
        )
        manager.createNotificationChannel(channel)
    }

    private fun startForegroundNow(content: String) {
        val notification = buildNotification(content)
        startForeground(
            NOTIFICATION_ID,
            notification,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
        )
    }

    private fun updateNotification(content: String) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, buildNotification(content))
    }

    private fun buildNotification(content: String): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stop = PendingIntent.getService(
            this,
            1,
            stopIntent(this),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(content)
            .setSmallIcon(Icon.createWithResource(this, R.drawable.ic_notification))
            .setContentIntent(openApp)
            .setOngoing(true)
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, R.drawable.ic_notification),
                    getString(R.string.action_stop),
                    stop,
                ).build(),
            )
            .build()
    }

    companion object {
        const val ACTION_START = "io.github.yan233th.shiepknot.vpn.START"
        const val ACTION_STOP = "io.github.yan233th.shiepknot.vpn.STOP"
        private const val CHANNEL_ID = "tunnel"
        private const val NOTIFICATION_ID = 41

        fun startIntent(context: Context): Intent {
            return Intent(context, TunnelService::class.java).setAction(ACTION_START)
        }

        fun stopIntent(context: Context): Intent {
            return Intent(context, TunnelService::class.java).setAction(ACTION_STOP)
        }
    }
}
