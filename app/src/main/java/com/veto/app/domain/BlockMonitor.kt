package com.veto.app.domain

import com.veto.app.data.VetoRepository
import com.veto.app.util.TimeSource

/** O que o monitor precisa saber do sistema (falso nos testes JVM). */
interface BlockEnvironment {
    val selfPackage: String

    fun isOverlayGranted(): Boolean

    /** Pacotes que nunca podem ser bloqueados neste aparelho (discador, launcher, teclado...). */
    fun protectedPackages(): Set<String>

    /** Janelas que aparecem por cima sem trocar o app em uso (teclado, barra do sistema). */
    fun isTransientWindow(packageName: String): Boolean

    /** A janela é uma tela de app, e não um aviso, bolha ou diálogo por cima do app em uso? */
    fun isAppScreen(packageName: String, className: String?): Boolean

    fun showLockScreen(packageName: String)
}

/**
 * Acompanha o app em primeiro plano e decide quando mostrar a tela de bloqueio.
 * Todas as chamadas devem vir da mesma thread (a principal, no serviço).
 *
 * Um app liberado fica livre enquanto estiver em uso, sem limite de tempo. Ao sair
 * (outro app, tela inicial, Recentes ou tela apagada), a volta exige a credencial,
 * a não ser que haja uma janela de liberação ainda válida.
 *
 * Toda abertura é reavaliada, sem intervalo mínimo entre bloqueios: um
 * debounce por tempo permitia burlar o bloqueio reabrindo o app rapidamente.
 * Repetir o bloqueio é inofensivo, porque a tela é singleTask.
 */
class BlockMonitor(
    private val repository: VetoRepository,
    private val timeSource: TimeSource,
    private val environment: BlockEnvironment,
    /** Única tela do Veto que conta como "abriu o Veto". */
    private val mainScreenClass: String,
    private val onDecision: (packageName: String, decision: BlockDecision) -> Unit = { _, _ -> }
) {
    private var foreground: String? = null

    fun onWindowChanged(packageName: String?, className: String?) {
        if (packageName.isNullOrBlank() || environment.isTransientWindow(packageName)) return
        // A tela de bloqueio cobre o app, mas ele continua sendo o app em uso. Ela
        // também emite eventos com classes genéricas, por isso o teste é pela principal.
        if (packageName == environment.selfPackage && className != mainScreenClass) return

        val inUse = repository.appInUse.value
        if (inUse != null && packageName != inUse) {
            if (isJustOnTop(packageName, className)) return
            repository.setAppInUse(null)
        }
        foreground = packageName
        evaluate(packageName)
    }

    /** Bolhas e avisos de outros apps não são saída: o usuário nem trocou de tela. */
    private fun isJustOnTop(packageName: String, className: String?): Boolean =
        packageName != environment.selfPackage &&
            packageName !in repository.blockedAppsFlow.value &&
            !environment.isAppScreen(packageName, className)

    /** Apagar a tela conta como sair. Já deixa o bloqueio pronto para quando ela acender. */
    fun onScreenOff() {
        repository.setAppInUse(null)
        foreground?.let { evaluate(it, startUse = false) }
    }

    fun recheck() {
        foreground?.let { evaluate(it) }
    }

    private fun evaluate(packageName: String, startUse: Boolean = true) {
        val decision = BlockDecisionEngine.decide(
            BlockRequest(
                packageName = packageName,
                selfPackage = environment.selfPackage,
                blockedApps = repository.blockedAppsFlow.value,
                unlockWindowUntil = repository.getUnlockWindow(packageName),
                nowMillis = timeSource.currentTimeMillis(),
                unlockDurationMinutes = repository.lockConfigFlow.value.unlockDurationMinutes,
                // Se há evento, a detecção está ligada (acessibilidade ou acesso ao uso)
                accessibilityEnabled = true,
                overlayGranted = environment.isOverlayGranted(),
                protectedApps = environment.protectedPackages(),
                inUse = repository.appInUse.value == packageName
            )
        )
        onDecision(packageName, decision)
        when (decision) {
            is BlockDecision.Block -> environment.showLockScreen(packageName)
            is BlockDecision.Allow ->
                // Entrou dentro do prazo: pode ficar mesmo que ele vença durante o uso
                if (startUse && decision.reason == BlockDecision.Allow.Reason.JANELA_DE_LIBERACAO_ATIVA) {
                    repository.setAppInUse(packageName)
                }
            // Sem overlay o Android 10+ descarta a abertura em silêncio: não adianta tentar
            is BlockDecision.PendingPermission -> Unit
        }
    }
}
