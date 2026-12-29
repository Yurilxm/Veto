package com.veto.app.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.veto.app.data.VetoRepository
import com.veto.app.domain.LockoutPolicy
import com.veto.app.model.LockConfig
import com.veto.app.model.LockType
import com.veto.app.model.PatternPoint
import com.veto.app.util.SecurityUtils
import com.veto.app.util.TimeSource
import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Autenticação por PIN, padrão ou código de recuperação, com espera progressiva.
 * Base da tela de bloqueio dos apps e da trava do próprio Veto: a contagem de
 * erros fica no LockConfig e é uma só para as duas.
 */
abstract class UnlockViewModel(
    protected val repository: VetoRepository,
    protected val timeSource: TimeSource,
    /** PBKDF2 é pesado: nunca na main thread. */
    private val hashDispatcher: CoroutineDispatcher
) : ViewModel() {

    val lockConfig: StateFlow<LockConfig> = repository.lockConfigFlow

    private val _input = MutableStateFlow("")
    val input = _input.asStateFlow()

    private val _patternInput = MutableStateFlow<List<PatternPoint>>(emptyList())
    val patternInput = _patternInput.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()

    private val _lockoutSeconds = MutableStateFlow(0)
    val lockoutSeconds = _lockoutSeconds.asStateFlow()

    private val _isLockedOut = MutableStateFlow(false)
    val isLockedOut = _isLockedOut.asStateFlow()

    private val _showRecoveryOption = MutableStateFlow(false)
    val showRecoveryOption = _showRecoveryOption.asStateFlow()

    private val _isChecking = MutableStateFlow(false)
    val isChecking = _isChecking.asStateFlow()

    private val _unlocked = MutableStateFlow(false)

    /** Vira true quando a credencial foi aceita; a tela reage e se fecha. */
    val unlocked = _unlocked.asStateFlow()

    /** Muda quando a tela passa a proteger outra coisa: uma conferência antiga não a libera. */
    private var session = 0

    // internal: com o relógio dos testes parado, a contagem nunca termina sozinha
    internal var lockoutJob: Job? = null

    init {
        // A contagem de erros é compartilhada: outra tela pode iniciar ou zerar a espera
        viewModelScope.launch { lockConfig.collect { syncLockout(it.lockoutUntil) } }
    }

    /** Efeito do desbloqueio, executado antes de [unlocked] virar true. */
    protected open suspend fun onAuthenticated(config: LockConfig) = Unit

    protected fun setUnlocked(value: Boolean) {
        _unlocked.value = value
    }

    /** Recomeça travada e vazia. Não interrompe a conferência em curso: erro ainda conta. */
    protected fun startSession() {
        session++
        clearInput()
        setUnlocked(false)
    }

    fun updateInput(value: String) {
        _input.value = value
        _error.value = null
    }

    fun editInput(edit: (String) -> String) = updateInput(edit(_input.value))

    fun updatePattern(pattern: List<PatternPoint>) {
        _patternInput.value = pattern
        _error.value = null
    }

    fun showRecoveryOption() {
        _showRecoveryOption.value = true
        _error.value = null
    }

    fun hideRecoveryOption() {
        _showRecoveryOption.value = false
        _error.value = null
    }

    fun clearInput() {
        _input.value = ""
        _patternInput.value = emptyList()
        hideRecoveryOption()
    }

    /** Confere o PIN ou o padrão digitado. */
    fun submit() {
        val config = lockConfig.value
        val pin = _input.value
        val pattern = _patternInput.value
        when (config.lockType) {
            LockType.PIN -> if (pin.isNotEmpty()) {
                authenticate("PIN incorreto") { SecurityUtils.verifyPin(pin, it.pinHash, it.pinSalt) }
            }
            LockType.PATTERN -> if (pattern.isNotEmpty()) {
                authenticate("Padrão incorreto") {
                    SecurityUtils.verifyPattern(pattern, it.patternHash, it.patternSalt)
                }
            }
            // Sem trava configurada não há o que conferir: apenas libera
            LockType.NONE -> authenticate("") { true }
        }
    }

    fun submitRecoveryCode(code: String) {
        if (SecurityUtils.normalizeRecoveryCodeInput(code).isEmpty()) return
        authenticate("Código de recuperação incorreto") {
            SecurityUtils.verifyRecoveryCode(code, it.recoveryCodeHash, it.recoveryCodeSalt)
        }
    }

    private fun authenticate(wrongMessage: String, verify: (LockConfig) -> Boolean) {
        if (lockConfig.value.lockoutUntil > timeSource.currentTimeMillis() || _isChecking.value) return
        _isChecking.value = true
        val current = session
        viewModelScope.launch {
            try {
                val config = lockConfig.value
                if (withContext(hashDispatcher) { verify(config) }) {
                    if (config.failedAttempts != 0 || config.lockoutUntil != 0L) {
                        repository.updateLockConfig { it.copy(failedAttempts = 0, lockoutUntil = 0) }
                    }
                    if (session != current) return@launch
                    onAuthenticated(config)
                    if (session != current) return@launch
                    clearInput()
                    _unlocked.value = true
                } else {
                    registerFailure(wrongMessage)
                }
            } catch (e: IOException) {
                Log.e("VetoUnlock", "Falha ao gravar o resultado do desbloqueio", e)
                _error.value = "Não foi possível salvar. Tente de novo."
            } finally {
                _isChecking.value = false
            }
        }
    }

    private suspend fun registerFailure(wrongMessage: String) {
        val config = repository.updateLockConfig {
            val attempts = it.failedAttempts + 1
            val wait = LockoutPolicy.lockoutMillis(attempts)
            it.copy(
                failedAttempts = attempts,
                lockoutUntil = if (wait > 0) timeSource.currentTimeMillis() + wait else 0
            )
        }
        _input.value = ""
        _patternInput.value = emptyList()
        val remaining = LockoutPolicy.FREE_ATTEMPTS - config.failedAttempts
        _error.value = if (remaining > 0) "$wrongMessage. Tentativas restantes: $remaining" else wrongMessage
    }

    private fun syncLockout(until: Long) {
        lockoutJob?.cancel()
        if (until <= timeSource.currentTimeMillis()) {
            _isLockedOut.value = false
            _lockoutSeconds.value = 0
            return
        }
        _isLockedOut.value = true
        _lockoutSeconds.value = secondsUntil(until)
        lockoutJob = viewModelScope.launch {
            while (timeSource.currentTimeMillis() < until) {
                _lockoutSeconds.value = secondsUntil(until)
                delay(1000)
            }
            _isLockedOut.value = false
            _lockoutSeconds.value = 0
            _error.value = null
        }
    }

    private fun secondsUntil(until: Long): Int =
        ((until - timeSource.currentTimeMillis() + 999) / 1000).toInt()
}
