package com.veto.app.domain

/** Uma tela de app que veio para a frente. */
data class OpenedScreen(val packageName: String, val className: String?)

/** Um registro do Android sobre uma tela. [time] é a hora do sistema (epoch millis). */
data class ScreenEvent(val time: Long, val kind: Kind, val packageName: String, val className: String?) {
    enum class Kind { RESUMED, PAUSED, STOPPED, SCREEN_OFF }
}

/** Registros do Android desde [from], do mais antigo para o mais novo. */
fun interface ScreenLog {
    fun eventsSince(from: Long): List<ScreenEvent>
}

/**
 * Transforma consultas repetidas ao registro de uso em "telas abertas desde a última vez",
 * sem perder nem repetir nenhuma.
 *
 * O registro usa a hora do sistema, e o Android o reescreve quando ela muda. Por isso uma
 * mudança de hora recomeça a leitura: seguir da posição antiga deixaria de ver aberturas.
 *
 * Em Recentes, o Android mantém o app ativo na miniatura por alguns segundos. Voltar a ele
 * nesse intervalo não gera registro de abertura: só dá para notar porque a tela inicial é
 * pausada e nenhuma outra tela abre no lugar.
 */
class ForegroundTracker(
    private val log: ScreenLog,
    private val isHome: (packageName: String) -> Boolean,
    private val wallClock: () -> Long,
    private val elapsedClock: () -> Long
) {
    private var lastTime = 0L
    private var seenAtLastTime = 0
    private var clockOffset: Long? = null

    private var current: OpenedScreen? = null
    private var currentIsActive = false

    /** App que continua ativo atrás da tela inicial (miniatura em Recentes). */
    private var behindHome: OpenedScreen? = null

    /** Provável volta por Recentes, à espera da próxima consulta para confirmar. */
    private var returning: OpenedScreen? = null

    /** Há uma volta a confirmar: vale consultar de novo logo. */
    val needsConfirmation: Boolean get() = returning != null

    fun poll(): List<OpenedScreen> {
        val offset = wallClock() - elapsedClock()
        val known = clockOffset
        clockOffset = offset // acompanha também os pequenos acertos automáticos da hora
        if (known == null || kotlin.math.abs(offset - known) > CLOCK_TOLERANCE_MS) return restart()

        val toConfirm = returning
        val events = log.eventsSince(lastTime)
        // Dois registros podem ter o mesmo milissegundo: relê esse instante e pula os já vistos
        val fresh = events.drop(minOf(seenAtLastTime, events.count { it.time == lastTime }))
        remember(events)
        val opened = fresh.mapNotNull(::apply)
        // Nada abriu desde então: era mesmo a volta ao app
        if (toConfirm != null && returning === toConfirm) {
            returning = null
            behindHome = null
            current = toConfirm
            currentIsActive = true
            return opened + toConfirm
        }
        return opened
    }

    /** Só interessa o que está aberto agora, não o caminho até aqui. */
    private fun restart(): List<OpenedScreen> {
        lastTime = wallClock() - LOOK_BACK_MS
        seenAtLastTime = 0
        forget()
        val events = log.eventsSince(lastTime)
        remember(events)
        return events.mapNotNull(::apply).takeLast(1)
    }

    private fun remember(events: List<ScreenEvent>) {
        val newest = events.lastOrNull()?.time ?: return
        lastTime = newest
        seenAtLastTime = events.count { it.time == newest }
    }

    private fun forget() {
        current = null
        currentIsActive = false
        behindHome = null
        returning = null
    }

    /** Atualiza o estado e devolve a tela, se o registro for de uma abertura. */
    private fun apply(event: ScreenEvent): OpenedScreen? {
        val screen = OpenedScreen(event.packageName, event.className)
        when (event.kind) {
            ScreenEvent.Kind.RESUMED -> {
                val previous = current
                behindHome = when {
                    !isHome(screen.packageName) -> null
                    previous == null || isHome(previous.packageName) -> behindHome
                    else -> previous.takeIf { currentIsActive }
                }
                returning = null
                current = screen
                currentIsActive = true
                return screen
            }
            ScreenEvent.Kind.PAUSED, ScreenEvent.Kind.STOPPED -> when {
                // Saiu mesmo: abrir outro app a partir de Recentes pausa o da miniatura
                screen == behindHome -> {
                    behindHome = null
                    returning = null
                }
                screen == current && event.kind == ScreenEvent.Kind.PAUSED -> {
                    currentIsActive = false
                    if (isHome(screen.packageName)) returning = behindHome
                }
            }
            ScreenEvent.Kind.SCREEN_OFF -> forget()
        }
        return null
    }

    companion object {
        const val CLOCK_TOLERANCE_MS = 1_000L
        const val LOOK_BACK_MS = 6 * 60 * 60_000L
    }
}
