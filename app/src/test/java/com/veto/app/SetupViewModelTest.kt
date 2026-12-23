package com.veto.app.ui

import android.content.Context
import com.veto.app.data.VetoRepository
import com.veto.app.model.LockConfig
import com.veto.app.model.LockType
import com.veto.app.model.PatternPoint
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.test.resetMain
import org.junit.Assert.*
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito.*
import org.mockito.kotlin.wheneverBlocking

@OptIn(ExperimentalCoroutinesApi::class)
class SetupViewModelTest {
    private val testScheduler = TestCoroutineScheduler()
    private val testDispatcher = UnconfinedTestDispatcher(testScheduler)
    private lateinit var mockRepository: VetoRepository
    private lateinit var mockContext: Context

    @Before
    fun setup() {
        mockRepository = mock(VetoRepository::class.java)
        mockContext = mock(Context::class.java)
        wheneverBlocking { mockRepository.getBlockedApps() }.thenReturn(emptySet())
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun testInitialState() = runTest(testScheduler) {
        val viewModel = SetupViewModel(mockRepository, mockContext)

        assertEquals(LockType.NONE, viewModel.lockType.value)
        assertEquals("", viewModel.pin.value)
        assertEquals("", viewModel.confirmPin.value)
        assertTrue(viewModel.pattern.value.isEmpty())
        assertTrue(viewModel.confirmPattern.value.isEmpty())
        assertNull(viewModel.recoveryCode.value)
        assertFalse(viewModel.recoveryCodeConfirmed.value)
        assertNull(viewModel.error.value)
        // Instalação nova começa na tela de boas-vindas (o fallback para
        // CHOOSE_LOCK_TYPE só se aplica quando há config salva com etapa inválida,
        // coberto por testSetupStepInvalidFallsBackToChooseLockType).
        assertEquals(SetupViewModel.SetupStep.WELCOME, viewModel.currentStep.value)
        assertFalse(viewModel.isSetupComplete.value)
    }

    @Test
    fun testSelectPinLockType() = runTest(testScheduler) {
        val viewModel = SetupViewModel(mockRepository, mockContext)

        viewModel.selectLockType(LockType.PIN)
        assertEquals(LockType.PIN, viewModel.lockType.value)
        assertEquals(SetupViewModel.SetupStep.ENTER_PIN, viewModel.currentStep.value)
    }

    @Test
    fun testSelectPatternLockType() = runTest(testScheduler) {
        val viewModel = SetupViewModel(mockRepository, mockContext)

        viewModel.selectLockType(LockType.PATTERN)
        assertEquals(LockType.PATTERN, viewModel.lockType.value)
        assertEquals(SetupViewModel.SetupStep.DRAW_PATTERN, viewModel.currentStep.value)
    }

    @Test
    fun testPinEntryFlow() = runTest(testScheduler) {
        val viewModel = SetupViewModel(mockRepository, mockContext)

        viewModel.selectLockType(LockType.PIN)

        // Enter too short PIN
        viewModel.updatePin("123")
        viewModel.onNext()
        assertEquals("O PIN deve ter entre 4 e 8 dígitos", viewModel.error.value)
        assertEquals(SetupViewModel.SetupStep.ENTER_PIN, viewModel.currentStep.value)

        // Enter valid PIN
        viewModel.updatePin("1234")
        viewModel.onNext()
        assertNull(viewModel.error.value)
        assertEquals(SetupViewModel.SetupStep.CONFIRM_PIN, viewModel.currentStep.value)

        // Enter mismatching confirm PIN
        viewModel.updateConfirmPin("4321")
        viewModel.onNext()
        assertEquals("Os PINs não coincidem", viewModel.error.value)
        assertEquals(SetupViewModel.SetupStep.CONFIRM_PIN, viewModel.currentStep.value)

        // Enter matching confirm PIN
        viewModel.updateConfirmPin("1234")
        viewModel.onNext()
        assertNull(viewModel.error.value)
        assertEquals(SetupViewModel.SetupStep.SHOW_RECOVERY_CODE, viewModel.currentStep.value)
        assertTrue(viewModel.recoveryCode.value?.isNotEmpty() == true)
    }

    @Test
    fun testPatternEntryFlow() = runTest(testScheduler) {
        val viewModel = SetupViewModel(mockRepository, mockContext)

        viewModel.selectLockType(LockType.PATTERN)

        // Enter too short pattern
        viewModel.updatePattern(listOf(PatternPoint(0, 0), PatternPoint(1, 1), PatternPoint(2, 2)))
        viewModel.onNext()
        assertEquals("O padrão deve ter pelo menos 4 pontos", viewModel.error.value)
        assertEquals(SetupViewModel.SetupStep.DRAW_PATTERN, viewModel.currentStep.value)

        // Enter valid pattern
        viewModel.updatePattern(listOf(PatternPoint(0, 0), PatternPoint(1, 1), PatternPoint(2, 2), PatternPoint(0, 2)))
        viewModel.onNext()
        assertNull(viewModel.error.value)
        assertEquals(SetupViewModel.SetupStep.CONFIRM_PATTERN, viewModel.currentStep.value)

        // Enter mismatching confirm pattern
        viewModel.updateConfirmPattern(listOf(PatternPoint(0, 0), PatternPoint(1, 1), PatternPoint(2, 2), PatternPoint(2, 0)))
        viewModel.onNext()
        assertEquals("Os padrões não coincidem", viewModel.error.value)
        assertEquals(SetupViewModel.SetupStep.CONFIRM_PATTERN, viewModel.currentStep.value)

        // Enter matching confirm pattern
        viewModel.updateConfirmPattern(listOf(PatternPoint(0, 0), PatternPoint(1, 1), PatternPoint(2, 2), PatternPoint(0, 2)))
        viewModel.onNext()
        assertNull(viewModel.error.value)
        assertEquals(SetupViewModel.SetupStep.SHOW_RECOVERY_CODE, viewModel.currentStep.value)
    }

    @Test
    fun testRecoveryCodeConfirmation() = runTest(testScheduler) {
        val viewModel = SetupViewModel(mockRepository, mockContext)

        viewModel.selectLockType(LockType.PIN)
        viewModel.updatePin("1234")
        viewModel.onNext()
        viewModel.updateConfirmPin("1234")
        viewModel.onNext()

        // Fluxo simplificado: avança direto para seleção de apps, sem checkbox obrigatório
        viewModel.onNext()
        assertEquals(SetupViewModel.SetupStep.SELECT_APPS, viewModel.currentStep.value)
        assertNull(viewModel.error.value)
    }

    @Test
    fun testBackNavigation() = runTest(testScheduler) {
        val viewModel = SetupViewModel(mockRepository, mockContext)

        viewModel.selectLockType(LockType.PIN)
        assertEquals(SetupViewModel.SetupStep.ENTER_PIN, viewModel.currentStep.value)

        viewModel.updatePin("1234")
        viewModel.onNext()
        assertEquals(SetupViewModel.SetupStep.CONFIRM_PIN, viewModel.currentStep.value)

        viewModel.onBack()
        assertEquals(SetupViewModel.SetupStep.ENTER_PIN, viewModel.currentStep.value)

        viewModel.onBack()
        assertEquals(SetupViewModel.SetupStep.CHOOSE_LOCK_TYPE, viewModel.currentStep.value)
    }

    // --- Novos testes: regressão dos bugs corrigidos ---

    @Test
    fun testRecoveryCodeFlowAdvancesToSelectApps() = runTest(testScheduler) {
        val viewModel = SetupViewModel(mockRepository, mockContext)
        viewModel.selectLockType(LockType.PIN)
        viewModel.updatePin("1234")
        viewModel.onNext()
        viewModel.updateConfirmPin("1234")
        viewModel.onNext()
        // Copiar o código (SHOW_RECOVERY_CODE) deve avançar direto, sem travar
        viewModel.onNext()
        assertEquals(SetupViewModel.SetupStep.SELECT_APPS, viewModel.currentStep.value)
    }

    @Test
    fun testSelectAppsRequiresAtLeastOneApp() = runTest(testScheduler) {
        val viewModel = SetupViewModel(mockRepository, mockContext)
        viewModel.selectLockType(LockType.PIN)
        viewModel.updatePin("1234")
        viewModel.onNext()
        viewModel.updateConfirmPin("1234")
        viewModel.onNext()
        viewModel.onNext()
        assertEquals(SetupViewModel.SetupStep.SELECT_APPS, viewModel.currentStep.value)

        // Sem nenhum app selecionado não deve concluir
        viewModel.onNext()
        assertEquals("Selecione pelo menos um aplicativo", viewModel.error.value)
        assertFalse(viewModel.isSetupComplete.value)

        // Selecionando um app, deve concluir
        viewModel.setBlockedApps(setOf("com.example.app"))
        viewModel.onNext()
        advanceUntilIdle()
        assertNull(viewModel.error.value)
        assertTrue(viewModel.isSetupComplete.value)
        assertEquals(SetupViewModel.SetupStep.COMPLETE, viewModel.currentStep.value)
    }

    @Test
    fun testToggleBlockedAppAddsAndRemoves() = runTest(testScheduler) {
        val viewModel = SetupViewModel(mockRepository, mockContext)
        advanceUntilIdle()

        viewModel.toggleBlockedApp("com.a")
        assertTrue(viewModel.blockedApps.value.contains("com.a"))
        viewModel.toggleBlockedApp("com.b")
        assertEquals(setOf("com.a", "com.b"), viewModel.blockedApps.value)
        viewModel.toggleBlockedApp("com.a")
        assertEquals(setOf("com.b"), viewModel.blockedApps.value)
        advanceUntilIdle()
    }

    @Test
    fun testSetupStepRestoredOnReopen() = runTest(testScheduler) {
        // Simula reabertura: etapa e tipo de trava salvos anteriormente
        wheneverBlocking { mockRepository.getLockConfig() }
            .thenReturn(LockConfig(lockType = LockType.PIN, isSetupComplete = false))
        wheneverBlocking { mockRepository.getSetupStep() }.thenReturn("ENTER_PIN")

        val viewModel = SetupViewModel(mockRepository, mockContext)
        advanceUntilIdle()

        assertEquals(LockType.PIN, viewModel.lockType.value)
        assertEquals(SetupViewModel.SetupStep.ENTER_PIN, viewModel.currentStep.value)
    }

    @Test
    fun testSetupStepInvalidFallsBackToChooseLockType() = runTest(testScheduler) {
        wheneverBlocking { mockRepository.getLockConfig() }
            .thenReturn(LockConfig(lockType = LockType.PIN))
        wheneverBlocking { mockRepository.getSetupStep() }.thenReturn("ETAPA_INVALIDA")

        val viewModel = SetupViewModel(mockRepository, mockContext)
        advanceUntilIdle()

        assertEquals(SetupViewModel.SetupStep.CHOOSE_LOCK_TYPE, viewModel.currentStep.value)
    }

    @Test
    fun testBlockedAppsRestoredOnReopen() = runTest(testScheduler) {
        wheneverBlocking { mockRepository.getBlockedApps() }
            .thenReturn(setOf("com.a", "com.b"))

        val viewModel = SetupViewModel(mockRepository, mockContext)
        // loadBlockedApps roda em Dispatchers.IO (thread real): aguarda concluída
        val start = System.currentTimeMillis()
        while (viewModel.blockedApps.value.isEmpty() && System.currentTimeMillis() - start < 2000) {
            Thread.sleep(20)
        }

        assertEquals(setOf("com.a", "com.b"), viewModel.blockedApps.value)
    }

    @Test
    fun testHydratedFlagSetAfterLoad() = runTest(testScheduler) {
        val viewModel = SetupViewModel(mockRepository, mockContext)
        val start = System.currentTimeMillis()
        while (!viewModel.isHydrated.value && System.currentTimeMillis() - start < 2000) {
            Thread.sleep(20)
        }
        assertTrue(viewModel.isHydrated.value)
    }

    // --- Onboarding: portão de permissões essenciais ---

    @Test
    fun testOnboardingNaoAvancaSemPermissoes() = runTest(testScheduler) {
        val checker = FakePermissionChecker(accessibilityEnabled = false, overlayGranted = false)
        val viewModel = SetupViewModel(mockRepository, mockContext, checker)

        // WELCOME -> PERMISSIONS
        viewModel.onNext()
        assertEquals(SetupViewModel.SetupStep.PERMISSIONS, viewModel.currentStep.value)

        // Sem permissões, não pode prosseguir para escolher o tipo de trava —
        // bloquear apps "no escuro" e descobrir depois que não funciona é
        // exatamente o falso positivo que o onboarding deve impedir.
        viewModel.onNext()
        assertEquals(SetupViewModel.SetupStep.PERMISSIONS, viewModel.currentStep.value)
        assertEquals("Conceda as duas permissões para o bloqueio funcionar", viewModel.error.value)
    }

    @Test
    fun testOnboardingAvancaComAsDuasPermissoes() = runTest(testScheduler) {
        val checker = FakePermissionChecker(accessibilityEnabled = true, overlayGranted = true)
        val viewModel = SetupViewModel(mockRepository, mockContext, checker)

        viewModel.onNext() // -> PERMISSIONS
        viewModel.onNext() // -> CHOOSE_LOCK_TYPE
        assertNull(viewModel.error.value)
        assertEquals(SetupViewModel.SetupStep.CHOOSE_LOCK_TYPE, viewModel.currentStep.value)
    }

    @Test
    fun testOnboardingNaoAvancaComApenasUmaPermissao() = runTest(testScheduler) {
        val checker = FakePermissionChecker(accessibilityEnabled = true, overlayGranted = false)
        val viewModel = SetupViewModel(mockRepository, mockContext, checker)

        viewModel.onNext() // -> PERMISSIONS
        viewModel.onNext()
        assertEquals(SetupViewModel.SetupStep.PERMISSIONS, viewModel.currentStep.value)
        assertNotNull(viewModel.error.value)
    }

    @Test
    fun testRefreshPermissionsRefleteEstadoDoSistema() = runTest(testScheduler) {
        val checker = FakePermissionChecker(accessibilityEnabled = false, overlayGranted = false)
        val viewModel = SetupViewModel(mockRepository, mockContext, checker)

        viewModel.refreshPermissions()
        assertFalse(viewModel.permissions.value.accessibilityEnabled)
        assertFalse(viewModel.permissions.value.overlayGranted)

        // Usuário concedeu lá fora (tela do sistema) e voltou para o app
        checker.accessibilityEnabled = true
        checker.overlayGranted = true
        viewModel.refreshPermissions()
        assertTrue(viewModel.permissions.value.accessibilityEnabled)
        assertTrue(viewModel.permissions.value.overlayGranted)
    }

    @Test
    fun testAbrirConfiguracoesDoSistemaPeloOnboarding() = runTest(testScheduler) {
        val checker = FakePermissionChecker()
        val viewModel = SetupViewModel(mockRepository, mockContext, checker)

        viewModel.openAccessibilitySettings()
        viewModel.openOverlayPermissionSettings()
        assertEquals(1, checker.accessibilitySettingsOpened)
        assertEquals(1, checker.overlaySettingsOpened)
    }
}