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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.Normalizer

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

    /** Acessibilidade desligada: sem detecção de app em primeiro plano. */
    PENDENTE_ACESSIBILIDADE,

    /** Overlay não concedido: Android 10+ bloqueia a tela de PIN via BAL. */
    PENDENTE_OVERLAY,

    /** As duas permissões essenciais faltam. */
    PENDENTE_AMBAS
}

class MainViewModel(
    private val repository: VetoRepository,
    private val context: Context,
    private val permissionChecker: PermissionChecker? = null,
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

    /** Permissões essenciais atuais (acessibilidade + overlay). */
    private val _permissions = MutableStateFlow(SetupViewModel.EssentialPermissions())
    val permissions = _permissions.asStateFlow()

    /** Status derivado que alimenta o banner Ativo/Pendente da tela principal. */
    val protectionStatus: StateFlow<ProtectionStatus> = _permissions
        .map { deriveProtectionStatus(it) }
        .stateIn(
            viewModelScope,
            kotlinx.coroutines.flow.SharingStarted.Eagerly,
            deriveProtectionStatus(_permissions.value)
        )

    private fun deriveProtectionStatus(p: SetupViewModel.EssentialPermissions): ProtectionStatus =
        when {
            !p.accessibilityEnabled && !p.overlayGranted -> ProtectionStatus.PENDENTE_AMBAS
            !p.accessibilityEnabled -> ProtectionStatus.PENDENTE_ACESSIBILIDADE
            !p.overlayGranted -> ProtectionStatus.PENDENTE_OVERLAY
            else -> ProtectionStatus.ATIVO
        }

    init {
        refreshPermissions()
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
            overlayGranted = checker.isOverlayPermissionGranted()
        )
    }

    fun openAccessibilitySettings() {
        permissionChecker?.openAccessibilitySettings()
    }

    fun openOverlayPermissionSettings() {
        permissionChecker?.openOverlayPermissionSettings()
    }

    /** Normalizes text for search: lowercase + remove diacritics (accents). */
    private fun normalizeForSearch(text: String): String =
        Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("[\\p{InCombiningDiacriticalMarks}]"), "")

    val filteredApps = combine(_apps, blockedApps, debouncedSearchQuery, _selectedTab) { apps, blocked, query, tab ->
        val normalizedQuery = normalizeForSearch(query)
        apps.filter { app ->
            val matchesQuery = normalizedQuery.isBlank() ||
                normalizeForSearch(app.label).contains(normalizedQuery) ||
                normalizeForSearch(app.packageName).contains(normalizedQuery)
            val isBlocked = app.packageName in blocked
            val matchesTab = when (tab) {
                AppTab.UNBLOCKED -> !isBlocked
                AppTab.BLOCKED -> isBlocked
            }
            matchesQuery && matchesTab
        }
    }.stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.WhileSubscribed(5000), emptyList())

    enum class AppTab {
        UNBLOCKED, BLOCKED
    }

    init {
        loadApps()
    }

    private fun loadApps() {
        viewModelScope.launch(ioDispatcher) {
            _isLoading.value = true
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
                _error.value = null
            } catch (e: Exception) {
                _error.value = "Erro ao carregar apps: ${e.message}"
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
            val isNowBlocked = repository.toggleAppBlocked(app.packageName)
            _feedback.tryEmit(AppBlockedFeedback(app.label, isNowBlocked))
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

    fun refreshApps() {
        loadApps()
    }
}
