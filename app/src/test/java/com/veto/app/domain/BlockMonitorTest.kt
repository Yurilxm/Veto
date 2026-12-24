package com.veto.app.domain

import android.content.Context
import com.veto.app.data.FakeSharedPreferences
import com.veto.app.data.VetoRepository
import com.veto.app.model.LockConfig
import com.veto.app.model.LockType
import com.veto.app.model.UnlockDuration
import com.veto.app.util.TimeSource
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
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
        override fun isAppScreen(packageName: String, className: String?) =
            packageName == "com.launcher" || className?.startsWith(packageName) == true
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
        monitor = BlockMonitor(repository, clock, env, MAIN_SCREEN)
        block()
    }

    /** O usuário abre o app, passa pela tela de bloqueio e volta para ele. */
    private suspend fun unlock(packageName: String, minutes: Int = UnlockDuration.ON_EXIT) {
        open(packageName)
        repository.unlockApp(packageName, minutes)
        env.shown.clear()
        open(packageName)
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

    // ------------------------------------------------------------- uso sem limite de tempo

    @Test
    fun `app liberado fica livre enquanto estiver em uso`() = monitorTest {
        unlock("com.bloqueado")
        advanceTimeBy(24 * 60 * MINUTE)
        open("com.bloqueado", "com.bloqueado.OutraTela")
        monitor.recheck()
        assertEquals(emptyList<String>(), env.shown)
    }

    @Test
    fun `sair do app volta a exigir a credencial`() = monitorTest {
        listOf("com.launcher", "com.livre", "com.android.settings").forEach { destino ->
            unlock("com.bloqueado")
            open(destino, "$destino.Tela")
            assertEquals(emptyList<String>(), env.shown)
            open("com.bloqueado")
            assertEquals(destino, listOf("com.bloqueado"), env.shown)
        }
    }

    @Test
    fun `abrir o Veto tambem conta como sair`() = monitorTest {
        unlock("com.bloqueado")
        open("com.veto.app", MAIN_SCREEN)
        open("com.bloqueado")
        assertEquals(listOf("com.bloqueado"), env.shown)
    }

    @Test
    fun `apagar a tela conta como sair`() = monitorTest {
        unlock("com.bloqueado")
        monitor.onScreenOff()
        assertEquals("já bloqueado quando a tela acender", listOf("com.bloqueado"), env.shown)
    }

    @Test
    fun `apagar a tela com app livre aberto nao mostra nada`() = monitorTest {
        unlock("com.bloqueado")
        open("com.livre", "com.livre.Tela")
        monitor.onScreenOff()
        monitor.recheck()
        assertEquals(emptyList<String>(), env.shown)
    }

    @Test
    fun `teclado, barra do sistema e bolhas nao contam como sair`() = monitorTest {
        unlock("com.bloqueado")
        open("com.teclado")
        open("com.android.systemui")
        open("com.livre", "android.widget.FrameLayout") // bolha de outro app
        open("com.livre", null)
        open("com.bloqueado", "com.bloqueado.OutraTela")
        assertEquals(emptyList<String>(), env.shown)
    }

    @Test
    fun `janelas da tela de bloqueio nao encobrem o app em uso`() = monitorTest {
        open("com.bloqueado")
        open("com.veto.app", LOCK_SCREEN)
        open("com.veto.app", "android.widget.FrameLayout")
        unlock("com.bloqueado")
        open("com.bloqueado")
        assertEquals(emptyList<String>(), env.shown)
    }

    @Test
    fun `trocar entre dois bloqueados pede a credencial de cada um`() = monitorTest {
        unlock("com.bloqueado")
        open("com.outro")
        assertEquals(listOf("com.outro"), env.shown)
        unlock("com.outro")
        open("com.bloqueado")
        assertEquals(listOf("com.bloqueado"), env.shown)
    }

    // ------------------------------------------------------------- com prazo

    @Test
    fun `dentro do prazo da para sair e voltar`() = monitorTest {
        unlock("com.bloqueado", minutes = 5)
        open("com.launcher")
        advanceTimeBy(5 * MINUTE - 1)
        open("com.bloqueado")
        assertEquals(emptyList<String>(), env.shown)
    }

    @Test
    fun `prazo vencido nao interrompe o uso, mas vale ao sair`() = monitorTest {
        unlock("com.bloqueado", minutes = 5)
        open("com.launcher")
        advanceTimeBy(4 * MINUTE)
        open("com.bloqueado") // voltou sem credencial
        advanceTimeBy(60 * MINUTE)
        open("com.bloqueado", "com.bloqueado.OutraTela")
        assertEquals(emptyList<String>(), env.shown)

        open("com.launcher")
        open("com.bloqueado")
        assertEquals(listOf("com.bloqueado"), env.shown)
    }

    @Test
    fun `prazo que vence com a tela apagada bloqueia ao acender`() = monitorTest {
        unlock("com.bloqueado", minutes = 5)
        monitor.onScreenOff()
        assertEquals(emptyList<String>(), env.shown)
        advanceTimeBy(6 * MINUTE)
        monitor.recheck()
        assertEquals(listOf("com.bloqueado"), env.shown)
    }

    @Test
    fun `cada opcao de duracao vence na hora certa`() = monitorTest {
        UnlockDuration.OPTIONS.filter { it > 0 }.forEach { minutes ->
            unlock("com.bloqueado", minutes)
            open("com.launcher")
            advanceTimeBy(minutes * MINUTE - 1)
            open("com.bloqueado")
            assertEquals("$minutes min", emptyList<String>(), env.shown)
            open("com.launcher")
            advanceTimeBy(1)
            open("com.bloqueado")
            assertEquals("$minutes min", listOf("com.bloqueado"), env.shown)
        }
    }

    // ------------------------------------------------------------- demais regras

    @Test
    fun `liberar um app nao libera outro`() = monitorTest {
        unlock("com.bloqueado", minutes = 60)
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
        const val MINUTE = 60_000L
        const val LOCK_SCREEN = "com.veto.app.ui.LockOverlayActivity"
        const val MAIN_SCREEN = "com.veto.app.ui.MainActivity"
    }
}
