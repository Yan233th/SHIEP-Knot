package io.github.yan233th.shiepknot.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectionValidatorTest {
    @Test
    fun acceptsTrimmedFields() {
        val result = ConnectionValidator.forSettings("  vpn.example.edu  ", "  user  ", true)
        assertTrue(result.isSuccess)
        val config = result.getOrThrow()
        assertEquals("vpn.example.edu", config.server)
        assertEquals("user", config.username)
        assertTrue(config.hasPassword)
    }

    @Test
    fun startingTheVpnResolvesTheDefaultWithoutChangingTheSavedProfile() {
        val saved = ConnectionValidator.forSettings("  ", "user", true).getOrThrow()
        assertEquals("vpn.shiep.edu.cn", saved.effectiveServer)
        assertEquals(saved.effectiveServer, ConnectionValidator.forVpn(saved).getOrThrow().server)
        assertEquals("", saved.server)
        assertTrue(ConnectionValidator.forVpn(saved.copy(hasPassword = false)).isFailure)
        assertTrue("user" !in saved.toString())
    }

    @Test
    fun aCustomServerWinsAndAnInvalidOneDoesNotFallBack() {
        val custom = ConnectionConfig("https://vpn.example.edu:8443", "user", true)
        assertEquals(custom.server, custom.effectiveServer)
        assertEquals(custom, ConnectionValidator.forVpn(custom).getOrThrow())
        assertTrue(ConnectionValidator.forVpn(custom.copy(server = "bad server")).isFailure)
    }

    @Test
    fun rejectsServerWithWhitespace() {
        val result = ConnectionValidator.forSettings("vpn example.edu", "user", true)
        assertTrue(result.isFailure)
    }

    @Test
    fun rejectsBlankUsername() {
        val result = ConnectionValidator.forSettings("vpn.example.edu", "", true)
        assertTrue(result.isFailure)
    }

    @Test
    fun rejectsMissingPassword() {
        val result = ConnectionValidator.forSettings("vpn.example.edu", "user", false)
        assertTrue(result.isFailure)
    }
}
