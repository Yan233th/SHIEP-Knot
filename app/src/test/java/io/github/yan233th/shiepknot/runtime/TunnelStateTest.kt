package io.github.yan233th.shiepknot.runtime

import io.github.yan233th.shiepknot.model.ConnectionConfig
import java.net.InetSocketAddress
import java.net.Proxy
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test

class TunnelStateTest {
    private val tunnel = TunnelState()
    private val config = ConnectionConfig("vpn.example", "student", true)

    @Test fun observingAnIdleTunnelNeedsNoStartOrService() = runBlocking {
        assertEquals(TunnelPhase.STOPPED, tunnel.snapshots.first().phase)
        assertSame(Proxy.NO_PROXY, tunnel.snapshots.value.campusProxy)
        assertEquals("", tunnel.logs.first())
        assertNull(tunnel.consumeStart())
    }

    @Test fun campusRequestsPauseAsSoonAsAStartIsPending() {
        tunnel.submit(config, "Starting") {
            assertNull(tunnel.snapshots.value.campusProxy)
            tunnel.submit(config.copy(server = "other.example"), "Starting") { error("Duplicate launch") }
        }
        assertSame(config, tunnel.consumeStart())
        assertNull(tunnel.consumeStart())
        assertNull(tunnel.snapshots.value.campusProxy)
        tunnel.submit(config, "Starting") { error("Duplicate launch") }
    }

    @Test fun rejectedLaunchRestoresPreviousStateAndAllowsRetry() {
        val previous = TunnelSnapshot(TunnelPhase.FAILED, "Failed", 0)
        tunnel.publish(previous)
        assertThrows(IllegalStateException::class.java) {
            tunnel.submit(config, "Starting") { error("Service unavailable") }
        }
        assertNull(tunnel.consumeStart())
        assertSame(previous, tunnel.snapshots.value)
        tunnel.submit(config, "Starting") {}
        assertSame(config, tunnel.consumeStart())
    }

    @Test fun returningReadersSeeTheLiveProxyAndOldServicesCannotResetANewSession() = runBlocking {
        val proxy = Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", 12345))
        tunnel.submit(config, "Starting") {}
        tunnel.consumeStart()
        tunnel.publish(TunnelSnapshot(TunnelPhase.RUNNING, "Running", 1, proxy))
        assertSame(proxy, tunnel.snapshots.first().campusProxy)
        tunnel.log.appendLine("Stopped")
        val stopped = TunnelSnapshot(TunnelPhase.STOPPED, "Stopped", 1)
        tunnel.publish(stopped)
        assertEquals("Stopped\n", tunnel.logs.first())
        tunnel.submit(config, "Starting") {}
        tunnel.publish(stopped)
        assertEquals(TunnelSnapshot(TunnelPhase.STARTING, "Starting", 2), tunnel.snapshots.value)
    }
}
