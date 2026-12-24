package com.veto.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.veto.app.model.LockType
import com.veto.app.ui.theme.Theme
import com.veto.app.util.SecurityUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsScreenTest : ScreenTest() {
    private val permissions = FakePermissionChecker(accessibilityEnabled = true)

    private fun show(type: LockType = LockType.PIN) {
        saveLock(type)
        val viewModel = SettingsViewModel(repository, permissions)
        val confirm = PinGateViewModel(repository, clock)
        compose.setContent { Theme { SettingsScreen(viewModel, confirm) {} } }
    }

    private fun open(row: String) = text(row).performScrollTo().performClick()

    @Test
    fun acaoProtegidaSoAbreComACredencialCerta() {
        show()
        open("Pedir de novo")
        waitText("Veto bloqueado")
        typePin("9999")
        waitText("PIN incorreto. Tentativas restantes: 4")
        assertEquals(0, count("15 min"))
        tap("Cancelar")
        waitNoText("Veto bloqueado")
        assertEquals("cancelar não abre a ação", 0, count("15 min"))

        open("Pedir de novo")
        typePin(PIN)
        waitText("15 min")
    }

    @Test
    fun cadaAcaoPedeACredencialDeNovo() {
        show()
        repeat(2) {
            open("Código de recuperação")
            waitText("Veto bloqueado")
            typePin(PIN)
            waitText("Gerar novo código?")
            tap("Cancelar")
            waitNoText("Gerar novo código?")
        }
    }

    @Test
    fun trocarPinExigeConfirmacaoIgual() {
        show()
        open("Tipo de bloqueio")
        typePin(PIN)
        waitText("Novo PIN (4 a 8 números)")
        text("Salvar").assertIsNotEnabled()
        text("Novo PIN (4 a 8 números)").performTextInput("5678")
        text("Confirme o novo PIN").performTextInput("5670")
        waitText("Os PINs não coincidem")
        text("Salvar").assertIsNotEnabled()
        text("Confirme o novo PIN").performTextInput("9") // continua diferente
        text("Salvar").assertIsNotEnabled()
        assertTrue(pinValido(PIN))
    }

    @Test
    fun trocarPinValeNaHora() {
        show()
        open("Tipo de bloqueio")
        typePin(PIN)
        waitText("Novo PIN (4 a 8 números)")
        text("Novo PIN (4 a 8 números)").performTextInput("56.7-8")
        text("Confirme o novo PIN").performTextInput("5678")
        text("Salvar").assertIsEnabled().performClick()
        waitFor { pinValido("5678") }
        assertFalse(pinValido(PIN))
    }

    @Test
    fun codigoNovoSubstituiOAntigo() {
        show()
        val before = repository.lockConfigFlow.value.recoveryCodeHash
        open("Código de recuperação")
        typePin(PIN)
        waitText("Gerar novo código?")
        tap("Gerar")
        waitText("Já anotei")
        assertNotEquals(before, repository.lockConfigFlow.value.recoveryCodeHash)
        tap("Já anotei")
        waitNoText("Já anotei")
    }

    @Test
    fun resetPedeConfirmacaoEApagaTudo() {
        show()
        open("Apagar tudo e recomeçar")
        typePin(PIN)
        waitText("Apagar tudo")
        assertTrue("nada é apagado antes de confirmar", repository.setupCompleteFlow.value)
        tap("Apagar tudo")
        waitFor { !repository.setupCompleteFlow.value }
        assertTrue(repository.blockedAppsFlow.value.isEmpty())
    }

    @Test
    fun semTravaNaoPedeCredencialENemMostraCodigo() {
        show(LockType.NONE)
        assertEquals(0, count("Código de recuperação"))
        open("Tipo de bloqueio")
        text("Sem PIN ou padrão, qualquer pessoa abre o Veto e os apps bloqueados.").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun escolherDuracaoMostraEGuardaAOpcao() {
        show(LockType.NONE)
        text("Ao sair do app").assertIsDisplayed()
        open("Pedir de novo")
        listOf("5 min", "15 min", "30 min", "1 h", "5 h", "6 h").forEach { text(it).assertExists() }
        text("12 h").performScrollTo().performClick()
        waitFor { repository.lockConfigFlow.value.unlockDurationMinutes == 720 }
        waitText("12 h")
        assertEquals("diálogo fechou", 0, count("5 min"))
    }

    @Test
    fun pausarParaOBancoPedeCredencialESomeDepois() {
        show()
        open("Pausar o Veto")
        waitText("Veto bloqueado")
        typePin(PIN)
        waitText("Pausar o Veto?")
        assertTrue("nada muda antes de confirmar", permissions.accessibilityEnabled)
        tap("Pausar")
        waitNoText("Pausar o Veto")
        assertFalse(permissions.accessibilityEnabled)
    }

    @Test
    fun bloquearSemAcessibilidadePedeCredencialEAvisaQueEstaLigado() {
        permissions.usageAccessGranted = true
        show()
        assertEquals("pausar não pararia o bloqueio", 0, count("Pausar o Veto"))
        open("Bloquear sem Acessibilidade")
        waitText("Veto bloqueado")
        typePin(PIN)
        waitText("Bloquear sem Acessibilidade?")
        assertTrue(permissions.accessibilityEnabled)
        tap("Continuar")
        waitNoText("Bloquear sem Acessibilidade")
        assertFalse(permissions.accessibilityEnabled)
    }

    private fun pinValido(pin: String) =
        repository.lockConfigFlow.value.let { SecurityUtils.verifyPin(pin, it.pinHash, it.pinSalt) }
}
