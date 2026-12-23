package com.veto.app.data

import android.content.Context
import com.veto.app.model.LockConfig
import com.veto.app.model.LockType
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito.mock

/**
 * Testes JVM do repositório com um FakeSharedPreferences em memória: cobrem
 * persistência real (o que foi gravado volta na próxima leitura), reatividade
 * dos StateFlows após cada escrita e o reset via clear().
 */
class VetoRepositoryTest {

    private lateinit var prefs: FakeSharedPreferences
    private lateinit var repository: VetoRepository

    @Before
    fun setup() {
        prefs = FakeSharedPreferences()
        // Context nunca é usado quando prefs é injetado (só para satisfazer o construtor)
        repository = VetoRepository(mock(Context::class.java), prefs)
    }

    // ------------------------------------------------------------- estado inicial

    @Test
    fun testEstadoInicialLimpo() = runTest {
        assertTrue(repository.getBlockedApps().isEmpty())
        assertFalse(repository.isSetupComplete())
        assertEquals(LockType.NONE, repository.getLockConfig().lockType)
        assertTrue(repository.observeBlockedApps().value.isEmpty())
    }

    // ------------------------------------------------------------- bloqueio de apps

    @Test
    fun testToggleAdicionaERemoveApp() = runTest {
        assertTrue(repository.toggleAppBlocked("com.a"))   // agora bloqueado
        assertTrue(repository.isAppBlocked("com.a"))
        assertEquals(setOf("com.a"), repository.observeBlockedApps().value)

        assertFalse(repository.toggleAppBlocked("com.a"))  // agora desbloqueado
        assertFalse(repository.isAppBlocked("com.a"))
        assertTrue(repository.observeBlockedApps().value.isEmpty())
    }

    @Test
    fun testToggleReageEmOutrosAppsNaoBloqueados() = runTest {
        repository.toggleAppBlocked("com.a")
        assertFalse(repository.isAppBlocked("com.b"))
        repository.toggleAppBlocked("com.b")
        assertEquals(setOf("com.a", "com.b"), repository.observeBlockedApps().value)
    }

    @Test
    fun testSaveBlockedAppsSubstituiConjuntoInteiro() = runTest {
        repository.saveBlockedApps(setOf("com.x"))
        repository.saveBlockedApps(setOf("com.y", "com.z"))
        assertEquals(setOf("com.y", "com.z"), repository.getBlockedApps())
    }

    // ------------------------------------------------------------- persistência real

    @Test
    fun testDadosSobrevivemANovaInstancia() = runTest {
        repository.saveBlockedApps(setOf("com.a", "com.b"))
        repository.saveLockConfig(LockConfig(lockType = LockType.PIN, isSetupComplete = true))

        // Simula reinício do processo: mesma persistência, nova instância
        val novoRepositorio = VetoRepository(mock(Context::class.java), prefs)
        assertEquals(setOf("com.a", "com.b"), novoRepositorio.getBlockedApps())
        assertTrue(novoRepositorio.isSetupComplete())
        assertEquals(LockType.PIN, novoRepositorio.getLockConfig().lockType)
    }

    @Test
    fun testJSONCorrompidoVoltaParaDefaultsSemCrash() = runTest {
        // Simula corrupção do arquivo de prefs (escrita parcial etc.)
        prefs.edit().putString("app_data", "{isso não é json válido").commit()

        val corrompido = VetoRepository(mock(Context::class.java), prefs)
        assertEquals(LockType.NONE, corrompido.getLockConfig().lockType)
        assertTrue(corrompido.getBlockedApps().isEmpty())
    }

    // ------------------------------------------------------------- reatividade dos flows

    @Test
    fun testLockConfigFlowReageAEscrita() = runTest {
        assertEquals(LockType.NONE, repository.observeLockConfig().value.lockType)

        repository.saveLockConfig(LockConfig(lockType = LockType.PATTERN, unlockDurationMinutes = 10))
        val flow = repository.observeLockConfig()
        assertEquals(LockType.PATTERN, flow.value.lockType)
        assertEquals(10, flow.value.unlockDurationMinutes)
    }

    @Test
    fun testClearAllDataResetaFlowsNaHora() = runTest {
        repository.saveBlockedApps(setOf("com.a"))
        repository.saveLockConfig(LockConfig(lockType = LockType.PIN, isSetupComplete = true))

        repository.clearAllData()

        // clear() notifica o listener com key == null — sem esse caminho os
        // StateFlows ficavam com valores antigos até reiniciar o processo.
        assertTrue(repository.observeBlockedApps().value.isEmpty())
        assertFalse(repository.observeSetupComplete().value)
        assertEquals(LockType.NONE, repository.observeLockConfig().value.lockType)
    }

    // ------------------------------------------------------------- janelas de liberação

    @Test
    fun testJanelaDeLiberacaoSalvaELeDeVolta() = runTest {
        val until = System.currentTimeMillis() + 300_000
        repository.setUnlockWindow("com.a", until)
        assertEquals(until, repository.getUnlockWindow("com.a"))
    }

    @Test
    fun testJanelaExpiradaRetornaZeroELimpa() = runTest {
        val expired = System.currentTimeMillis() - 1000
        repository.setUnlockWindow("com.a", expired)

        assertEquals(0L, repository.getUnlockWindow("com.a"))
        // Auto-limpeza: o registro expirado sai da persistência
        val novoRepositorio = VetoRepository(mock(Context::class.java), prefs)
        assertEquals(0L, novoRepositorio.getUnlockWindow("com.a"))
    }

    @Test
    fun testPruneRemoveSomenteAsExpiradas() = runTest {
        val now = System.currentTimeMillis()
        repository.setUnlockWindow("com.expirada", now - 1000)
        repository.setUnlockWindow("com.valida", now + 300_000)

        repository.pruneUnlockWindows()

        assertEquals(0L, repository.getUnlockWindow("com.expirada"))
        assertEquals(now + 300_000, repository.getUnlockWindow("com.valida"))
    }

    @Test
    fun testJanelaSobreviveANovaInstancia() = runTest {
        val until = System.currentTimeMillis() + 600_000
        repository.setUnlockWindow("com.a", until)
        val novo = VetoRepository(mock(Context::class.java), prefs)
        assertEquals(until, novo.getUnlockWindow("com.a"))
    }
}
