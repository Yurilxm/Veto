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

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private lateinit var prefs: FakeSharedPreferences
    private lateinit var repository: VetoRepository
    private lateinit var viewModel: SettingsViewModel
    private val checker = FakePermissionChecker()

    @Before
    fun setup() {
        Dispatchers.setMain(dispatcher)
        prefs = FakeSharedPreferences()
        repository = VetoRepository(mock(Context::class.java), prefs, ioDispatcher = dispatcher)
        val (hash, salt) = SecurityUtils.hashPin("1234")
        runBlocking {
            repository.completeSetup(LockConfig(LockType.PIN, hash, salt, failedAttempts = 2), setOf("com.a"))
        }
        viewModel = SettingsViewModel(repository, checker, dispatcher)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val config get() = repository.lockConfigFlow.value

    @Test
    fun trocarPinSubstituiOAntigo() {
        viewModel.changeLockType(LockType.PIN, newPin = "5678")
        assertTrue(SecurityUtils.verifyPin("5678", config.pinHash, config.pinSalt))
        assertFalse(SecurityUtils.verifyPin("1234", config.pinHash, config.pinSalt))
        assertEquals(0, config.failedAttempts)
        assertTrue(config.isSetupComplete)
    }

    @Test
    fun trocarParaPadraoApagaOHashDoPin() {
        val pattern = listOf(PatternPoint(0, 0), PatternPoint(1, 0), PatternPoint(2, 0), PatternPoint(2, 1))
        viewModel.changeLockType(LockType.PATTERN, newPattern = pattern)
        assertEquals(LockType.PATTERN, config.lockType)
        assertTrue(SecurityUtils.verifyPattern(pattern, config.patternHash, config.patternSalt))
        assertEquals("", config.pinHash)
    }

    @Test
    fun credencialInvalidaMantemATravaAtual() {
        val before = config
        viewModel.changeLockType(LockType.PIN, newPin = null)
        viewModel.changeLockType(LockType.PIN, newPin = "12a4")
        viewModel.changeLockType(LockType.PATTERN, newPattern = listOf(PatternPoint(0, 0)))
        assertNotNull(viewModel.error.value)
        assertEquals(before, config)
    }

    @Test
    fun todasAsOpcoesDeDuracaoSaoSalvas() {
        assertEquals(listOf(0, 5, 15, 30, 60, 300, 360, 720), UnlockDuration.OPTIONS)
        UnlockDuration.OPTIONS.forEach {
            viewModel.updateUnlockDuration(it)
            assertEquals(it, config.unlockDurationMinutes)
        }
    }

    @Test
    fun pausarDesligaAAcessibilidadeEAtualizaOStatus() {
        checker.accessibilityEnabled = true
        viewModel.refreshPermissionStatus()
        viewModel.pauseProtection()
        assertFalse(viewModel.permissionStatus.value.accessibilityEnabled)
    }

    @Test
    fun trocarParaAcessoAoUsoSoDesligaAAcessibilidadeDepoisDeConcedido() {
        checker.accessibilityEnabled = true
        viewModel.switchToUsageAccess()
        assertEquals(1, checker.usageAccessSettingsOpened)
        checker.notifyChange() // outra mudança qualquer
        assertTrue("sem acesso ao uso, continua protegendo", checker.accessibilityEnabled)

        checker.usageAccessGranted = true
        checker.notifyChange()
        assertFalse(checker.accessibilityEnabled)
        assertTrue(viewModel.permissionStatus.value.usageAccessGranted)
    }

    @Test
    fun trocaAbandonadaNaoDesligaAAcessibilidadeMaisTarde() {
        checker.accessibilityEnabled = true
        viewModel.switchToUsageAccess()
        viewModel.refreshPermissionStatus() // voltou sem conceder
        checker.usageAccessGranted = true
        checker.notifyChange()
        assertTrue(checker.accessibilityEnabled)
    }

    @Test
    fun comAcessoAoUsoJaConcedidoATrocaEImediata() {
        checker.accessibilityEnabled = true
        checker.usageAccessGranted = true
        viewModel.switchToUsageAccess()
        assertFalse(checker.accessibilityEnabled)
        assertEquals(0, checker.usageAccessSettingsOpened)
    }

    @Test
    fun codigoGeradoSubstituiOAnteriorEAparceUmaVez() {
        viewModel.generateRecoveryCode()
        val first = viewModel.newRecoveryCode.value!!
        viewModel.dismissRecoveryCode()
        assertNull(viewModel.newRecoveryCode.value)

        viewModel.generateRecoveryCode()
        val second = viewModel.newRecoveryCode.value!!
        assertFalse(SecurityUtils.verifyRecoveryCode(first, config.recoveryCodeHash, config.recoveryCodeSalt))
        assertTrue(SecurityUtils.verifyRecoveryCode(second, config.recoveryCodeHash, config.recoveryCodeSalt))
    }

    @Test
    fun resetApagaTudo() {
        viewModel.resetApp()
        assertFalse(repository.setupCompleteFlow.value)
        assertTrue(repository.blockedAppsFlow.value.isEmpty())
        assertEquals(LockType.NONE, config.lockType)
    }

    @Test
    fun falhaDeGravacaoMostraErroENaoExibeCodigoQueNaoVale() {
        prefs.failCommits = true
        viewModel.generateRecoveryCode()
        assertNull(viewModel.newRecoveryCode.value)
        assertNotNull(viewModel.error.value)
        assertFalse(viewModel.isSaving.value)
    }

    @Test
    fun statusDasPermissoesRefleteOSistema() {
        checker.accessibilityEnabled = true
        viewModel.refreshPermissionStatus()
        assertTrue(viewModel.permissionStatus.value.accessibilityEnabled)
        assertFalse(viewModel.permissionStatus.value.overlayGranted)
    }
}
