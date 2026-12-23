package com.veto.app.ui

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.veto.app.R
import com.veto.app.data.VetoRepository
import com.veto.app.model.LockConfig
import com.veto.app.model.LockType
import android.content.pm.PackageManager
import com.veto.app.receiver.DeviceAdminReceiver
import com.veto.app.service.AppMonitorService
import com.veto.app.util.SecurityUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class SettingsViewModel(
    private val repository: VetoRepository,
    private val context: Context
) : ViewModel() {
    // Reativo: reflete na hora qualquer escrita feita pelo app/serviço
    private val _lockConfig = MutableStateFlow<LockConfig?>(null)
    val lockConfig = _lockConfig.asStateFlow()

    private val _unlockDuration = MutableStateFlow(1)
    val unlockDuration = _unlockDuration.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading = _isLoading.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()

    private val _showRecoveryDialog = MutableStateFlow(false)
    val showRecoveryDialog = _showRecoveryDialog.asStateFlow()

    private val _recoveryCode = MutableStateFlow<String?>(null)
    val recoveryCode = _recoveryCode.asStateFlow()

    // Status das permissões, atualizado a cada onResume da tela de Configurações
    data class PermissionStatus(
        val accessibilityEnabled: Boolean = false,
        val overlayGranted: Boolean = false,
        val deviceAdminActive: Boolean = false,
        val batteryIgnored: Boolean = false
    )

    private val _permissionStatus = MutableStateFlow(PermissionStatus())
    val permissionStatus = _permissionStatus.asStateFlow()

    init {
        // Config reativa: sincroniza lockConfig e tempo de liberação em um único coletor
        viewModelScope.launch {
            repository.observeLockConfig().collect { config ->
                _lockConfig.value = config
                _unlockDuration.value = config.unlockDurationMinutes
            }
        }
        refreshPermissionStatus()
    }

    fun refreshPermissionStatus() {
        viewModelScope.launch(Dispatchers.IO) {
            _permissionStatus.value = PermissionStatus(
                accessibilityEnabled = isAccessibilityServiceEnabled(),
                overlayGranted = Settings.canDrawOverlays(context),
                deviceAdminActive = isDeviceAdminActive(),
                batteryIgnored = isBatteryOptimizationIgnored()
            )
        }
    }

    private fun isBatteryOptimizationIgnored(): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as android.os.PowerManager
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    /**
     * Troca o tipo de bloqueio. CORREÇÃO DE SEGURANÇA: antes era possível
     * escolher PIN/PATTERN sem cadastrar credencial — o usuário travava o
     * próprio app sem saída. Agora, PIN/PATTERN exigem a nova credencial;
     * NONE apenas registra a ausência de bloqueio.
     */
    fun changeLockType(
        newType: LockType,
        newPin: String? = null,
        newPattern: List<com.veto.app.model.PatternPoint>? = null
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            _isLoading.value = true
            try {
                val currentConfig = lockConfig.value
                var newConfig = currentConfig?.copy(lockType = newType) ?: LockConfig(
                    lockType = newType,
                    unlockDurationMinutes = 1,
                    failedAttempts = 0,
                    lockoutUntil = 0
                )

                when (newType) {
                    LockType.PIN -> {
                        val pin = newPin
                        if (pin.isNullOrBlank() || pin.length !in 4..8 || !pin.all(Char::isDigit)) {
                            _error.value = "O PIN deve ter entre 4 e 8 dígitos"
                            return@launch
                        }
                        val (hash, salt) = SecurityUtils.hashPin(pin)
                        newConfig = newConfig.copy(pinHash = hash, pinSalt = salt, failedAttempts = 0, lockoutUntil = 0)
                    }
                    LockType.PATTERN -> {
                        val pattern = newPattern
                        if (pattern == null || pattern.size < 4) {
                            _error.value = "O padrão deve ter pelo menos 4 pontos"
                            return@launch
                        }
                        val (hash, salt) = SecurityUtils.hashPattern(pattern)
                        newConfig = newConfig.copy(patternHash = hash, patternSalt = salt, failedAttempts = 0, lockoutUntil = 0)
                    }
                    LockType.NONE -> {}
                }

                repository.saveLockConfig(newConfig)
                _lockConfig.value = newConfig
            } catch (e: Exception) {
                _error.value = "Erro ao alterar tipo: ${e.message}"
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun updatePin(newPin: String, currentPin: String? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            _isLoading.value = true
            try {
                val currentConfig = lockConfig.value ?: return@launch
                val (hash, salt) = SecurityUtils.hashPin(newPin)
                val newConfig = currentConfig.copy(pinHash = hash, pinSalt = salt)
                repository.saveLockConfig(newConfig)
                _lockConfig.value = newConfig
            } catch (e: Exception) {
                _error.value = "Erro ao atualizar PIN: ${e.message}"
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun updatePattern(newPattern: List<com.veto.app.model.PatternPoint>, currentPattern: List<com.veto.app.model.PatternPoint>? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            _isLoading.value = true
            try {
                val currentConfig = lockConfig.value ?: return@launch
                val (hash, salt) = SecurityUtils.hashPattern(newPattern)
                val newConfig = currentConfig.copy(patternHash = hash, patternSalt = salt)
                repository.saveLockConfig(newConfig)
                _lockConfig.value = newConfig
            } catch (e: Exception) {
                _error.value = "Erro ao atualizar padrão: ${e.message}"
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun updateUnlockDuration(minutes: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            _isLoading.value = true
            try {
                val currentConfig = lockConfig.value ?: return@launch
                val newConfig = currentConfig.copy(unlockDurationMinutes = minutes.coerceIn(1, 60))
                repository.saveLockConfig(newConfig)
                _lockConfig.value = newConfig
                _unlockDuration.value = newConfig.unlockDurationMinutes
            } catch (e: Exception) {
                _error.value = "Erro ao atualizar tempo: ${e.message}"
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun generateRecoveryCode() {
        viewModelScope.launch(Dispatchers.IO) {
            _isLoading.value = true
            try {
                val currentConfig = lockConfig.value ?: return@launch
                val code = SecurityUtils.generateRecoveryCode()
                val (hash, salt) = SecurityUtils.hashRecoveryCode(code)
                val newConfig = currentConfig.copy(recoveryCodeHash = hash, recoveryCodeSalt = salt)
                repository.saveLockConfig(newConfig)
                _lockConfig.value = newConfig
                _recoveryCode.value = code
                _showRecoveryDialog.value = true
            } catch (e: Exception) {
                _error.value = "Erro ao gerar código: ${e.message}"
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun verifyRecoveryCode(inputCode: String): Boolean {
        val config = lockConfig.value ?: return false
        return SecurityUtils.verifyRecoveryCode(inputCode, config.recoveryCodeHash, config.recoveryCodeSalt)
    }

    fun updateRecoveryCode(code: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val normalized = SecurityUtils.normalizeRecoveryCodeInput(code)
            if (normalized.length < 8) {
                _error.value = "O código de recuperação deve ter no mínimo 8 caracteres"
                return@launch
            }
            val (hash, salt) = SecurityUtils.hashRecoveryCode(normalized)
            val currentConfig = lockConfig.value ?: return@launch
            val newConfig = currentConfig.copy(recoveryCodeHash = hash, recoveryCodeSalt = salt)
            repository.saveLockConfig(newConfig)
            _lockConfig.value = newConfig
            _recoveryCode.value = normalized
        }
    }

    fun openAccessibilitySettings() {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    fun openOverlayPermissionSettings() {
        val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    fun openDeviceAdminSettings() {
        val intent = Intent("android.app.action.ADD_DEVICE_ADMIN")
        intent.putExtra("android.app.extra.DEVICE_ADMIN", android.content.ComponentName(context, DeviceAdminReceiver::class.java))
        intent.putExtra("android.app.extra.ADD_EXPLANATION", "O Veto usa administrador do dispositivo para dificultar a desinstalação sem senha.")
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    fun openBatteryOptimizationSettings() {
        val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    fun isOverlayPermissionGranted(): Boolean {
        return Settings.canDrawOverlays(context)
    }

    fun isAccessibilityServiceEnabled(): Boolean {
        // Use PackageManager for more reliable check (works across API levels)
        val pm = context.packageManager
        try {
            val serviceInfo = pm.getServiceInfo(
                android.content.ComponentName(context, AppMonitorService::class.java),
                PackageManager.GET_META_DATA
            )
            val enabledServices = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: ""
            // Check if our service component is in the enabled list
            // ServiceInfo has name and packageName; componentName is packageName/name
            val componentName = "${serviceInfo.packageName}/${serviceInfo.name}"
            return enabledServices.contains(componentName)
        } catch (e: PackageManager.NameNotFoundException) {
            // Fallback to string containment
            val enabledServices = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: ""
            return enabledServices.contains("com.veto.app.service.AppMonitorService")
        }
    }

    fun isDeviceAdminActive(): Boolean {
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as android.app.admin.DevicePolicyManager
        return dpm.isAdminActive(android.content.ComponentName(context, DeviceAdminReceiver::class.java))
    }

    fun dismissError() {
        _error.value = null
    }

    fun dismissRecoveryDialog() {
        _showRecoveryDialog.value = false
        _recoveryCode.value = null
    }

    fun resetApp() {
        viewModelScope.launch(Dispatchers.IO) {
            _isLoading.value = true
            try {
                repository.clearAllData()
                                _unlockDuration.value = 1
                _recoveryCode.value = null
                _showRecoveryDialog.value = false
            } catch (e: Exception) {
                _error.value = "Erro ao resetar: ${e.message}"
            } finally {
                _isLoading.value = false
            }
        }
    }
}