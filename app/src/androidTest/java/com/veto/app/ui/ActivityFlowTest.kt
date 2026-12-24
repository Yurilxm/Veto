package com.veto.app.ui

import android.content.Intent
import android.os.Build
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.veto.app.VetoApplication
import com.veto.app.model.LockConfig
import com.veto.app.model.LockType
import com.veto.app.util.SecurityUtils
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** Activities reais, com os dados reais do app. Por isso só roda em emulador. */
@OptIn(ExperimentalTestApi::class)
class ActivityFlowTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val app = ApplicationProvider.getApplicationContext<VetoApplication>()
    private val isEmulator = Build.HARDWARE in setOf("ranchu", "goldfish")

    @Before
    fun setup() {
        assumeTrue("apagaria os dados de um aparelho de verdade", isEmulator)
        val (hash, salt) = SecurityUtils.hashPin("1234")
        runBlocking {
            app.repository.clearAllData()
            app.repository.completeSetup(LockConfig(LockType.PIN, hash, salt), setOf(TARGET))
        }
    }

    @After
    fun cleanup() {
        if (isEmulator) runBlocking { app.repository.clearAllData() }
    }

    private fun waitText(text: String) = compose.waitUntilAtLeastOneExists(hasText(text), 10_000)

    private fun typePin() {
        "1234".forEach { compose.onNodeWithText(it.toString()).performClick() }
        compose.onNodeWithContentDescription("Confirmar").performClick()
    }

    @Test
    fun telaDeBloqueioSobreviveAoGiroEFechaComOPin() {
        val intent = LockOverlayActivity.intent(app, TARGET)
        ActivityScenario.launch<LockOverlayActivity>(intent).use { scenario ->
            waitText("App bloqueado")
            "12".forEach { compose.onNodeWithText(it.toString()).performClick() }
            scenario.recreate()
            compose.onNodeWithContentDescription("2 dígitos digitados").assertExists()
            "34".forEach { compose.onNodeWithText(it.toString()).performClick() }
            compose.onNodeWithContentDescription("Confirmar").performClick()
            compose.waitUntil(10_000) { scenario.state == Lifecycle.State.DESTROYED }
        }
        assertTrue(app.repository.getUnlockWindow(TARGET) > app.clock.currentTimeMillis())
    }

    @Test
    fun vetoMantemATelaAoGirarETravaAoSair() {
        ActivityScenario.launch<MainActivity>(Intent(app, MainActivity::class.java)).use { scenario ->
            waitText("Veto bloqueado")
            typePin()
            waitText("Livres")
            compose.onNodeWithContentDescription("Configurações").performClick()
            waitText("Tipo de bloqueio")

            scenario.recreate()
            waitText("Tipo de bloqueio")

            scenario.moveToState(Lifecycle.State.CREATED) // saiu do app
            scenario.moveToState(Lifecycle.State.RESUMED)
            waitText("Veto bloqueado")
            assertEquals(0, compose.onAllNodes(hasText("Tipo de bloqueio")).fetchSemanticsNodes().size)
            typePin()
            waitText("Tipo de bloqueio")
        }
    }

    @Test
    fun resetComOVetoAbertoVoltaAoSetup() {
        ActivityScenario.launch<MainActivity>(Intent(app, MainActivity::class.java)).use {
            waitText("Veto bloqueado")
            typePin()
            waitText("Livres")
            runBlocking { app.repository.clearAllData() }
            waitText("Bem-vindo ao Veto")
        }
    }

    private companion object {
        const val TARGET = "com.exemplo.bloqueado"
    }
}
