package com.veto.app.data

import android.content.Context
import android.content.SharedPreferences
import com.veto.app.model.LockConfig
import com.veto.app.model.LockType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.SetSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

@Serializable
private data class AppData(
    val lockType: String = LockType.NONE.name,
    val pinHash: String = "",
    val pinSalt: String = "",
    val patternHash: String = "",
    val patternSalt: String = "",
    val recoveryCodeHash: String = "",
    val recoveryCodeSalt: String = "",
    val unlockDurationMinutes: Int = 1,
    val failedAttempts: Int = 0,
    val lockoutUntil: Long = 0,
    val isSetupComplete: Boolean = false,
    val setupStep: String = "WELCOME",
    val blockedAppsJson: String = "[]"
) {
    fun toLockConfig(): LockConfig = LockConfig(
        lockType = LockType.valueOf(lockType),
        pinHash = pinHash,
        pinSalt = pinSalt,
        patternHash = patternHash,
        patternSalt = patternSalt,
        recoveryCodeHash = recoveryCodeHash,
        recoveryCodeSalt = recoveryCodeSalt,
        unlockDurationMinutes = unlockDurationMinutes,
        failedAttempts = failedAttempts,
        lockoutUntil = lockoutUntil,
        isSetupComplete = isSetupComplete
    )

    fun withLockConfig(config: LockConfig): AppData = copy(
        lockType = config.lockType.name,
        pinHash = config.pinHash,
        pinSalt = config.pinSalt,
        patternHash = config.patternHash,
        patternSalt = config.patternSalt,
        recoveryCodeHash = config.recoveryCodeHash,
        recoveryCodeSalt = config.recoveryCodeSalt,
        unlockDurationMinutes = config.unlockDurationMinutes,
        failedAttempts = config.failedAttempts,
        lockoutUntil = config.lockoutUntil,
        isSetupComplete = config.isSetupComplete
    )

    fun withBlockedApps(json: String): AppData = copy(blockedAppsJson = json)

    fun withSetupStep(step: String): AppData = copy(setupStep = step)
}

class VetoRepository(
    private val context: Context,
    /** Injetável para testes JVM (FakeSharedPreferences); produção usa o Context. */
    private val injectedPrefs: SharedPreferences? = null
) {
    companion object {
        private const val PREFS_NAME = "veto_prefs"
        private const val KEY_APP_DATA = "app_data"
        private const val KEY_UNLOCKED_WINDOWS = "unlocked_windows"
    }

    private val prefs: SharedPreferences =
        injectedPrefs ?: context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    // Fluxos reativos: qualquer escrita (de qualquer ViewModel, serviço ou
    // processo) atualiza o valor e todos os coletores são notificados na hora.
    private val _lockConfigFlow = MutableStateFlow(getAppData().toLockConfig())
    val lockConfigFlow: StateFlow<LockConfig> = _lockConfigFlow.asStateFlow()

    private val _blockedAppsFlow = MutableStateFlow(getAppData().blockedAppsJson.toBlockedSet())
    val blockedAppsFlow: StateFlow<Set<String>> = _blockedAppsFlow.asStateFlow()

    private val _setupCompleteFlow = MutableStateFlow(getAppData().isSetupComplete)
    val setupCompleteFlow: StateFlow<Boolean> = _setupCompleteFlow.asStateFlow()

    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        // clear() notifica com key == null: sem esse caso, "Resetar App"
        // deixava os StateFlows com valores antigos até reiniciar o processo.
        if (key == null || key == KEY_APP_DATA) {
            val data = getAppData()
            _lockConfigFlow.value = data.toLockConfig()
            _blockedAppsFlow.value = data.blockedAppsJson.toBlockedSet()
            _setupCompleteFlow.value = data.isSetupComplete
        }
    }

    init {
        prefs.registerOnSharedPreferenceChangeListener(prefsListener)
    }

    private fun getAppData(): AppData {
        val jsonStr = prefs.getString(KEY_APP_DATA, "") ?: ""
        if (jsonStr.isBlank()) return AppData()
        return try {
            json.decodeFromString(AppData.serializer(), jsonStr)
        } catch (e: Exception) {
            AppData()
        }
    }

    private fun saveAppData(appData: AppData) {
        // commit() instead of apply(): guarantees the write hit storage
        // before saveLockConfig returns, so navigation never races the write.
        // commit() also fires the OnSharedPreferenceChangeListener synchronously,
        // which keeps the StateFlows above in sync immediately after each write.
        prefs.edit().putString(KEY_APP_DATA, json.encodeToString(AppData.serializer(), appData)).commit()
    }

    suspend fun getLockConfig(): LockConfig = withContext(Dispatchers.IO) {
        _lockConfigFlow.value
    }

    suspend fun isSetupComplete(): Boolean = withContext(Dispatchers.IO) {
        _setupCompleteFlow.value
    }

    suspend fun saveLockConfig(config: LockConfig) = withContext(Dispatchers.IO) {
        val updated = getAppData().withLockConfig(config)
        saveAppData(updated)
    }

    suspend fun saveSetupStep(step: String) = withContext(Dispatchers.IO) {
        val updated = getAppData().withSetupStep(step)
        saveAppData(updated)
    }

    suspend fun getSetupStep(): String = withContext(Dispatchers.IO) {
        getAppData().setupStep
    }

    suspend fun getBlockedApps(): Set<String> = withContext(Dispatchers.IO) {
        _blockedAppsFlow.value
    }

    suspend fun saveBlockedApps(apps: Set<String>) = withContext(Dispatchers.IO) {
        val updated = getAppData().withBlockedApps(apps.toBlockedJson())
        saveAppData(updated)
    }

    suspend fun isAppBlocked(packageName: String): Boolean = withContext(Dispatchers.IO) {
        packageName in _blockedAppsFlow.value
    }

    /** Toggles the blocked state of [packageName]. Returns true if it is now blocked. */
    suspend fun toggleAppBlocked(packageName: String): Boolean = withContext(Dispatchers.IO) {
        val blockedApps = _blockedAppsFlow.value.toMutableSet()
        val isNowBlocked = if (packageName in blockedApps) {
            blockedApps.remove(packageName)
            false
        } else {
            blockedApps.add(packageName)
            true
        }
        saveBlockedApps(blockedApps)
        isNowBlocked
    }

    // Kept for compatibility: now backed by hot StateFlows that reflect
    // every write immediately (this was the root cause of the frozen list).
    fun observeLockConfig(): StateFlow<LockConfig> = _lockConfigFlow.asStateFlow()

    fun observeBlockedApps(): StateFlow<Set<String>> = _blockedAppsFlow.asStateFlow()

    fun observeSetupComplete(): StateFlow<Boolean> = _setupCompleteFlow.asStateFlow()

    suspend fun clearAllData() = withContext(Dispatchers.IO) {
        prefs.edit().clear().commit()
    }

    // ------------------------------------------------------------------
    // Janelas de liberação persistidas: se o processo do serviço morrer,
    // apps desbloqueados continuam liberados até o fim do período.
    // ------------------------------------------------------------------

    private val unlockedWindowsSerializer =
        MapSerializer(String.serializer(), Long.serializer())

    private fun getUnlockedWindows(): MutableMap<String, Long> {
        val jsonStr = prefs.getString(KEY_UNLOCKED_WINDOWS, "{}") ?: "{}"
        return try {
            json.decodeFromString(unlockedWindowsSerializer, jsonStr).toMutableMap()
        } catch (e: Exception) {
            mutableMapOf()
        }
    }

    private fun saveUnlockedWindows(windows: Map<String, Long>) {
        prefs.edit().putString(
            KEY_UNLOCKED_WINDOWS,
            json.encodeToString(unlockedWindowsSerializer, windows)
        ).commit()
    }

    /** Registra/atualiza a janela de liberação de [packageName] até [untilMillis]. */
    suspend fun setUnlockWindow(packageName: String, untilMillis: Long) = withContext(Dispatchers.IO) {
        val windows = getUnlockedWindows()
        windows[packageName] = untilMillis
        saveUnlockedWindows(windows)
    }

    /** Retorna até quando [packageName] está liberado (0 se não estiver). */
    suspend fun getUnlockWindow(packageName: String): Long = withContext(Dispatchers.IO) {
        val windows = getUnlockedWindows()
        val until = windows[packageName] ?: 0
        // Auto-limpeza de janelas expiradas
        if (until in 1 until System.currentTimeMillis()) {
            windows.remove(packageName)
            saveUnlockedWindows(windows)
            0
        } else {
            until
        }
    }

    /** Remove todas as janelas de liberação expiradas. */
    suspend fun pruneUnlockWindows() = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val windows = getUnlockedWindows()
        val expired = windows.filterValues { it < now }
        if (expired.isNotEmpty()) {
            saveUnlockedWindows(windows - expired.keys)
        }
    }
}

// Serialização via kotlinx.serialization (antes era concatenação manual
// de JSON — frágil e desnecessária tendo a lib no classpath).
private fun String.toBlockedSet(): Set<String> = try {
    Json.decodeFromString(SetSerializer(String.serializer()), this)
} catch (e: Exception) {
    emptySet()
}

private fun Set<String>.toBlockedJson(): String =
    Json.encodeToString(SetSerializer(String.serializer()), this)
