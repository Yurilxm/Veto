package com.veto.app.ui

import android.content.Context
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import com.veto.app.data.FakeSharedPreferences
import com.veto.app.data.VetoRepository
import com.veto.app.model.LockConfig
import com.veto.app.model.LockType
import com.veto.app.model.PatternPoint
import com.veto.app.util.SecurityUtils
import kotlinx.coroutines.runBlocking
import org.junit.Rule

/** Base dos testes de tela: telas reais, com repositório real sobre preferências em memória. */
@OptIn(ExperimentalTestApi::class)
abstract class ScreenTest {
    @get:Rule
    val compose: ComposeContentTestRule = createComposeRule()

    protected val clock = TestTimeSource(1_000_000L)
    protected val prefs = FakeSharedPreferences()
    protected val repository =
        VetoRepository(ApplicationProvider.getApplicationContext<Context>(), prefs, clock)

    protected fun saveLock(type: LockType, edit: (LockConfig) -> LockConfig = { it }) {
        val (pinHash, pinSalt) = SecurityUtils.hashPin(PIN)
        val (patternHash, patternSalt) = SecurityUtils.hashPattern(PATTERN)
        val (codeHash, codeSalt) = SecurityUtils.hashRecoveryCode(RECOVERY_CODE)
        val config = LockConfig(type, pinHash, pinSalt, patternHash, patternSalt, codeHash, codeSalt)
        runBlocking { repository.completeSetup(edit(config), setOf("com.beta")) }
    }

    protected fun text(text: String) = compose.onNodeWithText(text)
    protected fun icon(description: String) = compose.onNodeWithContentDescription(description)
    protected fun tap(text: String) = text(text).performClick()

    /** As verificações de PIN rodam fora da thread principal: espera o resultado aparecer. */
    protected fun waitText(text: String) = compose.waitUntilAtLeastOneExists(hasText(text), TIMEOUT)
    protected fun waitIcon(text: String) = compose.waitUntilAtLeastOneExists(hasContentDescription(text), TIMEOUT)
    protected fun waitNoText(text: String) = compose.waitUntilDoesNotExist(hasText(text), TIMEOUT)
    protected fun waitFor(condition: () -> Boolean) = compose.waitUntil(TIMEOUT, condition)
    protected fun count(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().size

    protected fun typePin(pin: String, confirm: Boolean = true) {
        pin.forEach { tap(it.toString()) }
        if (confirm) icon("Confirmar").performClick()
    }

    protected fun draw(points: List<PatternPoint>) {
        compose.onNode(hasContentDescription("Padrão com", substring = true)).performTouchInput {
            fun at(p: PatternPoint) = Offset((p.x + 0.5f) * width / 3, (p.y + 0.5f) * height / 3)
            down(at(points.first()))
            points.drop(1).forEach { moveTo(at(it)) }
            up()
        }
    }

    protected companion object {
        const val TIMEOUT = 10_000L
        const val PIN = "1234"
        const val RECOVERY_CODE = "ABCD2345"
        val PATTERN = listOf(PatternPoint(0, 0), PatternPoint(1, 0), PatternPoint(2, 0), PatternPoint(2, 1))
    }
}
