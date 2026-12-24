package com.veto.app.ui

import com.veto.app.util.PermissionChecker

/**
 * PermissionChecker fake para testes JVM: as flags são mutáveis para simular
 * o usuário concedendo permissões nas telas do sistema.
 */
class FakePermissionChecker(
    var accessibilityEnabled: Boolean = false,
    var overlayGranted: Boolean = false
) : PermissionChecker {
    var accessibilitySettingsOpened = 0
    var overlaySettingsOpened = 0

    override fun isAccessibilityServiceEnabled(): Boolean = accessibilityEnabled

    override fun isOverlayPermissionGranted(): Boolean = overlayGranted

    override fun openAccessibilitySettings() {
        accessibilitySettingsOpened++
    }

    override fun openOverlayPermissionSettings() {
        overlaySettingsOpened++
    }

    override fun isDeviceAdminActive(): Boolean = false

    override fun isBatteryOptimizationIgnored(): Boolean = false

    override fun openDeviceAdminSettings() = Unit

    override fun openBatteryOptimizationSettings() = Unit
}
