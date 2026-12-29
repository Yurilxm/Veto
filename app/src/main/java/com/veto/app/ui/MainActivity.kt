package com.veto.app.ui

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.veto.app.VetoApplication
import com.veto.app.model.LockType
import com.veto.app.ui.theme.Theme
import com.veto.app.util.InstalledApps
import com.veto.app.util.SystemPermissionChecker

class MainActivity : ComponentActivity() {

    // Sem DI: as dependências usam o contexto da aplicação, nunca o da Activity,
    // porque os ViewModels sobrevivem a ela.
    private val factory by lazy {
        val app = application as VetoApplication
        val permissions = SystemPermissionChecker(app)
        val installedApps = InstalledApps(app)
        viewModelFactory {
            initializer { SetupViewModel(app.repository, installedApps, permissions) }
            initializer { MainViewModel(app.repository, installedApps, permissions, app.monitorHealth, app::syncUsageMonitor) }
            initializer { SettingsViewModel(app.repository, permissions) }
            initializer { PinGateViewModel(app.repository, app.clock) }
        }
    }

    private val pinGateViewModel: PinGateViewModel by viewModels { factory }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // PIN e código de recuperação aparecem aqui: sem capturas nem prévia em Recentes
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        val repository = (application as VetoApplication).repository
        setContent {
            Theme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    val setupComplete by repository.setupCompleteFlow.collectAsState()
                    val config by repository.lockConfigFlow.collectAsState()
                    val unlocked by pinGateViewModel.unlocked.collectAsState()
                    val requiresUnlock = setupComplete && config.lockType != LockType.NONE
                    val navState = rememberSaveableStateHolder()

                    // Quem está dentro sem precisar da trava (setup ou "Nenhum")
                    // não deve ser barrado no instante em que cria uma credencial.
                    LaunchedEffect(requiresUnlock, unlocked) {
                        if (!requiresUnlock && !unlocked) pinGateViewModel.markUnlocked()
                    }

                    when {
                        !setupComplete -> {
                            LaunchedEffect(Unit) { navState.removeState(NAV_KEY) }
                            SetupScreen(viewModel(factory = factory))
                        }
                        requiresUnlock && !unlocked -> PinGateScreen(pinGateViewModel)
                        // Guarda a tela atual enquanto a trava aparece por cima
                        else -> navState.SaveableStateProvider(NAV_KEY) { VetoNavHost() }
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // Garante que o monitor esteja rodando se o sistema o tiver encerrado
        (application as VetoApplication).syncUsageMonitor()
    }

    override fun onStop() {
        super.onStop()
        // Saiu do Veto: pede a credencial na volta. Girar a tela não conta.
        if (!isChangingConfigurations) pinGateViewModel.lock()
    }

    @Composable
    private fun VetoNavHost() {
        val navController = rememberNavController()
        NavHost(navController, startDestination = "main") {
            composable("main") {
                MainScreen(
                    viewModel = viewModel(this@MainActivity, factory = factory),
                    onSettingsClick = { navController.navigate("settings") { launchSingleTop = true } }
                )
            }
            composable("settings") {
                SettingsScreen(
                    viewModel = viewModel(this@MainActivity, factory = factory),
                    // Chave própria: confirmar a identidade aqui não mexe na trava do app
                    confirmViewModel = viewModel(this@MainActivity, key = "confirm", factory = factory),
                    onBackClick = { navController.popBackStack() }
                )
            }
        }
    }

    private companion object {
        const val NAV_KEY = "nav"
    }
}
