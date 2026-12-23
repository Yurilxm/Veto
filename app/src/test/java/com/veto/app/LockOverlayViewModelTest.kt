package com.veto.app.ui

import com.veto.app.data.VetoRepository
import com.veto.app.model.LockConfig
import com.veto.app.model.LockType
import com.veto.app.model.PatternPoint
import com.veto.app.util.SecurityUtils
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.test.resetMain
import org.junit.Assert.*
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito.*
import org.mockito.kotlin.wheneverBlocking

@OptIn(ExperimentalCoroutinesApi::class)
class LockOverlayViewModelTest {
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

    private fun createViewModel(
        config: LockConfig,
        onUnlock: (Int) -> Unit = { }
    ): LockOverlayViewModel {
        wheneverBlocking { mockRepository.getLockConfig() }.thenReturn(config)
        val viewModel = LockOverlayViewModel(mockRepository, "com.test.app", onUnlock, testTimeSource)
        viewModel._lockConfig.value = config
        viewModel.checkLockout(config)
        return viewModel
    }

    @Test
    fun testPinVerificationSuccess() = runTest(testScheduler) {
        val (pinHash, salt) = SecurityUtils.hashPin("1234")
        val recoveryCode = SecurityUtils.generateRecoveryCode()
        val (recoveryHash, recoverySalt) = SecurityUtils.hashRecoveryCode(recoveryCode)

        val config = LockConfig(
            lockType = LockType.PIN,
            pinHash = pinHash,
            pinSalt = salt,
            recoveryCodeHash = recoveryHash,
            recoveryCodeSalt = recoverySalt,
            unlockDurationMinutes = 5,
            isSetupComplete = true
        )

        var onUnlockCalled = false
        var unlockDuration = 0
        val viewModel = createViewModel(config) { duration ->
            onUnlockCalled = true
            unlockDuration = duration
        }

        // Enter correct PIN
        viewModel.updateInput("1234")
        viewModel.onSubmit()
        advanceUntilIdle()

        assertTrue(onUnlockCalled)
        assertEquals(5, unlockDuration)
    }

    @Test
    fun testPinVerificationFailure() = runTest(testScheduler) {
        val (pinHash, salt) = SecurityUtils.hashPin("1234")
        val recoveryCode = SecurityUtils.generateRecoveryCode()
        val (recoveryHash, recoverySalt) = SecurityUtils.hashRecoveryCode(recoveryCode)

        val config = LockConfig(
            lockType = LockType.PIN,
            pinHash = pinHash,
            pinSalt = salt,
            recoveryCodeHash = recoveryHash,
            recoveryCodeSalt = recoverySalt,
            unlockDurationMinutes = 5,
            isSetupComplete = true
        )

        var onUnlockCalled = false
        val viewModel = createViewModel(config) { onUnlockCalled = true }

        // Enter wrong PIN
        viewModel.updateInput("4321")
        viewModel.onSubmit()
        advanceUntilIdle()

        assertFalse(onUnlockCalled)
        assertNotNull(viewModel.error.value)
        assertTrue(viewModel.error.value!!.contains("incorreto"))
    }

    @Test
    fun testLockoutAfter5FailedAttempts() = runTest(testScheduler) {
        val (pinHash, salt) = SecurityUtils.hashPin("1234")
        val recoveryCode = SecurityUtils.generateRecoveryCode()
        val (recoveryHash, recoverySalt) = SecurityUtils.hashRecoveryCode(recoveryCode)

        val config = LockConfig(
            lockType = LockType.PIN,
            pinHash = pinHash,
            pinSalt = salt,
            recoveryCodeHash = recoveryHash,
            recoveryCodeSalt = recoverySalt,
            unlockDurationMinutes = 5,
            failedAttempts = 4, // Already 4 failed attempts
            isSetupComplete = true
        )

        val viewModel = createViewModel(config)

        // 5th failed attempt should trigger 30 second lockout
        viewModel.updateInput("wrong")
        viewModel.onSubmit()
        // Executa as corrotinas pendentes até a primeira suspensão (delay do
        // countdown) sem avançar o tempo virtual — o loop do countdown não termina
        // com o TestTimeSource congelado, então runCurrent() em vez de advanceUntilIdle().
        runCurrent()

        assertTrue(viewModel.isLockedOut.value)
        assertEquals(30, viewModel.lockoutSeconds.value)
        assertTrue(viewModel.error.value!!.contains("30"))

        // Cancel the countdown job to avoid UncompletedCoroutinesError
        viewModel.lockoutJob?.cancel()
    }

    @Test
    fun testLockoutIncreasesWithMoreAttempts() = runTest(testScheduler) {
        val (pinHash, salt) = SecurityUtils.hashPin("1234")
        val recoveryCode = SecurityUtils.generateRecoveryCode()
        val (recoveryHash, recoverySalt) = SecurityUtils.hashRecoveryCode(recoveryCode)

        // 6th attempt -> 60 seconds
        val config = LockConfig(
            lockType = LockType.PIN,
            pinHash = pinHash,
            pinSalt = salt,
            recoveryCodeHash = recoveryHash,
            recoveryCodeSalt = recoverySalt,
            unlockDurationMinutes = 5,
            failedAttempts = 5,
            isSetupComplete = true
        )

        val viewModel = createViewModel(config)

        viewModel.updateInput("wrong")
        viewModel.onSubmit()
        // Mesma razão do teste anterior: runCurrent() até a primeira suspensão.
        runCurrent()

        assertTrue(viewModel.isLockedOut.value)
        assertEquals(60, viewModel.lockoutSeconds.value)

        // Cancel the countdown job to avoid UncompletedCoroutinesError
        viewModel.lockoutJob?.cancel()
    }

    @Test
    fun testRecoveryCodeSuccess() = runTest(testScheduler) {
        val (pinHash, salt) = SecurityUtils.hashPin("1234")
        val recoveryCode = SecurityUtils.generateRecoveryCode()
        val (recoveryHash, recoverySalt) = SecurityUtils.hashRecoveryCode(recoveryCode)

        val config = LockConfig(
            lockType = LockType.PIN,
            pinHash = pinHash,
            pinSalt = salt,
            recoveryCodeHash = recoveryHash,
            recoveryCodeSalt = recoverySalt,
            unlockDurationMinutes = 5,
            isSetupComplete = true
        )

        var onUnlockCalled = false
        var unlockDuration = 0
        val viewModel = createViewModel(config) { duration ->
            onUnlockCalled = true
            unlockDuration = duration
        }

        viewModel.showRecoveryOption()
        assertTrue(viewModel.showRecoveryOption.value)

        // Enter correct recovery code
        viewModel.onRecoveryCodeSubmit(recoveryCode)
        advanceUntilIdle()

        assertTrue(onUnlockCalled)
        assertEquals(5, unlockDuration)
    }

    @Test
    fun testRecoveryCodeFailure() = runTest(testScheduler) {
        val (pinHash, salt) = SecurityUtils.hashPin("1234")
        val recoveryCode = SecurityUtils.generateRecoveryCode()
        val (recoveryHash, recoverySalt) = SecurityUtils.hashRecoveryCode(recoveryCode)

        val config = LockConfig(
            lockType = LockType.PIN,
            pinHash = pinHash,
            pinSalt = salt,
            recoveryCodeHash = recoveryHash,
            recoveryCodeSalt = recoverySalt,
            unlockDurationMinutes = 5,
            isSetupComplete = true
        )

        val viewModel = createViewModel(config)

        viewModel.showRecoveryOption()

        // Enter wrong recovery code
        viewModel.onRecoveryCodeSubmit("WRONGCODE")
        advanceUntilIdle()

        assertEquals("Código de recuperação incorreto", viewModel.error.value)
    }

    @Test
    fun testPatternVerification() = runTest(testScheduler) {
        val pattern = listOf(
            PatternPoint(0, 0),
            PatternPoint(1, 1),
            PatternPoint(2, 2),
            PatternPoint(0, 2)
        )
        val (patternHash, salt) = SecurityUtils.hashPattern(pattern)
        val recoveryCode = SecurityUtils.generateRecoveryCode()
        val (recoveryHash, recoverySalt) = SecurityUtils.hashRecoveryCode(recoveryCode)

        val config = LockConfig(
            lockType = LockType.PATTERN,
            patternHash = patternHash,
            patternSalt = salt,
            recoveryCodeHash = recoveryHash,
            recoveryCodeSalt = recoverySalt,
            unlockDurationMinutes = 5,
            isSetupComplete = true
        )

        var onUnlockCalled = false
        var unlockDuration = 0
        val viewModel = createViewModel(config) { duration ->
            onUnlockCalled = true
            unlockDuration = duration
        }

        // Enter correct pattern
        pattern.forEach { viewModel.addPatternPoint(it) }
        viewModel.onSubmit()
        advanceUntilIdle()

        assertTrue(onUnlockCalled)
        assertEquals(5, unlockDuration)
    }

    @Test
    fun testClearPattern() = runTest(testScheduler) {
        val pattern = listOf(
            PatternPoint(0, 0),
            PatternPoint(1, 1),
            PatternPoint(2, 2),
            PatternPoint(0, 2)
        )
        val (patternHash, salt) = SecurityUtils.hashPattern(pattern)
        val recoveryCode = SecurityUtils.generateRecoveryCode()
        val (recoveryHash, recoverySalt) = SecurityUtils.hashRecoveryCode(recoveryCode)

        val config = LockConfig(
            lockType = LockType.PATTERN,
            patternHash = patternHash,
            patternSalt = salt,
            recoveryCodeHash = recoveryHash,
            recoveryCodeSalt = recoverySalt,
            unlockDurationMinutes = 5,
            isSetupComplete = true
        )

        val viewModel = createViewModel(config)

        pattern.forEach { viewModel.addPatternPoint(it) }
        assertEquals(4, viewModel.patternInput.value.size)

        viewModel.clearPattern()
        assertTrue(viewModel.patternInput.value.isEmpty())
    }

    // --- Estado limpo após falha e no-op durante lockout ---

    @Test
    fun testPinIncorretoLimpaCampoParaProximaTentativa() = runTest(testScheduler) {
        val (pinHash, salt) = SecurityUtils.hashPin("1234")
        val config = LockConfig(
            lockType = LockType.PIN,
            pinHash = pinHash,
            pinSalt = salt,
            unlockDurationMinutes = 5,
            isSetupComplete = true
        )

        val viewModel = createViewModel(config)
        viewModel.updateInput("9999")

        viewModel.onSubmit()
        advanceUntilIdle()

        // O PIN errado não fica "pendurado" no campo: a próxima tentativa
        // começa do zero.
        assertEquals("", viewModel.input.value)
        assertNotNull(viewModel.error.value)
    }

    @Test
    fun testPadraoIncorretoLimpaPadraoParaProximaTentativa() = runTest(testScheduler) {
        val pattern = listOf(PatternPoint(0, 0), PatternPoint(1, 1), PatternPoint(2, 2), PatternPoint(0, 2))
        val (patternHash, salt) = SecurityUtils.hashPattern(pattern)
        val config = LockConfig(
            lockType = LockType.PATTERN,
            patternHash = patternHash,
            patternSalt = salt,
            unlockDurationMinutes = 5,
            isSetupComplete = true
        )

        val viewModel = createViewModel(config)
        listOf(PatternPoint(2, 0), PatternPoint(1, 0), PatternPoint(0, 1), PatternPoint(1, 2))
            .forEach { viewModel.addPatternPoint(it) }
        assertEquals(4, viewModel.patternInput.value.size)

        viewModel.onSubmit()
        advanceUntilIdle()

        assertTrue(viewModel.patternInput.value.isEmpty())
        assertNotNull(viewModel.error.value)
    }

    @Test
    fun testSubmitDuranteLockoutENoOp() = runTest(testScheduler) {
        val (pinHash, salt) = SecurityUtils.hashPin("1234")
        val recoveryCode = SecurityUtils.generateRecoveryCode()
        val (recoveryHash, recoverySalt) = SecurityUtils.hashRecoveryCode(recoveryCode)
        testTimeSource.setCurrentTime(1_000_000L)

        val config = LockConfig(
            lockType = LockType.PIN,
            pinHash = pinHash,
            pinSalt = salt,
            recoveryCodeHash = recoveryHash,
            recoveryCodeSalt = recoverySalt,
            unlockDurationMinutes = 5,
            failedAttempts = 9,
            lockoutUntil = 1_000_000L + 1_800_000L, // lockout ativo
            isSetupComplete = true
        )

        var onUnlockCalled = false
        val viewModel = createViewModel(config) { onUnlockCalled = true }
        runCurrent()

        assertTrue(viewModel.isLockedOut.value)

        // Nem o PIN correto libera durante o lockout
        viewModel.updateInput("1234")
        viewModel.onSubmit()
        runCurrent()
        assertFalse(onUnlockCalled)

        viewModel.lockoutJob?.cancel()
    }
}