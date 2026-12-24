package com.veto.app.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class ForegroundTrackerTest {
    private val hour = 3_600_000L
    private var wall = 1_000 * hour
    private var elapsed = 50 * hour
    private val log = mutableListOf<OpenedScreen>()
    private val tracker = ForegroundTracker(
        { from -> log.filter { it.time >= from }.sortedBy { it.time } }, { wall }, { elapsed }
    )

    private fun pass(millis: Long) {
        wall += millis
        elapsed += millis
    }

    private fun open(name: String) {
        log += OpenedScreen(wall, name, "$name.Tela")
    }

    private fun poll() = tracker.poll().map { it.packageName }

    @Test
    fun `ao iniciar informa so o app aberto agora`() {
        open("a"); pass(hour); open("b"); pass(hour)
        assertEquals(listOf("b"), poll())
        assertEquals(emptyList<String>(), poll())
    }

    @Test
    fun `sem registros nao informa nada e segue funcionando`() {
        assertEquals(emptyList<String>(), poll())
        pass(400); open("a")
        assertEquals(listOf("a"), poll())
    }

    @Test
    fun `cada abertura aparece uma vez e em ordem`() {
        poll()
        pass(100); open("a"); pass(100); open("b"); pass(100); open("a")
        assertEquals(listOf("a", "b", "a"), poll())
        pass(400)
        assertEquals(emptyList<String>(), poll())
    }

    @Test
    fun `aberturas no mesmo milissegundo nao se perdem nem se repetem`() {
        poll()
        pass(400); open("a")
        assertEquals(listOf("a"), poll())
        open("b")
        assertEquals(listOf("b"), poll())
        open("c"); pass(1); open("d")
        assertEquals(listOf("c", "d"), poll())
        assertEquals(emptyList<String>(), poll())
    }

    @Test
    fun `atrasar ou adiantar a hora nao deixa de ver aberturas`() {
        listOf(-2 * hour, -60_000L, 3 * hour).forEach { salto ->
            open("x"); poll()
            wall += salto
            // O Android reescreve o registro com a hora nova
            log.replaceAll { it.copy(time = it.time + salto) }
            poll()
            pass(400); open("bloqueado")
            assertEquals("salto $salto", listOf("bloqueado"), poll())
            pass(400)
        }
    }
}
