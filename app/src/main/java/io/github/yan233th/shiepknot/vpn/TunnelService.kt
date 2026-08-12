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
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.widget.Toast
import io.github.yan233th.shiepknot.MainActivity
import io.github.yan233th.shiepknot.R
import io.github.yan233th.shiepknot.model.ConnectionConfig
import io.github.yan233th.shiepknot.runtime.RollingLog
import io.github.yan233th.shiepknot.runtime.StartRequestHolder
import io.github.yan233th.shiepknot.runtime.TunnelPhase
import io.github.yan233th.shiepknot.runtime.TunnelSnapshot
import java.io.File
import java.io.InputStreamReader
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/**
 * Owns tunnel lifecycle. UI binds for snapshots; it does not own processes or TUN.
 *
 * Start order: Pipeline → SOCKS split proxy → Android TUN → hev-socks5-tunnel.
 * Stop order: hev → split proxy / TUN → Pipeline.
 */
class TunnelService : VpnService() {
    private val binder = LocalBinder()
    private val listeners = CopyOnWriteArraySet<TunnelListener>()
    private val lifecycleExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "shiepknot-tunnel-lifecycle").apply { isDaemon = true }
    }
    private val ioExecutor = Executors.newCachedThreadPool { runnable ->
        Thread(runnable, "shiepknot-tunnel-io").apply { isDaemon = true }
    }
    private val log = RollingLog()
    private val sessionCounter = AtomicLong(0L)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val logDispatchLock = Any()
    private var logDispatchScheduled = false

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

    @Volatile private var pipelineProcess: Process? = null
    @Volatile private var socksSplitProxy: SocksSplitProxy? = null
    @Volatile private var hevRunning = false
    @Volatile private var nativeTunFd = -1
    private var hevConfigFile: File? = null

    external fun TProxyStartService(configPath: String, tunFd: Int)
    external fun TProxyStopService()
    external fun TProxyGetStats(): LongArray

    inner class LocalBinder : Binder() {
        fun getService(): TunnelService = this@TunnelService
    }

    fun interface TunnelListener {
        fun onSnapshot(snapshot: TunnelSnapshot)
    }

    override fun onBind(intent: Intent?): IBinder? {
        return if (intent?.action == SERVICE_INTERFACE) {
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
        val needsTeardown = synchronized(lifecycleLock) {
            destroyed = true
            if (sessionActive && !stopRequested) {
                stopRequested = true
            }
            sessionActive
        }
        if (needsTeardown) {
            if (!submitLifecycle { teardownResources() }) {
                teardownResources()
            }
        }
        lifecycleExecutor.shutdown()
        ioExecutor.shutdownNow()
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
        // Keep prior log text: RollingLog already bounds size; session begin/end mark rounds.
        publish(
            phase = TunnelPhase.STARTING,
            detail = getString(R.string.status_detail_starting),
            clearLog = false,
        )
        appendLog(getString(R.string.log_session_begin, activeSessionId))
        appendLog(getString(R.string.log_config_loaded, config.server, config.username))

        val sessionId = activeSessionId
        if (!submitLifecycle { runSession(sessionId, config) }) {
            synchronized(lifecycleLock) {
                sessionActive = false
                stopRequested = false
            }
            publish(
                phase = TunnelPhase.FAILED,
                detail = getString(R.string.start_failed),
                clearLog = false,
            )
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun runSession(sessionId: Long, config: ConnectionConfig) {
        try {
            if (isStopRequested(sessionId)) return

            val pipelinePort = reserveEphemeralPort()
            appendLog(getString(R.string.log_pipeline_port, pipelinePort))
            val process = PipelineProcess.start(this, config, pipelinePort)
            pipelineProcess = process
            if (isStopRequested(sessionId)) return

            appendLog(getString(R.string.log_pipeline_started))
            readPipelineOutput(process)
            watchPipelineExit(process, sessionId)

            val split = SocksSplitProxy(pipelinePort)
            socksSplitProxy = split
            appendLog(getString(R.string.log_split_proxy_port, split.port))
            if (isStopRequested(sessionId)) return

            val tun = establishTun()
            nativeTunFd = tun.detachFd()
            if (isStopRequested(sessionId)) return

            val configFile = File(filesDir, "hev-session.yml")
            configFile.writeText(HevConfig.render(split.port), Charsets.UTF_8)
            hevConfigFile = configFile
            TProxyStartService(configFile.absolutePath, nativeTunFd)
            hevRunning = true
            appendLog(getString(R.string.log_hev_started))

            if (isStopRequested(sessionId)) return
            publish(
                phase = TunnelPhase.RUNNING,
                detail = getString(R.string.status_detail_running),
                clearLog = false,
            )
            updateNotification(getString(R.string.notification_running))

            while (!isStopRequested(sessionId)) {
                val alive = try {
                    process.isAlive
                } catch (_: Exception) {
                    false
                }
                if (!alive) {
                    val code = try {
                        process.exitValue()
                    } catch (_: Exception) {
                        -1
                    }
                    val message = getString(R.string.pipeline_exited, code)
                    appendLog(message)
                    publish(
                        phase = TunnelPhase.FAILED,
                        detail = message,
                        clearLog = false,
                    )
                    updateNotification(getString(R.string.notification_failed))
                    // User did not press Stop — same class of cue as shortcut Toasts.
                    toastUnexpectedExit(message)
                    break
                }
                Thread.sleep(250)
            }
        } catch (error: Exception) {
            if (!isStopRequested(sessionId)) {
                val message = error.message ?: getString(R.string.start_failed)
                appendLog(message)
                publish(
                    phase = TunnelPhase.FAILED,
                    detail = message,
                    clearLog = false,
                )
                updateNotification(getString(R.string.notification_failed))
                toastUnexpectedExit(message)
            }
        } finally {
            teardownSession(sessionId)
            if (snapshot.phase != TunnelPhase.FAILED && snapshot.phase != TunnelPhase.STOPPED) {
                publish(
                    phase = TunnelPhase.STOPPED,
                    detail = getString(R.string.status_detail_stopped),
                    clearLog = false,
                )
            } else if (snapshot.phase == TunnelPhase.STOPPING) {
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

    private fun requestStop() {
        val outcome = synchronized(lifecycleLock) {
            when {
                destroyed -> "noop"
                !sessionActive -> "idle"
                stopRequested -> "already"
                else -> {
                    stopRequested = true
                    "signal"
                }
            }
        }
        when (outcome) {
            "idle" -> {
                publish(
                    phase = TunnelPhase.STOPPED,
                    detail = getString(R.string.status_detail_stopped),
                    clearLog = false,
                )
                stopSelf()
            }
            "signal" -> {
                publish(
                    phase = TunnelPhase.STOPPING,
                    detail = getString(R.string.status_detail_stopping),
                    clearLog = false,
                )
                appendLog(getString(R.string.log_stop_requested))
                updateNotification(getString(R.string.notification_stopping))
                // runSession notices stopRequested; poke Pipeline so wait loops unblock.
                pipelineProcess?.destroy()
            }
            else -> Unit
        }
    }

    private fun teardownSession(sessionId: Long) {
        synchronized(lifecycleLock) {
            if (sessionId != 0L && activeSessionId != sessionId) {
                return
            }
            sessionActive = false
            // Keep stopRequested until resources are gone so late callbacks stay quiet.
        }
        teardownResources()
        synchronized(lifecycleLock) {
            if (activeSessionId == sessionId || sessionId == 0L) {
                stopRequested = false
            }
        }
        appendLog(getString(R.string.log_session_end, sessionId))
        StartRequestHolder.clear()
    }

    private fun teardownResources() {
        // Fixed stop order: hev → split proxy / TUN → Pipeline.
        val shouldStopHev = hevRunning
        hevRunning = false
        if (shouldStopHev) {
            runCatching { TProxyStopService() }
        }

        val split = socksSplitProxy
        socksSplitProxy = null
        runCatching { split?.close() }

        val tunFd = nativeTunFd
        nativeTunFd = -1
        if (tunFd >= 0) {
            runCatching { ParcelFileDescriptor.adoptFd(tunFd).close() }
        }

        val configFile = hevConfigFile
        hevConfigFile = null
        runCatching { configFile?.delete() }

        val process = pipelineProcess
        pipelineProcess = null
        if (process != null) {
            runCatching {
                process.destroy()
                if (!process.waitFor(3, TimeUnit.SECONDS)) {
                    process.destroyForcibly()
                    process.waitFor(1, TimeUnit.SECONDS)
                }
            }
        }
    }

    private fun establishTun(): ParcelFileDescriptor {
        // DNS must be hev mapdns (198.18.0.2), not the Wi‑Fi resolver.
        // mapdns assigns fake IPs and restores hostnames on SOCKS CONNECT so
        // Pipeline domain whitelist rules can match (same as the working prototype).
        appendLog(getString(R.string.log_tun_dns, HevConfig.DNS_ADDRESS))
        val configureIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return Builder()
            .setSession(getString(R.string.app_name))
            .setConfigureIntent(configureIntent)
            .setMtu(HevConfig.MTU)
            .addAddress(HevConfig.TUN_ADDRESS, 30)
            .addAddress(HevConfig.TUN_IPV6_ADDRESS, 126)
            .addDnsServer(HevConfig.DNS_ADDRESS)
            .addRoute("0.0.0.0", 0)
            .addRoute("::", 0)
            .setBlocking(true)
            // Keep this app (and thus Pipeline / UDP sockets) off the TUN path.
            .addDisallowedApplication(packageName)
            .establish()
            ?: error(getString(R.string.tun_establish_failed))
    }

    private fun reserveEphemeralPort(): Int {
        ServerSocket().use { socket ->
            socket.reuseAddress = false
            socket.bind(InetSocketAddress("127.0.0.1", 0))
            return socket.localPort
        }
    }

    private fun submitLifecycle(task: () -> Unit): Boolean = try {
        lifecycleExecutor.execute(task)
        true
    } catch (_: RejectedExecutionException) {
        false
    }

    private fun readPipelineOutput(process: Process) {
        ioExecutor.execute {
            try {
                InputStreamReader(process.inputStream, Charsets.UTF_8).use { reader ->
                    val buffer = CharArray(4096)
                    while (true) {
                        val read = reader.read(buffer)
                        if (read < 0) break
                        log.appendRaw(String(buffer, 0, read))
                        // Coalesce UI log publishes (prototype RuntimeStore pattern).
                        scheduleLogPublish()
                    }
                    // Final flush so the last chunk is not stuck behind a cancelled schedule.
                    publishLogNow()
                }
            } catch (_: Exception) {
                // Session teardown closes the stream.
            }
        }
    }

    private fun scheduleLogPublish() {
        val shouldPost = synchronized(logDispatchLock) {
            if (logDispatchScheduled) {
                false
            } else {
                logDispatchScheduled = true
                true
            }
        }
        if (!shouldPost) return
        val posted = mainHandler.post {
            synchronized(logDispatchLock) {
                logDispatchScheduled = false
            }
            publishLogNow()
        }
        if (!posted) {
            synchronized(logDispatchLock) {
                logDispatchScheduled = false
            }
            publishLogNow()
        }
    }

    private fun publishLogNow() {
        val current = snapshot
        publishLocked(current.copy(logText = log.text()))
    }

    /** Toast for non-manual session death (Pipeline crash / unexpected error). */
    private fun toastUnexpectedExit(message: String) {
        mainHandler.post {
            Toast.makeText(applicationContext, message, Toast.LENGTH_LONG).show()
        }
    }

    private fun watchPipelineExit(process: Process, sessionId: Long) {
        ioExecutor.execute {
            try {
                val code = process.waitFor()
                // Logging only; runSession's poll loop owns FAILED phase transitions.
                if (!isStopRequested(sessionId)) {
                    appendLog(getString(R.string.pipeline_exited, code))
                }
            } catch (_: Exception) {
                // ignored
            }
        }
    }

    private fun isStopRequested(sessionId: Long): Boolean {
        synchronized(lifecycleLock) {
            return destroyed || stopRequested || activeSessionId != sessionId
        }
    }

    private fun appendLog(line: String) {
        log.appendLine(line)
        val current = snapshot
        publishLocked(current.copy(logText = log.text()))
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
        startForeground(
            NOTIFICATION_ID,
            buildNotification(content),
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

        init {
            System.loadLibrary("hev-socks5-tunnel")
        }

        fun startIntent(context: Context): Intent {
            return Intent(context, TunnelService::class.java).setAction(ACTION_START)
        }

        fun stopIntent(context: Context): Intent {
            return Intent(context, TunnelService::class.java).setAction(ACTION_STOP)
        }
    }
}
