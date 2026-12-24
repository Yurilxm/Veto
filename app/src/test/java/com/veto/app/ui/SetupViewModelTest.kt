package com.veto.app.ui

import android.content.Context
import com.veto.app.data.FakeSharedPreferences
import com.veto.app.data.VetoRepository
import com.veto.app.model.AppInfo
import com.veto.app.util.SecurityUtils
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

@OptIn(ExperimentalCoroutinesApi::class)
class SetupViewModelTest {
    private val testScheduler = TestCoroutineScheduler()
    private val testDispatcher = UnconfinedTestDispatcher(testScheduler)
    private lateinit var prefs: FakeSharedPreferences
    private lateinit var repository: VetoRepository
    private var installed: () -> List<AppInfo> = { listOf(AppInfo("com.a", "A")) }

    @Before
    fun setup() {
        prefs = FakeSharedPreferences()
        repository = VetoRepository(mock(Context::class.java), prefs, ioDispatcher = testDispatcher)
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun createViewModel(checker: FakePermissionChecker? = null) =
        SetupViewModel(repository, { installed() }, checker, testDispatcher)

    @Test
    fun testInitialState() = runTest(testScheduler) {
        val viewModel = createViewModel()

        assertEquals(LockType.NONE, viewModel.lockType.value)
        assertEquals("", viewModel.pin.value)
        assertEquals("", viewModel.confirmPin.value)
        assertTrue(viewModel.pattern.value.isEmpty())
        assertTrue(viewModel.confirmPattern.value.isEmpty())
        assertNull(viewModel.recoveryCode.value)
        assertNull(viewModel.error.value)
        // Instalação nova começa na tela de boas-vindas (o fallback para
        // CHOOSE_LOCK_TYPE só se aplica quando há config salva com etapa inválida,
        // coberto por testSetupStepInvalidFallsBackToChooseLockType).
        assertEquals(SetupViewModel.SetupStep.WELCOME, viewModel.currentStep.value)
        assertFalse(viewModel.isSetupComplete.value)
    }

    @Test
    fun testSelectPinLockType() = runTest(testScheduler) {
        val viewModel = createViewModel()

        viewModel.selectLockType(LockType.PIN)
        assertEquals(LockType.PIN, viewModel.lockType.value)
        assertEquals(SetupViewModel.SetupStep.ENTER_PIN, viewModel.currentStep.value)
    }

    @Test
    fun testSelectPatternLockType() = runTest(testScheduler) {
        val viewModel = createViewModel()

        viewModel.selectLockType(LockType.PATTERN)
        assertEquals(LockType.PATTERN, viewModel.lockType.value)
        assertEquals(SetupViewModel.SetupStep.DRAW_PATTERN, viewModel.currentStep.value)
    }

    @Test
    fun testPinEntryFlow() = runTest(testScheduler) {
        val viewModel = createViewModel()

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
        val viewModel = createViewModel()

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
        val viewModel = createViewModel()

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
        val viewModel = createViewModel()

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
        val viewModel = createViewModel()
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
        val viewModel = createViewModel()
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
        val viewModel = createViewModel()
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
        repository.saveSetupStep("ENTER_PIN")

        val viewModel = createViewModel()
        advanceUntilIdle()

        assertEquals(LockType.PIN, viewModel.lockType.value)
        assertEquals(SetupViewModel.SetupStep.ENTER_PIN, viewModel.currentStep.value)
    }

    @Test
    fun testSetupStepInvalidFallsBackToChooseLockType() = runTest(testScheduler) {
        repository.saveSetupStep("ETAPA_INVALIDA")

        val viewModel = createViewModel()
        advanceUntilIdle()

        assertEquals(SetupViewModel.SetupStep.CHOOSE_LOCK_TYPE, viewModel.currentStep.value)
    }

    @Test
    fun testBlockedAppsRestoredOnReopen() = runTest(testScheduler) {
        repository.saveBlockedApps(setOf("com.a", "com.b"))

        val viewModel = createViewModel()
        // loadBlockedApps roda em Dispatchers.IO (thread real): aguarda concluída
        val start = System.currentTimeMillis()
        while (viewModel.blockedApps.value.isEmpty() && System.currentTimeMillis() - start < 2000) {
            Thread.sleep(20)
        }

        assertEquals(setOf("com.a", "com.b"), viewModel.blockedApps.value)
    }

    @Test
    fun testHydratedFlagSetAfterLoad() = runTest(testScheduler) {
        val viewModel = createViewModel()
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
        val viewModel = createViewModel(checker)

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
        val viewModel = createViewModel(checker)

        viewModel.onNext() // -> PERMISSIONS
        viewModel.onNext() // -> CHOOSE_LOCK_TYPE
        assertNull(viewModel.error.value)
        assertEquals(SetupViewModel.SetupStep.CHOOSE_LOCK_TYPE, viewModel.currentStep.value)
    }

    @Test
    fun testOnboardingNaoAvancaComApenasUmaPermissao() = runTest(testScheduler) {
        val checker = FakePermissionChecker(accessibilityEnabled = true, overlayGranted = false)
        val viewModel = createViewModel(checker)

        viewModel.onNext() // -> PERMISSIONS
        viewModel.onNext()
        assertEquals(SetupViewModel.SetupStep.PERMISSIONS, viewModel.currentStep.value)
        assertNotNull(viewModel.error.value)
    }

    @Test
    fun testRefreshPermissionsRefleteEstadoDoSistema() = runTest(testScheduler) {
        val checker = FakePermissionChecker(accessibilityEnabled = false, overlayGranted = false)
        val viewModel = createViewModel(checker)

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
        val viewModel = createViewModel(checker)

        viewModel.openAccessibilitySettings()
        viewModel.openOverlayPermissionSettings()
        assertEquals(1, checker.accessibilitySettingsOpened)
        assertEquals(1, checker.overlaySettingsOpened)
    }

    // --- Retomada após o processo morrer no meio do setup ---

    @Test
    fun testRetomadaNuncaPulaACriacaoDaCredencial() = runTest(testScheduler) {
        val esperado = mapOf(
            "WELCOME" to SetupViewModel.SetupStep.WELCOME,
            "PERMISSIONS" to SetupViewModel.SetupStep.PERMISSIONS,
            "CHOOSE_LOCK_TYPE" to SetupViewModel.SetupStep.CHOOSE_LOCK_TYPE,
            "ENTER_PIN" to SetupViewModel.SetupStep.ENTER_PIN,
            "CONFIRM_PIN" to SetupViewModel.SetupStep.ENTER_PIN,
            "DRAW_PATTERN" to SetupViewModel.SetupStep.DRAW_PATTERN,
            "CONFIRM_PATTERN" to SetupViewModel.SetupStep.DRAW_PATTERN,
            "SHOW_RECOVERY_CODE" to SetupViewModel.SetupStep.CHOOSE_LOCK_TYPE,
            "CONFIRM_RECOVERY_CODE" to SetupViewModel.SetupStep.CHOOSE_LOCK_TYPE, // versão antiga
            "SELECT_APPS" to SetupViewModel.SetupStep.CHOOSE_LOCK_TYPE,
            "COMPLETE" to SetupViewModel.SetupStep.CHOOSE_LOCK_TYPE
        )
        esperado.forEach { (salva, etapa) ->
            repository.saveSetupStep(salva)
            assertEquals(salva, etapa, createViewModel().currentStep.value)
        }
    }

    @Test
    fun testSetupRetomadoEmEnterPinSalvaOPin() = runTest(testScheduler) {
        repository.saveSetupStep("ENTER_PIN")
        val viewModel = createViewModel()
        concluirComPin(viewModel, "1234")

        val config = repository.getLockConfig()
        assertEquals(LockType.PIN, config.lockType)
        assertTrue(SecurityUtils.verifyPin("1234", config.pinHash, config.pinSalt))
        assertTrue(config.isSetupComplete)
        assertEquals(setOf("com.a"), repository.getBlockedApps())
    }

    @Test
    fun testCodigoExibidoEhOQueFicaValendo() = runTest(testScheduler) {
        val viewModel = createViewModel()
        viewModel.selectLockType(LockType.PIN)
        viewModel.updatePin("1234"); viewModel.onNext()
        viewModel.updateConfirmPin("1234"); viewModel.onNext()
        val codigo = viewModel.recoveryCode.value!!
        viewModel.onNext()
        viewModel.toggleBlockedApp("com.a"); viewModel.onNext()
        advanceUntilIdle()

        val config = repository.getLockConfig()
        assertTrue(SecurityUtils.verifyRecoveryCode(codigo, config.recoveryCodeHash, config.recoveryCodeSalt))
    }

    // --- Entradas inválidas ---

    @Test
    fun testPinInvalidoNaoAvanca() = runTest(testScheduler) {
        val viewModel = createViewModel()
        viewModel.selectLockType(LockType.PIN)
        listOf("", "123", "12.-", "abcd", "123456789", "١٢٣٤").forEach {
            viewModel.updatePin(it)
            viewModel.onNext()
            assertEquals(it, SetupViewModel.SetupStep.ENTER_PIN, viewModel.currentStep.value)
            assertNotNull(viewModel.error.value)
        }
    }

    @Test
    fun testConfirmacaoErradaPodeSerRefeita() = runTest(testScheduler) {
        val certo = listOf(PatternPoint(0, 0), PatternPoint(1, 0), PatternPoint(2, 0), PatternPoint(2, 1))
        val viewModel = createViewModel()
        viewModel.selectLockType(LockType.PATTERN)
        viewModel.updatePattern(certo); viewModel.onNext()
        viewModel.updateConfirmPattern(certo.reversed()); viewModel.onNext()
        assertTrue(viewModel.confirmPattern.value.isEmpty())

        viewModel.updateConfirmPattern(certo); viewModel.onNext()
        assertEquals(SetupViewModel.SetupStep.SHOW_RECOVERY_CODE, viewModel.currentStep.value)
    }

    @Test
    fun testVoltarFuncionaEmTodasAsEtapas() = runTest(testScheduler) {
        val viewModel = createViewModel()
        viewModel.selectLockType(LockType.PIN)
        viewModel.updatePin("1234"); viewModel.onNext()
        viewModel.updateConfirmPin("1234"); viewModel.onNext()
        viewModel.onNext()
        val visitadas = mutableListOf(viewModel.currentStep.value)
        while (viewModel.currentStep.value != SetupViewModel.SetupStep.WELCOME && visitadas.size < 10) {
            viewModel.onBack()
            visitadas += viewModel.currentStep.value
        }
        assertEquals(
            listOf("SELECT_APPS", "SHOW_RECOVERY_CODE", "CHOOSE_LOCK_TYPE", "PERMISSIONS", "WELCOME"),
            visitadas.map { it.name }
        )
    }

    // --- Falhas ---

    @Test
    fun testFalhaAoSalvarMostraErroENaoConclui() = runTest(testScheduler) {
        val viewModel = createViewModel()
        viewModel.selectLockType(LockType.PIN)
        viewModel.updatePin("1234"); viewModel.onNext()
        viewModel.updateConfirmPin("1234"); viewModel.onNext()
        viewModel.onNext()
        viewModel.toggleBlockedApp("com.a")
        prefs.failCommits = true
        viewModel.onNext(); advanceUntilIdle()
        assertFalse(viewModel.isSetupComplete.value)
        assertNotNull(viewModel.error.value)

        prefs.failCommits = false
        viewModel.onNext(); advanceUntilIdle()
        assertTrue(viewModel.isSetupComplete.value)
    }

    @Test
    fun testFalhaAoListarAppsNaoTravaATela() = runTest(testScheduler) {
        installed = { throw RuntimeException("Package manager has died") }
        val viewModel = createViewModel()
        viewModel.selectLockType(LockType.PIN)
        viewModel.updatePin("1234"); viewModel.onNext()
        viewModel.updateConfirmPin("1234"); viewModel.onNext()
        viewModel.onNext(); advanceUntilIdle()
        assertFalse(viewModel.isLoadingApps.value)
        assertNotNull(viewModel.error.value)
    }

    @Test
    fun testResetVoltaAoInicioNaMesmaSessao() = runTest(testScheduler) {
        val viewModel = createViewModel()
        concluirComPin(viewModel, "1234")
        assertEquals(SetupViewModel.SetupStep.COMPLETE, viewModel.currentStep.value)

        repository.clearAllData()
        assertEquals(SetupViewModel.SetupStep.WELCOME, viewModel.currentStep.value)
        assertTrue(viewModel.blockedApps.value.isEmpty())
        assertFalse(viewModel.isSetupComplete.value)
    }

    private fun kotlinx.coroutines.test.TestScope.concluirComPin(viewModel: SetupViewModel, pin: String) {
        if (viewModel.currentStep.value != SetupViewModel.SetupStep.ENTER_PIN) viewModel.selectLockType(LockType.PIN)
        viewModel.updatePin(pin); viewModel.onNext()
        viewModel.updateConfirmPin(pin); viewModel.onNext()
        viewModel.onNext()
        viewModel.toggleBlockedApp("com.a"); viewModel.onNext()
        advanceUntilIdle()
    }

    // --- Busca na escolha de apps ---

    private fun kotlinx.coroutines.test.TestScope.naEscolhaDeApps(): SetupViewModel {
        installed = { listOf(AppInfo("com.itau", "Itaú"), AppInfo("com.gallery", "Fotos"), AppInfo("com.zap", "WhatsApp")) }
        val viewModel = createViewModel()
        viewModel.selectLockType(LockType.PIN)
        viewModel.updatePin("1234"); viewModel.onNext()
        viewModel.updateConfirmPin("1234"); viewModel.onNext()
        viewModel.onNext()
        advanceUntilIdle()
        return viewModel
    }

    @Test
    fun testBuscaFiltraPorNomeOuPacote() = runTest(testScheduler) {
        val viewModel = naEscolhaDeApps()
        listOf(
            "" to 3, "  " to 3, "itau" to 1, "ITAÚ" to 1, "gallery" to 1, " whats " to 1, "com." to 3, "nada" to 0
        ).forEach { (busca, quantos) ->
            viewModel.setSearchQuery(busca)
            assertEquals("busca '$busca'", quantos, viewModel.visibleApps.value.size)
        }
    }

    @Test
    fun testBuscaNaoPerdeASelecaoESelecionarTodosAgeNosVisiveis() = runTest(testScheduler) {
        val viewModel = naEscolhaDeApps()
        viewModel.toggleBlockedApp("com.zap")
        viewModel.setSearchQuery("fotos")
        viewModel.setVisibleBlocked(true)
        assertEquals(setOf("com.zap", "com.gallery"), viewModel.blockedApps.value)
        viewModel.setVisibleBlocked(false)
        assertEquals(setOf("com.zap"), viewModel.blockedApps.value)

        viewModel.onNext(); advanceUntilIdle()
        assertEquals("salva o que a busca escondia", setOf("com.zap"), repository.getBlockedApps())
    }

    // --- Permissões guiadas ---

    @Test
    fun testConcederNasConfiguracoesTrazOVetoDeVolta() = runTest(testScheduler) {
        val checker = FakePermissionChecker()
        val viewModel = createViewModel(checker)
        viewModel.onNext()

        checker.accessibilityEnabled = true
        checker.notifyChange()
        assertTrue("estado em tempo real", viewModel.permissions.value.accessibilityEnabled)
        assertEquals("não partiu do setup: não puxa a tela", 0, checker.returnedToApp)

        viewModel.openOverlayPermissionSettings()
        checker.notifyChange() // mudança sem concessão
        assertEquals(0, checker.returnedToApp)
        checker.overlayGranted = true
        checker.notifyChange()
        checker.notifyChange()
        assertEquals("insiste até a tela voltar", 2, checker.returnedToApp)

        viewModel.refreshPermissions() // tela visível
        checker.notifyChange()
        assertEquals("depois disso não puxa mais", 2, checker.returnedToApp)
    }

    @Test
    fun testPodeSeguirSemPermissoes() = runTest(testScheduler) {
        val viewModel = createViewModel(FakePermissionChecker())
        viewModel.skipPermissions()
        assertEquals("só vale na etapa de permissões", SetupViewModel.SetupStep.WELCOME, viewModel.currentStep.value)
        viewModel.onNext()
        viewModel.skipPermissions()
        assertEquals(SetupViewModel.SetupStep.CHOOSE_LOCK_TYPE, viewModel.currentStep.value)
    }

    @Test
    fun testAcessoAoUsoSubstituiAAcessibilidade() = runTest(testScheduler) {
        val checker = FakePermissionChecker(overlayGranted = true)
        val viewModel = createViewModel(checker)
        viewModel.onNext()
        viewModel.openUsageAccessSettings()
        checker.usageAccessGranted = true
        checker.notifyChange()
        assertEquals("volta sozinho", 1, checker.returnedToApp)
        viewModel.onNext()
        assertEquals(SetupViewModel.SetupStep.CHOOSE_LOCK_TYPE, viewModel.currentStep.value)
    }
}
