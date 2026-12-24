package com.veto.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.veto.app.model.AppInfo
import com.veto.app.model.LockType
import com.veto.app.ui.theme.Theme
import com.veto.app.util.SecurityUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SetupScreenTest : ScreenTest() {
    private val permissions = FakePermissionChecker(accessibilityEnabled = true, overlayGranted = true)

    private fun show(): SetupViewModel {
        val viewModel = SetupViewModel(
            repository, { listOf(AppInfo("com.alpha", "Alpha"), AppInfo("com.beta", "Beta")) }, permissions
        )
        compose.setContent { Theme { SetupScreen(viewModel) } }
        waitText("Bem-vindo ao Veto")
        return viewModel
    }

    private fun next() = text("Avançar").performScrollTo().performClick()

    @Test
    fun setupCompletoComPin() {
        show()
        next()
        next()
        tap("PIN numérico")
        typePin(PIN)
        text("Confirme o PIN").assertIsDisplayed()
        typePin("4321")
        waitText("Os PINs não coincidem")
        typePin(PIN)
        waitText("Copiar código")
        next()
        waitText("Alpha")
        tap("Selecionar todos")
        tap("Alpha")
        tap("Concluir")
        waitFor { repository.setupCompleteFlow.value }

        val config = repository.lockConfigFlow.value
        assertEquals(LockType.PIN, config.lockType)
        assertTrue(SecurityUtils.verifyPin(PIN, config.pinHash, config.pinSalt))
        assertEquals(setOf("com.beta"), repository.blockedAppsFlow.value)
    }

    @Test
    fun setupComPadraoPermiteRefazerODesenho() {
        show()
        next()
        next()
        tap("Padrão de desenho")
        draw(PATTERN.take(3))
        next()
        text("Desenhe seu padrão").assertIsDisplayed() // três pontos não bastam
        draw(PATTERN)
        next()
        text("Desenhe de novo para confirmar").assertIsDisplayed()
        draw(PATTERN.reversed())
        next()
        waitText("Os padrões não coincidem")
        draw(PATTERN)
        next()
        waitText("Copiar código")
    }

    @Test
    fun semPermissoesNaoAvancaEConcederLiberaOBotao() {
        permissions.accessibilityEnabled = false
        val viewModel = show()
        next()
        text("Avançar").performScrollTo().assertIsNotEnabled()
        text("Abrir configurações").performClick()
        assertEquals(1, permissions.accessibilitySettingsOpened)

        permissions.accessibilityEnabled = true
        viewModel.refreshPermissions()
        text("Avançar").performScrollTo().assertIsEnabled()
    }

    @Test
    fun voltarRetornaUmaEtapa() {
        show()
        next()
        next()
        tap("PIN numérico")
        icon("Voltar").performClick()
        text("Como você quer desbloquear?").assertIsDisplayed()
        icon("Voltar").performClick()
        icon("Voltar").performClick()
        text("Bem-vindo ao Veto").assertIsDisplayed()
    }
}
