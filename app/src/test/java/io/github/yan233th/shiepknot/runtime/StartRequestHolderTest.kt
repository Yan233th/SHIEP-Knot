package io.github.yan233th.shiepknot.runtime

import io.github.yan233th.shiepknot.model.CampusAccount
import io.github.yan233th.shiepknot.model.ConnectionConfig
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class StartRequestHolderTest {
    private val config = ConnectionConfig("vpn.example", CampusAccount("student", "test"))

    @After fun clearPendingRequest() {
        StartRequestHolder.consume()
    }

    @Test fun pendingStartCannotBeOverwrittenOrDeliveredTwice() {
        StartRequestHolder.submit(config) { assertTrue(StartRequestHolder.hasPending()) }
        StartRequestHolder.submit(config.copy(server = "other.example")) { error("Duplicate launch") }
        assertSame(config, StartRequestHolder.consume())
        assertNull(StartRequestHolder.consume())
    }

    @Test fun failedLaunchReleasesCredentialsAndAllowsRetry() {
        assertThrows(IllegalStateException::class.java) {
            StartRequestHolder.submit(config) { error("Service unavailable") }
        }
        assertFalse(StartRequestHolder.hasPending())
        StartRequestHolder.submit(config) {}
        assertSame(config, StartRequestHolder.consume())
    }
}
