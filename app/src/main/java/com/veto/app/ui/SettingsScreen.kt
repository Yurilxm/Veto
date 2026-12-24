package com.veto.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AccessibilityNew
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PauseCircle
import androidx.compose.material.icons.outlined.QueryStats
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.veto.app.R
import com.veto.app.model.LockType
import com.veto.app.model.PatternPoint
import com.veto.app.model.UnlockDuration
import com.veto.app.ui.component.PatternGrid
import com.veto.app.ui.theme.VetoBackground
import com.veto.app.util.PinRules

/** Ações que exigem confirmar a credencial atual antes de abrir. */
private enum class ProtectedAction { LOCK_TYPE, DURATION, RECOVERY_CODE, USAGE_ACCESS, PAUSE, RESET }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    confirmViewModel: PinGateViewModel,
    onBackClick: () -> Unit
) {
    val config by viewModel.lockConfig.collectAsState()
    val isSaving by viewModel.isSaving.collectAsState()
    val error by viewModel.error.collectAsState()
    val newRecoveryCode by viewModel.newRecoveryCode.collectAsState()
    val permissions by viewModel.permissionStatus.collectAsState()
    val confirmed by confirmViewModel.unlocked.collectAsState()

    var pending by remember { mutableStateOf<ProtectedAction?>(null) }
    var openDialog by remember { mutableStateOf<ProtectedAction?>(null) }

    fun request(action: ProtectedAction) {
        if (config.lockType == LockType.NONE) {
            openDialog = action
        } else {
            confirmViewModel.lock()
            pending = action
        }
    }

    LaunchedEffect(pending, confirmed) {
        if (pending != null && confirmed) {
            openDialog = pending
            pending = null
            confirmViewModel.lock()
        }
    }

    LifecycleResumeEffect(Unit) {
        viewModel.refreshPermissionStatus()
        onPauseOrDispose { }
    }

    VetoBackground {
        Column(Modifier.fillMaxSize()) {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.content_description_back)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
            )
            if (isSaving) LinearProgressIndicator(Modifier.fillMaxWidth())
            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                SettingsSection(title = stringResource(R.string.settings_section_security)) {
                    SettingsRow(
                        title = stringResource(R.string.settings_lock_type),
                        subtitle = stringResource(lockTypeLabel(config.lockType)),
                        icon = Icons.Outlined.Lock,
                        onClick = { request(ProtectedAction.LOCK_TYPE) }
                    )
                    SettingsRow(
                        title = stringResource(R.string.settings_unlock_duration),
                        subtitle = unlockDurationLabel(config.unlockDurationMinutes),
                        icon = Icons.Outlined.Timer,
                        onClick = { request(ProtectedAction.DURATION) }
                    )
                    if (config.lockType != LockType.NONE) {
                        SettingsRow(
                            title = stringResource(R.string.settings_recovery_code),
                            subtitle = stringResource(R.string.settings_recovery_code_summary),
                            icon = Icons.Outlined.Key,
                            onClick = { request(ProtectedAction.RECOVERY_CODE) }
                        )
                    }
                }
                SettingsSection(title = stringResource(R.string.settings_section_permissions)) {
                    SettingsRow(
                        title = stringResource(R.string.settings_accessibility),
                        subtitle = stringResource(R.string.settings_accessibility_summary),
                        icon = Icons.Outlined.AccessibilityNew,
                        onClick = viewModel::openAccessibilitySettings,
                        statusGranted = permissions.accessibilityEnabled,
                        optional = permissions.usageAccessGranted
                    )
                    SettingsRow(
                        title = stringResource(R.string.settings_usage_access),
                        subtitle = stringResource(R.string.settings_usage_access_summary),
                        icon = Icons.Outlined.QueryStats,
                        onClick = viewModel::openUsageAccessSettings,
                        statusGranted = permissions.usageAccessGranted,
                        optional = true
                    )
                    SettingsRow(
                        title = stringResource(R.string.settings_overlay_permission),
                        subtitle = stringResource(R.string.settings_overlay_summary),
                        icon = Icons.Outlined.Layers,
                        onClick = viewModel::openOverlayPermissionSettings,
                        statusGranted = permissions.overlayGranted
                    )
                    SettingsRow(
                        title = stringResource(R.string.settings_battery_optimization),
                        subtitle = stringResource(R.string.settings_battery_optimization_summary),
                        icon = Icons.Outlined.BatteryChargingFull,
                        onClick = viewModel::openBatteryOptimizationSettings,
                        statusGranted = permissions.batteryIgnored
                    )
                    SettingsRow(
                        title = stringResource(R.string.settings_device_admin),
                        subtitle = stringResource(R.string.settings_device_admin_summary),
                        icon = Icons.Outlined.AdminPanelSettings,
                        onClick = viewModel::openDeviceAdminSettings,
                        statusGranted = permissions.deviceAdminActive,
                        optional = true
                    )
                }
                val withoutAccessibility = permissions.usageAccessGranted && !permissions.accessibilityEnabled
                if (!withoutAccessibility) {
                    SettingsSection(title = stringResource(R.string.settings_section_banks)) {
                        SettingsRow(
                            title = stringResource(R.string.settings_bank_mode),
                            subtitle = stringResource(R.string.settings_bank_mode_summary),
                            icon = Icons.Outlined.AccountBalance,
                            onClick = { request(ProtectedAction.USAGE_ACCESS) }
                        )
                        // Com o acesso ao uso ligado o bloqueio continuaria: não seria uma pausa
                        if (permissions.accessibilityEnabled && !permissions.usageAccessGranted) SettingsRow(
                            title = stringResource(R.string.settings_pause),
                            subtitle = stringResource(R.string.settings_pause_summary),
                            icon = Icons.Outlined.PauseCircle,
                            onClick = { request(ProtectedAction.PAUSE) }
                        )
                    }
                }
                Text(
                    stringResource(
                        if (withoutAccessibility) R.string.settings_bank_mode_on else R.string.settings_bank_apps_note
                    ),
                    modifier = Modifier.padding(horizontal = 4.dp),
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                SettingsSection(title = stringResource(R.string.settings_section_danger)) {
                    SettingsRow(
                        title = stringResource(R.string.settings_reset_app),
                        subtitle = stringResource(R.string.settings_reset_app_summary),
                        icon = Icons.Outlined.DeleteOutline,
                        onClick = { request(ProtectedAction.RESET) },
                        isDestructive = true
                    )
                }
            }
        }
    }

    if (pending != null) {
        Dialog(
            onDismissRequest = { pending = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            PinGateScreen(confirmViewModel, onCancel = { pending = null })
        }
    }

    when (openDialog) {
        ProtectedAction.LOCK_TYPE -> ChangeLockTypeDialog(
            currentType = config.lockType,
            onConfirm = { type, pin, pattern ->
                viewModel.changeLockType(type, pin, pattern)
                openDialog = null
            },
            onDismiss = { openDialog = null }
        )
        ProtectedAction.DURATION -> UnlockDurationDialog(
            currentDuration = config.unlockDurationMinutes,
            onConfirm = {
                viewModel.updateUnlockDuration(it)
                openDialog = null
            },
            onDismiss = { openDialog = null }
        )
        ProtectedAction.RECOVERY_CODE -> ConfirmDialog(
            title = stringResource(R.string.settings_recovery_code_generate),
            message = stringResource(R.string.settings_recovery_code_dialog_summary),
            confirmLabel = stringResource(R.string.settings_recovery_code_generate_confirm),
            onConfirm = {
                viewModel.generateRecoveryCode()
                openDialog = null
            },
            onDismiss = { openDialog = null }
        )
        ProtectedAction.USAGE_ACCESS -> ConfirmDialog(
            title = stringResource(R.string.settings_bank_mode_confirm),
            message = stringResource(R.string.settings_bank_mode_message),
            confirmLabel = stringResource(R.string.settings_bank_mode_action),
            onConfirm = {
                viewModel.switchToUsageAccess()
                openDialog = null
            },
            onDismiss = { openDialog = null }
        )
        ProtectedAction.PAUSE -> ConfirmDialog(
            title = stringResource(R.string.settings_pause_confirm),
            message = stringResource(R.string.settings_pause_message),
            confirmLabel = stringResource(R.string.settings_pause_action),
            onConfirm = {
                viewModel.pauseProtection()
                openDialog = null
            },
            onDismiss = { openDialog = null }
        )
        ProtectedAction.RESET -> ConfirmDialog(
            title = stringResource(R.string.settings_reset_app),
            message = stringResource(R.string.reset_app_confirm),
            confirmLabel = stringResource(R.string.reset_app_confirm_action),
            onConfirm = {
                viewModel.resetApp()
                openDialog = null
            },
            onDismiss = { openDialog = null }
        )
        null -> Unit
    }

    newRecoveryCode?.let { code ->
        AlertDialog(
            onDismissRequest = {}, // só fecha pelo botão: o código não aparece de novo
            title = { Text(stringResource(R.string.recovery_code_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    RecoveryCodeCard(code)
                    Text(stringResource(R.string.recovery_code_warning))
                }
            },
            confirmButton = {
                Button(onClick = viewModel::dismissRecoveryCode) {
                    Text(stringResource(R.string.recovery_code_saved))
                }
            }
        )
    }

    error?.let { message ->
        AlertDialog(
            onDismissRequest = viewModel::dismissError,
            title = { Text(stringResource(R.string.error_title)) },
            text = { Text(message) },
            confirmButton = {
                Button(onClick = viewModel::dismissError) { Text(stringResource(R.string.ok)) }
            }
        )
    }
}

private fun lockTypeLabel(type: LockType): Int = when (type) {
    LockType.PIN -> R.string.settings_lock_type_pin
    LockType.PATTERN -> R.string.settings_lock_type_pattern
    LockType.NONE -> R.string.settings_lock_type_none
}

@Composable
private fun ConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = { Button(onClick = onConfirm) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.dialog_cancel)) } }
    )
}

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp)
        )
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface
            ),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            shape = RoundedCornerShape(16.dp)
        ) {
            content()
        }
    }
}

@Composable
private fun SettingsRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
    isDestructive: Boolean = false,
    statusGranted: Boolean? = null,
    optional: Boolean = false
) {
    val colors = MaterialTheme.colorScheme
    val textColor = if (isDestructive) colors.error else colors.onSurface

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        color = colors.surface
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
                AssistChip(
                    onClick = onClick,
                    label = {
                        Text(
                            if (statusGranted) stringResource(R.string.status_granted)
                            else stringResource(if (optional) R.string.status_off else R.string.status_pending),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (statusGranted) colors.onSurfaceVariant
                            else if (optional) colors.onSurfaceVariant else colors.error
                        )
                    },
                    border = BorderStroke(1.dp, if (statusGranted) colors.onSurfaceVariant.copy(alpha = 0.5f) else if (optional) colors.outline else colors.error.copy(alpha = 0.5f)),
                    colors = AssistChipDefaults.assistChipColors(
                        containerColor = colors.surfaceVariant
                    )
                )
            } else {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(20.dp))
            }
        }
    }
}

/** Rótulo da opção: "Ao sair", "15 min", "5 h". */
@Composable
private fun unlockDurationLabel(minutes: Int): String = when {
    minutes == UnlockDuration.ON_EXIT -> stringResource(R.string.unlock_duration_on_exit)
    minutes < 60 -> stringResource(R.string.unlock_duration_minutes, minutes)
    else -> stringResource(R.string.unlock_duration_hours, minutes / 60)
}

/** Tocar numa opção já salva. */
@Composable
private fun UnlockDurationDialog(
    currentDuration: Int,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_unlock_duration)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.settings_unlock_duration_dialog_summary), Modifier.padding(bottom = 8.dp))
                UnlockDuration.OPTIONS.forEach { minutes ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(minutes == currentDuration, role = Role.RadioButton) { onConfirm(minutes) }
                            .padding(vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = minutes == currentDuration, onClick = null)
                        Text(unlockDurationLabel(minutes), fontSize = 16.sp)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.dialog_cancel)) } }
    )
}

@Composable
private fun ChangeLockTypeDialog(
    currentType: LockType,
    onConfirm: (type: LockType, newPin: String?, newPattern: List<PatternPoint>?) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedType by remember { mutableStateOf(currentType) }
    var pin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var pattern by remember { mutableStateOf(emptyList<PatternPoint>()) }
    var confirmPattern by remember { mutableStateOf(emptyList<PatternPoint>()) }
    val isValid = when (selectedType) {
        LockType.PIN -> PinRules.isValid(pin) && pin == confirmPin
        LockType.PATTERN -> pattern.size >= PatternPoint.MIN_PATTERN_SIZE && pattern == confirmPattern
        LockType.NONE -> true
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_lock_type)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                listOf(LockType.PIN, LockType.PATTERN, LockType.NONE).forEach { type ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(selectedType == type, role = Role.RadioButton) { selectedType = type }
                            .padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = selectedType == type, onClick = null)
                        Text(stringResource(lockTypeLabel(type)), fontSize = 16.sp)
                    }
                }
                when (selectedType) {
                    LockType.PIN -> {
                        NewPinField(pin, { pin = it }, stringResource(R.string.change_lock_new_pin))
                        NewPinField(confirmPin, { confirmPin = it }, stringResource(R.string.change_lock_confirm_pin))
                        if (confirmPin.length >= pin.length && confirmPin.isNotEmpty() && pin != confirmPin) {
                            Text(
                                stringResource(R.string.change_lock_pin_mismatch),
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                    LockType.PATTERN -> {
                        Text(stringResource(R.string.change_lock_new_pattern), fontSize = 14.sp)
                        PatternGrid(pattern, { pattern = it }, Modifier.size(200.dp))
                        Text(stringResource(R.string.change_lock_confirm_pattern), fontSize = 14.sp)
                        PatternGrid(confirmPattern, { confirmPattern = it }, Modifier.size(200.dp))
                        if (confirmPattern.size >= pattern.size && confirmPattern.isNotEmpty() && pattern != confirmPattern) {
                            Text(
                                stringResource(R.string.change_lock_pattern_mismatch),
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                    LockType.NONE -> Text(stringResource(R.string.change_lock_none_warning), fontSize = 14.sp)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm(
                        selectedType,
                        pin.takeIf { selectedType == LockType.PIN },
                        pattern.takeIf { selectedType == LockType.PATTERN }
                    )
                },
                enabled = isValid
            ) { Text(stringResource(R.string.settings_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.dialog_cancel)) } }
    )
}

@Composable
private fun NewPinField(value: String, onValueChange: (String) -> Unit, label: String) {
    OutlinedTextField(
        value = value,
        onValueChange = { onValueChange(PinRules.sanitize(it)) },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        label = { Text(label) },
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
    )
}
