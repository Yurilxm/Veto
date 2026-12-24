package com.veto.app.ui

import com.veto.app.data.VetoRepository
import com.veto.app.util.TimeSource
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

/** Trava do próprio Veto. */
class PinGateViewModel(
    repository: VetoRepository,
    timeSource: TimeSource,
    hashDispatcher: CoroutineDispatcher = Dispatchers.Default
) : UnlockViewModel(repository, timeSource, hashDispatcher) {

    /** Volta a exigir a credencial (o Veto saiu da tela ou a confirmação já foi usada). */
    fun lock() {
        clearInput()
        setUnlocked(false)
    }

    /** Dispensa a trava quando a pessoa acabou de criar a credencial nesta sessão. */
    fun markUnlocked() = setUnlocked(true)
}
