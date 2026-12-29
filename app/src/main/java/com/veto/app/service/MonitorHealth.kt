package com.veto.app.service

import android.app.ActivityManager
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.os.SystemClock
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Período em que nenhum app foi bloqueado (hora do sistema, epoch millis). */
data class MonitorGap(val from: Long, val to: Long)

/**
 * O monitor está rodando agora? E ficou parado sem o usuário pedir? As permissões não
 * respondem a isso: o Android pode encerrar o Veto e só religá-lo horas depois.
 *
 * Ao ligar, compara a última partida com os encerramentos registrados pelo Android. Quando
 * o próprio serviço se desliga (pausa ou troca de modo), a partida é apagada: não é falha.
 * Usa a hora do sistema, que é a do registro do Android, e só para informar.
 */
class MonitorHealth(
    private val prefs: SharedPreferences,
    /** Horas em que o processo do Veto foi encerrado. Vazio antes do Android 11. */
    private val exits: () -> List<Long>,
    private val wallClock: () -> Long = System::currentTimeMillis,
    private val elapsedClock: () -> Long = SystemClock::elapsedRealtime
) {
    // Na troca de modo, um serviço liga antes de o outro terminar de desligar
    private val active = mutableSetOf<Any>()

    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()

    private val _lastGap = MutableStateFlow(readGap())

    /** Última parada, até o usuário dispensar o aviso. */
    val lastGap: StateFlow<MonitorGap?> = _lastGap.asStateFlow()

    private val _dismissedTips = MutableStateFlow(prefs.getStringSet(KEY_TIPS, null).orEmpty().toSet())

    /** Sugestões que o usuário recusou: não insistir. */
    val dismissedTips: StateFlow<Set<String>> = _dismissedTips.asStateFlow()

    /** Devolve a parada que acabou de terminar, se houve uma. */
    fun onStarted(owner: Any): MonitorGap? {
        val firstInProcess = active.isEmpty()
        active += owner
        _running.value = true
        if (!firstInProcess) return null

        val now = wallClock()
        val gap = findGap(now)
        prefs.edit {
            putLong(KEY_STARTED, now)
            if (gap != null) putLong(KEY_GAP_FROM, gap.from).putLong(KEY_GAP_TO, gap.to)
        }
        if (gap != null) _lastGap.value = gap
        return gap
    }

    fun onStopped(owner: Any) {
        active -= owner
        if (active.isNotEmpty()) return
        _running.value = false
        prefs.edit { remove(KEY_STARTED) }
    }

    fun dismissGap() {
        prefs.edit { remove(KEY_GAP_FROM).remove(KEY_GAP_TO) }
        _lastGap.value = null
    }

    fun dismissTip(tip: String) {
        _dismissedTips.update { it + tip }
        prefs.edit { putStringSet(KEY_TIPS, _dismissedTips.value) }
    }

    private fun findGap(now: Long): MonitorGap? {
        val startedAt = prefs.getLong(KEY_STARTED, 0)
        if (startedAt == 0L) return null
        val exit = exits().filter { it in startedAt..now }.minOrNull() ?: return null
        // Aparelho desligado não conta: ninguém abriu nada
        val from = maxOf(exit, now - elapsedClock())
        return MonitorGap(from, now).takeIf { now - from >= MIN_GAP_MS }
    }

    private fun readGap(): MonitorGap? {
        val from = prefs.getLong(KEY_GAP_FROM, 0)
        return if (from == 0L) null else MonitorGap(from, prefs.getLong(KEY_GAP_TO, from))
    }

    companion object {
        /** Folga para atualização do Veto e para o aparelho terminar de ligar. */
        const val MIN_GAP_MS = 5 * 60_000L

        private const val KEY_STARTED = "started_at"
        private const val KEY_GAP_FROM = "gap_from"
        private const val KEY_GAP_TO = "gap_to"
        private const val KEY_TIPS = "dismissed_tips"

        fun create(context: Context) = MonitorHealth(
            prefs = context.getSharedPreferences("veto_monitor", Context.MODE_PRIVATE),
            exits = {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                    emptyList()
                } else {
                    context.getSystemService(ActivityManager::class.java)
                        .getHistoricalProcessExitReasons(context.packageName, 0, 0)
                        .map { it.timestamp }
                }
            }
        )
    }
}
