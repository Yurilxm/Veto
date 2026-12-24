package com.veto.app.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.veto.app.data.VetoRepository
import com.veto.app.model.AppInfo
import com.veto.app.model.LockConfig
import com.veto.app.model.LockType
import com.veto.app.model.PatternPoint
import com.veto.app.util.AppSearch
import com.veto.app.util.InstalledAppsSource
import com.veto.app.util.PermissionChecker
import com.veto.app.util.PinRules
import com.veto.app.util.SecurityUtils
import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Configuração inicial. PIN, padrão e código ficam só em memória até o fim: se o
 * processo morrer no meio, o setup volta à etapa em que eles são criados.
 */
class SetupViewModel(
    private val repository: VetoRepository,
    private val installedApps: InstalledAppsSource,
    private val permissionChecker: PermissionChecker? = null,
    /** Listagem de apps e PBKDF2: fora da main thread. */
    private val backgroundDispatcher: CoroutineDispatcher = Dispatchers.IO
) : ViewModel() {
    private val _lockType = MutableStateFlow(LockType.NONE)
    val lockType = _lockType.asStateFlow()

    private val _pin = MutableStateFlow("")
    val pin = _pin.asStateFlow()

    private val _confirmPin = MutableStateFlow("")
    val confirmPin = _confirmPin.asStateFlow()

    private val _pattern = MutableStateFlow<List<PatternPoint>>(emptyList())
    val pattern = _pattern.asStateFlow()

    private val _confirmPattern = MutableStateFlow<List<PatternPoint>>(emptyList())
    val confirmPattern = _confirmPattern.asStateFlow()

    private val _recoveryCode = MutableStateFlow<String?>(null)
    val recoveryCode = _recoveryCode.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()

    val isSetupComplete: StateFlow<Boolean> = repository.setupCompleteFlow

    /** Os dados anteriores estavam ilegíveis: a tela explica por que o setup reapareceu. */
    val dataCorrupted: StateFlow<Boolean> = repository.dataCorrupted

    private val _isHydrated = MutableStateFlow(false)
    val isHydrated = _isHydrated.asStateFlow()

    private val _currentStep = MutableStateFlow(SetupStep.WELCOME)
    val currentStep = _currentStep.asStateFlow()

    data class EssentialPermissions(
        val accessibilityEnabled: Boolean = false,
        val overlayGranted: Boolean = false,
        val usageAccessGranted: Boolean = false
    ) {
        /** Basta uma das duas formas de saber qual app está aberto. */
        val canDetectApps: Boolean get() = accessibilityEnabled || usageAccessGranted
    }

    private val _permissions = MutableStateFlow(EssentialPermissions())
    val permissions = _permissions.asStateFlow()

    private val _blockedApps = MutableStateFlow<Set<String>>(emptySet())
    val blockedApps = _blockedApps.asStateFlow()

    private val _apps = MutableStateFlow<List<AppInfo>>(emptyList())
    val apps: StateFlow<List<AppInfo>> = _apps.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery = _searchQuery.asStateFlow()

    /** Apps que a busca deixa à mostra. A seleção vale também para os escondidos. */
    val visibleApps: StateFlow<List<AppInfo>> = combine(_apps, _searchQuery, AppSearch::filter)
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /**
     * Permissões de quando o usuário foi às configurações pelo setup, ou null se não
     * foi. Ao ganhar uma nova, o Veto volta sozinho.
     */
    private var beforeSettings: EssentialPermissions? = null

    private val _isLoadingApps = MutableStateFlow(false)
    val isLoadingApps = _isLoadingApps.asStateFlow()

    private var isSaving = false

    enum class SetupStep {
        WELCOME,
        PERMISSIONS,
        CHOOSE_LOCK_TYPE,
        ENTER_PIN,
        CONFIRM_PIN,
        DRAW_PATTERN,
        CONFIRM_PATTERN,
        SHOW_RECOVERY_CODE,
        SELECT_APPS,
        COMPLETE
    }

    init {
        viewModelScope.launch {
            resumeFrom(repository.getSetupStep())
            _blockedApps.value = repository.getBlockedApps()
            _isHydrated.value = true
        }
        permissionChecker?.let { checker ->
            viewModelScope.launch { checker.changes().collect { onPermissionsChanged(checker) } }
        }
        // "Apagar tudo e recomeçar": o setup volta do zero na mesma sessão
        viewModelScope.launch {
            var wasComplete = false
            repository.setupCompleteFlow.collect { complete ->
                if (wasComplete && !complete) restart()
                wasComplete = complete
            }
        }
    }

    private fun resumeFrom(savedStep: String) {
        val step = when (SetupStep.entries.firstOrNull { it.name == savedStep }) {
            SetupStep.WELCOME -> SetupStep.WELCOME
            SetupStep.PERMISSIONS -> SetupStep.PERMISSIONS
            SetupStep.ENTER_PIN, SetupStep.CONFIRM_PIN -> SetupStep.ENTER_PIN
            SetupStep.DRAW_PATTERN, SetupStep.CONFIRM_PATTERN -> SetupStep.DRAW_PATTERN
            // As demais dependem de credencial que se perdeu com o processo
            else -> SetupStep.CHOOSE_LOCK_TYPE
        }
        _lockType.value = when (step) {
            SetupStep.ENTER_PIN -> LockType.PIN
            SetupStep.DRAW_PATTERN -> LockType.PATTERN
            else -> LockType.NONE
        }
        _currentStep.value = step
        refreshPermissions()
    }

    private fun restart() {
        clearCredentials()
        _lockType.value = LockType.NONE
        _blockedApps.value = emptySet()
        _currentStep.value = SetupStep.WELCOME
        _error.value = null
    }

    private fun clearCredentials() {
        _pin.value = ""
        _confirmPin.value = ""
        _pattern.value = emptyList()
        _confirmPattern.value = emptyList()
        _recoveryCode.value = null
    }

    /** A tela está visível de novo: relê as permissões e encerra a espera por elas. */
    fun refreshPermissions() {
        beforeSettings = null
        readPermissions()
    }

    private fun readPermissions() {
        val checker = permissionChecker ?: return
        _permissions.value = EssentialPermissions(
            accessibilityEnabled = checker.isAccessibilityServiceEnabled(),
            overlayGranted = checker.isOverlayPermissionGranted(),
            usageAccessGranted = checker.isUsageAccessGranted()
        )
    }

    private fun onPermissionsChanged(checker: PermissionChecker) {
        readPermissions()
        val before = beforeSettings ?: return
        val now = _permissions.value
        val granted = (now.canDetectApps && !before.canDetectApps) ||
            (now.overlayGranted && !before.overlayGranted)
        // Repete a cada aviso até a tela voltar: o Android pode recusar a primeira tentativa
        if (granted) checker.returnToApp()
    }

    fun openAppDetails() {
        permissionChecker?.openAppDetails()
    }

    fun openAccessibilitySettings() {
        beforeSettings = _permissions.value
        permissionChecker?.openAccessibilitySettings()
    }

    fun openUsageAccessSettings() {
        beforeSettings = _permissions.value
        permissionChecker?.openUsageAccessSettings()
    }

    fun openOverlayPermissionSettings() {
        beforeSettings = _permissions.value
        permissionChecker?.openOverlayPermissionSettings()
    }

    /** Segue sem as permissões. A tela principal avisa que a proteção está pendente. */
    fun skipPermissions() {
        if (_currentStep.value == SetupStep.PERMISSIONS) goTo(SetupStep.CHOOSE_LOCK_TYPE)
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    /** "Selecionar todos" e "Limpar seleção" agem só sobre o que a busca mostra. */
    fun setVisibleBlocked(blocked: Boolean) {
        val visible = visibleApps.value.mapTo(mutableSetOf()) { it.packageName }
        setBlockedApps(if (blocked) _blockedApps.value + visible else _blockedApps.value - visible)
    }

    fun selectLockType(type: LockType) {
        clearCredentials()
        _lockType.value = type
        when (type) {
            LockType.PIN -> goTo(SetupStep.ENTER_PIN)
            LockType.PATTERN -> goTo(SetupStep.DRAW_PATTERN)
            LockType.NONE -> _error.value = null
        }
    }

    fun updatePin(pin: String) {
        _pin.value = pin
        _error.value = null
    }

    fun updateConfirmPin(pin: String) {
        _confirmPin.value = pin
        _error.value = null
    }

    fun editPin(edit: (String) -> String) = updatePin(edit(_pin.value))

    fun editConfirmPin(edit: (String) -> String) = updateConfirmPin(edit(_confirmPin.value))

    fun updatePattern(pattern: List<PatternPoint>) {
        _pattern.value = pattern
        _error.value = null
    }

    fun updateConfirmPattern(pattern: List<PatternPoint>) {
        _confirmPattern.value = pattern
        _error.value = null
    }

    fun onNext() {
        _error.value = null
        when (_currentStep.value) {
            SetupStep.WELCOME -> {
                refreshPermissions()
                goTo(SetupStep.PERMISSIONS)
            }
            SetupStep.PERMISSIONS -> {
                val granted = _permissions.value
                if (granted.canDetectApps && granted.overlayGranted) {
                    goTo(SetupStep.CHOOSE_LOCK_TYPE)
                } else {
                    _error.value = "Conceda as duas permissões para o bloqueio funcionar"
                }
            }
            SetupStep.CHOOSE_LOCK_TYPE -> Unit // avança por selectLockType()
            SetupStep.ENTER_PIN ->
                if (PinRules.isValid(_pin.value)) {
                    _confirmPin.value = ""
                    goTo(SetupStep.CONFIRM_PIN)
                } else {
                    _error.value = "O PIN deve ter entre 4 e 8 dígitos"
                }
            SetupStep.CONFIRM_PIN ->
                if (PinRules.isValid(_pin.value) && _pin.value == _confirmPin.value) {
                    showRecoveryCode()
                } else {
                    _confirmPin.value = ""
                    _error.value = "Os PINs não coincidem"
                }
            SetupStep.DRAW_PATTERN ->
                if (_pattern.value.size >= PatternPoint.MIN_PATTERN_SIZE) {
                    _confirmPattern.value = emptyList()
                    goTo(SetupStep.CONFIRM_PATTERN)
                } else {
                    _error.value = "O padrão deve ter pelo menos 4 pontos"
                }
            SetupStep.CONFIRM_PATTERN ->
                if (_pattern.value.isNotEmpty() && _pattern.value == _confirmPattern.value) {
                    showRecoveryCode()
                } else {
                    _confirmPattern.value = emptyList()
                    _error.value = "Os padrões não coincidem"
                }
            SetupStep.SHOW_RECOVERY_CODE -> {
                goTo(SetupStep.SELECT_APPS)
                loadApps()
            }
            SetupStep.SELECT_APPS ->
                if (_blockedApps.value.isEmpty()) {
                    _error.value = "Selecione pelo menos um aplicativo"
                } else {
                    completeSetup()
                }
            SetupStep.COMPLETE -> Unit
        }
    }

    fun onBack() {
        val previous = when (_currentStep.value) {
            SetupStep.PERMISSIONS -> SetupStep.WELCOME
            SetupStep.CHOOSE_LOCK_TYPE -> SetupStep.PERMISSIONS
            SetupStep.ENTER_PIN, SetupStep.DRAW_PATTERN -> SetupStep.CHOOSE_LOCK_TYPE
            SetupStep.CONFIRM_PIN -> SetupStep.ENTER_PIN
            SetupStep.CONFIRM_PATTERN -> SetupStep.DRAW_PATTERN
            SetupStep.SHOW_RECOVERY_CODE -> SetupStep.CHOOSE_LOCK_TYPE
            SetupStep.SELECT_APPS -> SetupStep.SHOW_RECOVERY_CODE
            SetupStep.WELCOME, SetupStep.COMPLETE -> return
        }
        if (previous == SetupStep.PERMISSIONS) refreshPermissions()
        goTo(previous)
    }

    private fun goTo(step: SetupStep) {
        _error.value = null
        _currentStep.value = step
        viewModelScope.launch {
            try {
                repository.saveSetupStep(step.name)
            } catch (e: IOException) {
                Log.w(TAG, "Etapa do setup não foi salva", e) // só afeta a retomada
            }
        }
    }

    private fun showRecoveryCode() {
        if (_recoveryCode.value == null) _recoveryCode.value = SecurityUtils.generateRecoveryCode()
        goTo(SetupStep.SHOW_RECOVERY_CODE)
    }

    private fun loadApps() {
        viewModelScope.launch {
            _isLoadingApps.value = true
            _searchQuery.value = ""
            try {
                _apps.value = withContext(backgroundDispatcher) { installedApps.load() }
            } catch (e: RuntimeException) {
                // O PackageManager lança RuntimeException se a resposta for grande demais
                Log.e(TAG, "Falha ao listar os apps", e)
                _error.value = "Não foi possível listar os apps. Volte e tente de novo."
            } finally {
                _isLoadingApps.value = false
            }
        }
    }

    fun toggleBlockedApp(packageName: String) {
        val current = _blockedApps.value
        setBlockedApps(if (packageName in current) current - packageName else current + packageName)
    }

    /** Só é gravado ao concluir, junto com a trava: antes disso não haveria PIN para pedir. */
    fun setBlockedApps(apps: Set<String>) {
        _blockedApps.value = apps
        _error.value = null
    }

    private fun completeSetup() {
        if (isSaving) return
        val type = _lockType.value
        val pin = _pin.value
        val pattern = _pattern.value
        val code = _recoveryCode.value
        val hasCredential = when (type) {
            LockType.PIN -> PinRules.isValid(pin)
            LockType.PATTERN -> pattern.size >= PatternPoint.MIN_PATTERN_SIZE
            LockType.NONE -> false
        }
        if (!hasCredential || code == null) {
            goTo(SetupStep.CHOOSE_LOCK_TYPE)
            _error.value = "Crie seu PIN ou padrão para concluir"
            return
        }
        isSaving = true
        viewModelScope.launch {
            try {
                val config = withContext(backgroundDispatcher) {
                    val (recoveryHash, recoverySalt) = SecurityUtils.hashRecoveryCode(code)
                    val base = LockConfig(
                        lockType = type,
                        recoveryCodeHash = recoveryHash,
                        recoveryCodeSalt = recoverySalt
                    )
                    if (type == LockType.PIN) {
                        val (hash, salt) = SecurityUtils.hashPin(pin)
                        base.copy(pinHash = hash, pinSalt = salt)
                    } else {
                        val (hash, salt) = SecurityUtils.hashPattern(pattern)
                        base.copy(patternHash = hash, patternSalt = salt)
                    }
                }
                repository.completeSetup(config, _blockedApps.value)
                clearCredentials()
                _currentStep.value = SetupStep.COMPLETE
            } catch (e: IOException) {
                Log.e(TAG, "Falha ao salvar o setup", e)
                _error.value = "Não foi possível salvar. Tente de novo."
            } finally {
                isSaving = false
            }
        }
    }

    private companion object {
        const val TAG = "VetoSetup"
    }
}
