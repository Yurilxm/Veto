package com.veto.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LockoutPolicyTest {
    @Test
    fun `tabela de espera`() {
        val seconds = (0..10).map { LockoutPolicy.lockoutMillis(it) / 1000 }
        assertEquals(listOf<Long>(0, 0, 0, 0, 0, 30, 60, 300, 900, 1800, 1800), seconds)
    }

    @Test
    fun `espera nunca diminui e vale para contagens absurdas`() {
        (0..100).zipWithNext().forEach { (a, b) ->
            assertTrue(LockoutPolicy.lockoutMillis(a) <= LockoutPolicy.lockoutMillis(b))
        }
        assertEquals(1_800_000L, LockoutPolicy.lockoutMillis(Int.MAX_VALUE))
        assertEquals(0L, LockoutPolicy.lockoutMillis(-1))
    }
}
