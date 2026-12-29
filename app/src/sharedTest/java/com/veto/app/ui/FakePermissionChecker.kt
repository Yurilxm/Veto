package com.veto.app.ui

import com.veto.app.util.PermissionChecker
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow

/**
 * PermissionChecker fake para testes JVM: as flags são mutáveis para simular
 * o usuário concedendo permissões nas telas do sistema.
 */
class FakePermissionChecker(
    var accessibilityEnabled: Boolean = false,
    var overlayGranted: Boolean = false,
    var usageAccessGranted: Boolean = false
) : PermissionChecker {
    var accessibilitySettingsOpened = 0
    var overlaySettingsOpened = 0

    override fun isAccessibilityServiceEnabled(): Boolean = accessibilityEnabled

    override fun isOverlayPermissionGranted(): Boolean = overlayGranted

    override fun isUsageAccessGranted(): Boolean = usageAccessGranted

    var usageAccessSettingsOpened = 0

    override fun openUsageAccessSettings() {
        usageAccessSettingsOpened++
    }

    override fun openAccessibilitySettings() {
        accessibilitySettingsOpened++
    }

    override fun openOverlayPermissionSettings() {
        overlaySettingsOpened++
    }

    override fun isDeviceAdminActive(): Boolean = false

    var batteryIgnored = true
    var notificationsEnabled = true
    var batterySettingsOpened = 0
    var notificationSettingsOpened = 0

    override fun isBatteryOptimizationIgnored(): Boolean = batteryIgnored

    override fun areNotificationsEnabled(): Boolean = notificationsEnabled

    override fun openNotificationSettings() {
        notificationSettingsOpened++
    }

    override fun openDeviceAdminSettings() = Unit

    override fun openBatteryOptimizationSettings() {
        batterySettingsOpened++
    }

    var appDetailsOpened = 0
    var returnedToApp = 0
    private val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 8)

    /** O sistema avisou que uma permissão mudou. */
    fun notifyChange() {
        changes.tryEmit(Unit)
    }

    override fun openAppDetails() {
        appDetailsOpened++
    }

    override fun changes(): Flow<Unit> = changes

    override fun returnToApp() {
        returnedToApp++
    }

    override fun disableAccessibilityService() {
        accessibilityEnabled = false
        notifyChange()
    }
}
