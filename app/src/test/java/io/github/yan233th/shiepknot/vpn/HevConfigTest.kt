package io.github.yan233th.shiepknot.vpn

import org.junit.Assert.assertTrue
import org.junit.Test

class HevConfigTest {
    @Test
    fun rendersSocksPortAndMapDns() {
        val yaml = HevConfig.render(12345)
        assertTrue(yaml.contains("port: 12345"))
        assertTrue(yaml.contains("address: 127.0.0.1"))
        assertTrue(yaml.contains("udp: 'udp'"))
        assertTrue(yaml.contains("mapdns:"))
        assertTrue(yaml.contains("address: ${HevConfig.DNS_ADDRESS}"))
        assertTrue(yaml.contains("network: ${HevConfig.MAPPED_NETWORK}"))
        assertTrue(yaml.contains("netmask: ${HevConfig.MAPPED_NETMASK}"))
        assertTrue(yaml.contains("ipv4: ${HevConfig.TUN_ADDRESS}"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsInvalidPort() {
        HevConfig.render(0)
    }
}
