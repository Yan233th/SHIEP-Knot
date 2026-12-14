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
import java.io.IOException
import java.io.InputStreamReader
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ServerSocket
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Session state and notifications belong to the main thread. Each job owns its I/O resources. */
class TunnelService : VpnService() {
    private val binder = LocalBinder()
    private val listeners = mutableSetOf<TunnelListener>()
    private val scope = MainScope()
    private var session: Job? = null
    private var sessionId = 0L
    private var campusProxy = Proxy.NO_PROXY

    private val log = RollingLog()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val logPending = AtomicBoolean()
    private val flushLog = Runnable {
        logPending.set(false)
        publish(snapshot.copy(logText = log.text()))
    }
    private var snapshot = TunnelSnapshot(TunnelPhase.STOPPED, "", "", 0L)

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
        publish(TunnelPhase.STOPPED, getString(R.string.status_detail_stopped))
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
        // Android may revoke the VPN on a binder thread.
        mainHandler.post { requestStop() }
    }

    override fun onDestroy() {
        scope.cancel()
        mainHandler.removeCallbacks(flushLog)
        super.onDestroy()
    }

    internal fun campusProxy(): Proxy = campusProxy

    fun addListener(listener: TunnelListener): TunnelSnapshot {
        listeners.add(listener)
        return snapshot
    }

    fun removeListener(listener: TunnelListener) {
        listeners.remove(listener)
    }

    private fun handleStart() {
        val config = StartRequestHolder.consume()
        if (session != null) return
        if (config == null) {
            publish(TunnelPhase.FAILED, getString(R.string.start_request_expired))
            stopSelf()
            return
        }

        startForegroundNow(getString(R.string.notification_starting))
        sessionId++
        log.appendLine(getString(R.string.log_session_begin, sessionId))
        log.appendLine(getString(R.string.log_config_loaded, config.server, config.username))
        publish(TunnelPhase.STARTING, getString(R.string.status_detail_starting))

        session = scope.launch(Dispatchers.Main.immediate) {
            val failure = try {
                val exitCode = runSession(config)
                getString(R.string.pipeline_exited, exitCode)
            } catch (_: CancellationException) {
                null
            } catch (_: TimeoutException) {
                getString(R.string.pipeline_timeout)
            } catch (error: Exception) {
                error.message ?: getString(R.string.start_failed)
            }
            if (scope.isActive) finishSession(if (isActive) failure else null)
        }
    }

    private fun requestStop() {
        val job = session
        if (job == null) {
            stopSelf()
            return
        }
        if (!job.isActive) return
        log.appendLine(getString(R.string.log_stop_requested))
        publish(TunnelPhase.STOPPING, getString(R.string.status_detail_stopping))
        updateNotification(getString(R.string.notification_stopping))
        job.cancel()
    }

    private fun finishSession(failure: String?) {
        session = null
        if (failure != null) log.appendLine(failure)
        log.appendLine(getString(R.string.log_session_end, sessionId))
        if (failure == null) {
            publish(TunnelPhase.STOPPED, getString(R.string.status_detail_stopped))
        } else {
            publish(TunnelPhase.FAILED, failure)
            Toast.makeText(applicationContext, failure, Toast.LENGTH_LONG).show()
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private suspend fun runSession(config: ConnectionConfig): Int = withContext(Dispatchers.IO) {
        val port = reserveEphemeralPort()
        appendLog(getString(R.string.log_pipeline_port, port))
        ensureActive()
        val process = PipelineProcess.start(this@TunnelService, config, port)
        try {
            appendLog(getString(R.string.log_pipeline_started))
            launch { readPipelineOutput(process) }
            watchPipeline(process, port) {
                appendLog(getString(R.string.log_pipeline_ready))
                runTunnel(port)
            }
        } finally {
            if (process.isAlive) {
                process.destroy()
                if (!process.waitFor(3, TimeUnit.SECONDS)) {
                    process.destroyForcibly()
                    process.waitFor(1, TimeUnit.SECONDS)
                }
            }
        }
    }

    private suspend fun runTunnel(port: Int) {
        SocksSplitProxy(port).use { split ->
            appendLog(getString(R.string.log_split_proxy_port, split.port))
            currentCoroutineContext().ensureActive()
            establishTun().use { tun ->
                val configFile = File(filesDir, "hev-session.yml")
                try {
                    configFile.writeText(HevConfig.render(split.port), Charsets.UTF_8)
                    runHev(configFile, tun.fd, port)
                } finally {
                    configFile.delete()
                }
            }
        }
    }

    private suspend fun runHev(config: File, tunFd: Int, pipelinePort: Int) {
        currentCoroutineContext().ensureActive()
        TProxyStartService(config.absolutePath, tunFd)
        try {
            appendLog(getString(R.string.log_hev_started))
            withContext(Dispatchers.Main.immediate) {
                ensureActive()
                campusProxy = Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", pipelinePort))
                publish(TunnelPhase.RUNNING, getString(R.string.status_detail_running))
                updateNotification(getString(R.string.notification_running))
            }
            awaitCancellation()
        } finally {
            TProxyStopService()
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

    private fun readPipelineOutput(process: Process) {
        try {
            InputStreamReader(process.inputStream, Charsets.UTF_8).use { reader ->
                val buffer = CharArray(4096)
                while (true) {
                    val read = reader.read(buffer)
                    if (read < 0) break
                    log.appendRaw(String(buffer, 0, read))
                    scheduleLogPublish()
                }
            }
        } catch (_: IOException) {
            // Session teardown closes the stream.
        }
    }

    private fun appendLog(line: String) {
        log.appendLine(line)
        scheduleLogPublish()
    }

    private fun scheduleLogPublish() {
        if (logPending.compareAndSet(false, true)) mainHandler.post(flushLog)
    }

    private fun publish(phase: TunnelPhase, detail: String) {
        if (phase != TunnelPhase.RUNNING) campusProxy = Proxy.NO_PROXY
        publish(TunnelSnapshot(phase, detail, log.text(), sessionId))
    }

    private fun publish(next: TunnelSnapshot) {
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
