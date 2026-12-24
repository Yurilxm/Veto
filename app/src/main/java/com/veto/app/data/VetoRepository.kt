package com.veto.app.data

import android.content.Context
import android.content.SharedPreferences
import com.veto.app.model.LockConfig
import com.veto.app.model.LockType
import com.veto.app.model.UnlockDuration
import com.veto.app.util.RealTimeSource
import com.veto.app.util.TimeSource
import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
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
    val unlockDurationMinutes: Int = UnlockDuration.ON_EXIT,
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
        unlockDurationMinutes = UnlockDuration.normalize(unlockDurationMinutes),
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

    fun blockedApps(): Set<String> =
        Json.decodeFromString(SetSerializer(String.serializer()), blockedAppsJson)

    fun withBlockedApps(apps: Set<String>): AppData =
        copy(blockedAppsJson = Json.encodeToString(SetSerializer(String.serializer()), apps))
}

/**
 * Persistência local do Veto. Use a instância de `VetoApplication`: o estado em
 * memória é a referência para UI e serviço, e cada gravação o atualiza antes de
 * retornar. (O listener do SharedPreferences não serve para isso: quando a
 * gravação ocorre fora da main thread, o Android o entrega mais tarde.)
 *
 * Toda gravação passa por [write], que lê, modifica e grava sob o mesmo lock.
 * Falha de gravação lança [IOException].
 */
class VetoRepository(
    private val context: Context,
    /** Injetável para testes JVM (FakeSharedPreferences); produção usa o Context. */
    private val injectedPrefs: SharedPreferences? = null,
    private val timeSource: TimeSource = RealTimeSource,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    companion object {
        private const val PREFS_NAME = "veto_prefs"
        private const val KEY_APP_DATA = "app_data"
        private const val KEY_UNLOCKED_WINDOWS = "unlocked_windows"

        /** Cópia do conteúdo ilegível, guardada antes que uma nova gravação o substitua. */
        private const val KEY_CORRUPTED = "app_data_corrompido"

        // De processo, não de instância: protege mesmo se houver duas instâncias.
        private val WRITE_LOCK = Any()
    }

    private val prefs: SharedPreferences =
        injectedPrefs ?: context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val windowsSerializer = MapSerializer(String.serializer(), Long.serializer())

    private val _dataCorrupted = MutableStateFlow(false)

    /** true quando os dados salvos estavam ilegíveis e o Veto precisou recomeçar do zero. */
    val dataCorrupted: StateFlow<Boolean> = _dataCorrupted.asStateFlow()

    private val initialData = synchronized(WRITE_LOCK) { readAppData() }

    private val _lockConfigFlow = MutableStateFlow(initialData.toLockConfig())
    val lockConfigFlow: StateFlow<LockConfig> = _lockConfigFlow.asStateFlow()

    private val _blockedAppsFlow = MutableStateFlow(initialData.blockedApps())
    val blockedAppsFlow: StateFlow<Set<String>> = _blockedAppsFlow.asStateFlow()

    private val _setupCompleteFlow = MutableStateFlow(initialData.isSetupComplete)
    val setupCompleteFlow: StateFlow<Boolean> = _setupCompleteFlow.asStateFlow()

    private val _unlockWindowsFlow = MutableStateFlow(readUnlockWindows())

    /** Até quando cada app está liberado (epoch millis de [timeSource]). */
    val unlockWindowsFlow: StateFlow<Map<String, Long>> = _unlockWindowsFlow.asStateFlow()

    private val _appInUse = MutableStateFlow<String?>(null)

    /**
     * App bloqueado que está aberto e já foi liberado: não volta a ser bloqueado
     * enquanto o usuário não sair dele. Só em memória: na dúvida, pede a credencial.
     */
    val appInUse: StateFlow<String?> = _appInUse.asStateFlow()

    private fun readAppData(): AppData {
        val raw = prefs.getString(KEY_APP_DATA, "").orEmpty()
        if (raw.isBlank()) return AppData()
        return try {
            json.decodeFromString(AppData.serializer(), raw).also {
                // Valida também os campos convertidos (enum e lista)
                it.toLockConfig()
                it.blockedApps()
            }
        } catch (e: IllegalArgumentException) { // SerializationException é subclasse
            _dataCorrupted.value = true
            prefs.edit().putString(KEY_CORRUPTED, raw).commit()
            AppData()
        }
    }

    private suspend fun write(transform: (AppData) -> AppData): LockConfig = withContext(ioDispatcher) {
        synchronized(WRITE_LOCK) {
            val updated = transform(readAppData())
            val saved = prefs.edit()
                .putString(KEY_APP_DATA, json.encodeToString(AppData.serializer(), updated))
                .commit()
            if (!saved) throw IOException("Falha ao gravar os dados do Veto")
            publish(updated)
            _lockConfigFlow.value
        }
    }

    private fun publish(data: AppData) {
        _lockConfigFlow.value = data.toLockConfig()
        _blockedAppsFlow.value = data.blockedApps()
        _setupCompleteFlow.value = data.isSetupComplete
    }

    // ------------------------------------------------------------- trava e setup

    suspend fun getLockConfig(): LockConfig = _lockConfigFlow.value

    suspend fun isSetupComplete(): Boolean = _setupCompleteFlow.value

    suspend fun saveLockConfig(config: LockConfig) {
        write { it.withLockConfig(config) }
    }

    /** Altera a configuração a partir do valor atual, sem sobrescrever outra gravação. */
    suspend fun updateLockConfig(transform: (LockConfig) -> LockConfig): LockConfig =
        write { it.withLockConfig(transform(it.toLockConfig())) }

    /** Conclui o setup: trava e apps bloqueados numa gravação só (ou tudo, ou nada). */
    suspend fun completeSetup(config: LockConfig, blockedApps: Set<String>) {
        write { it.withLockConfig(config.copy(isSetupComplete = true)).withBlockedApps(blockedApps) }
    }

    suspend fun saveSetupStep(step: String) {
        write { it.copy(setupStep = step) }
    }

    suspend fun getSetupStep(): String = withContext(ioDispatcher) {
        synchronized(WRITE_LOCK) { readAppData().setupStep }
    }

    // ------------------------------------------------------------- apps bloqueados

    suspend fun getBlockedApps(): Set<String> = _blockedAppsFlow.value

    suspend fun saveBlockedApps(apps: Set<String>) {
        write { it.withBlockedApps(apps) }
    }

    suspend fun isAppBlocked(packageName: String): Boolean = packageName in _blockedAppsFlow.value

    /** Inverte o bloqueio de [packageName]. Retorna true se passou a estar bloqueado. */
    suspend fun toggleAppBlocked(packageName: String): Boolean {
        var isNowBlocked = false
        write { data ->
            val current = data.blockedApps()
            isNowBlocked = packageName !in current
            data.withBlockedApps(if (isNowBlocked) current + packageName else current - packageName)
        }
        return isNowBlocked
    }

    suspend fun removeBlockedApp(packageName: String) {
        if (isAppBlocked(packageName)) {
            write { it.withBlockedApps(it.blockedApps() - packageName) }
        }
    }

    fun observeLockConfig(): StateFlow<LockConfig> = lockConfigFlow

    fun observeBlockedApps(): StateFlow<Set<String>> = blockedAppsFlow

    fun observeSetupComplete(): StateFlow<Boolean> = setupCompleteFlow

    // ------------------------------------------------------------- reset

    suspend fun clearAllData() = withContext(ioDispatcher) {
        synchronized(WRITE_LOCK) {
            if (!prefs.edit().clear().commit()) throw IOException("Falha ao apagar os dados do Veto")
            _dataCorrupted.value = false
            publish(AppData())
            _unlockWindowsFlow.value = emptyMap()
            _appInUse.value = null
        }
    }

    // ------------------------------------------------------------- janelas de liberação
    // Persistidas: se o processo morrer, o app segue liberado até o fim do prazo.

    private fun readUnlockWindows(): Map<String, Long> {
        val raw = prefs.getString(KEY_UNLOCKED_WINDOWS, null) ?: return emptyMap()
        return try {
            json.decodeFromString(windowsSerializer, raw)
        } catch (e: IllegalArgumentException) {
            emptyMap() // ilegível = nada liberado: o app só pede o PIN de novo
        }
    }

    /** Credencial aceita: libera o uso atual e, se houver prazo, as voltas ao app até ele vencer. */
    suspend fun unlockApp(packageName: String, durationMinutes: Int) {
        if (durationMinutes > 0) {
            setUnlockWindow(packageName, timeSource.currentTimeMillis() + durationMinutes * 60_000L)
        }
        setAppInUse(packageName)
    }

    fun setAppInUse(packageName: String?) {
        _appInUse.value = packageName
    }

    /** Grava a nova duração e encerra as liberações dadas pela regra anterior. */
    suspend fun setUnlockDuration(minutes: Int) {
        updateLockConfig { it.copy(unlockDurationMinutes = UnlockDuration.normalize(minutes)) }
        withContext(ioDispatcher) {
            synchronized(WRITE_LOCK) {
                if (!prefs.edit().remove(KEY_UNLOCKED_WINDOWS).commit()) {
                    throw IOException("Falha ao encerrar as liberações")
                }
                _unlockWindowsFlow.value = emptyMap()
            }
        }
    }

    /** Libera [packageName] até [untilMillis] e descarta as liberações vencidas. */
    suspend fun setUnlockWindow(packageName: String, untilMillis: Long) = withContext(ioDispatcher) {
        synchronized(WRITE_LOCK) {
            val now = timeSource.currentTimeMillis()
            val windows = readUnlockWindows().filterValues { it > now } + (packageName to untilMillis)
            val saved = prefs.edit()
                .putString(KEY_UNLOCKED_WINDOWS, json.encodeToString(windowsSerializer, windows))
                .commit()
            if (!saved) throw IOException("Falha ao gravar a liberação do app")
            _unlockWindowsFlow.value = windows
        }
    }

    /** Até quando [packageName] está liberado (0 se não estiver). */
    fun getUnlockWindow(packageName: String): Long =
        _unlockWindowsFlow.value[packageName]?.takeIf { it > timeSource.currentTimeMillis() } ?: 0
}
