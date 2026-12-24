package com.veto.app.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PinRulesTest {
    @Test
    fun validaTamanhoEDigitos() {
        listOf("1234", "00000000").forEach { assertTrue(it, PinRules.isValid(it)) }
        listOf("", "123", "123456789", "12.-", "12 4", "١٢٣٤").forEach { assertFalse(it, PinRules.isValid(it)) }
    }

    @Test
    fun sanitizeSoDeixaOQuePodeSerDigitadoDepois() {
        assertEquals("1234", PinRules.sanitize("1a2.3-4"))
        assertEquals("12345678", PinRules.sanitize("1234567890"))
    }
}
