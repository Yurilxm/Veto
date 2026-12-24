package com.veto.app.util

import android.app.admin.DevicePolicyManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import com.veto.app.receiver.DeviceAdminReceiver
import com.veto.app.service.AppMonitorService

/** Permissões do sistema e atalhos para as telas que as concedem (falso nos testes). */
interface PermissionChecker {
    fun isAccessibilityServiceEnabled(): Boolean
    fun isOverlayPermissionGranted(): Boolean
    fun isDeviceAdminActive(): Boolean
    fun isBatteryOptimizationIgnored(): Boolean
    fun openAccessibilitySettings()
    fun openOverlayPermissionSettings()
    fun openDeviceAdminSettings()
    fun openBatteryOptimizationSettings()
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

    override fun isDeviceAdminActive(): Boolean =
        context.getSystemService(DevicePolicyManager::class.java).isAdminActive(admin)

    override fun isBatteryOptimizationIgnored(): Boolean =
        context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)

    override fun openAccessibilitySettings() = open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))

    override fun openOverlayPermissionSettings() =
        open(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")))

    override fun openDeviceAdminSettings() = open(
        Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
            .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, admin)
            .putExtra(
                DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                "O Veto usa o administrador do dispositivo só para dificultar a desinstalação."
            )
    )

    override fun openBatteryOptimizationSettings() =
        open(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))

    private fun open(intent: Intent) {
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            // Alguns fabricantes removem estas telas: abre as configurações gerais
            context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
