package com.veto.app.util

import com.veto.app.model.PatternPoint
import org.junit.Assert.*
import org.junit.Test

class SecurityUtilsTest {

    @Test
    fun testGenerateSalt() {
        val salt1 = SecurityUtils.generateSalt()
        val salt2 = SecurityUtils.generateSalt()
        assertNotNull(salt1)
        assertNotNull(salt2)
        assertNotEquals(salt1, salt2)
        assertEquals(24, salt1.length) // Base64 encoded 16 bytes = 24 chars
    }

    @Test
    fun testHashPin() {
        val pin = "1234"
        val (hash, salt) = SecurityUtils.hashPin(pin)
        assertNotNull(hash)
        assertNotNull(salt)
        assertTrue(hash.length > 0)
    }

    @Test
    fun testVerifyPinCorrect() {
        val pin = "1234"
        val (hash, salt) = SecurityUtils.hashPin(pin)
        assertTrue(SecurityUtils.verifyPin(pin, hash, salt))
    }

    @Test
    fun testVerifyPinIncorrect() {
        val pin = "1234"
        val wrongPin = "4321"
        val (hash, salt) = SecurityUtils.hashPin(pin)
        assertFalse(SecurityUtils.verifyPin(wrongPin, hash, salt))
    }

    @Test
    fun testHashPattern() {
        val pattern = listOf(
            PatternPoint(0, 0),
            PatternPoint(1, 1),
            PatternPoint(2, 2),
            PatternPoint(0, 2)
        )
        val (hash, salt) = SecurityUtils.hashPattern(pattern)
        assertNotNull(hash)
        assertNotNull(salt)
        assertTrue(hash.length > 0)
    }

    @Test
    fun testVerifyPatternCorrect() {
        val pattern = listOf(
            PatternPoint(0, 0),
            PatternPoint(1, 1),
            PatternPoint(2, 2),
            PatternPoint(0, 2)
        )
        val (hash, salt) = SecurityUtils.hashPattern(pattern)
        assertTrue(SecurityUtils.verifyPattern(pattern, hash, salt))
    }

    @Test
    fun testVerifyPatternIncorrect() {
        val pattern = listOf(
            PatternPoint(0, 0),
            PatternPoint(1, 1),
            PatternPoint(2, 2),
            PatternPoint(0, 2)
        )
        val wrongPattern = listOf(
            PatternPoint(0, 0),
            PatternPoint(1, 1),
            PatternPoint(2, 2),
            PatternPoint(2, 0)
        )
        val (hash, salt) = SecurityUtils.hashPattern(pattern)
        assertFalse(SecurityUtils.verifyPattern(wrongPattern, hash, salt))
    }

    @Test
    fun testGenerateRecoveryCode() {
        val code1 = SecurityUtils.generateRecoveryCode()
        val code2 = SecurityUtils.generateRecoveryCode()
        assertNotNull(code1)
        assertNotNull(code2)
        assertNotEquals(code1, code2)
        // Format: XXXX-XXXX-XXXX-XXXX (16 chars + 3 dashes = 19)
        assertEquals(19, code1.length)
    }

    @Test
    fun testFormatRecoveryCodeForDisplay() {
        val code = "ABCD-EFGH-IJKL-MNOP"
        val formatted = SecurityUtils.formatRecoveryCodeForDisplay(code)
        assertEquals("ABCD EFGH IJKL MNOP", formatted)
    }

    @Test
    fun testNormalizeRecoveryCodeInput() {
        assertEquals("ABCDEFGHIJKLMNOP", SecurityUtils.normalizeRecoveryCodeInput("abcd-efgh-ijkl-mnop"))
        assertEquals("ABCDEFGHIJKLMNOP", SecurityUtils.normalizeRecoveryCodeInput("ABCD EFGH IJKL MNOP"))
        assertEquals("ABCDEFGHIJKLMNOP", SecurityUtils.normalizeRecoveryCodeInput("abcd efgh ijkl mnop"))
        assertEquals("ABCDEFGHIJKLMNOP", SecurityUtils.normalizeRecoveryCodeInput("ABCDEFGHIJKLMNOP"))
    }

    @Test
    fun testHashRecoveryCode() {
        val code = "ABCDEFGHIJKLMNOP"
        val (hash, salt) = SecurityUtils.hashRecoveryCode(code)
        assertNotNull(hash)
        assertNotNull(salt)
        assertTrue(hash.length > 0)
    }

    @Test
    fun testVerifyRecoveryCodeCorrect() {
        val code = "ABCDEFGHIJKLMNOP"
        val (hash, salt) = SecurityUtils.hashRecoveryCode(code)
        assertTrue(SecurityUtils.verifyRecoveryCode(code, hash, salt))
    }

    @Test
    fun testVerifyRecoveryCodeIncorrect() {
        val code = "ABCDEFGHIJKLMNOP"
        val wrongCode = "ABCDEFGHIJKLMNOQ"
        val (hash, salt) = SecurityUtils.hashRecoveryCode(code)
        assertFalse(SecurityUtils.verifyRecoveryCode(wrongCode, hash, salt))
    }

    @Test
    fun testSameInputProducesDifferentHashesWithDifferentSalts() {
        val pin = "1234"
        val (hash1, salt1) = SecurityUtils.hashPin(pin)
        val (hash2, salt2) = SecurityUtils.hashPin(pin)
        assertNotEquals(hash1, hash2)
        assertNotEquals(salt1, salt2)
    }
}