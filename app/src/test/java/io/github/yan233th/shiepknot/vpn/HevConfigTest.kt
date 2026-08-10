package io.github.yan233th.shiepknot.vpn

import org.junit.Assert.assertTrue
import org.junit.Test

class HevConfigTest {
    @Test
    fun rendersSocksPort() {
        val yaml = HevConfig.render(12345)
        assertTrue(yaml.contains("port: 12345"))
        assertTrue(yaml.contains("address: 127.0.0.1"))
        assertTrue(yaml.contains("udp: 'udp'"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsInvalidPort() {
        HevConfig.render(0)
    }
}
