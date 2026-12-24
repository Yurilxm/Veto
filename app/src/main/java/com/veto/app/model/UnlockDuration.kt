package com.veto.app.model

/**
 * Por quanto tempo, em minutos a partir do desbloqueio, dá para voltar ao app sem
 * a credencial. Nunca interrompe quem está usando o app: só vale depois de sair.
 */
object UnlockDuration {
    /** Pede a credencial a cada volta ao app. */
    const val ON_EXIT = 0

    val OPTIONS = listOf(ON_EXIT, 5, 15, 30, 60, 5 * 60, 6 * 60, 12 * 60)

    /** Valores de versões antigas (1 a 60 min livres) viram a opção mais segura. */
    fun normalize(minutes: Int): Int = if (minutes in OPTIONS) minutes else ON_EXIT
}
