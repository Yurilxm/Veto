package com.veto.app.ui

import com.veto.app.data.VetoRepository
import com.veto.app.model.LockConfig
import com.veto.app.util.TimeSource
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

/** Tela de bloqueio de um app por vez: ao autenticar, libera o que estiver na tela. */
class LockOverlayViewModel(
    repository: VetoRepository,
    private var packageName: String,
    timeSource: TimeSource,
    hashDispatcher: CoroutineDispatcher = Dispatchers.Default
) : UnlockViewModel(repository, timeSource, hashDispatcher) {

    /**
     * A tela passou a cobrir [packageName]. Repetir o mesmo app, como quando um banco toma
     * a frente ao abrir, mantém o que já foi digitado.
     */
    fun show(packageName: String) {
        if (packageName == this.packageName && !unlocked.value) return
        this.packageName = packageName
        startSession()
    }

    // A liberação vai direto para o repositório, que o serviço observa. Passar
    // pelo serviço perdia o desbloqueio em silêncio se ele estivesse desconectado.
    override suspend fun onAuthenticated(config: LockConfig) {
        repository.unlockApp(packageName, config.unlockDurationMinutes)
    }
}
