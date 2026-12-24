package com.veto.app.domain

/** Uma tela de app que veio para a frente. [time] é a hora do sistema (epoch millis). */
data class OpenedScreen(val time: Long, val packageName: String, val className: String?)

/** Registro do Android com as telas abertas desde [from], da mais antiga para a mais nova. */
fun interface ScreenLog {
    fun openedSince(from: Long): List<OpenedScreen>
}

/**
 * Transforma consultas repetidas ao registro de uso em "telas abertas desde a última vez",
 * sem perder nem repetir nenhuma.
 *
 * O registro usa a hora do sistema, e o Android o reescreve quando ela muda. Por isso uma
 * mudança de hora recomeça a leitura: seguir da posição antiga deixaria de ver aberturas.
 */
class ForegroundTracker(
    private val log: ScreenLog,
    private val wallClock: () -> Long,
    private val elapsedClock: () -> Long
) {
    private var lastTime = 0L
    private var seenAtLastTime = 0
    private var clockOffset: Long? = null

    fun poll(): List<OpenedScreen> {
        val offset = wallClock() - elapsedClock()
        val known = clockOffset
        if (known == null || kotlin.math.abs(offset - known) > CLOCK_TOLERANCE_MS) {
            clockOffset = offset
            return restart()
        }
        clockOffset = offset // acompanha os pequenos acertos automáticos da hora

        val events = log.openedSince(lastTime)
        // Duas telas podem abrir no mesmo milissegundo: relê esse instante e pula as já vistas
        val fresh = events.drop(minOf(seenAtLastTime, events.count { it.time == lastTime }))
        remember(events)
        return fresh
    }

    /** Só interessa o que está aberto agora, não o caminho até aqui. */
    private fun restart(): List<OpenedScreen> {
        lastTime = wallClock() - LOOK_BACK_MS
        seenAtLastTime = 0
        val events = log.openedSince(lastTime)
        remember(events)
        return events.takeLast(1)
    }

    private fun remember(events: List<OpenedScreen>) {
        val newest = events.lastOrNull()?.time ?: return
        lastTime = newest
        seenAtLastTime = events.count { it.time == newest }
    }

    companion object {
        const val CLOCK_TOLERANCE_MS = 1_000L
        const val LOOK_BACK_MS = 6 * 60 * 60_000L
    }
}
