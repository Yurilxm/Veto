package com.veto.app.data

import android.content.Context
import com.veto.app.model.LockConfig
import com.veto.app.model.LockType
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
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

        repository.saveLockConfig(LockConfig(lockType = LockType.PATTERN, unlockDurationMinutes = 15))
        val flow = repository.observeLockConfig()
        assertEquals(LockType.PATTERN, flow.value.lockType)
        assertEquals(15, flow.value.unlockDurationMinutes)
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
    fun testNovaLiberacaoDescartaAsExpiradas() = runTest {
        val now = System.currentTimeMillis()
        repository.setUnlockWindow("com.expirada", now - 1000)
        repository.setUnlockWindow("com.valida", now + 300_000)

        assertEquals(setOf("com.valida"), repository.unlockWindowsFlow.value.keys)
    }

    @Test
    fun testJanelaSobreviveANovaInstancia() = runTest {
        val until = System.currentTimeMillis() + 600_000
        repository.setUnlockWindow("com.a", until)
        val novo = VetoRepository(mock(Context::class.java), prefs)
        assertEquals(until, novo.getUnlockWindow("com.a"))
    }

    @Test
    fun testJanelasIlegiveisNaoLiberamNada() = runTest {
        prefs.edit().putString("unlocked_windows", "lixo").commit()
        assertEquals(0L, novaInstancia().getUnlockWindow("com.a"))
    }

    @Test
    fun testResetApagaLiberacoes() = runTest {
        repository.setUnlockWindow("com.a", System.currentTimeMillis() + 600_000)
        repository.clearAllData()
        assertEquals(0L, repository.getUnlockWindow("com.a"))
    }

    // ------------------------------------------------------------- concorrência e falhas

    @Test
    fun testTogglesConcorrentesNaoPerdemEscrita() = runBlocking {
        (1..200).map { launch(Dispatchers.IO) { repository.toggleAppBlocked("app$it") } }.joinAll()
        assertEquals(200, repository.getBlockedApps().size)
        assertEquals(200, novaInstancia().getBlockedApps().size)
    }

    @Test
    fun testDuasInstanciasNaoSobrescrevemUmaAOutra() = runTest {
        val outra = novaInstancia()
        repository.saveBlockedApps(setOf("com.a"))
        outra.updateLockConfig { it.copy(unlockDurationMinutes = 30) }

        val lida = novaInstancia()
        assertEquals(setOf("com.a"), lida.getBlockedApps())
        assertEquals(30, lida.getLockConfig().unlockDurationMinutes)
    }

    @Test
    fun testCompleteSetupGravaTravaEAppsJuntos() = runTest {
        repository.completeSetup(LockConfig(lockType = LockType.PIN), setOf("com.a"))
        val lida = novaInstancia()
        assertTrue(lida.isSetupComplete())
        assertEquals(LockType.PIN, lida.getLockConfig().lockType)
        assertEquals(setOf("com.a"), lida.getBlockedApps())
    }

    @Test
    fun testTodosOsCamposDaTravaSobrevivem() = runTest {
        val config = LockConfig(LockType.PATTERN, "a", "b", "c", "d", "e", "f", 360, 3, 99L, true)
        repository.saveLockConfig(config)
        assertEquals(config, novaInstancia().getLockConfig())
    }

    @Test
    fun testFalhaDeGravacaoLancaENaoMudaOEstado() = runTest {
        repository.saveBlockedApps(setOf("com.a"))
        prefs.failCommits = true
        assertThrows(IOException::class.java) { runBlocking { repository.toggleAppBlocked("com.b") } }
        assertEquals(setOf("com.a"), repository.getBlockedApps())
    }

    @Test
    fun testTipoDeTravaDesconhecidoNaoDerrubaEAvisa() = runTest {
        val original = "{\"lockType\":\"FACE\"}"
        prefs.edit().putString("app_data", original).commit()

        val lida = novaInstancia()
        assertTrue(lida.dataCorrupted.value)
        assertEquals(LockType.NONE, lida.getLockConfig().lockType)

        // O conteúdo original continua guardado mesmo após novas gravações
        lida.saveBlockedApps(setOf("com.a"))
        assertEquals(original, prefs.getString("app_data_corrompido", null))
    }

    @Test
    fun testRemoverAppDesinstalado() = runTest {
        repository.saveBlockedApps(setOf("com.a", "com.b"))
        repository.removeBlockedApp("com.a")
        repository.removeBlockedApp("com.inexistente")
        assertEquals(setOf("com.b"), repository.getBlockedApps())
    }

    @Test
    fun testDadosDeOutraVersaoSaoAceitos() = runTest {
        // Campo que sumiu + campos que ainda não existiam
        prefs.edit().putString("app_data", "{\"lockType\":\"PIN\",\"campoAntigo\":1,\"isSetupComplete\":true}").commit()
        val lida = novaInstancia()
        assertEquals(false, lida.dataCorrupted.value)
        assertEquals(LockType.PIN, lida.getLockConfig().lockType)
        assertEquals(0, lida.getLockConfig().unlockDurationMinutes)
        assertTrue(lida.isSetupComplete())
    }

    @Test
    fun testListaDeAppsIlegivelTambemAvisa() = runTest {
        prefs.edit().putString("app_data", "{\"lockType\":\"PIN\",\"blockedAppsJson\":\"[quebrado\"}").commit()
        val lida = novaInstancia()
        assertTrue(lida.dataCorrupted.value)
        assertTrue(lida.getBlockedApps().isEmpty())
    }

    @Test
    fun testFalhaAoGravarLiberacaoNaoLibera() = runTest {
        prefs.failCommits = true
        assertThrows(IOException::class.java) {
            runBlocking { repository.setUnlockWindow("com.a", System.currentTimeMillis() + 60_000) }
        }
        assertEquals(0L, repository.getUnlockWindow("com.a"))
    }

    // ------------------------------------------------------------- duração da liberação

    @Test
    fun testDuracaoDeVersaoAntigaViraAoSair() = runTest {
        listOf(1 to 0, 10 to 0, 59 to 0, -5 to 0, 5 to 5, 30 to 30, 720 to 720).forEach { (salvo, lido) ->
            prefs.edit().putString("app_data", "{\"unlockDurationMinutes\":$salvo}").commit()
            assertEquals(lido, novaInstancia().getLockConfig().unlockDurationMinutes)
        }
    }

    @Test
    fun testLiberarAoSairNaoDeixaNadaGravado() = runTest {
        repository.unlockApp("com.a", 0)
        assertEquals("com.a", repository.appInUse.value)
        assertEquals(0L, repository.getUnlockWindow("com.a"))
        assertEquals("processo novo pede a credencial", null, novaInstancia().appInUse.value)
    }

    @Test
    fun testMudarADuracaoEncerraAsLiberacoes() = runTest {
        repository.unlockApp("com.a", 720)
        repository.setUnlockDuration(0)
        assertEquals(0L, repository.getUnlockWindow("com.a"))
        assertEquals(0L, novaInstancia().getUnlockWindow("com.a"))
    }

    @Test
    fun testFalhaAoGravarNaoMarcaOAppComoLiberado() = runTest {
        prefs.failCommits = true
        assertThrows(IOException::class.java) { runBlocking { repository.unlockApp("com.a", 5) } }
        assertEquals(null, repository.appInUse.value)
    }

    private fun novaInstancia() = VetoRepository(mock(Context::class.java), prefs)
}
