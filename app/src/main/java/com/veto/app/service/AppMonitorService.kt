package com.veto.app.service

import android.accessibilityservice.AccessibilityService
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import com.veto.app.VetoApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Recebe do sistema a troca de janelas e repassa ao monitor, que decide.
 * Só usa o nome do pacote do evento; não lê o conteúdo da tela.
 */
class AppMonitorService : AccessibilityService() {
    private companion object {
        const val TAG = "VetoAppMonitor"
    }

    // Tudo na main thread: a decisão usa só estado em memória e, sendo síncrona,
    // não corre o risco de bloquear depois que o usuário já saiu do app.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var host: BlockHost

    override fun onCreate() {
        super.onCreate()
        scope.launch { (application as VetoApplication).pauseRequests.collect { disableSelf() } }
        host = BlockHost(this, TAG)
        host.start()
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        Log.i(TAG, "Serviço de acessibilidade conectado")
        host.refreshProtectedApps()
        // Se falhar, os eventos de acessibilidade chegam do mesmo jeito
        host.startInForeground()
        (application as VetoApplication).serviceConnected.tryEmit(Unit)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            if (host.isDebuggable) Log.d(TAG, "janela: ${event.packageName}/${event.className}")
            host.monitor.onWindowChanged(event.packageName?.toString(), event.className?.toString())
        }
    }

    // Interrupções são transitórias: o serviço continua conectado.
    override fun onInterrupt() = Unit

    override fun onDestroy() {
        host.stop()
        scope.cancel()
        super.onDestroy()
    }
}
