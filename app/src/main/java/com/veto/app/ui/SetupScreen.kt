package com.veto.app.ui

import android.content.Context
import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.wrapContentSize
import com.veto.app.R
import com.veto.app.model.LockType
import com.veto.app.model.PatternPoint
import com.veto.app.ui.component.PinDotsDisplay
import com.veto.app.ui.component.PatternGrid

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetupScreen(
    viewModel: SetupViewModel,
    onSetupComplete: () -> Unit
) {
    val lockType by viewModel.lockType.collectAsState()
    val pin by viewModel.pin.collectAsState()
    val confirmPin by viewModel.confirmPin.collectAsState()
    val pattern by viewModel.pattern.collectAsState()
    val confirmPattern by viewModel.confirmPattern.collectAsState()
    val recoveryCode by viewModel.recoveryCode.collectAsState()
    val error by viewModel.error.collectAsState()
    val currentStep by viewModel.currentStep.collectAsState()
    val isSetupComplete by viewModel.isSetupComplete.collectAsState()
    val context = LocalContext.current

    var showPin by remember { mutableStateOf(false) }
    var showConfirmPin by remember { mutableStateOf(false) }

    LaunchedEffect(isSetupComplete) {
        if (isSetupComplete) {
            onSetupComplete()
        }
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        TopAppBar(
            title = { Text(stringResource(R.string.setup_title)) },
            modifier = Modifier.fillMaxWidth(),
            navigationIcon = {
                if (currentStep != SetupViewModel.SetupStep.WELCOME) {
                    IconButton(onClick = { viewModel.onBack() }) {
                        Icon(Icons.Default.ArrowBack, contentDescription = stringResource(R.string.content_description_back))
                    }
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = androidx.compose.material3.MaterialTheme.colorScheme.surface)
        )

        when (currentStep) {
            SetupViewModel.SetupStep.WELCOME -> WelcomeScreen(viewModel)
            SetupViewModel.SetupStep.PERMISSIONS -> PermissionsScreen(viewModel)
            SetupViewModel.SetupStep.CHOOSE_LOCK_TYPE -> ChooseLockTypeScreen(viewModel)
            SetupViewModel.SetupStep.ENTER_PIN -> PinEntryScreen(
                title = stringResource(R.string.enter_pin),
                pin = pin,
                onPinChange = { viewModel.updatePin(it) },
                showPin = showPin,
                onShowPinChange = { showPin = it },
                error = error,
                onNext = { viewModel.onNext() }
            )
            SetupViewModel.SetupStep.CONFIRM_PIN -> PinEntryScreen(
                title = stringResource(R.string.confirm_pin),
                pin = confirmPin,
                onPinChange = { viewModel.updateConfirmPin(it) },
                showPin = showConfirmPin,
                onShowPinChange = { showConfirmPin = it },
                error = error,
                onNext = { viewModel.onNext() }
            )
            SetupViewModel.SetupStep.DRAW_PATTERN -> PatternScreen(
                title = stringResource(R.string.draw_pattern),
                pattern = pattern,
                onPatternChange = { viewModel.updatePattern(it) },
                error = error,
                onNext = { viewModel.onNext() },
                context = context
            )
            SetupViewModel.SetupStep.CONFIRM_PATTERN -> PatternScreen(
                title = stringResource(R.string.confirm_pattern),
                pattern = confirmPattern,
                onPatternChange = { viewModel.updateConfirmPattern(it) },
                error = error,
                onNext = { viewModel.onNext() },
                context = context
            )
            SetupViewModel.SetupStep.SHOW_RECOVERY_CODE -> RecoveryCodeScreen(
                recoveryCode = recoveryCode ?: "",
                onNext = { viewModel.onNext() },
                context = context
            )
            SetupViewModel.SetupStep.CONFIRM_RECOVERY_CODE -> SelectAppsScreen(
                viewModel = viewModel,
                context = context
            )
            SetupViewModel.SetupStep.SELECT_APPS -> SelectAppsScreen(
                viewModel = viewModel,
                context = context
            )
            SetupViewModel.SetupStep.COMPLETE -> CircularProgressIndicator(
                modifier = Modifier.padding(16.dp)
            )
        }
    }
}

@Composable
fun WelcomeScreen(viewModel: SetupViewModel) {
    Column(
        modifier = Modifier.padding(24.dp).fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Logo do Veto
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(androidx.compose.material3.MaterialTheme.colorScheme.primary),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Lock,
                contentDescription = null,
                tint = androidx.compose.material3.MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(36.dp)
            )
        }

        Text(
            stringResource(R.string.setup_title),
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
            color = androidx.compose.material3.MaterialTheme.colorScheme.onSurface
        )
        Text(
            stringResource(R.string.setup_subtitle),
            fontSize = 15.sp,
            color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )

        // Explicação curta do que o Veto faz
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(stringResource(R.string.setup_welcome_desc), fontSize = 14.sp, color = androidx.compose.material3.MaterialTheme.colorScheme.onSurface)
            Text(stringResource(R.string.setup_welcome_desc2), fontSize = 14.sp, color = androidx.compose.material3.MaterialTheme.colorScheme.onSurface)
            Text(stringResource(R.string.setup_welcome_desc3), fontSize = 14.sp, color = androidx.compose.material3.MaterialTheme.colorScheme.onSurface)
        }

        Button(
            onClick = { viewModel.onNext() },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(stringResource(R.string.btn_avancar))
        }
    }
}

@Composable
fun PermissionsScreen(viewModel: SetupViewModel) {
    val permissions by viewModel.permissions.collectAsState()

    // Recarrega o status ao entrar na etapa e ao voltar do sistema
    LaunchedEffect(Unit) {
        viewModel.refreshPermissions()
    }

    Column(
        modifier = Modifier
            .padding(24.dp)
            .fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            stringResource(R.string.setup_permissions_title),
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            color = androidx.compose.material3.MaterialTheme.colorScheme.onSurface
        )

        // Acessibilidade: detecta quando um app abre em primeiro plano
        PermissionRow(
            title = stringResource(R.string.setup_perm_accessibility),
            description = stringResource(R.string.setup_perm_accessibility_desc),
            granted = permissions.accessibilityEnabled,
            onOpen = { viewModel.openAccessibilitySettings() }
        )

        // Overlay: permite abrir a tela de bloqueio sobre outros apps (Android 10+)
        PermissionRow(
            title = stringResource(R.string.setup_perm_overlay),
            description = stringResource(R.string.setup_perm_overlay_desc),
            granted = permissions.overlayGranted,
            onOpen = { viewModel.openOverlayPermissionSettings() }
        )

        Button(
            onClick = { viewModel.onNext() },
            enabled = permissions.accessibilityEnabled && permissions.overlayGranted,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(stringResource(R.string.btn_avancar))
        }
    }
}

@Composable
private fun PermissionRow(
    title: String,
    description: String,
    granted: Boolean,
    onOpen: () -> Unit
) {
    val colors = androidx.compose.material3.MaterialTheme.colorScheme
    val status = if (granted) "✓" else "✕"
    androidx.compose.material3.Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        color = colors.surface,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, colors.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (granted) Icons.Default.Check else Icons.Default.Close,
                    contentDescription = null,
                    tint = if (granted) colors.primary else colors.error,
                    modifier = Modifier.size(20.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface
                    )
                    Text(
                        text = description,
                        fontSize = 13.sp,
                        color = colors.onSurfaceVariant,
                        maxLines = 2
                    )
                }
                Text(
                    text = status,
                    fontSize = 14.sp,
                    color = if (granted) colors.primary else colors.error
                )
            }
            Text(
                text = if (granted) stringResource(R.string.setup_perm_status_granted)
                else stringResource(R.string.setup_perm_status_pending),
                fontSize = 13.sp,
                color = colors.onSurfaceVariant
            )
            if (!granted) {
                TextButton(
                    onClick = onOpen,
                    modifier = Modifier.padding(top = 4.dp)
                ) {
                    Text(stringResource(R.string.setup_perm_action))
                }
            }
        }
    }
}

@Composable
fun ChooseLockTypeScreen(viewModel: SetupViewModel) {
    val lockType by viewModel.lockType.collectAsState()
    Column(
        modifier = Modifier.padding(24.dp).fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            stringResource(R.string.setup_subtitle),
            fontSize = 18.sp,
            color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            stringResource(R.string.choose_lock_type),
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium
        )

        LockTypeOption(
            icon = Icons.Default.Lock,
            title = stringResource(R.string.pin_option),
            isSelected = lockType == LockType.PIN,
            onClick = { viewModel.selectLockType(LockType.PIN) }
        )

        LockTypeOption(
            icon = Icons.Default.Gesture,
            title = stringResource(R.string.pattern_option),
            isSelected = lockType == LockType.PATTERN,
            onClick = { viewModel.selectLockType(LockType.PATTERN) }
        )
    }
}

@Composable
fun LockTypeOption(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val colors = androidx.compose.material3.MaterialTheme.colorScheme
    Card(
        modifier = Modifier.fillMaxWidth().padding(8.dp),
        onClick = onClick,
        elevation = CardDefaults.cardElevation(defaultElevation = if (isSelected) 4.dp else 1.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) colors.primaryContainer else colors.surfaceVariant
        )
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = if (isSelected) colors.onPrimaryContainer else colors.onSurfaceVariant)
            Text(title, fontSize = 16.sp, color = if (isSelected) colors.onPrimaryContainer else colors.onSurface)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PinEntryScreen(
    title: String,
    pin: String,
    onPinChange: (String) -> Unit,
    showPin: Boolean,
    onShowPinChange: (Boolean) -> Unit,
    error: String?,
    onNext: () -> Unit
) {
    val visualTransformation: VisualTransformation = if (showPin) VisualTransformation.None else PasswordVisualTransformation()
    Column(
        modifier = Modifier.padding(24.dp).fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(title, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text(stringResource(R.string.pin_too_short), fontSize = 14.sp, color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant)

        TextField(
            value = pin,
            onValueChange = onPinChange,
            modifier = Modifier.width(280.dp),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            visualTransformation = visualTransformation,
            singleLine = true,
            maxLines = 1,
            keyboardActions = KeyboardActions(onDone = { onNext() })
        )

        // Show/hide PIN button
        Row(
            modifier = Modifier.width(280.dp),
            horizontalArrangement = Arrangement.End
        ) {
            TextButton(onClick = { onShowPinChange(!showPin) }) {
                Text(if (showPin) stringResource(R.string.lock_hide) else stringResource(R.string.lock_show))
            }
        }

        error?.let {
            Text(it, fontSize = 14.sp, color = androidx.compose.material3.MaterialTheme.colorScheme.error)
        }

        PinDotsDisplay(pin.length)

        Button(
            onClick = onNext,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(stringResource(R.string.btn_avancar))
        }
    }
}

@Composable
fun PatternScreen(
    title: String,
    pattern: List<PatternPoint>,
    onPatternChange: (List<PatternPoint>) -> Unit,
    error: String?,
    onNext: () -> Unit,
    context: Context
) {
    Column(
        modifier = Modifier.padding(24.dp).fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(title, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text(stringResource(R.string.pattern_too_short), fontSize = 14.sp, color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant)

        PatternGrid(
            pattern = pattern,
            onPatternChange = onPatternChange,
            modifier = Modifier.size(280.dp)
        )

        error?.let {
            Text(it, fontSize = 14.sp, color = androidx.compose.material3.MaterialTheme.colorScheme.error)
        }

        Text(
            "Pontos: ${pattern.size}",
            fontSize = 14.sp,
            color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant
        )

        Button(
            onClick = onNext,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(stringResource(R.string.btn_avancar))
        }
    }
}

@Composable
fun RecoveryCodeScreen(
    recoveryCode: String,
    onNext: () -> Unit,
    context: Context
) {
    var copied by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.padding(24.dp).fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            stringResource(R.string.recovery_code_title),
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            stringResource(R.string.recovery_code_subtitle),
            fontSize = 14.sp,
            color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )

        // Aviso discreto com ação clara (substitui a caixinha obrigatória)
        Card(
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            colors = CardDefaults.cardColors(
                containerColor = androidx.compose.material3.MaterialTheme.colorScheme.errorContainer
            ),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text(
                stringResource(R.string.recovery_code_warning),
                fontSize = 12.sp,
                color = androidx.compose.material3.MaterialTheme.colorScheme.onErrorContainer,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(12.dp).fillMaxWidth()
            )
        }

        Card(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            colors = CardDefaults.cardColors(
                containerColor = androidx.compose.material3.MaterialTheme.colorScheme.surface
            )
        ) {
            Text(
                recoveryCode,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp,
                modifier = Modifier.padding(24.dp).fillMaxWidth(),
                textAlign = TextAlign.Center
            )
        }

        if (copied) {
            Text(
                stringResource(R.string.copy_done),
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = androidx.compose.ui.graphics.Color(0xFF4CAF50)
            )
        }

        Button(
            onClick = {
                val clipboardManager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboardManager.setPrimaryClip(ClipData.newPlainText("Recovery Code", recoveryCode))
                copied = true
            },
            modifier = Modifier.fillMaxWidth().padding(16.dp)
        ) {
            Text(if (copied) stringResource(R.string.copy_done) else stringResource(R.string.copy_code))
        }

        Button(
            onClick = onNext,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(stringResource(R.string.btn_avancar))
        }
    }
}

@Composable
fun SelectAppsScreen(viewModel: SetupViewModel, context: Context) {
    val blockedApps by viewModel.blockedApps.collectAsState()
    val apps by viewModel.apps.collectAsState()
    val isLoading by viewModel.isLoadingApps.collectAsState()

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            stringResource(R.string.select_apps_title),
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            stringResource(R.string.select_apps_subtitle),
            fontSize = 14.sp,
            color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TextButton(
                onClick = { viewModel.setBlockedApps(apps.map { it.packageName }.toSet()) }
            ) {
                Text(stringResource(R.string.select_all))
            }
            TextButton(
                onClick = { viewModel.setBlockedApps(emptySet()) }
            ) {
                Text(stringResource(R.string.select_none))
            }
        }

        if (isLoading) {
            androidx.compose.material3.CircularProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 24.dp)
                    .wrapContentSize(Alignment.Center)
            )
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(apps, key = { it.packageName }) { app ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(modifier = Modifier.size(40.dp)) {
                            app.icon?.let { bitmap ->
                                androidx.compose.foundation.Image(
                                    bitmap = bitmap,
                                    contentDescription = stringResource(R.string.content_description_app_icon),
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                )
                            } ?: Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(androidx.compose.material3.MaterialTheme.colorScheme.surfaceVariant),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(app.label.take(1).uppercase(),
                                    color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = FontWeight.Bold)
                            }
                        }
                        Checkbox(
                            checked = app.packageName in blockedApps,
                            onCheckedChange = { viewModel.toggleBlockedApp(app.packageName) }
                        )
                        Text(
                            text = app.label,
                            fontSize = 16.sp,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        Button(
            onClick = { viewModel.onNext() },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(stringResource(R.string.select_apps_continue))
        }
    }
}
