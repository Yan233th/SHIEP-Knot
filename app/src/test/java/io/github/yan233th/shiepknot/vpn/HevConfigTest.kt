package io.github.yan233th.shiepknot.vpn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HevConfigTest {
    @Test
    fun mapDnsUsesFakeIpPoolNotSystemResolver() {
        // Regression: full tunnel without mapdns resolves real IPs and breaks
        // Pipeline domain whitelist (see prototype HevConfig).
        assertEquals("198.18.0.2", HevConfig.DNS_ADDRESS)
        assertEquals("100.64.0.0", HevConfig.MAPPED_NETWORK)
        assertEquals("255.192.0.0", HevConfig.MAPPED_NETMASK)
        assertEquals(1500, HevConfig.MTU)

        val yaml = HevConfig.render(12345)
        assertTrue(yaml.contains("mapdns:"))
        assertTrue(yaml.contains("address: ${HevConfig.DNS_ADDRESS}"))
        assertTrue(yaml.contains("network: ${HevConfig.MAPPED_NETWORK}"))
        assertTrue(yaml.contains("netmask: ${HevConfig.MAPPED_NETMASK}"))
        assertTrue(yaml.contains("port: 12345"))
        assertTrue(yaml.contains("udp: 'udp'"))
        // Must not reintroduce public DNS placeholders in hev YAML.
        assertFalse(yaml.contains("1.1.1.1"))
        assertFalse(yaml.contains("8.8.8.8"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsInvalidPort() {
        HevConfig.render(0)
    }
}
