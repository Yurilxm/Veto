package com.veto.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Help
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.text.TextStyle
import kotlin.math.roundToInt
import com.veto.app.R

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onBackClick: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onOpenDeviceAdminSettings: () -> Unit,
    onOpenBatteryOptimizationSettings: () -> Unit,
    onChangeLockType: () -> Unit,
    onChangeUnlockDuration: () -> Unit,
    onChangeRecoveryCode: () -> Unit,
    onVerifyRecoveryCode: () -> Unit
) {
    val lockConfig by viewModel.lockConfig.collectAsState()
    val unlockDuration by viewModel.unlockDuration.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val error by viewModel.error.collectAsState()
    val showRecoveryDialog by viewModel.showRecoveryDialog.collectAsState()
    val recoveryCode by viewModel.recoveryCode.collectAsState()
    val permissionStatus by viewModel.permissionStatus.collectAsState()

    // Refresh do status das permissões a cada onResume (voltar das configurações
    // do sistema atualiza os badges na hora, sem fechar e reabrir o app).
    val lifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                viewModel.refreshPermissionStatus()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var showChangeLockTypeDialog by remember { mutableStateOf(false) }
    var showUnlockDurationDialog by remember { mutableStateOf(false) }
    var showRecoveryCodeDialog by remember { mutableStateOf(false) }
    var showVerifyRecoveryCodeDialog by remember { mutableStateOf(false) }
    var showResetConfirmDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Top
    ) {
        TopAppBar(
            title = { Text(stringResource(R.string.settings_title)) },
            modifier = Modifier.fillMaxWidth(),
            navigationIcon = {
                IconButton(onClick = onBackClick) {
                    Icon(Icons.Default.ArrowBack, contentDescription = stringResource(R.string.content_description_back))
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = androidx.compose.material3.MaterialTheme.colorScheme.background,
                titleContentColor = androidx.compose.material3.MaterialTheme.colorScheme.onSurface
            )
        )

        if (isLoading) {
            androidx.compose.material3.CircularProgressIndicator(
                modifier = Modifier.fillMaxSize().padding(16.dp)
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(16.dp).weight(1f),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            items(count = 1) {
                // Security Section
                SettingsSection(title = stringResource(R.string.settings_section_security)) {
                    SettingsRow(
                        title = stringResource(R.string.settings_lock_type),
                        subtitle = stringResource(when (lockConfig?.lockType) {
                            com.veto.app.model.LockType.PIN -> R.string.settings_lock_type_pin
                            com.veto.app.model.LockType.PATTERN -> R.string.settings_lock_type_pattern
                            com.veto.app.model.LockType.NONE -> R.string.settings_lock_type_none
                            else -> R.string.settings_lock_type_none
                        }),
                        icon = Icons.Default.Security,
                        onClick = { showChangeLockTypeDialog = true }
                    )
                    SettingsRow(
                        title = stringResource(R.string.settings_unlock_duration),
                        subtitle = stringResource(R.string.settings_unlock_duration_summary, unlockDuration),
                        icon = Icons.Default.LockOpen,
                        onClick = { showUnlockDurationDialog = true }
                    )
                    SettingsRow(
                        title = stringResource(R.string.settings_recovery_code),
                        subtitle = stringResource(R.string.settings_recovery_code_summary),
                        icon = Icons.Default.Help,
                        onClick = { showRecoveryCodeDialog = true }
                    )
                }

                // Permissions Section
                SettingsSection(title = stringResource(R.string.settings_section_permissions)) {
                    SettingsRow(
                        title = stringResource(R.string.settings_accessibility),
                        subtitle = stringResource(R.string.settings_accessibility_summary),
                        icon = Icons.Default.Info,
                        onClick = onOpenAccessibilitySettings,
                        statusGranted = permissionStatus.accessibilityEnabled
                    )
                    SettingsRow(
                        title = stringResource(R.string.settings_overlay_permission),
                        subtitle = stringResource(R.string.settings_overlay_summary),
                        icon = Icons.Default.Info,
                        onClick = onOpenOverlaySettings,
                        statusGranted = permissionStatus.overlayGranted
                    )
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                        SettingsRow(
                            title = stringResource(R.string.settings_battery_optimization),
                            subtitle = stringResource(R.string.settings_battery_optimization_summary),
                            icon = Icons.Default.Info,
                            onClick = onOpenBatteryOptimizationSettings,
                            statusGranted = permissionStatus.batteryIgnored
                        )
                    }
                    SettingsRow(
                        title = stringResource(R.string.settings_device_admin),
                        subtitle = stringResource(R.string.settings_device_admin_summary),
                        icon = Icons.Default.Security,
                        onClick = onOpenDeviceAdminSettings,
                        statusGranted = permissionStatus.deviceAdminActive
                    )
                }

                // Danger Zone Section
                SettingsSection(title = stringResource(R.string.settings_section_danger)) {
                    SettingsRow(
                        title = stringResource(R.string.settings_reset_app),
                        subtitle = stringResource(R.string.settings_reset_app_summary),
                        icon = Icons.Default.Delete,
                        onClick = { showResetConfirmDialog = true },
                        isDestructive = true
                    )
                }
            }
        }

        error?.let { err ->
            AlertDialog(
                onDismissRequest = { viewModel.dismissError() },
                title = { Text(stringResource(R.string.error_title)) },
                text = { Text(err) },
                confirmButton = {
                    Button(onClick = { viewModel.dismissError() }) {
                        Text(stringResource(R.string.ok))
                    }
                }
            )
        }

        showRecoveryDialog.let { show ->
            if (show) {
                AlertDialog(
                    onDismissRequest = { viewModel.dismissRecoveryDialog() },
                    title = { Text(stringResource(R.string.recovery_code_title)) },
                    text = { Text(stringResource(R.string.recovery_code_display, recoveryCode ?: "")) },
                    confirmButton = {
                        Button(onClick = { viewModel.dismissRecoveryDialog() }) {
                            Text(stringResource(R.string.ok))
                        }
                    }
                )
            }
        }
    }

    // Diálogos de configuração (abrem dentro da própria tela, sem rotas de navegação)
    if (showChangeLockTypeDialog) {
        ChangeLockTypeDialog(
            currentType = lockConfig?.lockType ?: com.veto.app.model.LockType.NONE,
            onConfirm = { type, pin, pattern ->
                viewModel.changeLockType(type, pin, pattern)
                showChangeLockTypeDialog = false
            },
            onDismiss = { showChangeLockTypeDialog = false }
        )
    }
    if (showUnlockDurationDialog) {
        UnlockDurationDialog(
            currentDuration = unlockDuration,
            onConfirm = { minutes ->
                viewModel.updateUnlockDuration(minutes)
                showUnlockDurationDialog = false
            },
            onDismiss = { showUnlockDurationDialog = false }
        )
    }
    if (showRecoveryCodeDialog) {
        RecoveryCodeDialog(
            currentCode = recoveryCode,
            onConfirm = { code ->
                viewModel.updateRecoveryCode(code)
                showRecoveryCodeDialog = false
            },
            onDismiss = { showRecoveryCodeDialog = false }
        )
    }
    if (showVerifyRecoveryCodeDialog) {
        VerifyRecoveryCodeDialog(
            onConfirm = { code ->
                if (viewModel.verifyRecoveryCode(code)) {
                    showVerifyRecoveryCodeDialog = false
                }
            },
            onDismiss = { showVerifyRecoveryCodeDialog = false }
        )
    }

    if (showResetConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showResetConfirmDialog = false },
            title = { Text(stringResource(R.string.settings_reset_app)) },
            text = { Text(stringResource(R.string.reset_app_confirm)) },
            confirmButton = {
                Button(onClick = { viewModel.resetApp(); showResetConfirmDialog = false }) {
                    Text(stringResource(R.string.ok))
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirmDialog = false }) {
                    Text(stringResource(R.string.dialog_cancel))
                }
            }
        )
    }
}

@Composable
fun SettingsSection(
    title: String,
    content: @Composable () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = androidx.compose.material3.MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp)
        )
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = androidx.compose.material3.MaterialTheme.colorScheme.surface
            ),
            border = androidx.compose.foundation.BorderStroke(1.dp, androidx.compose.material3.MaterialTheme.colorScheme.outlineVariant),
            shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp)
        ) {
            content()
        }
    }
}

@Composable
fun SettingsRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
    isDestructive: Boolean = false,
    statusGranted: Boolean? = null
) {
    val colors = androidx.compose.material3.MaterialTheme.colorScheme
    val textColor = if (isDestructive) colors.error else colors.onSurface

    androidx.compose.material3.Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clickable(onClick = onClick),
        color = colors.surface,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, colors.outlineVariant)
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = if (isDestructive) colors.error else colors.primary, modifier = Modifier.size(24.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, color = textColor, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                Text(text = subtitle, color = colors.onSurfaceVariant, fontSize = 13.sp, maxLines = 2)
            }
            // Badge de status da permissão (verde = concedida, vermelho = pendente)
            if (statusGranted != null) {
                androidx.compose.material3.AssistChip(
                    onClick = onClick,
                    label = {
                        Text(
                            if (statusGranted) stringResource(R.string.status_granted)
                            else stringResource(R.string.status_pending),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (statusGranted) androidx.compose.ui.graphics.Color(0xFF81C784)
                            else colors.error
                        )
                    },
                    border = androidx.compose.foundation.BorderStroke(1.dp, if (statusGranted == true) androidx.compose.ui.graphics.Color(0xFF81C784).copy(alpha = 0.5f) else colors.error.copy(alpha = 0.5f)),
                    colors = androidx.compose.material3.AssistChipDefaults.assistChipColors(
                        containerColor = colors.surfaceVariant
                    )
                )
            } else {
                Icon(Icons.Default.ArrowBack, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(20.dp).graphicsLayer { rotationZ = 180f })
            }
        }
    }
}

@Composable
fun UnlockDurationDialog(
    currentDuration: Int,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    var duration by remember { mutableStateOf(currentDuration) }
    val colors = androidx.compose.material3.MaterialTheme.colorScheme

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_unlock_duration)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(stringResource(R.string.settings_unlock_duration_dialog_summary))
                Slider(
                    value = duration.toFloat(),
                    onValueChange = { duration = it.roundToInt() },
                    valueRange = 1f..30f,
                    steps = 29,
                    colors = SliderDefaults.colors(
                        thumbColor = colors.primary,
                        activeTrackColor = colors.primary,
                        inactiveTrackColor = colors.onSurfaceVariant.copy(alpha = 0.3f)
                    )
                )
                Text(stringResource(R.string.settings_unlock_duration_value, duration), textAlign = TextAlign.Center, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(duration) }) {
                Text(stringResource(R.string.ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.dialog_cancel))
            }
        }
    )
}

@Composable
fun ChangeLockTypeDialog(
    currentType: com.veto.app.model.LockType,
    onConfirm: (
        type: com.veto.app.model.LockType,
        newPin: String?,
        newPattern: List<com.veto.app.model.PatternPoint>?
    ) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedType by remember { mutableStateOf(currentType) }
    var newPin by remember { mutableStateOf("") }
    var confirmNewPin by remember { mutableStateOf("") }
    var newPattern by remember { mutableStateOf(emptyList<com.veto.app.model.PatternPoint>()) }
    var confirmNewPattern by remember { mutableStateOf(emptyList<com.veto.app.model.PatternPoint>()) }
    var pinVisible by remember { mutableStateOf(false) }
    val colors = androidx.compose.material3.MaterialTheme.colorScheme

    val pinValid = selectedType != com.veto.app.model.LockType.PIN ||
        (newPin.length in 4..8 && newPin.all(Char::isDigit) && newPin == confirmNewPin)
    val patternValid = selectedType != com.veto.app.model.LockType.PATTERN ||
        (newPattern.size >= 4 && newPattern == confirmNewPattern)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_lock_type)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                listOf(
                    com.veto.app.model.LockType.PIN,
                    com.veto.app.model.LockType.PATTERN,
                    com.veto.app.model.LockType.NONE
                ).forEach { type ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp)
                            .clickable { selectedType = type },
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        RadioButton(
                            selected = selectedType == type,
                            onClick = null,
                            colors = RadioButtonDefaults.colors(
                                selectedColor = colors.primary,
                                unselectedColor = colors.onSurfaceVariant
                            )
                        )
                        Text(
                            text = stringResource(when (type) {
                                com.veto.app.model.LockType.PIN -> R.string.settings_lock_type_pin
                                com.veto.app.model.LockType.PATTERN -> R.string.settings_lock_type_pattern
                                com.veto.app.model.LockType.NONE -> R.string.settings_lock_type_none
                            }),
                            fontSize = 16.sp,
                            color = colors.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // CORREÇÃO DE SEGURANÇA: trocar para PIN/PATTERN sem cadastrar a
                // nova credencial deixava o usuário trancado fora do próprio app.
                when (selectedType) {
                    com.veto.app.model.LockType.PIN -> {
                        TextField(
                            value = newPin,
                            onValueChange = { if (it.length <= 8 && it.all(Char::isDigit)) newPin = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            label = { Text(stringResource(R.string.change_lock_new_pin)) },
                            visualTransformation = if (pinVisible) androidx.compose.ui.text.input.VisualTransformation.None
                            else androidx.compose.ui.text.input.PasswordVisualTransformation(),
                            trailingIcon = {
                                TextButton(onClick = { pinVisible = !pinVisible }) {
                                    Text(if (pinVisible) stringResource(R.string.lock_hide) else stringResource(R.string.lock_show))
                                }
                            }
                        )
                        TextField(
                            value = confirmNewPin,
                            onValueChange = { if (it.length <= 8 && it.all(Char::isDigit)) confirmNewPin = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            label = { Text(stringResource(R.string.change_lock_confirm_pin)) },
                            visualTransformation = if (pinVisible) androidx.compose.ui.text.input.VisualTransformation.None
                            else androidx.compose.ui.text.input.PasswordVisualTransformation()
                        )
                        if (newPin.isNotEmpty() && confirmNewPin.isNotEmpty() && newPin != confirmNewPin) {
                            Text(
                                stringResource(R.string.change_lock_pin_mismatch),
                                fontSize = 13.sp,
                                color = colors.error
                            )
                        }
                    }
                    com.veto.app.model.LockType.PATTERN -> {
                        Text(stringResource(R.string.change_lock_new_pattern), fontSize = 13.sp)
                        com.veto.app.ui.component.PatternGrid(
                            pattern = newPattern,
                            onPatternChange = { newPattern = it },
                            modifier = Modifier.size(200.dp)
                        )
                        Text(stringResource(R.string.change_lock_confirm_pattern), fontSize = 13.sp)
                        com.veto.app.ui.component.PatternGrid(
                            pattern = confirmNewPattern,
                            onPatternChange = { confirmNewPattern = it },
                            modifier = Modifier.size(200.dp)
                        )
                        if (newPattern.isNotEmpty() && confirmNewPattern.isNotEmpty() && newPattern != confirmNewPattern) {
                            Text(
                                stringResource(R.string.change_lock_pattern_mismatch),
                                fontSize = 13.sp,
                                color = colors.error
                            )
                        }
                    }
                    com.veto.app.model.LockType.NONE -> {}
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm(
                        selectedType,
                        if (selectedType == com.veto.app.model.LockType.PIN) newPin else null,
                        if (selectedType == com.veto.app.model.LockType.PATTERN) newPattern else null
                    )
                },
                enabled = pinValid && patternValid
            ) {
                Text(stringResource(R.string.ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.dialog_cancel))
            }
        }
    )
}

@Composable
fun RecoveryCodeDialog(
    currentCode: String?,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var code by remember { mutableStateOf(currentCode ?: "") }
    val colors = androidx.compose.material3.MaterialTheme.colorScheme

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_recovery_code)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.settings_recovery_code_dialog_summary))
                TextField(
                    value = code,
                    onValueChange = { code = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions.Default,
                    label = { Text(stringResource(R.string.settings_recovery_code_hint)) }
                )
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(code) }, enabled = code.length >= 8) {
                Text(stringResource(R.string.ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.dialog_cancel))
            }
        }
    )
}

@Composable
fun VerifyRecoveryCodeDialog(
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var code by remember { mutableStateOf("") }
    val colors = androidx.compose.material3.MaterialTheme.colorScheme

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_verify_recovery_code)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.settings_verify_recovery_code_summary))
                TextField(
                    value = code,
                    onValueChange = { code = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions.Default,
                    label = { Text(stringResource(R.string.settings_recovery_code_hint)) }
                )
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(code) }, enabled = code.length >= 8) {
                Text(stringResource(R.string.ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.dialog_cancel))
            }
        }
    )
}