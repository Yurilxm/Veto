package com.veto.app.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.veto.app.data.VetoRepository
import com.veto.app.model.LockConfig
import com.veto.app.model.LockType
import com.veto.app.model.PatternPoint
import com.veto.app.util.PermissionChecker
import com.veto.app.util.PinRules
import com.veto.app.util.SecurityUtils
import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SettingsViewModel(
    private val repository: VetoRepository,
    private val permissionChecker: PermissionChecker,
    private val hashDispatcher: CoroutineDispatcher = Dispatchers.Default
) : ViewModel() {
    val lockConfig: StateFlow<LockConfig> = repository.lockConfigFlow

    private val _isSaving = MutableStateFlow(false)
    val isSaving = _isSaving.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()

    /** Código recém-gerado, exibido uma única vez. */
    private val _newRecoveryCode = MutableStateFlow<String?>(null)
    val newRecoveryCode = _newRecoveryCode.asStateFlow()

    data class PermissionStatus(
        val accessibilityEnabled: Boolean = false,
        val overlayGranted: Boolean = false,
        val usageAccessGranted: Boolean = false,
        val deviceAdminActive: Boolean = false,
        val batteryIgnored: Boolean = false
    )

    private val _permissionStatus = MutableStateFlow(PermissionStatus())
    val permissionStatus = _permissionStatus.asStateFlow()

    init {
        viewModelScope.launch { permissionChecker.changes().collect { readPermissions() } }
    }

    /** Desliga de verdade o serviço de acessibilidade. Religar depende do usuário. */
    fun pauseProtection() = permissionChecker.disableAccessibilityService()

    /** O usuário foi ligar o acesso ao uso para deixar de usar a acessibilidade. */
    private var switchingToUsageAccess = false

    /**
     * Passa a detectar os apps pelo acesso ao uso. A acessibilidade só é desligada depois
     * que ele estiver concedido, para os apps não ficarem sem bloqueio no meio da troca.
     */
    fun switchToUsageAccess() {
        if (permissionChecker.isUsageAccessGranted()) {
            permissionChecker.disableAccessibilityService()
        } else {
            switchingToUsageAccess = true
            permissionChecker.openUsageAccessSettings()
        }
    }

    /** A tela está visível de novo: se o usuário não concedeu nada, a troca foi cancelada. */
    fun refreshPermissionStatus() {
        readPermissions()
        switchingToUsageAccess = false
    }

    private fun readPermissions() {
        if (switchingToUsageAccess && permissionChecker.isUsageAccessGranted()) {
            switchingToUsageAccess = false
            permissionChecker.disableAccessibilityService()
        }
        _permissionStatus.value = PermissionStatus(
            accessibilityEnabled = permissionChecker.isAccessibilityServiceEnabled(),
            overlayGranted = permissionChecker.isOverlayPermissionGranted(),
            usageAccessGranted = permissionChecker.isUsageAccessGranted(),
            deviceAdminActive = permissionChecker.isDeviceAdminActive(),
            batteryIgnored = permissionChecker.isBatteryOptimizationIgnored()
        )
    }

    fun openAccessibilitySettings() = permissionChecker.openAccessibilitySettings()
    fun openUsageAccessSettings() = permissionChecker.openUsageAccessSettings()
    fun openOverlayPermissionSettings() = permissionChecker.openOverlayPermissionSettings()
    fun openDeviceAdminSettings() = permissionChecker.openDeviceAdminSettings()
    fun openBatteryOptimizationSettings() = permissionChecker.openBatteryOptimizationSettings()

    /** Troca a trava. PIN e padrão exigem a nova credencial, para ninguém ficar trancado fora. */
    fun changeLockType(newType: LockType, newPin: String? = null, newPattern: List<PatternPoint>? = null) {
        if (newType == LockType.PIN && (newPin == null || !PinRules.isValid(newPin))) {
            _error.value = "O PIN deve ter entre 4 e 8 dígitos"
            return
        }
        if (newType == LockType.PATTERN && (newPattern == null || newPattern.size < PatternPoint.MIN_PATTERN_SIZE)) {
            _error.value = "O padrão deve ter pelo menos 4 pontos"
            return
        }
        save {
            val credential = withContext(hashDispatcher) {
                when (newType) {
                    LockType.PIN -> SecurityUtils.hashPin(newPin!!)
                    LockType.PATTERN -> SecurityUtils.hashPattern(newPattern!!)
                    LockType.NONE -> "" to ""
                }
            }
            val (hash, salt) = credential
            repository.updateLockConfig {
                // Não guarda a credencial do tipo que deixou de ser usado
                it.copy(
                    lockType = newType,
                    pinHash = if (newType == LockType.PIN) hash else "",
                    pinSalt = if (newType == LockType.PIN) salt else "",
                    patternHash = if (newType == LockType.PATTERN) hash else "",
                    patternSalt = if (newType == LockType.PATTERN) salt else "",
                    failedAttempts = 0,
                    lockoutUntil = 0
                )
            }
        }
    }

    fun updateUnlockDuration(minutes: Int) = save {
        repository.setUnlockDuration(minutes)
    }

    /** O código é sempre gerado pelo app: um escolhido à mão costuma ser fácil de adivinhar. */
    fun generateRecoveryCode() = save {
        val code = SecurityUtils.generateRecoveryCode()
        val (hash, salt) = withContext(hashDispatcher) { SecurityUtils.hashRecoveryCode(code) }
        repository.updateLockConfig { it.copy(recoveryCodeHash = hash, recoveryCodeSalt = salt) }
        _newRecoveryCode.value = code
    }

    fun dismissRecoveryCode() {
        _newRecoveryCode.value = null
    }

    fun resetApp() = save { repository.clearAllData() }

    fun dismissError() {
        _error.value = null
    }

    private fun save(block: suspend () -> Unit) {
        if (_isSaving.value) return
        _isSaving.value = true
        viewModelScope.launch {
            try {
                block()
            } catch (e: IOException) {
                Log.e("VetoSettings", "Falha ao salvar", e)
                _error.value = "Não foi possível salvar. Tente de novo."
            } finally {
                _isSaving.value = false
            }
        }
    }
}
