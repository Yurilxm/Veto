package com.veto.app.ui

import com.veto.app.data.VetoRepository
import com.veto.app.model.AppInfo
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito.`when`
import org.mockito.Mockito.mock
import org.mockito.kotlin.wheneverBlocking

/**
 * Testes JVM da tela principal: busca, limpeza da busca, filtro por aba,
 * feedback de bloqueio/desbloqueio e o status de proteção (Ativo vs
 * Pendente de permissão) — nunca falso positivo de segurança.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModelTest {

    private val testScheduler = TestCoroutineScheduler()
    private val testDispatcher = UnconfinedTestDispatcher(testScheduler)
    private lateinit var mockRepository: VetoRepository
    private lateinit var fakeChecker: FakePermissionChecker

    /** Apps "instalados"; o teste pode trocar a lista ou fazê-la falhar. */
    private var installed: () -> List<AppInfo> = { listOf(AppInfo("com.alpha", "Alpha"), AppInfo("com.beta", "Beta")) }

    /** Set "persistido" que o repositório mockado expõe — mutável pelo teste. */
    private val blockedAppsFlow = MutableStateFlow<Set<String>>(emptySet())

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        mockRepository = mock(VetoRepository::class.java)
        fakeChecker = FakePermissionChecker()

        `when`(mockRepository.observeBlockedApps()).thenReturn(blockedAppsFlow)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun createViewModel(
        checker: FakePermissionChecker? = fakeChecker
    ): MainViewModel {
        val safeChecker = checker
        return MainViewModel(mockRepository, { installed() }, safeChecker, testDispatcher).also { it.refreshApps() }
    }

    // ------------------------------------------------------------------ busca

    @Test
    fun testSetSearchQuery() = runTest(testScheduler) {
        val viewModel = createViewModel()
        // searchQuery is debounced; use internal _searchQuery for immediate value
        assertEquals("", viewModel.searchQuery.value)

        viewModel.setSearchQuery("whats")
        testScheduler.advanceTimeBy(300) // wait for debounce
        assertEquals("whats", viewModel.searchQuery.value)
    }

    @Test
    fun testClearSearchQuery() = runTest(testScheduler) {
        val viewModel = createViewModel()
        viewModel.setSearchQuery("whats")
        testScheduler.advanceTimeBy(300)
        viewModel.setSearchQuery("")
        testScheduler.advanceTimeBy(300)
        assertEquals("", viewModel.searchQuery.value)
    }

    @Test
    fun testFilterBySearchQuery() = runTest(testScheduler) {
        val viewModel = createViewModel()
        // Assinante ativa: o stateIn(WhileSubscribed) precisa de alguém escutando
        // para manter o pipeline upstream vivo; assertions leem o estado (.value),
        // que o combine atualiza de forma síncrona no dispatcher unconfined.
        viewModel.filteredApps.onEach { }.launchIn(backgroundScope)
        advanceUntilIdle()

        // Carregou a lista: Alpha e Beta (app sem launcher fica de fora)
        assertEquals(listOf("Alpha", "Beta"), viewModel.filteredApps.value.map { it.label })

        viewModel.setSearchQuery("alph")
        testScheduler.advanceTimeBy(300) // wait for debounce
        advanceUntilIdle() // let combine process the debounced value
        assertEquals(listOf("Alpha"), viewModel.filteredApps.value.map { it.label })

        viewModel.setSearchQuery("zzz")
        testScheduler.advanceTimeBy(300)
        advanceUntilIdle()
        assertTrue(viewModel.filteredApps.value.isEmpty())

        // Limpar a busca restaura a lista completa
        viewModel.setSearchQuery("")
        testScheduler.advanceTimeBy(300)
        advanceUntilIdle()
        assertEquals(listOf("Alpha", "Beta"), viewModel.filteredApps.value.map { it.label })
    }

    // ------------------------------------------------------------------ abas

    @Test
    fun testTabSelectionFiltersBlockedApps() = runTest(testScheduler) {
        val viewModel = createViewModel()
        viewModel.filteredApps.onEach { }.launchIn(backgroundScope)
        advanceUntilIdle()

        assertEquals(listOf("Alpha", "Beta"), viewModel.filteredApps.value.map { it.label })

        // App bloqueado sai da aba "Desbloqueados"
        blockedAppsFlow.value = setOf("com.alpha")
        advanceUntilIdle()
        assertEquals(listOf("Beta"), viewModel.filteredApps.value.map { it.label })

        // ...e aparece na aba "Bloqueados"
        viewModel.setSelectedTab(MainViewModel.AppTab.BLOCKED)
        assertEquals(listOf("Alpha"), viewModel.filteredApps.value.map { it.label })
    }

    // ------------------------------------------------------------------ feedback

    @Test
    fun testToggleEmitsBlockedFeedback() = runTest(testScheduler) {
        wheneverBlocking { mockRepository.toggleAppBlocked("com.alpha") }.thenReturn(true)
        val viewModel = createViewModel()

        // Coletor unconfined: assina o SharedFlow imediatamente (sem replay,
        // um tryEmit sem assinante ativo seria descartado silenciosamente).
        val feedbacks = mutableListOf<AppBlockedFeedback>()
        val collector = launch(testDispatcher) { viewModel.feedback.collect { feedbacks.add(it) } }

        viewModel.toggleAppBlocked(AppInfo("com.alpha", "Alpha"))
        advanceUntilIdle()

        assertEquals(1, feedbacks.size)
        assertEquals("Alpha", feedbacks[0].appLabel)
        assertTrue(feedbacks[0].isNowBlocked)
        collector.cancel()
    }

    @Test
    fun testToggleEmitsUnblockedFeedback() = runTest(testScheduler) {
        wheneverBlocking { mockRepository.toggleAppBlocked("com.alpha") }.thenReturn(false)
        val viewModel = createViewModel()

        val feedbacks = mutableListOf<AppBlockedFeedback>()
        val collector = launch(testDispatcher) { viewModel.feedback.collect { feedbacks.add(it) } }

        viewModel.toggleAppBlocked(AppInfo("com.alpha", "Alpha"))
        advanceUntilIdle()

        assertEquals(1, feedbacks.size)
        assertFalse(feedbacks[0].isNowBlocked)
        collector.cancel()
    }

    // ------------------------------------------------------- status de proteção

    @Test
    fun testSemCheckerStatusPermanecePendenteSemCrash() = runTest(testScheduler) {
        val viewModel = createViewModel(checker = null)
        // Sem checker o default é pendente — nunca "ativo" por engano
        assertEquals(ProtectionStatus.PENDENTE_AMBAS, viewModel.protectionStatus.value)
    }

    @Test
    fun testStatusAtivoComPermissoesConcedidas() = runTest(testScheduler) {
        fakeChecker.accessibilityEnabled = true
        fakeChecker.overlayGranted = true
        val viewModel = createViewModel()
        assertEquals(ProtectionStatus.ATIVO, viewModel.protectionStatus.value)
    }

    @Test
    fun testStatusPendenteAcessibilidade() = runTest(testScheduler) {
        fakeChecker.accessibilityEnabled = false
        fakeChecker.overlayGranted = true
        val viewModel = createViewModel()
        assertEquals(ProtectionStatus.PENDENTE_ACESSIBILIDADE, viewModel.protectionStatus.value)
    }

    @Test
    fun testStatusAtivoSemAcessibilidadeComAcessoAoUso() = runTest(testScheduler) {
        fakeChecker.usageAccessGranted = true
        fakeChecker.overlayGranted = true
        assertEquals(ProtectionStatus.ATIVO, createViewModel().protectionStatus.value)
        fakeChecker.overlayGranted = false
        assertEquals(ProtectionStatus.PENDENTE_OVERLAY, createViewModel().protectionStatus.value)
    }

    @Test
    fun testStatusPendenteOverlay() = runTest(testScheduler) {
        fakeChecker.accessibilityEnabled = true
        fakeChecker.overlayGranted = false
        val viewModel = createViewModel()
        assertEquals(ProtectionStatus.PENDENTE_OVERLAY, viewModel.protectionStatus.value)
    }

    @Test
    fun testStatusPendenteAmbas() = runTest(testScheduler) {
        val viewModel = createViewModel()
        assertEquals(ProtectionStatus.PENDENTE_AMBAS, viewModel.protectionStatus.value)
    }

    @Test
    fun testRefreshPermissionsReavaliaAposConcessao() = runTest(testScheduler) {
        val viewModel = createViewModel()
        assertEquals(ProtectionStatus.PENDENTE_AMBAS, viewModel.protectionStatus.value)

        // Usuário concedeu as permissões nas configurações do sistema e voltou
        fakeChecker.accessibilityEnabled = true
        fakeChecker.overlayGranted = true
        viewModel.refreshPermissions()

        assertEquals(ProtectionStatus.ATIVO, viewModel.protectionStatus.value)
    }

    @Test
    fun testAbrirConfiguracoesChamaOChecker() = runTest(testScheduler) {
        val viewModel = createViewModel()
        viewModel.openAccessibilitySettings()
        viewModel.openOverlayPermissionSettings()
        assertEquals(1, fakeChecker.accessibilitySettingsOpened)
        assertEquals(1, fakeChecker.overlaySettingsOpened)
    }

    // ------------------------------------------------------------------ lista de apps

    @Test
    fun testAppInstaladoDepoisApareceAoVoltarParaATela() = runTest(testScheduler) {
        val viewModel = createViewModel()
        installed = { listOf(AppInfo("com.novo", "Novo")) }
        viewModel.refreshApps()
        advanceUntilIdle()
        assertEquals(listOf("com.novo"), viewModel.apps.value.map { it.packageName })
    }

    @Test
    fun testFalhaAoListarMostraErroEPermiteTentarDeNovo() = runTest(testScheduler) {
        val normal = installed
        installed = { throw RuntimeException("Package manager has died") }
        val viewModel = createViewModel()
        advanceUntilIdle()
        assertEquals("Não foi possível carregar os apps.", viewModel.error.value)
        assertFalse(viewModel.isLoading.value)

        installed = normal
        viewModel.refreshApps()
        advanceUntilIdle()
        assertEquals(null, viewModel.error.value)
    }

    @Test
    fun testFalhaAoSalvarBloqueioAvisa() = runTest(testScheduler) {
        wheneverBlocking { mockRepository.toggleAppBlocked("com.alpha") }.thenAnswer { throw java.io.IOException() }
        val viewModel = createViewModel()
        var avisos = 0
        val job = viewModel.saveFailed.onEach { avisos++ }.launchIn(this)
        advanceUntilIdle() // assina antes da emissão
        viewModel.toggleAppBlocked(AppInfo("com.alpha", "Alpha"))
        advanceUntilIdle()
        assertEquals(1, avisos)
        job.cancel()
    }
}
