package io.github.yan233th.shiepknot.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectionValidatorTest {
    @Test
    fun acceptsTrimmedFields() {
        val result = ConnectionValidator.validate("  vpn.example.edu  ", "  user  ", "  secret  ")
        assertTrue(result.isSuccess)
        val config = result.getOrThrow()
        assertEquals("vpn.example.edu", config.server)
        assertEquals("user", config.username)
        assertEquals("secret", config.password)
    }

    @Test
    fun rejectsBlankServer() {
        val result = ConnectionValidator.validate("  ", "user", "secret")
        assertTrue(result.isFailure)
    }

    @Test
    fun rejectsServerWithWhitespace() {
        val result = ConnectionValidator.validate("vpn example.edu", "user", "secret")
        assertTrue(result.isFailure)
    }

    @Test
    fun rejectsBlankUsername() {
        val result = ConnectionValidator.validate("vpn.example.edu", "", "secret")
        assertTrue(result.isFailure)
    }

    @Test
    fun rejectsBlankPassword() {
        val result = ConnectionValidator.validate("vpn.example.edu", "user", "   ")
        assertTrue(result.isFailure)
    }
}
