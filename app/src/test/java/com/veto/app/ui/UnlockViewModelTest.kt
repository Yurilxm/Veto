package com.veto.app.ui

import android.content.Context
import com.veto.app.data.FakeSharedPreferences
import com.veto.app.data.VetoRepository
import com.veto.app.model.LockConfig
import com.veto.app.model.LockType
import com.veto.app.model.PatternPoint
import com.veto.app.model.UnlockDuration
import com.veto.app.util.SecurityUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito.mock

/** Desbloqueio na tela de bloqueio e na trava do Veto, com repositório real em memória. */
@OptIn(ExperimentalCoroutinesApi::class)
class UnlockViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val clock = TestTimeSource(1_000_000L)
    private lateinit var prefs: FakeSharedPreferences
    private lateinit var repository: VetoRepository
    private val created = mutableListOf<UnlockViewModel>()

    private val pattern = listOf(PatternPoint(0, 0), PatternPoint(1, 1), PatternPoint(2, 2), PatternPoint(0, 2))

    @Before
    fun setup() {
        Dispatchers.setMain(dispatcher)
        prefs = FakeSharedPreferences()
        repository = VetoRepository(mock(Context::class.java), prefs, clock, dispatcher)
    }

    @After
    fun tearDown() {
        created.forEach { it.lockoutJob?.cancel() }
        Dispatchers.resetMain()
    }

    private fun savePin(failedAttempts: Int = 0, lockoutUntil: Long = 0) {
        val (hash, salt) = SecurityUtils.hashPin("1234")
        val (recoveryHash, recoverySalt) = SecurityUtils.hashRecoveryCode("ABCD-2345")
        save(
            LockConfig(
                LockType.PIN, hash, salt,
                recoveryCodeHash = recoveryHash, recoveryCodeSalt = recoverySalt,
                unlockDurationMinutes = 5, failedAttempts = failedAttempts,
                lockoutUntil = lockoutUntil, isSetupComplete = true
            )
        )
    }

    private fun save(config: LockConfig) = runBlocking { repository.saveLockConfig(config) }

    private fun overlay(packageName: String = "com.x") =
        LockOverlayViewModel(repository, packageName, clock, dispatcher).also { created += it }

    private fun gate() = PinGateViewModel(repository, clock, dispatcher).also { created += it }

    private fun UnlockViewModel.tryPin(pin: String) {
        updateInput(pin)
        submit()
    }

    private val config get() = repository.lockConfigFlow.value

    // ------------------------------------------------------------- caminho feliz

    @Test
    fun pinCorretoLiberaOAppPeloPrazoEFechaATela() {
        savePin()
        val vm = overlay()
        vm.tryPin("1234")
        assertTrue(vm.unlocked.value)
        assertEquals(clock.currentTimeMillis() + 5 * 60_000, repository.getUnlockWindow("com.x"))
        assertEquals("só o app pedido é liberado", 0L, repository.getUnlockWindow("com.y"))
    }

    @Test
    fun padraoCorretoLibera() {
        val (hash, salt) = SecurityUtils.hashPattern(pattern)
        save(LockConfig(LockType.PATTERN, patternHash = hash, patternSalt = salt, isSetupComplete = true))
        val vm = overlay()
        vm.updatePattern(pattern.reversed())
        vm.submit()
        assertFalse("a ordem importa", vm.unlocked.value)
        assertTrue("desenho errado é limpo", vm.patternInput.value.isEmpty())

        vm.updatePattern(pattern)
        vm.submit()
        assertTrue(vm.unlocked.value)
    }

    @Test
    fun codigoDeRecuperacaoLiberaEmQualquerFormato() {
        savePin()
        listOf("ABCD-2345", "abcd2345", " abcd 2345 ").forEach {
            val vm = gate()
            vm.submitRecoveryCode(it)
            assertTrue(it, vm.unlocked.value)
        }
    }

    @Test
    fun semTravaConfiguradaContinuarLibera() {
        save(LockConfig(isSetupComplete = true))
        val vm = overlay()
        vm.submit()
        assertTrue(vm.unlocked.value)
        assertEquals(0, config.failedAttempts)
    }

    // ------------------------------------------------------------- erros e espera

    @Test
    fun pinErradoLimpaOCampoEMostraTentativas() {
        savePin()
        val vm = gate()
        vm.tryPin("9999")
        assertFalse(vm.unlocked.value)
        assertEquals("", vm.input.value)
        assertEquals("PIN incorreto. Tentativas restantes: 4", vm.error.value)
        vm.updateInput("1")
        assertNull("digitar limpa o erro", vm.error.value)
    }

    @Test
    fun envioVazioNaoContaComoErro() {
        savePin()
        val vm = overlay()
        vm.submit()
        vm.submitRecoveryCode("  - ")
        assertEquals(0, config.failedAttempts)
    }

    @Test
    fun acertoZeraAsFalhasNasDuasTelas() {
        listOf(::gate, { overlay() }).forEach { create ->
            savePin(failedAttempts = 4)
            create().tryPin("1234")
            assertEquals(0, config.failedAttempts)
        }
    }

    @Test
    fun esperaCresceACadaErro() {
        listOf(4 to 30, 5 to 60, 6 to 300, 7 to 900, 8 to 1800, 20 to 1800).forEach { (failures, seconds) ->
            savePin(failedAttempts = failures)
            val vm = overlay()
            vm.tryPin("0000")
            assertTrue(vm.isLockedOut.value)
            assertEquals(seconds, vm.lockoutSeconds.value)
        }
    }

    @Test
    fun duranteAEsperaNemACredencialCertaLibera() {
        savePin(failedAttempts = 9, lockoutUntil = clock.currentTimeMillis() + 1_800_000)
        val vm = overlay()
        assertTrue("a espera sobrevive a reabrir a tela", vm.isLockedOut.value)
        vm.tryPin("1234")
        vm.submitRecoveryCode("ABCD2345")
        assertFalse(vm.unlocked.value)
        assertEquals(9, config.failedAttempts)
    }

    @Test
    fun depoisDaEsperaACredencialCertaLibera() {
        savePin(failedAttempts = 5, lockoutUntil = clock.currentTimeMillis() + 30_000)
        clock.advanceTimeBy(30_000)
        val vm = overlay()
        assertFalse(vm.isLockedOut.value)
        vm.tryPin("1234")
        assertTrue(vm.unlocked.value)
    }

    @Test
    fun codigoDeRecuperacaoErradoTambemGeraEspera() {
        listOf(::gate, { overlay() }).forEach { create ->
            savePin()
            val vm = create()
            repeat(5) { vm.submitRecoveryCode("ERRADO$it") }
            assertTrue(vm.isLockedOut.value)
            assertEquals(5, config.failedAttempts)
        }
    }

    @Test
    fun aEsperaValeParaTelasJaAbertas() {
        savePin(failedAttempts = 4)
        val gate = gate()
        overlay().tryPin("0000")
        assertTrue(gate.isLockedOut.value)
        gate.tryPin("1234")
        assertFalse(gate.unlocked.value)
    }

    @Test
    fun falhaDeGravacaoNaoLiberaEMostraErro() {
        savePin()
        val vm = overlay()
        prefs.failCommits = true
        vm.tryPin("1234")
        assertFalse(vm.unlocked.value)
        assertNotNull(vm.error.value)
        assertFalse(vm.isChecking.value)

        prefs.failCommits = false
        vm.tryPin("1234")
        assertTrue(vm.unlocked.value)
    }

    // ------------------------------------------------------------- trava do Veto

    @Test
    fun travarDeNovoExigeCredencialELimpaAEntrada() {
        savePin()
        val vm = gate()
        vm.tryPin("1234")
        vm.updateInput("12")
        vm.lock()
        assertFalse(vm.unlocked.value)
        assertEquals("", vm.input.value)
    }

    @Test
    fun trocaDePinValeParaTelaJaAberta() {
        savePin()
        val vm = overlay()
        val (hash, salt) = SecurityUtils.hashPin("5678")
        runBlocking { repository.updateLockConfig { it.copy(pinHash = hash, pinSalt = salt) } }
        vm.tryPin("1234")
        assertFalse(vm.unlocked.value)
        vm.tryPin("5678")
        assertTrue(vm.unlocked.value)
    }

    @Test
    fun semPrazoLiberaSoOUsoAtual() {
        savePin()
        runBlocking { repository.setUnlockDuration(UnlockDuration.ON_EXIT) }
        overlay().tryPin("1234")
        assertEquals("com.x", repository.appInUse.value)
        assertEquals(0L, repository.getUnlockWindow("com.x"))
    }

    @Test
    fun abrirOVetoNaoLiberaNenhumApp() {
        savePin()
        gate().tryPin("1234")
        assertNull(repository.appInUse.value)
    }

    // ------------------------------------------------------------- a tela muda de app

    /** Confere o PIN só quando o teste mandar. */
    private val slow = StandardTestDispatcher(dispatcher.scheduler)

    @Test
    fun conferenciaDoAppAnteriorNaoFechaATelaDoNovo() {
        savePin()
        val vm = LockOverlayViewModel(repository, "com.x", clock, slow).also { created += it }
        vm.tryPin("1234")
        vm.show("com.y")
        slow.scheduler.advanceUntilIdle()
        assertFalse(vm.unlocked.value)
        assertNull(repository.appInUse.value)
        assertFalse(vm.isChecking.value)

        vm.tryPin("1234")
        slow.scheduler.advanceUntilIdle()
        assertTrue(vm.unlocked.value)
        assertEquals("com.y", repository.appInUse.value)
    }

    @Test
    fun erroConferidoDuranteATrocaAindaConta() {
        savePin()
        val vm = LockOverlayViewModel(repository, "com.x", clock, slow).also { created += it }
        vm.tryPin("9999")
        vm.show("com.y")
        slow.scheduler.advanceUntilIdle()
        assertEquals(1, config.failedAttempts)
    }

    @Test
    fun repetirOMesmoAppMantemODigitadoETrocarLimpa() {
        savePin()
        val vm = overlay("com.x")
        vm.updateInput("12")
        vm.show("com.x")
        assertEquals("12", vm.input.value)
        vm.show("com.y")
        assertEquals("", vm.input.value)
        vm.tryPin("1234")
        vm.show("com.x")
        assertFalse("tela já usada volta travada", vm.unlocked.value)
    }
}
