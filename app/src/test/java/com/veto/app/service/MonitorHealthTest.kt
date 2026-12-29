package com.veto.app.service

import com.veto.app.data.FakeSharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MonitorHealthTest {
    private val minute = 60_000L
    private val hour = 60 * minute
    private var now = 1_000 * hour
    private var sinceBoot = 100 * hour
    private val exits = mutableListOf<Long>()
    private val prefs = FakeSharedPreferences()

    /** Cada instância equivale a um processo novo do Veto. */
    private fun process() = MonitorHealth(prefs, { exits }, { now }, { sinceBoot })

    private fun pass(millis: Long) {
        now += millis
        sinceBoot += millis
    }

    private fun killed() {
        exits += now
    }

    @Test
    fun `encerrado pelo Android e religado horas depois informa a parada`() {
        process().onStarted("uso")
        pass(hour); killed()
        val from = now
        pass(10 * hour)
        val health = process()
        assertFalse("sem serviço ainda", health.running.value)
        assertEquals(MonitorGap(from, now), health.onStarted("uso"))
        assertTrue(health.running.value)

        pass(hour)
        assertEquals("o aviso sobrevive ao processo", MonitorGap(from, from + 10 * hour), process().lastGap.value)
    }

    @Test
    fun `dispensar o aviso vale para sempre`() {
        process().onStarted("uso")
        killed(); pass(hour)
        process().apply { onStarted("uso"); dismissGap(); assertNull(lastGap.value) }
        assertNull(process().lastGap.value)
    }

    @Test
    fun `primeira vez e religada rapida nao sao falha`() {
        killed(); pass(hour)
        assertNull("nunca tinha ligado", process().onStarted("uso"))
        killed(); pass(minute)
        assertNull("atualização do Veto", process().onStarted("uso"))
    }

    @Test
    fun `desligado de proposito nao e falha`() {
        process().apply { onStarted("uso"); onStopped("uso"); assertFalse(running.value) }
        killed(); pass(hour)
        assertNull(process().onStarted("uso"))
    }

    @Test
    fun `encerramento antigo, de antes da ultima partida, nao conta`() {
        killed(); pass(hour)
        process().onStarted("uso")
        pass(hour) // o aparelho desligou: nenhum encerramento é registrado
        sinceBoot = minute
        assertNull(process().onStarted("uso"))
    }

    @Test
    fun `tempo com o aparelho desligado nao conta`() {
        process().onStarted("uso")
        killed()
        pass(8 * hour); sinceBoot = 2 * minute
        assertNull(process().onStarted("uso"))
        killed(); pass(8 * hour); sinceBoot = 20 * minute
        assertEquals(MonitorGap(now - 20 * minute, now), process().onStarted("uso"))
    }

    @Test
    fun `na troca de modo o monitor nao aparece como parado`() {
        val health = process()
        health.onStarted("uso")
        health.onStarted("acessibilidade")
        health.onStopped("uso")
        assertTrue(health.running.value)
        health.onStopped("acessibilidade")
        assertFalse(health.running.value)
    }

    @Test
    fun `sugestao recusada nao volta`() {
        process().dismissTip("bateria")
        assertEquals(setOf("bateria"), process().dismissedTips.value)
    }
}
