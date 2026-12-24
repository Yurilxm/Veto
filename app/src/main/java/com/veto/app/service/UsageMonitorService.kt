package com.veto.app.service

import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Intent
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import com.veto.app.VetoApplication
import com.veto.app.domain.ForegroundTracker
import com.veto.app.domain.OpenedScreen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Detecta o app aberto pelo "Acesso ao uso", sem serviço de acessibilidade. O Android
 * não avisa a troca de app por essa via, então o serviço pergunta a cada [INTERVAL_MS]
 * enquanto a tela está acesa: por isso o bloqueio aparece com um pequeno atraso.
 *
 * Quem decide se ele deve rodar é `VetoApplication.usageMonitorWanted`.
 */
class UsageMonitorService : Service() {
    companion object {
        private const val TAG = "VetoUsageMonitor"
        const val INTERVAL_MS = 400L
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var host: BlockHost
    private lateinit var tracker: ForegroundTracker
    private var polling: Job? = null
    private var toLock: String? = null

    override fun onCreate() {
        super.onCreate()
        host = BlockHost(
            service = this,
            tag = TAG,
            onlyRealScreens = true,
            onScreenOn = ::startPolling,
            onScreenOff = ::onScreenOff,
            lock = { toLock = it }
        )
        host.startInForeground()
        host.start()
        tracker = ForegroundTracker(::openedSince, System::currentTimeMillis, SystemClock::elapsedRealtime)
        scope.launch {
            (application as VetoApplication).usageMonitorWanted.collect { if (!it) stopSelf() }
        }
        if (getSystemService(PowerManager::class.java).isInteractive) startPolling()
        Log.i(TAG, "Monitor por acesso ao uso iniciado")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        host.startInForeground() // exigido a cada startForegroundService
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        scope.cancel()
        host.stop()
        Log.i(TAG, "Monitor por acesso ao uso encerrado")
        super.onDestroy()
    }

    private fun startPolling() {
        openPendingLock()
        if (polling?.isActive == true) return
        polling = scope.launch {
            while (true) {
                val opened = withContext(Dispatchers.IO) { tracker.poll() }
                // Só o último app importa: o usuário já saiu dos anteriores
                opened.forEach {
                    toLock = null
                    if (host.isDebuggable) Log.d(TAG, "tela: ${it.packageName}/${it.className}")
                    host.monitor.onWindowChanged(it.packageName, it.className)
                }
                openPendingLock()
                delay(INTERVAL_MS)
            }
        }
    }

    private fun onScreenOff() {
        polling?.cancel()
        openPendingLock()
    }

    private fun openPendingLock() {
        toLock?.let { BlockHost.openLockScreen(this, TAG, it) }
        toLock = null
    }

    @Suppress("DEPRECATION") // a alternativa (UsageEventsQuery) só existe a partir do Android 15
    private fun openedSince(from: Long): List<OpenedScreen> {
        // Fim folgado: a hora do registro pode estar um pouco à frente da atual
        val events = getSystemService(UsageStatsManager::class.java)
            .queryEvents(from, System.currentTimeMillis() + 60_000) ?: return emptyList()
        val event = UsageEvents.Event()
        return buildList {
            while (events.getNextEvent(event)) {
                if (event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND) { // = ACTIVITY_RESUMED
                    add(OpenedScreen(event.timeStamp, event.packageName, event.className))
                }
            }
        }
    }
}
