package com.veto.app.ui

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.Factory
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.veto.app.VetoApplication
import com.veto.app.data.VetoRepository
import com.veto.app.model.LockType
import com.veto.app.service.AppMonitorService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val repository: VetoRepository by lazy { (application as VetoApplication).repository }

    private val permissionChecker: PermissionChecker by lazy {
        object : PermissionChecker {
            override fun isAccessibilityServiceEnabled(): Boolean {
                // Use PackageManager for more reliable check (works across API levels)
                val pm = packageManager
                try {
                    val serviceInfo = pm.getServiceInfo(
                        android.content.ComponentName(this@MainActivity, AppMonitorService::class.java),
                        PackageManager.GET_META_DATA
                    )
                    val enabledServices = Settings.Secure.getString(
                        contentResolver,
                        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
                    ) ?: ""
                    // Check if our service component is in the enabled list
                    // ServiceInfo has name and packageName; componentName is packageName/name
                    val componentName = "${serviceInfo.packageName}/${serviceInfo.name}"
                    return enabledServices.contains(componentName)
                } catch (e: PackageManager.NameNotFoundException) {
                    // Fallback to string containment
                    val enabled = Settings.Secure.getString(
                        contentResolver,
                        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
                    ) ?: ""
                    return enabled.contains("com.veto.app.service.AppMonitorService")
                }
            }

            override fun isOverlayPermissionGranted(): Boolean =
                Settings.canDrawOverlays(this@MainActivity)

            override fun openAccessibilitySettings() {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }

            override fun openOverlayPermissionSettings() {
                startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        android.net.Uri.parse("package:" + this@MainActivity.packageName)
                    )
                )
            }
        }
    }

    private val setupViewModel: SetupViewModel by viewModels { SetupViewModelFactory(repository, this, permissionChecker) }
    private val mainViewModel: MainViewModel by viewModels { MainViewModelFactory(repository, this, permissionChecker) }
    private val settingsViewModel: SettingsViewModel by viewModels { SettingsViewModelFactory(repository, this) }
    private val pinGateViewModel: PinGateViewModel by viewModels { PinGateViewModelFactory(repository) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            com.veto.app.ui.theme.Theme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = androidx.compose.material3.MaterialTheme.colorScheme.surface
                ) {
                    val lockConfig by settingsViewModel.lockConfig.collectAsState()
                    var gateUnlocked by remember { mutableStateOf(false) }
                    lockConfig?.let { config ->
                        if (config.isSetupComplete && config.lockType != LockType.NONE && !gateUnlocked) {
                            // Veto próprio também precisa do PIN/padrão para abrir
                            PinGateScreen(
                                viewModel = pinGateViewModel,
                                onUnlock = { gateUnlocked = true }
                            )
                        } else {
                            MainNavHost(
                                setupViewModel = setupViewModel,
                                mainViewModel = mainViewModel,
                                settingsViewModel = settingsViewModel
                            )
                        }
                    } ?: MainNavHost(
                        setupViewModel = setupViewModel,
                        mainViewModel = mainViewModel,
                        settingsViewModel = settingsViewModel
                    )
                }
            }
        }
    }
}

class PinGateViewModelFactory(private val repository: VetoRepository) : Factory {
    override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
        @Suppress("UNCHECKED_CAST")
        return PinGateViewModel(repository) as T
    }

    @Deprecated("Use create(modelClass, extras) instead", ReplaceWith("create(modelClass, extras)"))
    override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
        return create(modelClass, CreationExtras.Empty)
    }
}

class SetupViewModelFactory(
    private val repository: VetoRepository,
    private val context: Context,
    private val permissionChecker: PermissionChecker
) : Factory {
    override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
        @Suppress("UNCHECKED_CAST")
        return SetupViewModel(repository, context, permissionChecker) as T
    }

    // Legacy create method for compatibility
    @Deprecated("Use create(modelClass, extras) instead", ReplaceWith("create(modelClass, extras)"))
    override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
        return create(modelClass, CreationExtras.Empty)
    }
}

class MainViewModelFactory(
    private val repository: VetoRepository,
    private val context: Context,
    private val permissionChecker: PermissionChecker
) : Factory {
    override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
        @Suppress("UNCHECKED_CAST")
        return MainViewModel(repository, context, permissionChecker) as T
    }

    // Legacy create method for compatibility
    @Deprecated("Use create(modelClass, extras) instead", ReplaceWith("create(modelClass, extras)"))
    override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
        return create(modelClass, CreationExtras.Empty)
    }
}

class SettingsViewModelFactory(private val repository: VetoRepository, private val context: Context) : Factory {
    override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
        @Suppress("UNCHECKED_CAST")
        return SettingsViewModel(repository, context) as T
    }

    // Legacy create method for compatibility
    @Deprecated("Use create(modelClass, extras) instead", ReplaceWith("create(modelClass, extras)"))
    override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
        return create(modelClass, CreationExtras.Empty)
    }
}

@androidx.compose.runtime.Composable
fun MainNavHost(
    setupViewModel: SetupViewModel,
    mainViewModel: MainViewModel,
    settingsViewModel: SettingsViewModel
) {
    val navController = androidx.navigation.compose.rememberNavController()
    val navHostController = navController

    val isSetupComplete by setupViewModel.isSetupComplete.collectAsState()
    val isHydrated by setupViewModel.isHydrated.collectAsState()

    if (!isHydrated) {
        androidx.compose.material3.CircularProgressIndicator(
            modifier = Modifier.fillMaxSize().padding(16.dp)
        )
        return
    }

    NavHost(navHostController, startDestination = if (isSetupComplete) "main" else "setup") {
        composable("setup") {
            SetupScreen(
                viewModel = setupViewModel,
                onSetupComplete = {
                    navHostController.navigate("main") {
                        popUpTo("setup") { inclusive = true }
                    }
                }
            )
        }

        composable("main") {
            MainScreen(
                viewModel = mainViewModel,
                onSettingsClick = { navHostController.navigate("settings") }
            )
        }

        composable("settings") {
            SettingsScreen(
                viewModel = settingsViewModel,
                onBackClick = { navHostController.popBackStack() },
                onOpenAccessibilitySettings = { settingsViewModel.openAccessibilitySettings() },
                onOpenOverlaySettings = { settingsViewModel.openOverlayPermissionSettings() },
                onOpenDeviceAdminSettings = { settingsViewModel.openDeviceAdminSettings() },
                onOpenBatteryOptimizationSettings = { settingsViewModel.openBatteryOptimizationSettings() },
                onChangeLockType = { /* diálogo dentro da SettingsScreen */ },
                onChangeUnlockDuration = { /* diálogo dentro da SettingsScreen */ },
                onChangeRecoveryCode = { /* diálogo dentro da SettingsScreen */ },
                onVerifyRecoveryCode = { /* diálogo dentro da SettingsScreen */ }
            )
        }

        // Dialog destinations would go here in a real app
        // For simplicity, we use AlertDialogs within SettingsScreen
    }

    // Quando o setup é concluído dentro da sessão, navega para fora da
    // tela de setup fora da composição (não é efeito colateral dentro do build).
    LaunchedEffect(isSetupComplete) {
        if (isSetupComplete) {
            navHostController.navigate("main") {
                popUpTo("setup") { inclusive = true }
            }
        }
    }
}