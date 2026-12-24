package com.veto.app.domain

import android.content.Context
import com.veto.app.data.FakeSharedPreferences
import com.veto.app.data.VetoRepository
import com.veto.app.model.LockConfig
import com.veto.app.model.LockType
import com.veto.app.util.TimeSource
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.mockito.Mockito.mock

/** O relógio do monitor acompanha o tempo virtual do teste. */
@OptIn(ExperimentalCoroutinesApi::class)
class BlockMonitorTest {

    private class FakeEnvironment : BlockEnvironment {
        override val selfPackage = "com.veto.app"
        var overlay = true
        val shown = mutableListOf<String>()
        override fun isOverlayGranted() = overlay
        override fun protectedPackages() = setOf("com.launcher", "com.teclado")
        override fun isTransientWindow(packageName: String) = packageName in setOf("com.teclado", "com.android.systemui")
        override fun showLockScreen(packageName: String) { shown += packageName }
    }

    private val env = FakeEnvironment()
    private lateinit var repository: VetoRepository
    private lateinit var monitor: BlockMonitor

    private fun monitorTest(block: suspend TestScope.() -> Unit) = runTest {
        val clock = object : TimeSource { override fun currentTimeMillis() = 1_000_000 + currentTime }
        repository = VetoRepository(
            mock(Context::class.java), FakeSharedPreferences(), clock, UnconfinedTestDispatcher(testScheduler)
        )
        repository.completeSetup(LockConfig(LockType.PIN), setOf("com.bloqueado", "com.outro"))
        monitor = BlockMonitor(repository, clock, env, backgroundScope, MAIN_SCREEN)
        monitor.start()
        runCurrent()
        block()
    }

    private suspend fun TestScope.unlock(packageName: String, millis: Long) {
        repository.setUnlockWindow(packageName, 1_000_000 + currentTime + millis)
        runCurrent()
    }

    private fun open(packageName: String, className: String? = null) = monitor.onWindowChanged(packageName, className)

    @Test
    fun `abrir app bloqueado mostra a tela`() = monitorTest {
        open("com.livre")
        assertEquals(emptyList<String>(), env.shown)
        open("com.bloqueado")
        assertEquals(listOf("com.bloqueado"), env.shown)
    }

    @Test
    fun `reabrir rapido nao burla o bloqueio`() = monitorTest {
        open("com.bloqueado")
        open("com.veto.app", LOCK_SCREEN)
        open("com.launcher")
        advanceTimeBy(300)
        open("com.bloqueado")
        assertEquals(2, env.shown.size)
    }

    @Test
    fun `app liberado nao bloqueia ate o prazo e bloqueia ao vencer aberto`() = monitorTest {
        open("com.bloqueado")
        unlock("com.bloqueado", 60_000)
        env.shown.clear()

        advanceTimeBy(59_000); runCurrent()
        assertEquals(emptyList<String>(), env.shown)
        advanceTimeBy(1_001); runCurrent()
        assertEquals(listOf("com.bloqueado"), env.shown)
    }

    @Test
    fun `prazo vencido com outro app aberto nao mostra nada`() = monitorTest {
        open("com.bloqueado")
        unlock("com.bloqueado", 60_000)
        open("com.livre")
        env.shown.clear()
        advanceTimeBy(120_000); runCurrent()
        assertEquals(emptyList<String>(), env.shown)

        open("com.bloqueado")
        assertEquals(listOf("com.bloqueado"), env.shown)
    }

    @Test
    fun `teclado e barra do sistema nao contam como troca de app`() = monitorTest {
        open("com.bloqueado")
        unlock("com.bloqueado", 60_000)
        env.shown.clear()
        open("com.teclado")
        open("com.android.systemui")
        advanceTimeBy(60_001); runCurrent()
        assertEquals(listOf("com.bloqueado"), env.shown)
    }

    @Test
    fun `janelas da tela de bloqueio nao encobrem o app em uso`() = monitorTest {
        open("com.bloqueado")
        open("com.veto.app", LOCK_SCREEN)
        open("com.veto.app", "android.widget.FrameLayout")
        unlock("com.bloqueado", 60_000)
        env.shown.clear()
        advanceTimeBy(60_001); runCurrent()
        assertEquals(listOf("com.bloqueado"), env.shown)
    }

    @Test
    fun `com o Veto aberto o prazo vencido nao mostra nada`() = monitorTest {
        open("com.bloqueado")
        unlock("com.bloqueado", 60_000)
        open("com.veto.app", MAIN_SCREEN)
        env.shown.clear()
        advanceTimeBy(60_001); runCurrent()
        assertEquals(emptyList<String>(), env.shown)
    }

    @Test
    fun `liberar um app nao libera outro`() = monitorTest {
        unlock("com.bloqueado", 60_000)
        open("com.outro")
        assertEquals(listOf("com.outro"), env.shown)
    }

    @Test
    fun `sem overlay nao tenta abrir e volta a bloquear quando concedido`() = monitorTest {
        env.overlay = false
        open("com.bloqueado")
        assertEquals(emptyList<String>(), env.shown)
        env.overlay = true
        monitor.recheck()
        assertEquals(listOf("com.bloqueado"), env.shown)
    }

    @Test
    fun `eventos sem pacote sao ignorados`() = monitorTest {
        monitor.onWindowChanged(null, null)
        monitor.onWindowChanged("", null)
        monitor.recheck()
        assertEquals(emptyList<String>(), env.shown)
    }

    private companion object {
        const val LOCK_SCREEN = "com.veto.app.ui.LockOverlayActivity"
        const val MAIN_SCREEN = "com.veto.app.ui.MainActivity"
    }
}
