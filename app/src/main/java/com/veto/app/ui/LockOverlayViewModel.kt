package com.veto.app.ui

import com.veto.app.data.VetoRepository
import com.veto.app.model.LockConfig
import com.veto.app.util.TimeSource
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

/** Tela de bloqueio de [packageName]: ao autenticar, libera o app. */
class LockOverlayViewModel(
    repository: VetoRepository,
    private val packageName: String,
    timeSource: TimeSource,
    hashDispatcher: CoroutineDispatcher = Dispatchers.Default
) : UnlockViewModel(repository, timeSource, hashDispatcher) {

    // A liberação vai direto para o repositório, que o serviço observa. Passar
    // pelo serviço perdia o desbloqueio em silêncio se ele estivesse desconectado.
    override suspend fun onAuthenticated(config: LockConfig) {
        repository.unlockApp(packageName, config.unlockDurationMinutes)
    }
}
