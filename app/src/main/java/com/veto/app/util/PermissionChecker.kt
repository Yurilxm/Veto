package com.veto.app.util

import android.annotation.SuppressLint
import android.app.admin.DevicePolicyManager
import android.app.AppOpsManager
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.database.ContentObserver
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import com.veto.app.VetoApplication
import com.veto.app.receiver.DeviceAdminReceiver
import com.veto.app.service.AppMonitorService
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch

/** Permissões do sistema e atalhos para as telas que as concedem (falso nos testes). */
interface PermissionChecker {
    fun isAccessibilityServiceEnabled(): Boolean
    fun isOverlayPermissionGranted(): Boolean

    /** "Acesso ao uso": detecta o app aberto sem a acessibilidade. */
    fun isUsageAccessGranted(): Boolean
    fun isDeviceAdminActive(): Boolean
    fun isBatteryOptimizationIgnored(): Boolean
    fun areNotificationsEnabled(): Boolean
    fun openAccessibilitySettings()
    fun openOverlayPermissionSettings()
    fun openUsageAccessSettings()
    fun openDeviceAdminSettings()
    fun openBatteryOptimizationSettings()
    fun openNotificationSettings()

    /** Tela "Informações do app", onde se permite a "configuração restrita" (Android 13+). */
    fun openAppDetails()

    /** Avisa quando acessibilidade, sobreposição ou acesso ao uso mudam, mesmo com o Veto em segundo plano. */
    fun changes(): Flow<Unit>

    /** Traz o Veto de volta depois que o usuário concede a permissão nas configurações. */
    fun returnToApp()

    fun disableAccessibilityService()
}

/** Usa o contexto da aplicação: os ViewModels que o guardam sobrevivem à Activity. */
class SystemPermissionChecker(context: Context) : PermissionChecker {
    private val context = context.applicationContext
    private val admin = ComponentName(this.context, DeviceAdminReceiver::class.java)

    override fun isAccessibilityServiceEnabled(): Boolean {
        val service = ComponentName(context, AppMonitorService::class.java)
        return Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            .orEmpty()
            .split(':')
            .any { ComponentName.unflattenFromString(it) == service }
    }

    override fun isOverlayPermissionGranted(): Boolean = Settings.canDrawOverlays(context)

    override fun isUsageAccessGranted(): Boolean {
        val appOps = context.getSystemService(AppOpsManager::class.java)
        @Suppress("DEPRECATION") // o substituto só existe a partir do Android 10
        val mode = appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    override fun isDeviceAdminActive(): Boolean =
        context.getSystemService(DevicePolicyManager::class.java).isAdminActive(admin)

    override fun isBatteryOptimizationIgnored(): Boolean =
        context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)

    override fun areNotificationsEnabled(): Boolean =
        context.getSystemService(NotificationManager::class.java).areNotificationsEnabled()

    // O Android não deixa um app abrir direto a chave do próprio serviço (exige permissão
    // de sistema). Os extras fazem a lista rolar até o Veto e destacá-lo, onde há suporte.
    override fun openAccessibilitySettings() {
        val service = ComponentName(context, AppMonitorService::class.java).flattenToString()
        open(
            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                .putExtra(EXTRA_HIGHLIGHT, service)
                .putExtra(":settings:show_fragment_args", Bundle().apply { putString(EXTRA_HIGHLIGHT, service) })
        )
    }

    override fun openAppDetails() =
        open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))

    override fun changes(): Flow<Unit> = callbackFlow {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                trySend(Unit)
            }
        }
        context.contentResolver.registerContentObserver(
            Settings.Secure.getUriFor(Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES), false, observer
        )
        val appOps = context.getSystemService(AppOpsManager::class.java)
        val opListener = AppOpsManager.OnOpChangedListener { _, _ -> trySend(Unit) }
        appOps.startWatchingMode(AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, context.packageName, opListener)
        appOps.startWatchingMode(AppOpsManager.OPSTR_GET_USAGE_STATS, context.packageName, opListener)
        // A configuração muda antes de o serviço conectar, e só depois de conectado o
        // Android deixa o Veto voltar à frente: por isso este segundo aviso.
        launch { (context as VetoApplication).serviceConnected.collect { send(Unit) } }
        awaitClose {
            context.contentResolver.unregisterContentObserver(observer)
            appOps.stopWatchingMode(opListener)
        }
    }

    // Permitido em segundo plano porque o Veto acabou de receber uma das duas permissões
    override fun returnToApp() {
        context.packageManager.getLaunchIntentForPackage(context.packageName)?.let(context::startActivity)
    }

    override fun disableAccessibilityService() {
        (context as VetoApplication).pauseRequests.tryEmit(Unit)
    }

    override fun openOverlayPermissionSettings() =
        open(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")))

    override fun openUsageAccessSettings() {
        val page = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
        try {
            // Direto na página do Veto, onde o Android oferece essa página
            context.startActivity(
                Intent(page).setData(Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e: ActivityNotFoundException) {
            open(page)
        }
    }

    override fun openDeviceAdminSettings() = open(
        Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
            .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, admin)
            .putExtra(
                DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                "O Veto usa o administrador do dispositivo só para dificultar a desinstalação."
            )
    )

    // Pergunta direto, com um diálogo do sistema. Já isento, abre a lista para desfazer.
    // A política da Play Store restringe esse pedido, mas o Veto é de uso pessoal.
    @SuppressLint("BatteryLife")
    override fun openBatteryOptimizationSettings() = open(
        if (isBatteryOptimizationIgnored()) {
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        } else {
            Intent(
                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.parse("package:${context.packageName}")
            )
        }
    )

    override fun openNotificationSettings() = open(
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    )

    private companion object {
        const val EXTRA_HIGHLIGHT = ":settings:fragment_args_key"
    }

    private fun open(intent: Intent) {
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            // Alguns fabricantes removem estas telas: abre as configurações gerais
            context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
