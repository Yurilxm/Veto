package com.veto.app

import android.app.Application
import com.veto.app.data.VetoRepository
import com.veto.app.util.TimeSource
import com.veto.app.util.TrustedClock

class VetoApplication : Application() {
    val clock: TimeSource by lazy { TrustedClock.create(this) }

    /** Instância única do processo: UI, serviço e receivers precisam ver o mesmo estado. */
    val repository: VetoRepository by lazy { VetoRepository(this, timeSource = clock) }
}
