package com.veto.app.domain

/**
 * Motor de decisão de bloqueio — Kotlin puro, sem nenhuma dependência do
 * Android. Toda a regra "bloqueia ou não bloqueia" do Veto vive aqui e é
 * testada em JVM; o AppMonitorService apenas coleta os fatos (pacote em
 * primeiro plano, set bloqueado, permissões, janela de liberação) e aplica
 * a decisão.
 */
sealed interface BlockDecision {

    /** Bloquear: disparar a tela de bloqueio para [packageName]. */
    data class Block(
        val packageName: String,
        val unlockDurationMinutes: Int
    ) : BlockDecision

    /**
     * Não bloquear — com o MOTIVO explícito (nada de falha silenciosa;
     * o motivo também alimenta logs e o status da UI).
     */
    data class Allow(val reason: Reason) : BlockDecision {
        enum class Reason {
            PACOTE_VAZIO,
            PROPRIO_APP,
            APP_PROTEGIDO,
            NAO_BLOQUEADO,
            /** Já liberado e ainda aberto: não interrompe, mesmo com o prazo vencido. */
            EM_USO,
            JANELA_DE_LIBERACAO_ATIVA
        }
    }

    /**
     * O app ESTÁ bloqueado, mas o bloqueio não pode ser aplicado porque
     * falta uma permissão essencial do sistema — o Veto não mente para o
     * usuário dizendo que "está protegido": sinaliza pendência.
     */
    data class PendingPermission(val missing: Missing) : BlockDecision {
        enum class Missing { ACESSIBILIDADE, OVERLAY, AMBAS }
    }

    companion object {
        /** Apps de sistema que NUNCA devem ser bloqueados (brick-proof). */
        val APPS_PROTEGIDOS: Set<String> = setOf(
            "android",
            "com.android.settings",
            // Telefone e emergência. O discador padrão do aparelho entra também
            // por BlockRequest.protectedApps; estes cobrem os mais comuns.
            "com.android.phone",
            "com.android.server.telecom",
            "com.android.incallui",
            "com.android.dialer",
            "com.google.android.dialer",
            "com.samsung.android.dialer",
            "com.samsung.android.incallui",
            "com.android.emergency"
        )
        const val PREFIXO_PROTEGIDO = "com.android.systemui"
    }
}

/** Fatos que o serviço coleta e entrega ao motor de decisão. */
data class BlockRequest(
    /** Pacote em primeiro plano (pode vir null de eventos de acessibilidade). */
    val packageName: String?,
    /** Pacote do próprio Veto (nunca se bloqueia). */
    val selfPackage: String,
    /** Set persistido de apps bloqueados (fonte da verdade: repositório). */
    val blockedApps: Set<String>,
    /** Até quando o app está liberado (epoch millis; 0 = sem janela). */
    val unlockWindowUntil: Long,
    /** Relógio atual em epoch millis (injetado — testável). */
    val nowMillis: Long,
    /** Duração da liberação pós-desbloqueio, lida do LockConfig. */
    val unlockDurationMinutes: Int,
    /** Serviço de acessibilidade ativo? Sem ele não há detecção de FG. */
    val accessibilityEnabled: Boolean,
    /** Permissão de overlay concedida? Sem ela o Android 10+ bloqueia o BAL. */
    val overlayGranted: Boolean,
    /** Pacotes protegidos deste aparelho, além de [BlockDecision.APPS_PROTEGIDOS]. */
    val protectedApps: Set<String> = emptySet(),
    /** O usuário já liberou este app e não saiu dele desde então? */
    val inUse: Boolean = false
)

object BlockDecisionEngine {

    /**
     * Ordem dos checks (deliberada):
     * 1. Sanidade do pacote (vazio/própio/protegido) — sem custo de IO.
     * 2. Está na lista de bloqueados? (se não, libera imediatamente)
     * 3. Permissões essenciais — pendência SÓ importa para app bloqueado.
     * 4. Já liberado: app em uso ou dentro da janela de liberação.
     * 5. Bloqueia.
     */
    fun decide(request: BlockRequest): BlockDecision {
        val pkg = request.packageName
        if (pkg.isNullOrBlank()) {
            return BlockDecision.Allow(BlockDecision.Allow.Reason.PACOTE_VAZIO)
        }
        if (pkg == request.selfPackage) {
            return BlockDecision.Allow(BlockDecision.Allow.Reason.PROPRIO_APP)
        }
        if (pkg in BlockDecision.APPS_PROTEGIDOS ||
            pkg in request.protectedApps ||
            pkg.startsWith(BlockDecision.PREFIXO_PROTEGIDO)
        ) {
            return BlockDecision.Allow(BlockDecision.Allow.Reason.APP_PROTEGIDO)
        }
        if (pkg !in request.blockedApps) {
            return BlockDecision.Allow(BlockDecision.Allow.Reason.NAO_BLOQUEADO)
        }

        // App bloqueado: sem as permissões o bloqueio NÃO é garantido —
        // sinaliza pendência em vez de fingir proteção.
        val missingAccessibility = !request.accessibilityEnabled
        val missingOverlay = !request.overlayGranted
        val pending = when {
            missingAccessibility && missingOverlay -> BlockDecision.PendingPermission.Missing.AMBAS
            missingAccessibility -> BlockDecision.PendingPermission.Missing.ACESSIBILIDADE
            missingOverlay -> BlockDecision.PendingPermission.Missing.OVERLAY
            else -> null
        }
        if (pending != null) {
            return BlockDecision.PendingPermission(pending)
        }

        if (request.inUse) {
            return BlockDecision.Allow(BlockDecision.Allow.Reason.EM_USO)
        }
        if (request.nowMillis < request.unlockWindowUntil) {
            return BlockDecision.Allow(BlockDecision.Allow.Reason.JANELA_DE_LIBERACAO_ATIVA)
        }

        return BlockDecision.Block(pkg, request.unlockDurationMinutes)
    }
}
