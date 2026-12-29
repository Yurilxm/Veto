package com.veto.app.service

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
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
import android.text.format.DateUtils
import android.util.Log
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

/**
 * Parte comum aos dois serviços que detectam o app aberto ([AppMonitorService] e
 * [UsageMonitorService]): cria o [BlockMonitor], responde às perguntas dele sobre o
 * sistema e abre a tela de bloqueio. Usar só na main thread.
 */
class BlockHost(
    private val service: Service,
    private val tag: String,
    /** A origem só informa telas de verdade (Activities), nunca bolhas ou avisos. */
    private val onlyRealScreens: Boolean = false,
    private val onScreenOn: () -> Unit = {},
    private val onScreenOff: () -> Unit = {},
    private val lock: (packageName: String) -> Unit = { openLockScreen(service, tag, it) }
) : BlockEnvironment {
    private val app = service.application as VetoApplication
    private val protectedApps = ProtectedApps(service)

    // Consultados ao iniciar e quando apps mudam: caros demais para cada evento
    private var protectedCache: Set<String> = emptySet()
    private var keyboardCache: Set<String> = emptySet()
    @Volatile // o monitor por acesso ao uso lê fora da main thread
    private var homeCache: Set<String> = emptySet()

    /** Registrar os apps abertos é dado sensível: só em builds de depuração. */
    val isDebuggable = service.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0

    val monitor = BlockMonitor(
        repository = app.repository,
        timeSource = app.clock,
        environment = this,
        mainScreenClass = MainActivity::class.java.name,
        onDecision = ::logDecision
    )

    private val packageReceiver = PackageChangeReceiver(onPackagesChanged = ::refreshProtectedApps)

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_OFF) {
                monitor.onScreenOff()
                this@BlockHost.onScreenOff()
                return
            }
            if (!service.getSystemService(KeyguardManager::class.java).isKeyguardLocked) {
                refreshProtectedApps()
                monitor.recheck()
            }
            onScreenOn()
        }
    }

    fun start() {
        refreshProtectedApps()
        app.monitorHealth.onStarted(this)?.let(::notifyGap)
        ContextCompat.registerReceiver(
            service, packageReceiver, PackageChangeReceiver.FILTER, ContextCompat.RECEIVER_NOT_EXPORTED
        )
        ContextCompat.registerReceiver(
            service,
            screenReceiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON) // aparelho sem senha não envia USER_PRESENT
                addAction(Intent.ACTION_USER_PRESENT)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    fun stop() {
        service.unregisterReceiver(packageReceiver)
        service.unregisterReceiver(screenReceiver)
        app.repository.setAppInUse(null)
        app.monitorHealth.onStopped(this)
    }

    fun refreshProtectedApps() {
        protectedCache = protectedApps.all()
        keyboardCache = protectedApps.keyboards()
        homeCache = protectedApps.homes()
    }

    /** Tela inicial, que também mostra Recentes. */
    fun isHome(packageName: String): Boolean = packageName in homeCache

    // ------------------------------------------------------------- BlockEnvironment

    override val selfPackage: String get() = service.packageName

    override fun isOverlayGranted(): Boolean = Settings.canDrawOverlays(service)

    override fun protectedPackages(): Set<String> = protectedCache

    override fun isTransientWindow(packageName: String): Boolean =
        packageName == "android" ||
            packageName.startsWith(BlockDecision.PREFIXO_PROTEGIDO) ||
            packageName in keyboardCache ||
            // Pedido de permissão e "compartilhar" aparecem por cima do app
            packageName.endsWith(".permissioncontroller") ||
            packageName == "com.android.intentresolver"

    override fun isAppScreen(packageName: String, className: String?): Boolean {
        if (onlyRealScreens || isHome(packageName)) return true
        if (className.isNullOrEmpty()) return false
        return try {
            service.packageManager.getActivityInfo(ComponentName(packageName, className), 0)
            true
        } catch (e: PackageManager.NameNotFoundException) {
            false
        }
    }

    override fun showLockScreen(packageName: String) = lock(packageName)

    private fun logDecision(packageName: String, decision: BlockDecision) {
        if (decision is BlockDecision.PendingPermission) {
            Log.w(tag, "Bloqueio pendente, falta permissão: ${decision.missing}")
        }
        if (isDebuggable) Log.d(tag, "$packageName -> $decision")
    }

    // ------------------------------------------------------------- foreground

    fun startInForeground() {
        val manager = service.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Monitor de bloqueio", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Mantém o monitoramento de apps bloqueados ativo"
                setShowBadge(false)
            }
        )
        val notification = Notification.Builder(service, CHANNEL_ID)
            .setContentTitle("Veto")
            .setContentText("Monitorando apps bloqueados")
            .setSmallIcon(R.drawable.ic_notification)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setContentIntent(openVeto())
            .build()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                service.startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                service.startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: RuntimeException) {
            Log.e(tag, "startForeground falhou; o monitoramento continua", e)
        }
    }

    /** Sem a permissão de notificações o Android descarta o aviso; a tela principal também o mostra. */
    private fun notifyGap(gap: MonitorGap) {
        val manager = service.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(GAP_CHANNEL_ID, "Falhas no bloqueio", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Avisa quando o Android encerrou o Veto e os apps ficaram sem bloqueio"
            }
        )
        val text = service.getString(R.string.notice_gap_message, gapPeriod(service, gap))
        manager.notify(
            GAP_NOTIFICATION_ID,
            Notification.Builder(service, GAP_CHANNEL_ID)
                .setContentTitle(service.getString(R.string.notice_gap_title))
                .setContentText(text)
                .setStyle(Notification.BigTextStyle().bigText(text))
                .setSmallIcon(R.drawable.ic_notification)
                .setContentIntent(openVeto())
                .setAutoCancel(true)
                .build()
        )
    }

    private fun openVeto(): PendingIntent = PendingIntent.getActivity(
        service, 0, Intent(service, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
    )

    companion object {
        private const val CHANNEL_ID = "veto_monitor"
        private const val GAP_CHANNEL_ID = "veto_falhas"
        private const val NOTIFICATION_ID = 1
        private const val GAP_NOTIFICATION_ID = 2

        /** Ex.: "25 de dez., 14:31 – 26 de dez., 01:06". */
        fun gapPeriod(context: Context, gap: MonitorGap): String = DateUtils.formatDateRange(
            context, gap.from, gap.to,
            DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH
        )

        fun openLockScreen(context: Context, tag: String, packageName: String) {
            try {
                context.startActivity(LockOverlayActivity.intent(context, packageName))
            } catch (e: RuntimeException) {
                Log.e(tag, "Falha ao abrir a tela de bloqueio", e)
            }
        }
    }
}
