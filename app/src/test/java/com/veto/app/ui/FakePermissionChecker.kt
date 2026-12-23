package com.veto.app.ui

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
}
