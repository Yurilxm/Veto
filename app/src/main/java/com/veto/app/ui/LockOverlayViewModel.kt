package com.veto.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.veto.app.data.VetoRepository
import com.veto.app.model.LockConfig
import com.veto.app.model.LockType
import com.veto.app.model.PatternPoint
import com.veto.app.util.SecurityUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Time source interface for testability.
 * Production uses [RealTimeSource], tests can use [TestTimeSource] with virtual time.
 */
interface TimeSource {
    fun currentTimeMillis(): Long
}

/** Real system time source for production use. */
object RealTimeSource : TimeSource {
    override fun currentTimeMillis(): Long = System.currentTimeMillis()
}

/** Test time source that can be controlled manually. */
class TestTimeSource : TimeSource {
    private var _currentTime = 0L
    override fun currentTimeMillis(): Long = _currentTime
    fun setCurrentTime(time: Long) { _currentTime = time }
    fun advanceTimeBy(millis: Long) { _currentTime += millis }
}

class LockOverlayViewModel(
    private val repository: VetoRepository,
    private val packageName: String,
    private val onUnlock: (Int) -> Unit,
    private val timeSource: TimeSource = RealTimeSource
) : ViewModel() {
    internal val _lockConfig = MutableStateFlow<LockConfig?>(null)
    val lockConfig = _lockConfig.asStateFlow()

    private val _input = MutableStateFlow("")
    val input = _input.asStateFlow()

    private val _patternInput = MutableStateFlow<MutableList<PatternPoint>>(mutableListOf())
    val patternInput = _patternInput.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()

    private val _isLockedOut = MutableStateFlow(false)
    val isLockedOut = _isLockedOut.asStateFlow()

    private val _lockoutSeconds = MutableStateFlow(0)
    val lockoutSeconds = _lockoutSeconds.asStateFlow()

    private val _showRecoveryOption = MutableStateFlow(false)
    val showRecoveryOption = _showRecoveryOption.asStateFlow()

    internal var lockoutJob: kotlinx.coroutines.Job? = null

    init {
        loadConfig()
    }

    internal fun loadConfig() {
        viewModelScope.launch {
            val config = repository.getLockConfig()
            _lockConfig.value = config
            checkLockout(config)
        }
    }

    internal fun checkLockout(config: LockConfig) {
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
                val remaining = ((lockoutUntil - timeSource.currentTimeMillis()) / 1000).toInt()
                _lockoutSeconds.value = remaining
                kotlinx.coroutines.delay(1000)
            }
            _isLockedOut.value = false
            _lockoutSeconds.value = 0
        }
    }

    fun updateInput(input: String) {
        _input.value = input
        _error.value = null
    }

    fun addPatternPoint(point: PatternPoint) {
        val current = _patternInput.value.toMutableList()
        current.add(point)
        _patternInput.value = current
        _error.value = null
    }

    fun clearPattern() {
        // Nova instância: mutar a lista in-place não dispara emissão do
        // MutableStateFlow (mesma referência == mesmo valor) e a UI não atualizava.
        _patternInput.value = mutableListOf()
        _error.value = null
    }

    fun onSubmit() {
        if (_isLockedOut.value) return

        viewModelScope.launch {
            val config = _lockConfig.value ?: return@launch
            val success = when (config.lockType) {
                LockType.PIN -> verifyPin(config, _input.value)
                LockType.PATTERN -> verifyPattern(config, _patternInput.value)
                else -> false
            }

            if (success) {
                onUnlock(config.unlockDurationMinutes)
            } else {
                handleFailedAttempt(config)
            }
        }
    }

    fun onRecoveryCodeSubmit(code: String) {
        viewModelScope.launch {
            val config = _lockConfig.value ?: return@launch
            val normalizedCode = SecurityUtils.normalizeRecoveryCodeInput(code)

            if (SecurityUtils.verifyRecoveryCode(normalizedCode, config.recoveryCodeHash, config.recoveryCodeSalt)) {
                resetFailedAttempts()
                onUnlock(config.unlockDurationMinutes)
            } else {
                _error.value = "Código de recuperação incorreto"
            }
        }
    }

    fun showRecoveryOption() {
        _showRecoveryOption.value = true
    }

    fun hideRecoveryOption() {
        _showRecoveryOption.value = false
    }

    private fun verifyPin(config: LockConfig, pin: String): Boolean {
        return SecurityUtils.verifyPin(pin, config.pinHash, config.pinSalt)
    }

    private fun verifyPattern(config: LockConfig, pattern: List<PatternPoint>): Boolean {
        return SecurityUtils.verifyPattern(pattern, config.patternHash, config.patternSalt)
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

        val newConfig = config.copy(
            failedAttempts = newAttempts,
            lockoutUntil = lockoutUntil
        )

        repository.saveLockConfig(newConfig)
        _lockConfig.value = newConfig

        if (lockoutUntil > 0) {
            _isLockedOut.value = true
            // Set initial lockout seconds immediately for testability and UX
            _lockoutSeconds.value = ((lockoutUntil - now) / 1000).toInt()
            startLockoutCountdown(lockoutUntil)
            _error.value = "Muitas tentativas. Tente novamente em ${_lockoutSeconds.value} s"
        } else {
            // Limpa a entrada para nova tentativa e sinaliza shake na UI
            _input.value = ""
            _patternInput.value = mutableListOf()
            val remaining = maxOf(0, 5 - newAttempts)
            _error.value = if (remaining > 0) "PIN/padrão incorreto. Tentativas restantes: $remaining" else "PIN/padrão incorreto"
        }
    }

    private suspend fun resetFailedAttempts() {
        val config = _lockConfig.value ?: return
        val newConfig = config.copy(failedAttempts = 0, lockoutUntil = 0)
        repository.saveLockConfig(newConfig)
        _lockConfig.value = newConfig
    }

    override fun onCleared() {
        lockoutJob?.cancel()
        super.onCleared()
    }
}