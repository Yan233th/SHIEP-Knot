package io.github.yan233th.shiepknot.runtime

import java.net.InetSocketAddress
import java.net.Proxy
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class TunnelSnapshotTest {
    private val proxy = Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", 12345))

    @Test
    fun onlyAnInactiveVpnAllowsDirectCampusAccess() {
        for (phase in TunnelPhase.entries) {
            val snapshot = TunnelSnapshot(phase, "", "", 1, proxy)
            when (phase) {
                TunnelPhase.STOPPED, TunnelPhase.FAILED -> assertSame(Proxy.NO_PROXY, snapshot.campusProxy)
                TunnelPhase.STARTING, TunnelPhase.STOPPING -> assertNull(snapshot.campusProxy)
                TunnelPhase.RUNNING -> assertSame(proxy, snapshot.copy(logText = "new log").campusProxy)
            }
        }
        assertNull(TunnelSnapshot(TunnelPhase.RUNNING, "", "", 1).campusProxy)
    }
}
