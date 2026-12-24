package com.veto.app

import android.app.Application
import com.veto.app.data.VetoRepository
import com.veto.app.util.TimeSource
import com.veto.app.util.TrustedClock
import kotlinx.coroutines.flow.MutableSharedFlow

class VetoApplication : Application() {
    /** Pedido da tela para o serviço de acessibilidade se desligar. */
    val pauseRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** O serviço de acessibilidade acabou de conectar. */
    val serviceConnected = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    val clock: TimeSource by lazy { TrustedClock.create(this) }

    /** Instância única do processo: UI, serviço e receivers precisam ver o mesmo estado. */
    val repository: VetoRepository by lazy { VetoRepository(this, timeSource = clock) }
}
