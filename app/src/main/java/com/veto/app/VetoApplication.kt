package com.veto.app

import android.app.Application
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
import com.veto.app.data.VetoRepository
import com.veto.app.receiver.StartMonitorReceiver
import com.veto.app.service.MonitorHealth
import com.veto.app.service.UsageMonitorService
import com.veto.app.util.SystemPermissionChecker
import com.veto.app.util.TimeSource
import com.veto.app.util.TrustedClock
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class VetoApplication : Application() {
    /** Pedido da tela para o serviço de acessibilidade se desligar. */
    val pauseRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** O serviço de acessibilidade acabou de conectar. */
    val serviceConnected = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    val clock: TimeSource by lazy { TrustedClock.create(this) }

    /** Instância única do processo: UI, serviço e receivers precisam ver o mesmo estado. */
    val repository: VetoRepository by lazy { VetoRepository(this, timeSource = clock) }

    /** O monitor está de fato rodando? Atualizado pelos dois serviços. */
    val monitorHealth: MonitorHealth by lazy { MonitorHealth.create(this) }

    private val permissions by lazy { SystemPermissionChecker(this) }
    private val scope = MainScope()
    private val _usageMonitorWanted = MutableStateFlow(false)

    /** O bloqueio depende do [UsageMonitorService]? Só com a Acessibilidade desligada. */
    val usageMonitorWanted: StateFlow<Boolean> = _usageMonitorWanted.asStateFlow()

    override fun onCreate() {
        super.onCreate()
        scope.launch { repository.setupCompleteFlow.collect { syncUsageMonitor() } }
        scope.launch { permissions.changes().collect { syncUsageMonitor() } }
    }

    /** Liga ou desliga o monitor por acesso ao uso conforme as permissões atuais. */
    fun syncUsageMonitor() {
        val wanted = repository.setupCompleteFlow.value &&
            !permissions.isAccessibilityServiceEnabled() &&
            permissions.isUsageAccessGranted() &&
            permissions.isOverlayPermissionGranted()
        _usageMonitorWanted.value = wanted // para desligar, o próprio serviço observa isto
        StartMonitorReceiver.schedule(this, wanted)
        if (!wanted) return
        try {
            ContextCompat.startForegroundService(this, Intent(this, UsageMonitorService::class.java))
        } catch (e: IllegalStateException) {
            // Segundo plano sem isenção: nova tentativa ao abrir o Veto
            Log.e("VetoApplication", "Não foi possível iniciar o monitor", e)
        }
    }
}
