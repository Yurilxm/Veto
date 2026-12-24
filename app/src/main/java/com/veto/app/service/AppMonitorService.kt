package com.veto.app.service

import android.accessibilityservice.AccessibilityService
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import androidx.core.content.ContextCompat
import com.veto.app.R
import com.veto.app.VetoApplication
import com.veto.app.domain.BlockDecision
import com.veto.app.domain.BlockEnvironment
import com.veto.app.domain.BlockMonitor
import com.veto.app.receiver.PackageChangeReceiver
import com.veto.app.ui.LockOverlayActivity
import com.veto.app.ui.MainActivity
import com.veto.app.util.ProtectedApps
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Recebe do sistema a troca de janelas e repassa ao [BlockMonitor], que decide.
 * Só usa o nome do pacote do evento; não lê o conteúdo da tela.
 */
class AppMonitorService : AccessibilityService(), BlockEnvironment {
    companion object {
        const val TAG = "VetoAppMonitor"
        const val CHANNEL_ID = "veto_monitor"
        const val NOTIFICATION_ID = 1
    }

    // Tudo na main thread: a decisão usa só estado em memória e, sendo síncrona,
    // não corre o risco de bloquear depois que o usuário já saiu do app.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var monitor: BlockMonitor
    private lateinit var protectedApps: ProtectedApps

    // Consultados ao conectar e quando apps mudam: caros demais para cada evento
    private var protectedCache: Set<String> = emptySet()
    private var keyboardCache: Set<String> = emptySet()
    private var homeCache: Set<String> = emptySet()

    private val packageReceiver = PackageChangeReceiver(onPackagesChanged = ::refreshProtectedApps)

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_OFF) {
                monitor.onScreenOff()
            } else if (!getSystemService(KeyguardManager::class.java).isKeyguardLocked) {
                refreshProtectedApps()
                monitor.recheck()
            }
        }
    }

    /** Registrar os apps abertos é dado sensível: só em builds de depuração. */
    private val isDebuggable by lazy {
        applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
    }

    override fun onCreate() {
        super.onCreate()
        val app = application as VetoApplication
        scope.launch { app.pauseRequests.collect { disableSelf() } }
        protectedApps = ProtectedApps(this)
        monitor = BlockMonitor(
            repository = app.repository,
            timeSource = app.clock,
            environment = this,
            mainScreenClass = MainActivity::class.java.name,
            onDecision = ::logDecision
        )
        ContextCompat.registerReceiver(
            this, packageReceiver, PackageChangeReceiver.FILTER, ContextCompat.RECEIVER_NOT_EXPORTED
        )
        ContextCompat.registerReceiver(
            this,
            screenReceiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON) // aparelho sem senha não envia USER_PRESENT
                addAction(Intent.ACTION_USER_PRESENT)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        Log.i(TAG, "Serviço de acessibilidade conectado")
        refreshProtectedApps()
        startInForeground()
        (application as VetoApplication).serviceConnected.tryEmit(Unit)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            if (isDebuggable) Log.d(TAG, "janela: ${event.packageName}/${event.className}")
            monitor.onWindowChanged(event.packageName?.toString(), event.className?.toString())
        }
    }

    // Interrupções são transitórias: o serviço continua conectado.
    override fun onInterrupt() = Unit

    override fun onDestroy() {
        unregisterReceiver(packageReceiver)
        unregisterReceiver(screenReceiver)
        (application as VetoApplication).repository.setAppInUse(null)
        scope.cancel()
        super.onDestroy()
    }

    private fun refreshProtectedApps() {
        protectedCache = protectedApps.all()
        keyboardCache = protectedApps.keyboards()
        homeCache = protectedApps.homes()
    }

    // ------------------------------------------------------------- BlockEnvironment

    override val selfPackage: String get() = packageName

    override fun isOverlayGranted(): Boolean = Settings.canDrawOverlays(this)

    override fun protectedPackages(): Set<String> = protectedCache

    override fun isTransientWindow(packageName: String): Boolean =
        packageName == "android" ||
            packageName.startsWith(BlockDecision.PREFIXO_PROTEGIDO) ||
            packageName in keyboardCache ||
            // Pedido de permissão e "compartilhar" aparecem por cima do app
            packageName.endsWith(".permissioncontroller") ||
            packageName == "com.android.intentresolver"

    override fun isAppScreen(packageName: String, className: String?): Boolean {
        if (packageName in homeCache) return true // inclui Recentes
        if (className.isNullOrEmpty()) return false
        return try {
            packageManager.getActivityInfo(ComponentName(packageName, className), 0)
            true
        } catch (e: PackageManager.NameNotFoundException) {
            false
        }
    }

    override fun showLockScreen(packageName: String) {
        try {
            startActivity(LockOverlayActivity.intent(this, packageName))
        } catch (e: RuntimeException) {
            Log.e(TAG, "Falha ao abrir a tela de bloqueio", e)
        }
    }

    private fun logDecision(packageName: String, decision: BlockDecision) {
        if (decision is BlockDecision.PendingPermission) {
            Log.w(TAG, "Bloqueio pendente, falta permissão: ${decision.missing}")
        }
        if (isDebuggable) Log.d(TAG, "$packageName -> $decision")
    }

    // ------------------------------------------------------------- foreground

    private fun startInForeground() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Monitor de bloqueio", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Mantém o monitoramento de apps bloqueados ativo"
                setShowBadge(false)
            }
        )
        val notification = Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("Veto")
            .setContentText("Monitorando apps bloqueados")
            .setSmallIcon(R.drawable.ic_notification)
            .setCategory(Notification.CATEGORY_SERVICE)
            .build()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: RuntimeException) {
            // Os eventos de acessibilidade chegam mesmo sem foreground
            Log.e(TAG, "startForeground falhou; o monitoramento continua", e)
        }
    }
}
