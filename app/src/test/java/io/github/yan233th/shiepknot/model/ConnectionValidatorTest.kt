package io.github.yan233th.shiepknot.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectionValidatorTest {
    @Test
    fun acceptsTrimmedFields() {
        val result = ConnectionValidator.forSettings("  vpn.example.edu  ", "  user  ", "  secret  ")
        assertTrue(result.isSuccess)
        val config = result.getOrThrow()
        assertEquals("vpn.example.edu", config.server)
        assertEquals("user", config.account.username)
        assertEquals("secret", config.account.password)
    }

    @Test
    fun onlyStartingTheVpnRequiresAServer() {
        val saved = ConnectionValidator.forSettings("  ", "user", "secret").getOrThrow()
        assertEquals("", saved.server)
        assertTrue(ConnectionValidator.forVpn(saved).isFailure)
        assertTrue(ConnectionValidator.forVpn(saved.copy(server = "vpn.example.edu")).isSuccess)
        assertTrue("secret" !in saved.toString())
    }

    @Test
    fun rejectsServerWithWhitespace() {
        val result = ConnectionValidator.forSettings("vpn example.edu", "user", "secret")
        assertTrue(result.isFailure)
    }

    @Test
    fun rejectsBlankUsername() {
        val result = ConnectionValidator.forSettings("vpn.example.edu", "", "secret")
        assertTrue(result.isFailure)
    }

    @Test
    fun rejectsBlankPassword() {
        val result = ConnectionValidator.forSettings("vpn.example.edu", "user", "   ")
        assertTrue(result.isFailure)
    }
}
