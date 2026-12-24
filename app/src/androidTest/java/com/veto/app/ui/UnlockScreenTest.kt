package com.veto.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.veto.app.model.LockType
import com.veto.app.ui.theme.Theme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UnlockScreenTest : ScreenTest() {
    private var dismissed = 0
    private var cancelled = 0

    private fun showLockScreen() {
        val viewModel = LockOverlayViewModel(repository, "com.beta", clock)
        compose.setContent { Theme { LockOverlayScreen(viewModel) { dismissed++ } } }
    }

    @Test
    fun pinCertoFechaATelaELiberaOApp() {
        saveLock(LockType.PIN) { it.copy(unlockDurationMinutes = 5) }
        showLockScreen()
        text("Desbloqueie para usar por 5 min").assertIsDisplayed()
        typePin(PIN)
        waitFor { dismissed == 1 }
        assertEquals(clock.currentTimeMillis() + 300_000, repository.getUnlockWindow("com.beta"))
    }

    @Test
    fun pinErradoLimpaOsPontosEMostraTentativas() {
        saveLock(LockType.PIN)
        showLockScreen()
        typePin("9999")
        waitText("PIN incorreto. Tentativas restantes: 4")
        icon("0 dígitos digitados").assertIsDisplayed()
        assertEquals(0, dismissed)
    }

    @Test
    fun confirmarSoHabilitaComQuatroDigitosEOTecladoParaEmOito() {
        saveLock(LockType.PIN)
        showLockScreen()
        icon("Apagar").assertIsNotEnabled()
        typePin("123", confirm = false)
        icon("Confirmar").assertIsNotEnabled()
        tap("4")
        icon("Confirmar").assertIsEnabled()
        typePin("567890", confirm = false)
        icon("8 dígitos digitados").assertIsDisplayed()
        icon("Apagar").performClick()
        icon("7 dígitos digitados").assertIsDisplayed()
    }

    @Test
    fun duranteAEsperaOTecladoSome() {
        saveLock(LockType.PIN) { it.copy(failedAttempts = 6, lockoutUntil = clock.currentTimeMillis() + 60_000) }
        showLockScreen()
        text("Muitas tentativas. Tente de novo em 01:00").assertIsDisplayed()
        assertEquals(0, count("1"))
        assertEquals("o código de recuperação também espera", 0, count("Usar código de recuperação"))
    }

    @Test
    fun quintoErroIniciaAEspera() {
        saveLock(LockType.PIN) { it.copy(failedAttempts = 4) }
        showLockScreen()
        typePin("0000")
        waitText("Muitas tentativas. Tente de novo em 00:30")
    }

    @Test
    fun padraoErradoEDepoisCerto() {
        saveLock(LockType.PATTERN)
        showLockScreen()
        text("Desbloquear").assertIsNotEnabled()
        draw(PATTERN.reversed())
        icon("Padrão com 4 pontos ligados").assertIsDisplayed()
        tap("Desbloquear")
        waitIcon("Padrão com 0 pontos ligados")
        assertEquals(0, dismissed)

        draw(PATTERN)
        tap("Desbloquear")
        waitFor { dismissed == 1 }
    }

    @Test
    fun codigoDeRecuperacaoLiberaECancelarVoltaAoTeclado() {
        saveLock(LockType.PIN)
        showLockScreen()
        tap("Usar código de recuperação")
        text("Confirmar").assertIsNotEnabled()
        tap("Cancelar")
        text("1").assertIsDisplayed()

        tap("Usar código de recuperação")
        text("Digite o código de recuperação").performTextInput("abcd 2345")
        tap("Confirmar")
        waitFor { dismissed == 1 }
    }

    @Test
    fun semTravaBastaContinuar() {
        saveLock(LockType.NONE)
        showLockScreen()
        text("Nenhum PIN ou padrão configurado.").assertIsDisplayed()
        tap("Continuar")
        waitFor { dismissed == 1 }
    }

    @Test
    fun travaDoVetoAbreEPodeSerCancelada() {
        saveLock(LockType.PIN)
        val viewModel = PinGateViewModel(repository, clock)
        compose.setContent { Theme { PinGateScreen(viewModel, onCancel = { cancelled++ }) } }
        tap("Cancelar")
        assertEquals(1, cancelled)
        assertFalse(viewModel.unlocked.value)
        typePin(PIN)
        waitFor { viewModel.unlocked.value }
        assertTrue("abrir o Veto não libera apps", repository.unlockWindowsFlow.value.isEmpty())
    }
}
