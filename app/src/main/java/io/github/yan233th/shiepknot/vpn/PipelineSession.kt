package io.github.yan233th.shiepknot.vpn

import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.TimeoutException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Keep the tunnel's lifetime within that of the child process, including startup. */
internal suspend fun watchPipeline(
    process: Process,
    port: Int,
    timeoutMillis: Long = 60_000,
    runTunnel: suspend () -> Unit,
): Int = withContext(Dispatchers.IO) {
    val tunnel = launch {
        withTimeoutOrNull(timeoutMillis) { awaitListener(port) } ?: throw TimeoutException()
        ensureActive()
        if (process.isAlive) runTunnel()
    }
    try {
        runInterruptible { process.waitFor() }
    } finally {
        tunnel.cancel()
    }
}

// Pipeline v3.1.0 has no ready signal. A connect and immediate EOF is a quiet
// probe. Only a missing listener needs a retry, and only during startup.
private suspend fun awaitListener(port: Int) {
    val address = InetSocketAddress("127.0.0.1", port)
    var retryMillis = 25L
    while (true) {
        try {
            Socket(Proxy.NO_PROXY).use { it.connect(address, 200) }
            return
        } catch (_: ConnectException) {
            // Still starting.
        } catch (_: SocketTimeoutException) {
            // Retry within the overall startup deadline.
        }
        delay(retryMillis)
        retryMillis = (retryMillis * 2).coerceAtMost(250)
    }
}
