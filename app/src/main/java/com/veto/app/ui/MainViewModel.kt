package com.veto.app.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.veto.app.data.VetoRepository
import com.veto.app.domain.BankApps
import com.veto.app.model.AppInfo
import com.veto.app.service.MonitorGap
import com.veto.app.service.MonitorHealth
import com.veto.app.util.InstalledAppsSource
import com.veto.app.util.AppSearch
import com.veto.app.util.PermissionChecker
import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class AppBlockedFeedback(
    val appLabel: String,
    val isNowBlocked: Boolean
)

/**
 * Status de proteção do bloqueio — o que aparece no banner da tela principal.
 * O usuário precisa saber se o bloqueio está de fato ATIVO ou apenas
 * PENDENTE de permissão do sistema (nunca dar falso positivo de segurança).
 */
enum class ProtectionStatus {
    /** Permissões OK: bloqueios de fato funcionam. */
    ATIVO,

    /** Acessibilidade e acesso ao uso desligados: sem detecção de app em primeiro plano. */
    PENDENTE_ACESSIBILIDADE,

    /** Overlay não concedido: Android 10+ bloqueia a tela de PIN via BAL. */
    PENDENTE_OVERLAY,

    /** As duas permissões essenciais faltam. */
    PENDENTE_AMBAS,

    /** Permissões OK, mas o monitor não está rodando: nada é bloqueado. */
    MONITOR_PARADO
}

/** Aviso abaixo do status. Aparece um por vez, o mais importante primeiro. */
sealed interface Notice {
    data class Gap(val gap: MonitorGap) : Notice

    /** O Android pode encerrar o monitor para poupar bateria. */
    data object Battery : Notice

    /** Sem notificações, uma parada só é vista ao abrir o Veto. */
    data object Notifications : Notice
}

class MainViewModel(
    private val repository: VetoRepository,
    private val installedApps: InstalledAppsSource,
    private val permissionChecker: PermissionChecker? = null,
    private val monitor: MonitorHealth,
    private val restartMonitor: () -> Unit = {},
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : ViewModel() {
    private val _searchQuery = MutableStateFlow("")
    /** Immediate search query (for UI input binding). */
    val searchQuery: StateFlow<String> = _searchQuery

    /** Debounced search query used for filtering (300ms debounce). */
    private val _debouncedSearchQuery = MutableStateFlow("")
    val debouncedSearchQuery: StateFlow<String> = _debouncedSearchQuery

    private var searchDebounceJob: Job? = null

    private fun debounceSearchQuery(query: String) {
        searchDebounceJob?.cancel()
        searchDebounceJob = viewModelScope.launch {
            kotlinx.coroutines.delay(300)
            // Only update if the query hasn't changed during the delay
            if (_searchQuery.value == query) {
                _debouncedSearchQuery.value = query
            }
        }
    }

    private val _selectedTab = MutableStateFlow(AppTab.UNBLOCKED)
    val selectedTab = _selectedTab.asStateFlow()

    private val _apps = MutableStateFlow<List<AppInfo>>(emptyList())
    val apps = _apps.asStateFlow()

    /** Live set of blocked packages — reacts to any write, including from Setup/Settings. */
    val blockedApps = repository.observeBlockedApps()

    private val _isLoading = MutableStateFlow(false)
    val isLoading = _isLoading.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()

    private val _feedback = MutableSharedFlow<AppBlockedFeedback>(extraBufferCapacity = 8)
    val feedback: SharedFlow<AppBlockedFeedback> = _feedback.asSharedFlow()

    /** A troca de bloqueio não foi gravada. */
    private val _saveFailed = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val saveFailed: SharedFlow<Unit> = _saveFailed.asSharedFlow()

    /** Permissões essenciais atuais (acessibilidade + overlay). */
    private val _permissions = MutableStateFlow(SetupViewModel.EssentialPermissions())
    val permissions = _permissions.asStateFlow()

    /** Status derivado que alimenta o banner Ativo/Pendente da tela principal. */
    val protectionStatus: StateFlow<ProtectionStatus> = combine(_permissions, monitor.running, ::deriveProtectionStatus)
        .stateIn(
            viewModelScope,
            kotlinx.coroutines.flow.SharingStarted.Eagerly,
            deriveProtectionStatus(_permissions.value, monitor.running.value)
        )

    private data class Optional(val batteryIgnored: Boolean = true, val notificationsEnabled: Boolean = true)

    private val _optional = MutableStateFlow(Optional())

    val notice: StateFlow<Notice?> = combine(
        monitor.lastGap, monitor.dismissedTips, _permissions, _optional
    ) { gap, dismissed, permissions, optional ->
        when {
            gap != null -> Notice.Gap(gap)
            // O serviço de acessibilidade é mantido pelo próprio sistema
            !optional.batteryIgnored && !permissions.accessibilityEnabled && TIP_BATTERY !in dismissed -> Notice.Battery
            !optional.notificationsEnabled && TIP_NOTIFICATIONS !in dismissed -> Notice.Notifications
            else -> null
        }
    }.stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.Eagerly, null)

    fun acceptNotice(notice: Notice) {
        when (notice) {
            is Notice.Gap -> monitor.dismissGap()
            Notice.Battery -> permissionChecker?.openBatteryOptimizationSettings()
            Notice.Notifications -> permissionChecker?.openNotificationSettings()
        }
    }

    fun dismissNotice(notice: Notice) {
        when (notice) {
            is Notice.Gap -> monitor.dismissGap()
            Notice.Battery -> monitor.dismissTip(TIP_BATTERY)
            Notice.Notifications -> monitor.dismissTip(TIP_NOTIFICATIONS)
        }
    }

    /** Religa o monitor. O serviço de acessibilidade só o usuário religa. */
    fun restartProtection() {
        if (_permissions.value.accessibilityEnabled) openAccessibilitySettings() else restartMonitor()
    }

    private val _blockedBank = MutableStateFlow<AppInfo?>(null)

    /** App de banco que acabou de ser bloqueado, para explicar a piscada ao abrir. */
    val blockedBank: StateFlow<AppInfo?> = _blockedBank.asStateFlow()

    fun keepBankBlocked() {
        _blockedBank.value = null
    }

    fun unblockBank() {
        val app = _blockedBank.value ?: return
        _blockedBank.value = null
        if (app.packageName in blockedApps.value) toggleAppBlocked(app)
    }

    private fun deriveProtectionStatus(p: SetupViewModel.EssentialPermissions, running: Boolean): ProtectionStatus =
        when {
            !p.canDetectApps && !p.overlayGranted -> ProtectionStatus.PENDENTE_AMBAS
            !p.canDetectApps -> ProtectionStatus.PENDENTE_ACESSIBILIDADE
            !p.overlayGranted -> ProtectionStatus.PENDENTE_OVERLAY
            !running -> ProtectionStatus.MONITOR_PARADO
            else -> ProtectionStatus.ATIVO
        }

    init {
        refreshPermissions()
        permissionChecker?.let { checker ->
            viewModelScope.launch { checker.changes().collect { refreshPermissions() } }
        }
    }

    /**
     * Relê as permissões do sistema (chamado ao abrir/resumir a tela e ao
     * voltar das configurações do Android — o Veto não pode ser notificado
     * pelo sistema quando o usuário concede a permissão lá fora).
     */
    fun refreshPermissions() {
        val checker = permissionChecker ?: return
        _permissions.value = SetupViewModel.EssentialPermissions(
            accessibilityEnabled = checker.isAccessibilityServiceEnabled(),
            overlayGranted = checker.isOverlayPermissionGranted(),
            usageAccessGranted = checker.isUsageAccessGranted()
        )
        _optional.value = Optional(checker.isBatteryOptimizationIgnored(), checker.areNotificationsEnabled())
    }

    fun openAccessibilitySettings() {
        permissionChecker?.openAccessibilitySettings()
    }

    fun openOverlayPermissionSettings() {
        permissionChecker?.openOverlayPermissionSettings()
    }

    val filteredApps = combine(_apps, blockedApps, debouncedSearchQuery, _selectedTab) { apps, blocked, query, tab ->
        AppSearch.filter(apps, query).filter { (it.packageName in blocked) == (tab == AppTab.BLOCKED) }
    }.stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.WhileSubscribed(5000), emptyList())

    enum class AppTab {
        UNBLOCKED, BLOCKED
    }

    /** Relê os apps instalados. Chamado a cada retorno à tela. */
    fun refreshApps() {
        viewModelScope.launch {
            _isLoading.value = _apps.value.isEmpty()
            try {
                _apps.value = withContext(ioDispatcher) { installedApps.load() }
                _error.value = null
            } catch (e: RuntimeException) {
                // O PackageManager lança RuntimeException se a resposta for grande demais
                Log.e("VetoMain", "Falha ao listar os apps", e)
                if (_apps.value.isEmpty()) _error.value = "Não foi possível carregar os apps."
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
        debounceSearchQuery(query)
    }

    fun setSelectedTab(tab: AppTab) {
        _selectedTab.value = tab
    }

    fun toggleAppBlocked(app: AppInfo) {
        viewModelScope.launch {
            try {
                val isNowBlocked = repository.toggleAppBlocked(app.packageName)
                _feedback.tryEmit(AppBlockedFeedback(app.label, isNowBlocked))
                if (isNowBlocked && BankApps.isBank(app.packageName, app.label)) _blockedBank.value = app
            } catch (e: IOException) {
                Log.e("VetoMain", "Falha ao salvar o bloqueio", e)
                _saveFailed.tryEmit(Unit)
            }
        }
    }

    private companion object {
        const val TIP_BATTERY = "bateria"
        const val TIP_NOTIFICATIONS = "notificacoes"
    }
}
