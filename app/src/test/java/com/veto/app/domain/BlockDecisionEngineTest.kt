package com.veto.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * O coração da regra de bloqueio, testado fora do SO: todas as decisões que o
 * AppMonitorService aplica são verificadas aqui — sem emulador, sem mock de
 * Android, tempo e permissões injetados.
 */
class BlockDecisionEngineTest {

    private val base = BlockRequest(
        packageName = "com.jogo.app",
        selfPackage = "com.veto.app",
        blockedApps = setOf("com.jogo.app"),
        unlockWindowUntil = 0L,
        nowMillis = 1_000_000L,
        unlockDurationMinutes = 5,
        accessibilityEnabled = true,
        overlayGranted = true
    )

    private fun decide(request: BlockRequest = base) = BlockDecisionEngine.decide(request)

    // ------------------------------------------------------------------ bloqueia

    @Test
    fun `app bloqueado com permissoes ok bloqueia`() {
        val decision = decide()
        assertTrue(decision is BlockDecision.Block)
        assertEquals("com.jogo.app", (decision as BlockDecision.Block).packageName)
        assertEquals(5, decision.unlockDurationMinutes)
    }

    // ------------------------------------------------------------------ liberações

    @Test
    fun `app nao bloqueado nao bloqueia`() {
        val decision = decide(base.copy(blockedApps = emptySet()))
        assertTrue(decision is BlockDecision.Allow)
        assertEquals(BlockDecision.Allow.Reason.NAO_BLOQUEADO, (decision as BlockDecision.Allow).reason)
    }

    @Test
    fun `pacote vazio ou nulo nao bloqueia`() {
        assertEquals(
            BlockDecision.Allow.Reason.PACOTE_VAZIO,
            (decide(base.copy(packageName = null)) as BlockDecision.Allow).reason
        )
        assertEquals(
            BlockDecision.Allow.Reason.PACOTE_VAZIO,
            (decide(base.copy(packageName = "")) as BlockDecision.Allow).reason
        )
        assertEquals(
            BlockDecision.Allow.Reason.PACOTE_VAZIO,
            (decide(base.copy(packageName = "   ")) as BlockDecision.Allow).reason
        )
    }

    @Test
    fun `proprio app nunca e bloqueado`() {
        val decision = decide(base.copy(packageName = "com.veto.app"))
        assertEquals(BlockDecision.Allow.Reason.PROPRIO_APP, (decision as BlockDecision.Allow).reason)
    }

    @Test
    fun `apps protegidos do sistema nunca sao bloqueados`() {
        for (pkg in listOf(
            "com.android.phone",
            "com.android.settings",
            "android",
            "com.android.systemui",
            "com.android.systemui.something"
        )) {
            val decision = decide(base.copy(packageName = pkg))
            assertEquals(BlockDecision.Allow.Reason.APP_PROTEGIDO, (decision as BlockDecision.Allow).reason)
        }
    }

    @Test
    fun `app dentro da janela de liberacao nao bloqueia`() {
        val decision = decide(
            base.copy(
                blockedApps = setOf("com.jogo.app"),
                unlockWindowUntil = base.nowMillis + 60_000
            )
        )
        assertEquals(
            BlockDecision.Allow.Reason.JANELA_DE_LIBERACAO_ATIVA,
            (decision as BlockDecision.Allow).reason
        )
    }

    @Test
    fun `janela expirada nao libera`() {
        val decision = decide(
            base.copy(
                unlockWindowUntil = base.nowMillis - 1,
                // app precisa estar bloqueado para chegar na checagem da janela
                blockedApps = setOf("com.jogo.app")
            )
        )
        assertTrue(decision is BlockDecision.Block)
    }

    // ------------------------------------------------------- permissões -> pendência

    @Test
    fun `app bloqueado sem overlay sinaliza pendencia`() {
        val decision = decide(base.copy(overlayGranted = false))
        assertTrue(decision is BlockDecision.PendingPermission)
        assertEquals(
            BlockDecision.PendingPermission.Missing.OVERLAY,
            (decision as BlockDecision.PendingPermission).missing
        )
    }

    @Test
    fun `app bloqueado sem acessibilidade sinaliza pendencia`() {
        val decision = decide(base.copy(accessibilityEnabled = false))
        assertEquals(
            BlockDecision.PendingPermission.Missing.ACESSIBILIDADE,
            (decision as BlockDecision.PendingPermission).missing
        )
    }

    @Test
    fun `app bloqueado sem as duas permissoes sinaliza ambas`() {
        val decision = decide(base.copy(accessibilityEnabled = false, overlayGranted = false))
        assertEquals(
            BlockDecision.PendingPermission.Missing.AMBAS,
            (decision as BlockDecision.PendingPermission).missing
        )
    }

    @Test
    fun `pendencia de permissao nao afeta app nao bloqueado`() {
        // A pendência só importa para app bloqueado: um app comum que não está
        // na lista continua liberado mesmo sem permissões.
        val decision = decide(base.copy(blockedApps = emptySet(), overlayGranted = false))
        assertEquals(BlockDecision.Allow.Reason.NAO_BLOQUEADO, (decision as BlockDecision.Allow).reason)
    }

    // ------------------------------------------------------------------- ordem dos checks

    @Test
    fun `proprio app prevalece sobre permissao pendente e lista`() {
        // Mesmo bloqueado por engano e sem permissões, o próprio Veto nunca trava
        val decision = decide(
            base.copy(
                packageName = "com.veto.app",
                blockedApps = setOf("com.veto.app"),
                accessibilityEnabled = false,
                overlayGranted = false
            )
        )
        assertEquals(BlockDecision.Allow.Reason.PROPRIO_APP, (decision as BlockDecision.Allow).reason)
    }

    @Test
    fun `app protegido prevalece sobre lista e permissoes`() {
        val decision = decide(
            base.copy(
                packageName = "com.android.settings",
                blockedApps = setOf("com.android.settings"),
                accessibilityEnabled = false,
                overlayGranted = false
            )
        )
        assertEquals(BlockDecision.Allow.Reason.APP_PROTEGIDO, (decision as BlockDecision.Allow).reason)
    }

    @Test
    fun `pendencia de permissao prevalece sobre janela de liberacao`() {
        // Ordem: permissões são checadas ANTES da janela — sem permissões, a
        // mensagem correta é "pendente", não "liberado".
        val decision = decide(
            base.copy(
                overlayGranted = false,
                unlockWindowUntil = base.nowMillis + 60_000
            )
        )
        assertTrue(decision is BlockDecision.PendingPermission)
    }

    @Test
    fun `discadores e protegidos do aparelho nunca sao bloqueados`() {
        listOf("com.google.android.dialer", "com.samsung.android.dialer", "com.android.dialer", "com.oem.discador")
            .forEach { pkg ->
                val decision = BlockDecisionEngine.decide(
                    BlockRequest(pkg, "com.veto.app", setOf(pkg), 0, 1, 1, true, true, setOf("com.oem.discador"))
                )
                assertEquals(BlockDecision.Allow(BlockDecision.Allow.Reason.APP_PROTEGIDO), decision)
            }
    }

    @Test
    fun `app em uso segue livre com o prazo vencido, mas so se estiver liberado`() {
        fun decide(inUse: Boolean) = BlockDecisionEngine.decide(
            BlockRequest("com.a", "com.veto.app", setOf("com.a"), 5, 10, 0, true, true, inUse = inUse)
        )
        assertEquals(BlockDecision.Allow(BlockDecision.Allow.Reason.EM_USO), decide(true))
        assertEquals(BlockDecision.Block("com.a", 0), decide(false))
    }
}
