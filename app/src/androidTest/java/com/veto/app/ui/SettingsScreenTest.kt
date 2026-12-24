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
    private fun show(type: LockType = LockType.PIN) {
        saveLock(type)
        val viewModel = SettingsViewModel(repository, FakePermissionChecker(accessibilityEnabled = true))
        val confirm = PinGateViewModel(repository, clock)
        compose.setContent { Theme { SettingsScreen(viewModel, confirm) {} } }
    }

    private fun open(row: String) = text(row).performScrollTo().performClick()

    @Test
    fun acaoProtegidaSoAbreComACredencialCerta() {
        show()
        open("Tempo de liberação")
        waitText("Veto bloqueado")
        typePin("9999")
        waitText("PIN incorreto. Tentativas restantes: 4")
        assertEquals(0, count("Salvar"))
        tap("Cancelar")
        waitNoText("Veto bloqueado")
        assertEquals("cancelar não abre a ação", 0, count("Salvar"))

        open("Tempo de liberação")
        typePin(PIN)
        waitText("Por quanto tempo o app fica liberado depois do desbloqueio.")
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

    private fun pinValido(pin: String) =
        repository.lockConfigFlow.value.let { SecurityUtils.verifyPin(pin, it.pinHash, it.pinSalt) }
}
