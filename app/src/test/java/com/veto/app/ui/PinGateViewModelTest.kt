package com.veto.app.ui

import com.veto.app.data.VetoRepository
import com.veto.app.model.LockConfig
import com.veto.app.model.LockType
import com.veto.app.model.PatternPoint
import com.veto.app.util.SecurityUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito.mock
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.verifyBlocking
import org.mockito.kotlin.wheneverBlocking

/**
 * Gate do próprio app: PIN/padrão/código de recuperação com lockout
 * progressivo compartilhado com o overlay, e o fluxo `unlocked` que a
 * tela observa para liberar o app.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PinGateViewModelTest {

    private val testScheduler = TestCoroutineScheduler()
    private val testDispatcher = UnconfinedTestDispatcher(testScheduler)
    private lateinit var mockRepository: VetoRepository
    private lateinit var testTimeSource: TestTimeSource

    @Before
    fun setup() {
        mockRepository = mock(VetoRepository::class.java)
        testTimeSource = TestTimeSource()
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun pinConfig(failedAttempts: Int = 0): LockConfig {
        val (pinHash, pinSalt) = SecurityUtils.hashPin("1234")
        val (recoveryHash, recoverySalt) = SecurityUtils.hashRecoveryCode("ABCD2345")
        return LockConfig(
            lockType = LockType.PIN,
            pinHash = pinHash,
            pinSalt = pinSalt,
            recoveryCodeHash = recoveryHash,
            recoveryCodeSalt = recoverySalt,
            unlockDurationMinutes = 1,
            failedAttempts = failedAttempts,
            isSetupComplete = true
        )
    }

    private fun createViewModel(
        config: LockConfig,
        onUnlock: (Int) -> Unit = { }
    ): PinGateViewModel {
        wheneverBlocking { mockRepository.getLockConfig() }.thenReturn(config)
        return PinGateViewModel(mockRepository, testTimeSource)
    }

    @Test
    fun testPinCorretoLiberaAppEZeraTentativas() = runTest(testScheduler) {
        val viewModel = createViewModel(pinConfig(failedAttempts = 3))

        viewModel.updateInput("1234")
        viewModel.onUnlockAttempt()
        advanceUntilIdle()

        assertTrue(viewModel.unlocked.value)
        // resetFailedAttempts persiste a limpeza
        argumentCaptor<LockConfig>().apply {
            verifyBlocking(mockRepository) { saveLockConfig(capture()) }
            assertEquals(0, firstValue.failedAttempts)
        }
    }

    @Test
    fun testPinIncorretoLimpaEntradaEMostraErro() = runTest(testScheduler) {
        val viewModel = createViewModel(pinConfig())
        viewModel.updateInput("9999")

        viewModel.onUnlockAttempt()
        advanceUntilIdle()

        assertFalse(viewModel.unlocked.value)
        // Estado limpo para a próxima tentativa (nada de PIN "fantasma")
        assertEquals("", viewModel.input.value)
        assertNotNull(viewModel.error.value)
        assertTrue(viewModel.error.value!!.contains("incorreto"))
        assertTrue(viewModel.error.value!!.contains("4")) // tentativas restantes
    }

    @Test
    fun testLockoutNaQuintaTentativaEBloqueiaSubmit() = runTest(testScheduler) {
        val viewModel = createViewModel(pinConfig(failedAttempts = 4))
        testTimeSource.setCurrentTime(1_000_000L)

        viewModel.updateInput("0000")
        viewModel.onUnlockAttempt()
        runCurrent() // até a primeira suspensão (countdown), sem avançar o tempo

        assertTrue(viewModel.isLockedOut.value)
        assertEquals(30, viewModel.lockoutSeconds.value)

        // Durante o lockout, novas tentativas são bloqueadas (no-op)
        viewModel.updateInput("1234")
        viewModel.onUnlockAttempt()
        runCurrent()
        assertFalse(viewModel.unlocked.value)

        // Cancela o countdown: com o tempo virtual congelado o loop é infinito
        viewModel.lockoutJob?.cancel()
    }

    @Test
    fun testCodigoRecuperacaoCorretoLiberaAindaComPinErrado() = runTest(testScheduler) {
        val viewModel = createViewModel(pinConfig(failedAttempts = 2))

        viewModel.showRecoveryOption()
        viewModel.onRecoveryCodeSubmit("ABCD2345")
        advanceUntilIdle()

        assertTrue(viewModel.unlocked.value)
    }

    @Test
    fun testCodigoRecuperacaoErradoMostraErroSeparado() = runTest(testScheduler) {
        val viewModel = createViewModel(pinConfig())

        viewModel.showRecoveryOption()
        viewModel.onRecoveryCodeSubmit("XXXXXXXX")
        advanceUntilIdle()

        assertFalse(viewModel.unlocked.value)
        assertEquals("Código de recuperação incorreto", viewModel.recoveryError.value)

        // Digitar de novo limpa o erro anterior
        viewModel.clearRecoveryError()
        assertEquals(null, viewModel.recoveryError.value)
    }

    @Test
    fun testPadraoCorretoLibera() = runTest(testScheduler) {
        val pattern = listOf(PatternPoint(0, 0), PatternPoint(1, 1), PatternPoint(2, 2), PatternPoint(0, 2))
        val (patternHash, patternSalt) = SecurityUtils.hashPattern(pattern)
        val config = LockConfig(
            lockType = LockType.PATTERN,
            patternHash = patternHash,
            patternSalt = patternSalt,
            isSetupComplete = true
        )
        wheneverBlocking { mockRepository.getLockConfig() }.thenReturn(config)
        val viewModel = PinGateViewModel(mockRepository, testTimeSource)

        viewModel.updatePattern(pattern)
        viewModel.onUnlockAttempt()
        advanceUntilIdle()

        assertTrue(viewModel.unlocked.value)
    }

    @Test
    fun testLockoutPersistidoBloqueiaAberturaImediata() = runTest(testScheduler) {
        testTimeSource.setCurrentTime(1_000_000L)
        val config = pinConfig(failedAttempts = 9).copy(lockoutUntil = 1_000_000L + 1_800_000L)
        val viewModel = createViewModel(config)
        runCurrent()

        assertTrue(viewModel.isLockedOut.value)
        viewModel.onUnlockAttempt()
        runCurrent()
        assertFalse(viewModel.unlocked.value)

        viewModel.lockoutJob?.cancel()
    }
}
