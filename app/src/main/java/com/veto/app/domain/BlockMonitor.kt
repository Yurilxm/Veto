package com.veto.app.domain

import com.veto.app.data.VetoRepository
import com.veto.app.util.TimeSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** O que o monitor precisa saber do sistema (falso nos testes JVM). */
interface BlockEnvironment {
    val selfPackage: String

    fun isOverlayGranted(): Boolean

    /** Pacotes que nunca podem ser bloqueados neste aparelho (discador, launcher, teclado...). */
    fun protectedPackages(): Set<String>

    /** Janelas que aparecem por cima sem trocar o app em uso (teclado, barra do sistema). */
    fun isTransientWindow(packageName: String): Boolean

    fun showLockScreen(packageName: String)
}

/**
 * Acompanha o app em primeiro plano e decide quando mostrar a tela de bloqueio.
 * Todas as chamadas devem vir da mesma thread (a principal, no serviço).
 *
 * Toda abertura é reavaliada, sem intervalo mínimo entre bloqueios: um
 * debounce por tempo permitia burlar o bloqueio reabrindo o app rapidamente.
 * Repetir o bloqueio é inofensivo, porque a tela é singleTask.
 */
class BlockMonitor(
    private val repository: VetoRepository,
    private val timeSource: TimeSource,
    private val environment: BlockEnvironment,
    private val scope: CoroutineScope,
    /** Única tela do Veto que conta como "abriu o Veto". */
    private val mainScreenClass: String,
    private val onDecision: (packageName: String, decision: BlockDecision) -> Unit = { _, _ -> }
) {
    private var foreground: String? = null
    private var expiryJob: Job? = null

    /** Reavalia o app em uso sempre que uma liberação muda. */
    fun start() {
        scope.launch { repository.unlockWindowsFlow.collect { recheck() } }
    }

    fun onWindowChanged(packageName: String?, className: String?) {
        if (packageName.isNullOrBlank() || environment.isTransientWindow(packageName)) return
        // A tela de bloqueio cobre o app, mas ele continua sendo o app em uso. Ela
        // também emite eventos com classes genéricas, por isso o teste é pela principal.
        if (packageName == environment.selfPackage && className != mainScreenClass) return
        foreground = packageName
        evaluate(packageName)
    }

    fun recheck() {
        foreground?.let(::evaluate)
    }

    private fun evaluate(packageName: String) {
        expiryJob?.cancel()
        val now = timeSource.currentTimeMillis()
        val until = repository.getUnlockWindow(packageName)
        val decision = BlockDecisionEngine.decide(
            BlockRequest(
                packageName = packageName,
                selfPackage = environment.selfPackage,
                blockedApps = repository.blockedAppsFlow.value,
                unlockWindowUntil = until,
                nowMillis = now,
                unlockDurationMinutes = repository.lockConfigFlow.value.unlockDurationMinutes,
                // Quem entrega os eventos é o próprio serviço de acessibilidade
                accessibilityEnabled = true,
                overlayGranted = environment.isOverlayGranted(),
                protectedApps = environment.protectedPackages()
            )
        )
        onDecision(packageName, decision)
        when (decision) {
            is BlockDecision.Block -> environment.showLockScreen(packageName)
            is BlockDecision.Allow ->
                if (decision.reason == BlockDecision.Allow.Reason.JANELA_DE_LIBERACAO_ATIVA) {
                    // Volta a pedir o PIN quando o prazo acaba com o app ainda aberto
                    expiryJob = scope.launch {
                        delay(until - now)
                        recheck()
                    }
                }
            // Sem overlay o Android 10+ descarta a abertura em silêncio: não adianta tentar
            is BlockDecision.PendingPermission -> Unit
        }
    }
}
