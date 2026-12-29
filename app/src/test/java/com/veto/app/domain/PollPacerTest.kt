package com.veto.app.domain

import com.veto.app.domain.PollPacer.Companion.CONFIRM_MS
import com.veto.app.domain.PollPacer.Companion.FAST_MS
import com.veto.app.domain.PollPacer.Companion.FAST_PERIOD_MS
import com.veto.app.domain.PollPacer.Companion.INTERVAL_MS
import org.junit.Assert.assertEquals
import org.junit.Test

class PollPacerTest {
    private val pacer = PollPacer()

    @Test
    fun `acelera so por um periodo depois de bloquear`() {
        assertEquals(INTERVAL_MS, pacer.nextDelay(1_000, confirming = false))
        pacer.onLockShown(1_000)
        assertEquals(FAST_MS, pacer.nextDelay(1_000 + FAST_PERIOD_MS - 1, confirming = false))
        assertEquals(INTERVAL_MS, pacer.nextDelay(1_000 + FAST_PERIOD_MS, confirming = false))
    }

    @Test
    fun `bloquear de novo renova o periodo e sair o encerra`() {
        pacer.onLockShown(0)
        pacer.onLockShown(5_000)
        assertEquals(FAST_MS, pacer.nextDelay(12_000, confirming = false))
        pacer.onLockGone()
        assertEquals(INTERVAL_MS, pacer.nextDelay(12_000, confirming = false))
    }

    @Test
    fun `a consulta rapida nao antecipa a confirmacao da volta`() {
        pacer.onLockShown(0)
        assertEquals(CONFIRM_MS, pacer.nextDelay(100, confirming = true))
    }
}
