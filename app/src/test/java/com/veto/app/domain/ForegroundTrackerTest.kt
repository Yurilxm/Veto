package com.veto.app.domain

import com.veto.app.domain.ScreenEvent.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ForegroundTrackerTest {
    private val hour = 3_600_000L
    private var wall = 1_000 * hour
    private var elapsed = 50 * hour
    private val log = mutableListOf<ScreenEvent>()
    private val tracker = ForegroundTracker(
        { from -> log.filter { it.time >= from }.sortedBy { it.time } }, { it == "home" }, { wall }, { elapsed }
    )

    private fun pass(millis: Long) {
        wall += millis
        elapsed += millis
    }

    private fun event(kind: Kind, name: String) {
        log += ScreenEvent(wall, kind, name, "$name.Tela")
    }

    private fun open(name: String) = event(Kind.RESUMED, name)
    private fun pause(name: String) = event(Kind.PAUSED, name)
    private fun stop(name: String) = event(Kind.STOPPED, name)

    /** Em Recentes com o app ainda ativo na miniatura: ele não é pausado. */
    private fun appInRecents() {
        poll()
        pass(400); open("a"); poll()
        pass(400); open("home"); poll()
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

    // ------------------------------------------------------------- volta por Recentes

    @Test
    fun `voltar ao app ainda ativo em Recentes conta como abertura`() {
        appInRecents()
        pass(5_000); pause("home"); stop("home")
        assertEquals("ainda pode ser outro app abrindo", emptyList<String>(), poll())
        assertTrue(tracker.needsConfirmation)
        pass(150)
        assertEquals(listOf("a"), poll())
        assertFalse(tracker.needsConfirmation)
        assertEquals("uma vez só", emptyList<String>(), poll())
    }

    @Test
    fun `da para ir a Recentes e voltar varias vezes`() {
        appInRecents()
        repeat(3) {
            pass(400); pause("home"); poll(); pass(150)
            assertEquals(listOf("a"), poll())
            pass(400); open("home")
            assertEquals(listOf("home"), poll())
        }
    }

    @Test
    fun `ir e voltar entre duas consultas tambem e notado`() {
        poll()
        pass(400); open("a"); poll()
        pass(50); open("home"); pass(50); pause("home")
        assertEquals(listOf("home"), poll())
        pass(150)
        assertEquals(listOf("a"), poll())
    }

    @Test
    fun `abrir outro app a partir de Recentes nao conta como volta`() {
        appInRecents()
        pass(400); pause("home"); poll() // a consulta caiu no meio da troca
        pass(50); open("b")
        assertEquals(listOf("b"), poll())
        pass(400)
        assertEquals(emptyList<String>(), poll())
    }

    @Test
    fun `outro app que demora a abrir nao e confundido com a volta`() {
        appInRecents()
        pass(400); pause("home"); pause("a"); poll()
        pass(2_000)
        assertEquals(emptyList<String>(), poll())
        open("b")
        assertEquals(listOf("b"), poll())
    }

    @Test
    fun `app ja parado ou tela apagada nao contam como volta`() {
        appInRecents()
        pass(3_000); stop("a"); pass(400); pause("home"); poll(); pass(400)
        assertEquals(emptyList<String>(), poll())

        pass(400); open("a"); open("home"); poll()
        pass(400); pause("home"); event(Kind.SCREEN_OFF, "android"); poll(); pass(400)
        assertEquals(emptyList<String>(), poll())
    }

    @Test
    fun `voltar com registro normal de abertura nao repete`() {
        appInRecents()
        pass(400); pause("home"); open("a")
        assertEquals(listOf("a"), poll())
        pass(400)
        assertEquals(emptyList<String>(), poll())
    }
}
