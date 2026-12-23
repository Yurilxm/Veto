package com.veto.app.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.ActivityOptions
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.app.ActivityCompat
import com.veto.app.data.VetoRepository
import com.veto.app.domain.BlockDecision
import com.veto.app.domain.BlockDecisionEngine
import com.veto.app.domain.BlockRequest
import com.veto.app.ui.LockOverlayActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

class AppMonitorService : AccessibilityService() {
    companion object {
        const val TAG = "VetoAppMonitor"
        const val LOCK_DEBOUNCE_MS = 2000L // 2 seconds debounce
        const val CHANNEL_ID = "veto_monitor"
        const val NOTIFICATION_ID = 1
        // Logs diagnósticos: filtrar em logcat com `adb logcat -s VetoAppMonitor`
        private const val DEBUG_LOGS = true
        private fun debug(msg: String) {
            if (DEBUG_LOGS) Log.d(TAG, msg)
        }

        private var _instance: AppMonitorService? = null
        val instance: AppMonitorService?
            get() = _instance
    }

    // Inicializados NO onCreate() — nunca no construtor/propriedades de instância.
    // O Context do serviço só está válido após attachBaseContext/onCreate;
    // usar antes causa NPE em SharedPreferences.
    private lateinit var repository: VetoRepository
    private lateinit var scope: kotlinx.coroutines.CoroutineScope
    private val handler = Handler(Looper.getMainLooper())
    // Cache em memória; a fonte da verdade é o repositório (sobrevive à morte do processo)
    private val recentlyUnlocked = ConcurrentHashMap<String, Long>()
    private var lastPackageName = ""
    private var isServiceReady = false

    // Debounce to avoid rapid repeated lock triggers for the same package
    private val lastLockTrigger = ConcurrentHashMap<String, Long>()

    override fun onCreate() {
        super.onCreate()
        _instance = this
        repository = VetoRepository(this)
        scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)
        Log.i(TAG, "AppMonitorService created")
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        Log.i(TAG, "Accessibility service connected")
        // Only mark ready AFTER startForeground succeeds (or fails gracefully).
        // This prevents the service from processing events before it's fully initialized.
        startForegroundService()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (!isServiceReady) return

        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> {
                val packageName = event.packageName?.toString() ?: return

                // TYPE_WINDOW_CONTENT_CHANGED dispara dezenas de vezes por
                // segundo e vem de pacotes que nem estão em primeiro plano
                // (popups, notificações) — só serve para confirmar que o pacote
                // continua ativo. A decisão de bloquear (e o tracking de FG)
                // acontece apenas na TROCA de janela em primeiro plano.
                if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                    if (packageName == lastPackageName) return
                    lastPackageName = packageName
                    debug("FG package: $packageName")
                    checkAndBlockApp(packageName)
                }
            }
        }
    }

    override fun onInterrupt() {
        // onInterrupt() é chamado em interrupções TRANSITÓRIAS (ex.: foco de
        // acessibilidade desviado) e NÃO significa que o serviço morreu — deixar
        // isServiceReady=false aqui travava permanentemente o monitoramento até
        // o serviço ser reiniciado, mesmo com o serviço ainda conectado.
        Log.i(TAG, "Accessibility service interrupted (transient)")
    }

    override fun onDestroy() {
        _instance = null
        isServiceReady = false
        scope.cancel() // corrotinas de verificação não podem sobreviver ao serviço
        Log.i(TAG, "AppMonitorService destroyed")
        super.onDestroy()
    }

    private fun startForegroundService() {
        try {
            val notification: android.app.Notification
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                // BUG CORRIGIDO: o canal "veto_monitor" nunca era criado. Em
                // Android 8+ o startForeground() com canal inexistente lança
                // IllegalArgumentException dentro de onServiceConnected(), o
                // que derruba/mata a conexão do serviço de acessibilidade —
                // era por isso que apps bloqueados não disparavam a tela de PIN.
                val nm = getSystemService(NOTIFICATION_SERVICE) as android.app.NotificationManager
                if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                    nm.createNotificationChannel(
                        android.app.NotificationChannel(
                            CHANNEL_ID,
                            "Monitor de bloqueio",
                            android.app.NotificationManager.IMPORTANCE_LOW
                        ).apply {
                            description = "Mantém o monitoramento de apps bloqueados ativo"
                            setShowBadge(false)
                        }
                    )
                }
                notification = android.app.Notification.Builder(this, CHANNEL_ID)
                    .setContentTitle("Veto")
                    .setContentText("Monitorando apps bloqueados")
                    .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                    .setPriority(android.app.Notification.PRIORITY_LOW)
                    .setCategory(android.app.Notification.CATEGORY_SERVICE)
                    .build()
            } else {
                notification = android.app.Notification.Builder(this)
                    .setContentTitle("Veto")
                    .setContentText("Monitorando apps bloqueados")
                    .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                    .setPriority(android.app.Notification.PRIORITY_LOW)
                    .build()
            }

            // FOREGROUND_SERVICE_TYPE_SPECIAL_USE só existe a partir do Android 14 (API 34);
            // em versões anteriores a constante não é reconhecida e lança exceção.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            // Only mark as ready AFTER startForeground succeeds
            isServiceReady = true
            Log.i(TAG, "AppMonitorService ready (foreground started)")
        } catch (e: Exception) {
            // O monitoramento via eventos de acessibilidade funciona mesmo sem
            // foreground; nunca deixamos a exceção quebrar o onServiceConnected().
            Log.e(TAG, "startForeground failed (monitoring continues)", e)
            // Still allow monitoring to work even without foreground service
            isServiceReady = true
        }
    }

    private fun checkAndBlockApp(packageName: String) {
        // Debounce: avoid triggering lock repeatedly for the same package in short succession
        val now = System.currentTimeMillis()
        val lastTrigger = lastLockTrigger[packageName] ?: 0
        if (now - lastTrigger < LOCK_DEBOUNCE_MS) {
            debug("skip debounce: $packageName (${now - lastTrigger}ms)")
            return
        }

        scope.launch {
            try {
                val unlockDuration = repository.getLockConfig().unlockDurationMinutes
                // Memória primeiro; em cache-miss consulta o repositório
                // (janelas sobrevivem à morte do processo do serviço).
                val unlockUntil = recentlyUnlocked[packageName]
                    ?: repository.getUnlockWindow(packageName).also {
                        if (it > now) recentlyUnlocked[packageName] = it
                    }

                // Toda a regra (pacote, lista, permissões, janela) vive no
                // BlockDecisionEngine — Kotlin puro, testado em JVM. O serviço
                // só coleta os fatos e aplica a decisão.
                val decision = BlockDecisionEngine.decide(
                    BlockRequest(
                        packageName = packageName,
                        selfPackage = this@AppMonitorService.packageName,
                        blockedApps = repository.getBlockedApps(),
                        unlockWindowUntil = unlockUntil,
                        nowMillis = now,
                        unlockDurationMinutes = unlockDuration,
                        // Se este callback roda, o serviço de acessibilidade
                        // está conectado por definição (é ele que entrega os eventos).
                        accessibilityEnabled = isServiceReady,
                        overlayGranted = Settings.canDrawOverlays(this@AppMonitorService)
                    )
                )

                when (decision) {
                    is BlockDecision.Block -> {
                        debug("BLOCKED app in foreground: ${decision.packageName}")
                        lastLockTrigger[packageName] = now
                        showLockScreen(decision.packageName, decision.unlockDurationMinutes)
                    }
                    is BlockDecision.PendingPermission -> {
                        // App bloqueado mas SEM permissão essencial: o Android
                        // 10+ bloqueia a abertura da tela (BAL) sem overlay.
                        // NÃO tentamos abrir a tela — seria erro silencioso (BAL).
                        // A UI do Veto mostra status "Pendente" para o usuário saber.
                        Log.w(
                            TAG,
                            "Bloqueio PENDENTE para $packageName — falta: ${decision.missing}. " +
                                "NÃO abrindo tela de bloqueio (sem permissão o Android 10+ bloqueia via BAL)."
                        )
                        lastLockTrigger[packageName] = now
                        // IMPORTANT: Do NOT call showLockScreen() here — it would fail silently due to BAL
                    }
                    is BlockDecision.Allow -> {
                        debug("allow(${decision.reason}): $packageName")
                    }
                }
            } catch (e: Exception) {
                // Nunca deixar uma falha do banco/prefs derrubar o serviço silenciosamente
                Log.e(TAG, "Erro ao avaliar bloqueio de $packageName", e)
            }
        }
    }

    private fun showLockScreen(packageName: String, unlockDurationMinutes: Int) {
        handler.post {
            // GARGALO REAL (Android 10+ / BAL): startActivity() a partir de um
            // serviço enquanto o Veto está em segundo plano é BLOQUEADO pelo
            // sistema de Background Activity Launch — sem exceção, sem crash,
            // sem tela. O try/catch abaixo nunca via nada. Apps com a permissão
            // SYSTEM_ALERT_WINDOW concedida são ISENTOS do BAL; por isso o
            // onboarding agora exige a permissão de overlay.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && !Settings.canDrawOverlays(this)) {
                Log.e(
                    TAG,
                    "BAL: permissão de overlay NÃO concedida — o Android 10+ bloqueia " +
                        "silenciosamente a abertura da tela de bloqueio a partir do serviço. " +
                        "Conceda 'Desenhar sobre outros apps' para o Veto."
                )
            }

            val intent = Intent(this, LockOverlayActivity::class.java).apply {
                putExtra(LockOverlayActivity.EXTRA_PACKAGE_NAME, packageName)
                putExtra(LockOverlayActivity.EXTRA_UNLOCK_DURATION, unlockDurationMinutes)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TASK or
                        Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
            }
            try {
                debug("lançando LockOverlayActivity para $packageName (unlock=${unlockDurationMinutes}min)")
                startActivity(intent)
            } catch (e: Exception) {
                Log.e(TAG, "Falha ao abrir tela de bloqueio para $packageName", e)
            }
        }
    }

    fun onAppUnlocked(packageName: String, durationMinutes: Int) {
        val unlockUntil = System.currentTimeMillis() + (durationMinutes * 60 * 1000L)
        recentlyUnlocked[packageName] = unlockUntil
        // Persiste: se o processo morrer, a liberação continua valendo.
        scope.launch {
            try {
                repository.setUnlockWindow(packageName, unlockUntil)
            } catch (e: Exception) {
                Log.e(TAG, "Falha ao persistir janela de liberação de $packageName", e)
            }
        }
        Log.i(TAG, "App $packageName unlocked for $durationMinutes minutes")
    }
}