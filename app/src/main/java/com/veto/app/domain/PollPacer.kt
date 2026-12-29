package com.veto.app.domain

/**
 * De quanto em quanto tempo consultar o registro de uso. Logo depois de bloquear, a
 * consulta acelera: bancos trocam de tela sozinhos ao abrir e tomam a frente da tela de
 * bloqueio, e só na consulta seguinte dá para cobri-los de novo.
 */
class PollPacer {
    private var fastUntil = 0L

    /** [now] é o tempo monotônico, em milissegundos. */
    fun onLockShown(now: Long) {
        fastUntil = now + FAST_PERIOD_MS
    }

    /** O usuário saiu ou liberou o app: não há mais disputa. */
    fun onLockGone() {
        fastUntil = 0
    }

    // A confirmação vem primeiro: antecipá-la confundiria outro app abrindo com a volta
    fun nextDelay(now: Long, confirming: Boolean): Long = when {
        confirming -> CONFIRM_MS
        now < fastUntil -> FAST_MS
        else -> INTERVAL_MS
    }

    companion object {
        const val INTERVAL_MS = 400L
        const val FAST_MS = 100L

        /** Os bancos medidos levaram até 5 s para trocar de tela. */
        const val FAST_PERIOD_MS = 10_000L

        /** Espera para confirmar uma volta por Recentes: folga para outro app terminar de abrir. */
        const val CONFIRM_MS = 250L
    }
}
