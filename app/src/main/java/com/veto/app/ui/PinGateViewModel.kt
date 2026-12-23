package com.veto.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.veto.app.data.VetoRepository
import com.veto.app.model.LockConfig
import com.veto.app.model.LockType
import com.veto.app.model.PatternPoint
import com.veto.app.util.SecurityUtils
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * ViewModel do gate do próprio Veto (PinGateScreen).
 *
 * Antes, a tela verificava o PIN direto, sem limite de tentativas e sem
 * recuperação — brute-forceável e sem saída se o usuário esquecesse a senha.
 * Agora compartilha a mesma política de lockout progressivo do overlay
 * (estado persistido em LockConfig) e aceita o código de recuperação.
 */
class PinGateViewModel(
    private val repository: VetoRepository,
    private val timeSource: TimeSource = RealTimeSource
) : ViewModel() {

    private val _lockConfig = MutableStateFlow<LockConfig?>(null)
    val lockConfig = _lockConfig.asStateFlow()

    private val _input = MutableStateFlow("")
    val input = _input.asStateFlow()

    private val _patternInput = MutableStateFlow<List<PatternPoint>>(emptyList())
    val patternInput = _patternInput.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()

    private val _isLockedOut = MutableStateFlow(false)
    val isLockedOut = _isLockedOut.asStateFlow()

    private val _lockoutSeconds = MutableStateFlow(0)
    val lockoutSeconds = _lockoutSeconds.asStateFlow()

    private val _showRecoveryOption = MutableStateFlow(false)
    val showRecoveryOption = _showRecoveryOption.asStateFlow()

    /** Vira true quando PIN/padrão/código correto foi aceito (a tela reage e libera o app). */
    private val _unlocked = MutableStateFlow(false)
    val unlocked = _unlocked.asStateFlow()

    // internal: testes de lockout precisam cancelar o countdown (o loop
    // nunca termina com o TestTimeSource congelado)
    internal var lockoutJob: Job? = null

    init {
        viewModelScope.launch {
            val config = repository.getLockConfig()
            _lockConfig.value = config
            checkLockout(config)
        }
    }

    private fun checkLockout(config: LockConfig) {
        val now = timeSource.currentTimeMillis()
        if (config.lockoutUntil > now) {
            _isLockedOut.value = true
            startLockoutCountdown(config.lockoutUntil)
        }
    }

    private fun startLockoutCountdown(lockoutUntil: Long) {
        lockoutJob?.cancel()
        lockoutJob = viewModelScope.launch {
            while (timeSource.currentTimeMillis() < lockoutUntil) {
                _lockoutSeconds.value =
                    ((lockoutUntil - timeSource.currentTimeMillis()) / 1000).toInt()
                delay(1000)
            }
            _isLockedOut.value = false
            _lockoutSeconds.value = 0
        }
    }

    fun updateInput(value: String) {
        _input.value = value
        _error.value = null
    }

    fun updatePattern(pattern: List<PatternPoint>) {
        _patternInput.value = pattern
        _error.value = null
    }

    fun onUnlockAttempt() {
        if (_isLockedOut.value) return
        viewModelScope.launch {
            val config = _lockConfig.value ?: return@launch
            val success = when (config.lockType) {
                LockType.PIN -> SecurityUtils.verifyPin(_input.value, config.pinHash, config.pinSalt)
                LockType.PATTERN -> SecurityUtils.verifyPattern(_patternInput.value, config.patternHash, config.patternSalt)
                else -> true
            }
            if (success) {
                resetFailedAttempts()
                _unlocked.value = true
            } else {
                handleFailedAttempt(config)
            }
        }
    }

    fun onRecoveryCodeSubmit(code: String) {
        viewModelScope.launch {
            val config = _lockConfig.value ?: return@launch
            if (SecurityUtils.verifyRecoveryCode(code, config.recoveryCodeHash, config.recoveryCodeSalt)) {
                resetFailedAttempts()
                _unlocked.value = true
            } else {
                _error.value = null
                _recoveryError.value = "Código de recuperação incorreto"
            }
        }
    }

    private val _recoveryError = MutableStateFlow<String?>(null)
    val recoveryError = _recoveryError.asStateFlow()

    fun showRecoveryOption() {
        _showRecoveryOption.value = true
        _error.value = null
    }

    fun hideRecoveryOption() {
        _showRecoveryOption.value = false
        _recoveryError.value = null
    }

    fun clearRecoveryError() {
        _recoveryError.value = null
    }

    private suspend fun handleFailedAttempt(config: LockConfig) {
        val newAttempts = config.failedAttempts + 1
        var lockoutUntil = 0L
        val now = timeSource.currentTimeMillis()
        when (newAttempts) {
            5 -> lockoutUntil = now + 30_000
            6 -> lockoutUntil = now + 60_000
            7 -> lockoutUntil = now + 300_000
            8 -> lockoutUntil = now + 900_000
            in 9..Int.MAX_VALUE -> lockoutUntil = now + 1800_000
        }

        val newConfig = config.copy(failedAttempts = newAttempts, lockoutUntil = lockoutUntil)
        repository.saveLockConfig(newConfig)
        _lockConfig.value = newConfig

        if (lockoutUntil > 0) {
            _isLockedOut.value = true
            _lockoutSeconds.value = ((lockoutUntil - now) / 1000).toInt()
            startLockoutCountdown(lockoutUntil)
        }
        _input.value = ""
        _patternInput.value = emptyList()
        _error.value = if (newAttempts < 5) {
            "PIN/padrão incorreto. Tentativas restantes: ${5 - newAttempts}"
        } else {
            "Muitas tentativas. Tente novamente em ${_lockoutSeconds.value} s"
        }
    }

    private suspend fun resetFailedAttempts() {
        val config = _lockConfig.value ?: return
        if (config.failedAttempts != 0 || config.lockoutUntil != 0L) {
            val newConfig = config.copy(failedAttempts = 0, lockoutUntil = 0)
            repository.saveLockConfig(newConfig)
            _lockConfig.value = newConfig
        }
    }

    override fun onCleared() {
        lockoutJob?.cancel()
        super.onCleared()
    }
}
