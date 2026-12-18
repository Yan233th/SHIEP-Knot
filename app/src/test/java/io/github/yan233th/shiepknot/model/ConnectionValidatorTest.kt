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
    fun onlyStartingTheVpnRequiresAServer() {
        val saved = ConnectionValidator.forSettings("  ", "user", true).getOrThrow()
        assertEquals("", saved.server)
        assertTrue(ConnectionValidator.forVpn(saved).isFailure)
        assertTrue(ConnectionValidator.forVpn(saved.copy(server = "vpn.example.edu")).isSuccess)
        assertTrue("user" !in saved.toString())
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
