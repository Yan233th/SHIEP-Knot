package io.github.yan233th.shiepknot.vpn

import java.net.InetSocketAddress
import java.net.ServerSocket
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeoutException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PipelineSessionTest {
    @Test(timeout = 5000)
    fun waitsForListenerAndClosesProbeWithoutSendingData() = runBlocking {
        val process = Child()
        val port = freePort()
        val running = CompletableDeferred<Unit>()
        val closed = CompletableDeferred<Unit>()
        val result = async {
            watchPipeline(process, port) {
                running.complete(Unit)
                try {
                    awaitCancellation()
                } finally {
                    closed.complete(Unit)
                }
            }
        }
        process.waiting.await()
        assertFalse(running.isCompleted)
        ServerSocket().use { listener ->
            listener.bind(InetSocketAddress("127.0.0.1", port))
            running.await()
            listener.soTimeout = 1000
            listener.accept().use { assertEquals(-1, it.getInputStream().read()) }
            process.exit.complete(17)
            assertEquals(17, result.await())
            assertTrue(closed.isCompleted)
        }
    }

    @Test(timeout = 5000)
    fun earlyExitInterruptsStartupWithTheExitCode() = runBlocking {
        val process = Child()
        val result = async {
            watchPipeline(process, freePort()) { error("Unexpected activation") }
        }
        process.waiting.await()
        process.exit.complete(1)
        assertEquals(1, result.await())
    }

    @Test(timeout = 5000)
    fun stopInterruptsStartupEvenIfChildIsStillAlive() = runBlocking {
        val process = Child()
        val job = async {
            watchPipeline(process, freePort()) { error("Unexpected activation") }
        }
        process.waiting.await()
        job.cancelAndJoin()
        assertTrue(job.isCancelled)
    }

    @Test(timeout = 5000)
    fun timeoutCancelsProcessWait() {
        assertThrows(TimeoutException::class.java) {
            runBlocking {
                watchPipeline(Child(), freePort(), timeoutMillis = 100) { error("Unexpected activation") }
            }
        }
    }

    @Test(timeout = 5000)
    fun deadChildCannotActivateAnAlreadyListeningPort() = runBlocking {
        val process = Child()
        process.exit.complete(2)
        ServerSocket(0).use {
            assertEquals(2, watchPipeline(process, it.localPort) { error("Unexpected activation") })
        }
    }

    private fun freePort() = ServerSocket(0).use { it.localPort }

    private class Child : Process() {
        val waiting = CompletableDeferred<Unit>()
        val exit = CompletableFuture<Int>()

        override fun waitFor(): Int {
            waiting.complete(Unit)
            return exit.get()
        }

        override fun exitValue(): Int = exit.getNow(null) ?: throw IllegalThreadStateException()
        override fun destroy() = error("Unexpected destroy")
        override fun getInputStream() = error("Unexpected read")
        override fun getErrorStream() = error("Unexpected read")
        override fun getOutputStream() = error("Unexpected write")
    }
}
