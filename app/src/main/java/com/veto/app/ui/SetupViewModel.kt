package com.veto.app.ui

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.veto.app.data.VetoRepository
import com.veto.app.model.AppInfo
import com.veto.app.model.LockConfig
import com.veto.app.model.LockType
import com.veto.app.model.PatternPoint
import com.veto.app.util.SecurityUtils
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Checador de permissões do sistema — injetado pela MainActivity (facilita testes). */
interface PermissionChecker {
    fun isAccessibilityServiceEnabled(): Boolean
    fun isOverlayPermissionGranted(): Boolean
    fun openAccessibilitySettings()
    fun openOverlayPermissionSettings()
}

class SetupViewModel(
    private val repository: VetoRepository,
    private val context: Context,
    private val permissionChecker: PermissionChecker? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : ViewModel() {
    private val _lockType = MutableStateFlow<LockType>(LockType.NONE)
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

    private val _recoveryCodeConfirmed = MutableStateFlow(false)
    val recoveryCodeConfirmed = _recoveryCodeConfirmed.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()

    private val _isSetupComplete = MutableStateFlow(false)
    val isSetupComplete = _isSetupComplete.asStateFlow()

    private val _isHydrated = MutableStateFlow(false)
    val isHydrated = _isHydrated.asStateFlow()

    private val _currentStep = MutableStateFlow(SetupStep.WELCOME)
    val currentStep = _currentStep.asStateFlow()

    // Status das permissões essenciais (acessibilidade + overlay), lido ao
    // entrar na etapa PERMISSIONS e ao voltar das configurações do sistema.
    data class EssentialPermissions(
        val accessibilityEnabled: Boolean = false,
        val overlayGranted: Boolean = false
    )

    private val _permissions = MutableStateFlow(EssentialPermissions())
    val permissions = _permissions.asStateFlow()

    private val _blockedApps = MutableStateFlow<Set<String>>(emptySet())
    val blockedApps = _blockedApps.asStateFlow()

    // Apps list with icons for SELECT_APPS screen (mirrors MainViewModel logic)
    private val _apps = MutableStateFlow<List<AppInfo>>(emptyList())
    val apps: StateFlow<List<AppInfo>> = _apps.asStateFlow()

    private val _isLoadingApps = MutableStateFlow(false)
    val isLoadingApps = _isLoadingApps.asStateFlow()

    enum class SetupStep {
        WELCOME,
        PERMISSIONS,
        CHOOSE_LOCK_TYPE,
        ENTER_PIN,
        CONFIRM_PIN,
        DRAW_PATTERN,
        CONFIRM_PATTERN,
        SHOW_RECOVERY_CODE,
        CONFIRM_RECOVERY_CODE,
        SELECT_APPS,
        COMPLETE
    }

    fun refreshPermissions() {
        val checker = permissionChecker ?: return
        _permissions.value = EssentialPermissions(
            accessibilityEnabled = checker.isAccessibilityServiceEnabled(),
            overlayGranted = checker.isOverlayPermissionGranted()
        )
    }

    fun openAccessibilitySettings() {
        permissionChecker?.openAccessibilitySettings()
    }

    fun openOverlayPermissionSettings() {
        permissionChecker?.openOverlayPermissionSettings()
    }

    fun selectLockType(type: LockType) {
        _lockType.value = type
        _error.value = null
        when (type) {
            LockType.PIN -> { _currentStep.value = SetupStep.ENTER_PIN; saveCurrentStep() }
            LockType.PATTERN -> { _currentStep.value = SetupStep.DRAW_PATTERN; saveCurrentStep() }
            LockType.NONE -> {}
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

    fun updatePattern(pattern: List<PatternPoint>) {
        _pattern.value = pattern
        _error.value = null
    }

    fun updateConfirmPattern(pattern: List<PatternPoint>) {
        _confirmPattern.value = pattern
        _error.value = null
    }

    fun confirmRecoveryCode(confirmed: Boolean) {
        _recoveryCodeConfirmed.value = confirmed
    }

    fun onNext() {
        _error.value = null
        when (_currentStep.value) {
            SetupStep.WELCOME -> {
                _currentStep.value = SetupStep.PERMISSIONS
                refreshPermissions()
                saveCurrentStep()
            }
            SetupStep.PERMISSIONS -> {
                // As duas permissões são ESSENCIAIS para o bloqueio funcionar:
                // - Acessibilidade: detecta o app em primeiro plano.
                // - Overlay (desenhar sobre outros apps): isenta o Veto das
                //   restrições de Background Activity Launch (Android 10+),
                //   permitindo abrir a tela de bloqueio a partir do serviço.
                val p = _permissions.value
                if (!p.accessibilityEnabled || !p.overlayGranted) {
                    _error.value = "Conceda as duas permissões para o bloqueio funcionar"
                    return
                }
                _error.value = null
                _currentStep.value = SetupStep.CHOOSE_LOCK_TYPE
                saveCurrentStep()
            }
            SetupStep.ENTER_PIN -> {
                if (_pin.value.length !in 4..8) {
                    _error.value = "O PIN deve ter entre 4 e 8 dígitos"
                    return
                }
                _currentStep.value = SetupStep.CONFIRM_PIN
                saveCurrentStep()
            }
            SetupStep.CONFIRM_PIN -> {
                if (_pin.value != _confirmPin.value) {
                    _error.value = "Os PINs não coincidem"
                    return
                }
                generateRecoveryCode()
                _currentStep.value = SetupStep.SHOW_RECOVERY_CODE
                saveCurrentStep()
            }
            SetupStep.DRAW_PATTERN -> {
                if (_pattern.value.size < 4) {
                    _error.value = "O padrão deve ter pelo menos 4 pontos"
                    return
                }
                _currentStep.value = SetupStep.CONFIRM_PATTERN
                saveCurrentStep()
            }
            SetupStep.CONFIRM_PATTERN -> {
                if (_pattern.value != _confirmPattern.value) {
                    _error.value = "Os padrões não coincidem"
                    return
                }
                generateRecoveryCode()
                _currentStep.value = SetupStep.SHOW_RECOVERY_CODE
                saveCurrentStep()
            }
            SetupStep.SHOW_RECOVERY_CODE -> {
                // Fluxo simplificado: a etapa de confirmação obrigatória
                // (checkbox) foi removida — a tela de exibição do código já
                // traz um aviso discreto e um botão de copiar.
                _currentStep.value = SetupStep.SELECT_APPS
                saveCurrentStep()
                loadApps() // Carrega apps com ícones ao entrar na tela de seleção
            }
            SetupStep.CONFIRM_RECOVERY_CODE -> {
                // Mantido por compatibilidade com estados persistidos antigos:
                // agora apenas avança, sem exigir o checkbox.
                _currentStep.value = SetupStep.SELECT_APPS
                saveCurrentStep()
                loadApps() // Carrega apps com ícones ao entrar na tela de seleção
            }
            SetupStep.SELECT_APPS -> {
                if (_blockedApps.value.isEmpty()) {
                    _error.value = "Selecione pelo menos um aplicativo"
                    return
                }
                completeSetup()
            }
            else -> {}
        }
    }

    private fun saveCurrentStep() {
        viewModelScope.launch(Dispatchers.IO) {
            repository.saveSetupStep(_currentStep.value.name)
        }
    }

    private fun loadBlockedApps() {
        viewModelScope.launch {
            try {
                // Lê um StateFlow em memória: rápido e sem risco de bloquear
                // a main thread, então não precisa de Dispatchers.IO.
                _blockedApps.value = repository.getBlockedApps()
            } catch (e: Exception) {
                _blockedApps.value = emptySet()
            }
        }
    }

    /** Carrega a lista de apps com ícones para a tela SELECT_APPS. */
    private fun loadApps() {
        viewModelScope.launch(ioDispatcher) {
            _isLoadingApps.value = true
            try {
                val pm = context.packageManager
                val apps = pm.getInstalledApplications(PackageManager.GET_META_DATA)
                val appInfos = mutableListOf<AppInfo>()

                for (app in apps) {
                    if (isLauncherApp(pm, app.packageName)) {
                        val label = pm.getApplicationLabel(app).toString()
                        val icon = loadAppIcon(pm, app.packageName)
                        appInfos.add(AppInfo(app.packageName, label, icon))
                    }
                }

                appInfos.sortBy { it.label.lowercase() }
                _apps.value = appInfos
            } catch (e: Exception) {
                _apps.value = emptyList()
            } finally {
                _isLoadingApps.value = false
            }
        }
    }

    private fun isLauncherApp(pm: PackageManager, packageName: String): Boolean {
        val intent = pm.getLaunchIntentForPackage(packageName)
        return intent != null
    }

    private fun loadAppIcon(pm: PackageManager, packageName: String): ImageBitmap? {
        return try {
            val drawable = pm.getApplicationIcon(packageName)
            if (drawable is BitmapDrawable) {
                drawable.bitmap.asImageBitmap()
            } else {
                val bitmap = Bitmap.createBitmap(
                    drawable.intrinsicWidth,
                    drawable.intrinsicHeight,
                    Bitmap.Config.ARGB_8888
                )
                val canvas = android.graphics.Canvas(bitmap)
                drawable.setBounds(0, 0, canvas.width, canvas.height)
                drawable.draw(canvas)
                bitmap.asImageBitmap()
            }
        } catch (e: Exception) {
            null
        }
    }

    fun toggleBlockedApp(packageName: String) {
        val updated = _blockedApps.value.toMutableSet().apply {
            if (packageName in this) remove(packageName) else add(packageName)
        }
        _blockedApps.value = updated
        viewModelScope.launch(Dispatchers.IO) {
            repository.saveBlockedApps(updated)
        }
    }

    fun setBlockedApps(apps: Set<String>) {
        _blockedApps.value = apps
        viewModelScope.launch(Dispatchers.IO) {
            repository.saveBlockedApps(apps)
        }
    }

    private fun generateRecoveryCode() {
        val code = SecurityUtils.generateRecoveryCode()
        _recoveryCode.value = code
    }

    private fun completeSetup() {
        viewModelScope.launch {
            val config = when (_lockType.value) {
                LockType.PIN -> {
                    val (pinHash, salt) = SecurityUtils.hashPin(_pin.value)
                    val (recoveryHash, recoverySalt) = SecurityUtils.hashRecoveryCode(_recoveryCode.value!!)
                    LockConfig(
                        lockType = LockType.PIN,
                        pinHash = pinHash,
                        pinSalt = salt,
                        patternHash = "",
                        patternSalt = "",
                        unlockDurationMinutes = 1,
                        recoveryCodeHash = recoveryHash,
                        recoveryCodeSalt = recoverySalt,
                        failedAttempts = 0,
                        lockoutUntil = 0,
                        isSetupComplete = true   // <-- persistido antes de navegar
                    )
                }
                LockType.PATTERN -> {
                    val (patternHash, patternSalt) = SecurityUtils.hashPattern(_pattern.value)
                    val (recoveryHash, recoverySalt) = SecurityUtils.hashRecoveryCode(_recoveryCode.value!!)
                    LockConfig(
                        lockType = LockType.PATTERN,
                        pinHash = "",
                        pinSalt = "",
                        patternHash = patternHash,
                        patternSalt = patternSalt,
                        unlockDurationMinutes = 1,
                        recoveryCodeHash = recoveryHash,
                        recoveryCodeSalt = recoverySalt,
                        failedAttempts = 0,
                        lockoutUntil = 0,
                        isSetupComplete = true   // <-- persistido antes de navegar
                    )
                }
                else -> LockConfig(
                    lockType = LockType.NONE,
                    pinHash = "",
                    pinSalt = "",
                    patternHash = "",
                    patternSalt = "",
                    unlockDurationMinutes = 1,
                    recoveryCodeHash = "",
                    recoveryCodeSalt = "",
                    failedAttempts = 0,
                    lockoutUntil = 0,
                    isSetupComplete = false
                )
            }
            repository.saveLockConfig(config)   // gravação atômica: commit() já concluído
            _isSetupComplete.value = true
            _currentStep.value = SetupStep.COMPLETE
        }
    }

    init {
        // Hidrata o estado persistido ao criar o ViewModel, para que
        // a reabertura do app não reabra o setup desnecessariamente.
        viewModelScope.launch {
            try {
                val config = repository.getLockConfig()
                if (config != null) {
                    _lockType.value = config.lockType
                    _isSetupComplete.value = config.isSetupComplete
                    // Restaura a etapa escolhida (PIN/padrão) para que
                    // a caixinha não "suma" ao reabrir o setup
                    try {
                        _currentStep.value = SetupStep.valueOf(repository.getSetupStep())
                    } catch (e: Exception) {
                        _currentStep.value = SetupStep.CHOOSE_LOCK_TYPE
                    }
                }
                loadBlockedApps()
            } catch (e: Exception) {
                _error.value = "Não foi possível carregar a configuração salva"
            } finally {
                _isHydrated.value = true
            }
        }
    }

    fun onBack() {
        when (_currentStep.value) {
            SetupStep.PERMISSIONS -> _currentStep.value = SetupStep.WELCOME
            SetupStep.CHOOSE_LOCK_TYPE -> _currentStep.value = SetupStep.PERMISSIONS
            SetupStep.ENTER_PIN -> _currentStep.value = SetupStep.CHOOSE_LOCK_TYPE
            SetupStep.CONFIRM_PIN -> _currentStep.value = SetupStep.ENTER_PIN
            SetupStep.DRAW_PATTERN -> _currentStep.value = SetupStep.CHOOSE_LOCK_TYPE
            SetupStep.CONFIRM_PATTERN -> _currentStep.value = SetupStep.DRAW_PATTERN
            SetupStep.SHOW_RECOVERY_CODE -> {
                when (_lockType.value) {
                    LockType.PIN -> _currentStep.value = SetupStep.CONFIRM_PIN
                    LockType.PATTERN -> _currentStep.value = SetupStep.CONFIRM_PATTERN
                    else -> _currentStep.value = SetupStep.CHOOSE_LOCK_TYPE
                }
            }
            SetupStep.CONFIRM_RECOVERY_CODE -> _currentStep.value = SetupStep.SHOW_RECOVERY_CODE
            else -> {}
        }
        _error.value = null
    }
}