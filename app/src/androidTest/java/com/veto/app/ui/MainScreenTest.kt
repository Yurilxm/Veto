package com.veto.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.veto.app.data.FakeSharedPreferences
import com.veto.app.model.AppInfo
import com.veto.app.model.LockType
import com.veto.app.service.MonitorHealth
import com.veto.app.ui.theme.Theme
import org.junit.Assert.assertEquals
import org.junit.Test

class MainScreenTest : ScreenTest() {
    private val permissions = FakePermissionChecker(accessibilityEnabled = true, overlayGranted = true)
    private var settingsOpened = 0
    private val monitor = MonitorHealth(FakeSharedPreferences(), { emptyList() }).apply { onStarted("teste") }
    private var installed: () -> List<AppInfo> = {
        listOf(AppInfo("com.alpha", "Álbum"), AppInfo("com.beta", "Beta"), AppInfo("com.gama", "Gama"))
    }

    private fun show(): MainViewModel {
        saveLock(LockType.PIN) // Beta já bloqueado
        val viewModel = MainViewModel(repository, { installed() }, permissions, monitor)
        compose.setContent { Theme { MainScreen(viewModel) { settingsOpened++ } } }
        return viewModel
    }

    @Test
    fun bloquearELiberarMoveOAppEntreAsAbas() {
        show()
        waitText("Álbum")
        assertEquals("bloqueado não aparece em Livres", 0, count("Beta"))
        tap("Bloqueados")
        waitText("Beta")
        icon("Bloqueado. Toque para liberar").performClick()
        waitText("\"Beta\" liberado")
        assertEquals(emptySet<String>(), repository.blockedAppsFlow.value)
        text("Nenhum app por aqui").assertIsDisplayed()
        tap("Livres")
        waitText("Beta")
    }

    @Test
    fun buscaIgnoraAcentosEPodeSerLimpa() {
        show()
        waitText("Gama")
        text("Buscar app").performTextInput("album")
        waitNoText("Gama")
        text("Álbum").assertIsDisplayed()
        icon("Limpar busca").performClick()
        waitText("Gama")
    }

    @Test
    fun avisoRefleteAsPermissoesELevaAsConfiguracoes() {
        permissions.accessibilityEnabled = false
        permissions.overlayGranted = false
        val viewModel = show()
        text("Proteção pendente").assertIsDisplayed()
        tap("Acessibilidade")
        tap("Sobreposição")
        assertEquals(1, permissions.accessibilitySettingsOpened)
        assertEquals(1, permissions.overlaySettingsOpened)

        permissions.accessibilityEnabled = true
        permissions.overlayGranted = true
        viewModel.refreshPermissions()
        text("Proteção ativa").assertIsDisplayed()
    }

    @Test
    fun falhasAoListarEAoSalvarAparecem() {
        val working = installed
        installed = { throw RuntimeException("Package manager has died") }
        val viewModel = show()
        waitText("Não foi possível carregar os apps.")

        installed = working
        viewModel.refreshApps()
        waitText("Gama")
        prefs.failCommits = true
        tap("Bloqueados")
        waitText("Beta")
        icon("Bloqueado. Toque para liberar").performClick()
        waitText("Não foi possível salvar. Tente de novo.")
        assertEquals(setOf("com.beta"), repository.blockedAppsFlow.value)
    }

    @Test
    fun botaoDeConfiguracoes() {
        show()
        icon("Configurações").performClick()
        assertEquals(1, settingsOpened)
    }
}
