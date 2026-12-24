package com.veto.app.domain

/** Espera progressiva após erros seguidos. Vale para PIN, padrão e código de recuperação. */
object LockoutPolicy {
    const val FREE_ATTEMPTS = 5

    /** Espera, em ms, ao atingir [failedAttempts] erros seguidos (0 = pode tentar de novo). */
    fun lockoutMillis(failedAttempts: Int): Long = when {
        failedAttempts < FREE_ATTEMPTS -> 0
        failedAttempts == 5 -> 30_000
        failedAttempts == 6 -> 60_000
        failedAttempts == 7 -> 300_000
        failedAttempts == 8 -> 900_000
        else -> 1_800_000
    }
}
