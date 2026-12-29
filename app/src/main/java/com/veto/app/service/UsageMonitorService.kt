package com.veto.app.service

import android.annotation.SuppressLint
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
import com.veto.app.domain.PollPacer
import com.veto.app.domain.ScreenEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Detecta o app aberto pelo "Acesso ao uso", sem serviço de acessibilidade. O Android
 * não avisa a troca de app por essa via, então o serviço pergunta no ritmo do [PollPacer]
 * enquanto a tela está acesa: por isso o bloqueio aparece com um pequeno atraso.
 *
 * Quem decide se ele deve rodar é `VetoApplication.usageMonitorWanted`.
 */
class UsageMonitorService : Service() {
    companion object {
        private const val TAG = "VetoUsageMonitor"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var host: BlockHost
    private lateinit var tracker: ForegroundTracker
    private var polling: Job? = null
    private var toLock: String? = null
    private val pacer = PollPacer()
    private val app get() = application as VetoApplication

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
        tracker = ForegroundTracker(::eventsSince, host::isHome, System::currentTimeMillis, SystemClock::elapsedRealtime)
        scope.launch {
            app.usageMonitorWanted.collect { if (!it) stopSelf() }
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
        val previous = polling
        polling = scope.launch {
            previous?.join() // nunca duas consultas ao mesmo tempo
            while (true) {
                // Não cancelável: o que já saiu do registro não aparece na próxima consulta
                val opened = withContext(NonCancellable + Dispatchers.IO) { tracker.poll() }
                // Só o último app importa: o usuário já saiu dos anteriores
                opened.forEach {
                    toLock = null
                    if (host.isDebuggable) Log.d(TAG, "tela: ${it.packageName}/${it.className}")
                    host.monitor.onWindowChanged(it.packageName, it.className)
                }
                openPendingLock()
                val wentHome = opened.isNotEmpty() && host.isHome(opened.last().packageName)
                if (wentHome || app.repository.appInUse.value != null) pacer.onLockGone()
                delay(pacer.nextDelay(SystemClock.elapsedRealtime(), tracker.needsConfirmation))
            }
        }
    }

    private fun onScreenOff() {
        polling?.cancel()
        openPendingLock()
    }

    private fun openPendingLock() {
        toLock?.let {
            BlockHost.openLockScreen(this, TAG, it)
            pacer.onLockShown(SystemClock.elapsedRealtime())
        }
        toLock = null
    }

    @Suppress("DEPRECATION") // a alternativa (UsageEventsQuery) só existe a partir do Android 15
    private fun eventsSince(from: Long): List<ScreenEvent> {
        // Fim folgado: a hora do registro pode estar um pouco à frente da atual
        val events = getSystemService(UsageStatsManager::class.java)
            .queryEvents(from, System.currentTimeMillis() + 60_000) ?: return emptyList()
        val event = UsageEvents.Event()
        return buildList {
            while (events.getNextEvent(event)) {
                val kind = kindOf(event.eventType) ?: continue
                add(ScreenEvent(event.timeStamp, kind, event.packageName.orEmpty(), event.className))
            }
        }
    }

    // As constantes novas são só números: versões antigas do Android nunca as informam
    @SuppressLint("InlinedApi")
    private fun kindOf(eventType: Int): ScreenEvent.Kind? = when (eventType) {
        UsageEvents.Event.ACTIVITY_RESUMED -> ScreenEvent.Kind.RESUMED
        UsageEvents.Event.ACTIVITY_PAUSED -> ScreenEvent.Kind.PAUSED
        UsageEvents.Event.ACTIVITY_STOPPED -> ScreenEvent.Kind.STOPPED
        UsageEvents.Event.SCREEN_NON_INTERACTIVE, UsageEvents.Event.KEYGUARD_SHOWN -> ScreenEvent.Kind.SCREEN_OFF
        else -> null
    }
}
