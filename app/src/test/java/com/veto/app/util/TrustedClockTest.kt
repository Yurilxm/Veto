package com.veto.app.util

import org.junit.Assert.assertEquals
import org.junit.Test

class TrustedClockTest {
    private var wall = 1_000_000L
    private var elapsed = 5_000L
    private var saved: Pair<Int, Long>? = null

    private fun clock(boot: Int = 1) =
        TrustedClock(boot, { elapsed }, { wall }, { saved }, { b, a -> saved = b to a })

    @Test
    fun mudarAHoraDoAparelhoNaoAfetaORelogio() {
        val clock = clock()
        val start = clock.currentTimeMillis()
        assertEquals(1_000_000L, start)
        wall += 3_600_000 // usuário adianta 1 h
        elapsed += 10_000
        assertEquals(start + 10_000, clock.currentTimeMillis())
    }

    @Test
    fun processoReiniciadoNoMesmoBootMantemAAncora() {
        val start = clock().currentTimeMillis()
        wall += 3_600_000
        assertEquals(start, clock().currentTimeMillis())
    }

    @Test
    fun novoBootRefazAAncora() {
        clock()
        wall = 2_000_000
        elapsed = 100
        assertEquals(2_000_000L, clock(boot = 2).currentTimeMillis())
    }
}
