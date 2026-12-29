package com.veto.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.outlined.Dialpad
import androidx.compose.material.icons.outlined.Gesture
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.veto.app.R
import com.veto.app.domain.BankApps
import com.veto.app.model.AppInfo
import com.veto.app.model.LockType
import com.veto.app.model.PatternPoint
import com.veto.app.ui.SetupViewModel.SetupStep
import com.veto.app.ui.component.AppSearchField
import com.veto.app.ui.component.ErrorText
import com.veto.app.ui.component.LockBadge
import com.veto.app.ui.component.PatternGrid
import com.veto.app.ui.component.PinDots
import com.veto.app.ui.component.PinPad
import com.veto.app.ui.theme.VetoBackground
import com.veto.app.util.SecurityUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetupScreen(viewModel: SetupViewModel) {
    val step by viewModel.currentStep.collectAsState()
    val error by viewModel.error.collectAsState()
    val isHydrated by viewModel.isHydrated.collectAsState()
    val canGoBack = step != SetupStep.WELCOME && step != SetupStep.COMPLETE

    BackHandler(enabled = canGoBack) { viewModel.onBack() }

    VetoBackground {
        Column(Modifier.fillMaxSize()) {
            TopAppBar(
                title = {},
                navigationIcon = {
                    if (canGoBack) {
                        IconButton(onClick = viewModel::onBack) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.content_description_back)
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
            )
            if (!isHydrated || step == SetupStep.COMPLETE) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                return@Column
            }
            when (step) {
                SetupStep.WELCOME -> WelcomeStep(viewModel)
                SetupStep.PERMISSIONS -> PermissionsStep(viewModel, error)
                SetupStep.CHOOSE_LOCK_TYPE -> ChooseLockTypeStep(viewModel, error)
                SetupStep.ENTER_PIN -> {
                    val pin by viewModel.pin.collectAsState()
                    PinStep(stringResource(R.string.enter_pin), pin, viewModel::editPin, error, viewModel::onNext)
                }
                SetupStep.CONFIRM_PIN -> {
                    val pin by viewModel.confirmPin.collectAsState()
                    PinStep(
                        stringResource(R.string.confirm_pin), pin, viewModel::editConfirmPin, error, viewModel::onNext
                    )
                }
                SetupStep.DRAW_PATTERN -> {
                    val pattern by viewModel.pattern.collectAsState()
                    PatternStep(
                        stringResource(R.string.draw_pattern), pattern, viewModel::updatePattern, error, viewModel::onNext
                    )
                }
                SetupStep.CONFIRM_PATTERN -> {
                    val pattern by viewModel.confirmPattern.collectAsState()
                    PatternStep(
                        stringResource(R.string.confirm_pattern),
                        pattern,
                        viewModel::updateConfirmPattern,
                        error,
                        viewModel::onNext
                    )
                }
                SetupStep.SHOW_RECOVERY_CODE -> {
                    val code by viewModel.recoveryCode.collectAsState()
                    RecoveryCodeStep(code.orEmpty(), viewModel::onNext)
                }
                SetupStep.SELECT_APPS -> SelectAppsStep(viewModel, error)
                SetupStep.COMPLETE -> Unit
            }
        }
    }
}

/** Estrutura comum das etapas: título, subtítulo e conteúdo rolável. */
@Composable
private fun StepLayout(
    title: String,
    subtitle: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        StepTitle(title, subtitle)
        content()
    }
}

@Composable
private fun StepTitle(title: String, subtitle: String?) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Text(
            title,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onBackground
        )
        if (subtitle != null) {
            Text(
                subtitle,
                modifier = Modifier.padding(top = 6.dp),
                fontSize = 15.sp,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun PrimaryButton(text: String, onClick: () -> Unit, enabled: Boolean = true) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().height(52.dp)
    ) { Text(text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
}

@Composable
private fun WelcomeStep(viewModel: SetupViewModel) {
    val corrupted by viewModel.dataCorrupted.collectAsState()
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        LockBadge()
        StepTitle(stringResource(R.string.setup_title), stringResource(R.string.setup_subtitle))
        if (corrupted) ErrorText(stringResource(R.string.setup_data_corrupted))
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(R.string.setup_welcome_desc, R.string.setup_welcome_desc2, R.string.setup_welcome_desc3).forEach {
                Text(stringResource(it), fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        PrimaryButton(stringResource(R.string.btn_avancar), viewModel::onNext)
    }
}

@Composable
private fun PermissionsStep(viewModel: SetupViewModel, error: String?) {
    val permissions by viewModel.permissions.collectAsState()

    // O Android não avisa quando a permissão é concedida lá fora: relê na volta
    LifecycleResumeEffect(Unit) {
        viewModel.refreshPermissions()
        onPauseOrDispose { }
    }

    StepLayout(
        stringResource(R.string.setup_permissions_title),
        stringResource(R.string.setup_permissions_subtitle)
    ) {
        PermissionCard(
            title = stringResource(R.string.setup_perm_accessibility),
            description = stringResource(R.string.setup_perm_accessibility_desc),
            granted = permissions.canDetectApps,
            onOpen = viewModel::openAccessibilitySettings
        )
        if (!permissions.canDetectApps) {
            TextButton(onClick = viewModel::openUsageAccessSettings) {
                Text(stringResource(R.string.setup_perm_usage))
            }
        }
        PermissionCard(
            title = stringResource(R.string.setup_perm_overlay),
            description = stringResource(R.string.setup_perm_overlay_desc),
            granted = permissions.overlayGranted,
            onOpen = viewModel::openOverlayPermissionSettings
        )
        val allGranted = permissions.canDetectApps && permissions.overlayGranted
        if (!permissions.canDetectApps && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Text(
                stringResource(R.string.setup_perm_restricted_hint),
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(onClick = viewModel::openAppDetails) {
                Text(stringResource(R.string.setup_perm_open_app_details))
            }
        }
        if (error != null) ErrorText(error)
        PrimaryButton(
            stringResource(R.string.btn_avancar),
            viewModel::onNext,
            enabled = allGranted
        )
        if (!allGranted) {
            TextButton(onClick = viewModel::skipPermissions) { Text(stringResource(R.string.setup_perm_skip)) }
        }
    }
}

@Composable
private fun PermissionCard(title: String, description: String, granted: Boolean, onOpen: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = colors.surface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, colors.outlineVariant)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (granted) Icons.Default.CheckCircle else Icons.Default.ErrorOutline,
                    contentDescription = stringResource(
                        if (granted) R.string.setup_perm_status_granted else R.string.setup_perm_status_pending
                    ),
                    tint = if (granted) colors.onSurface else colors.error
                )
                Column(Modifier.weight(1f)) {
                    Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Text(description, fontSize = 14.sp, color = colors.onSurfaceVariant)
                }
            }
            if (!granted) {
                OutlinedButton(onClick = onOpen, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.setup_perm_action), color = colors.onSurface)
                }
            }
        }
    }
}

@Composable
private fun ChooseLockTypeStep(viewModel: SetupViewModel, error: String?) {
    StepLayout(stringResource(R.string.choose_lock_type)) {
        LockTypeOption(Icons.Outlined.Dialpad, stringResource(R.string.pin_option)) {
            viewModel.selectLockType(LockType.PIN)
        }
        LockTypeOption(Icons.Outlined.Gesture, stringResource(R.string.pattern_option)) {
            viewModel.selectLockType(LockType.PATTERN)
        }
        ErrorText(error)
    }
}

@Composable
private fun LockTypeOption(icon: ImageVector, title: String, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        color = colors.surface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, colors.outlineVariant)
    ) {
        Row(
            Modifier.padding(20.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = colors.primary)
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun PinStep(
    title: String,
    pin: String,
    onEdit: (edit: (String) -> String) -> Unit,
    error: String?,
    onNext: () -> Unit
) {
    StepLayout(title, stringResource(R.string.pin_too_short)) {
        PinDots(pin.length, Modifier.padding(top = 16.dp))
        ErrorText(error)
        PinPad(pin = pin, onEdit = onEdit, onSubmit = onNext)
    }
}

@Composable
private fun PatternStep(
    title: String,
    pattern: List<PatternPoint>,
    onPatternChange: (List<PatternPoint>) -> Unit,
    error: String?,
    onNext: () -> Unit
) {
    StepLayout(title, stringResource(R.string.pattern_too_short)) {
        PatternGrid(pattern, onPatternChange, Modifier.size(280.dp))
        ErrorText(error)
        PrimaryButton(stringResource(R.string.btn_avancar), onNext, enabled = pattern.isNotEmpty())
    }
}

@Composable
private fun RecoveryCodeStep(code: String, onNext: () -> Unit) {
    StepLayout(stringResource(R.string.recovery_code_title), stringResource(R.string.recovery_code_subtitle)) {
        RecoveryCodeCard(code)
        Text(
            stringResource(R.string.recovery_code_warning),
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurface
        )
        PrimaryButton(stringResource(R.string.btn_avancar), onNext)
    }
}

/** Mostra o código com botão de copiar. Também usado nas Configurações. */
@Composable
fun RecoveryCodeCard(code: String) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    var copied by remember(code) { mutableStateOf(false) }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = colors.surface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, colors.outlineVariant)
    ) {
        Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                SecurityUtils.formatRecoveryCodeForDisplay(code),
                fontSize = 20.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            TextButton(onClick = {
                copySensitive(context, code)
                copied = true
            }) { Text(stringResource(if (copied) R.string.copy_done else R.string.copy_code)) }
        }
    }
}

private fun copySensitive(context: Context, code: String) {
    val clip = ClipData.newPlainText("Veto", code).apply {
        // Android 13+: não mostra o conteúdo na prévia da área de transferência.
        // É o valor de ClipDescription.EXTRA_IS_SENSITIVE, que só existe na API 33.
        description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
    }
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
}

@Composable
private fun SelectAppsStep(viewModel: SetupViewModel, error: String?) {
    val blockedApps by viewModel.blockedApps.collectAsState()
    val apps by viewModel.visibleApps.collectAsState()
    val query by viewModel.searchQuery.collectAsState()
    val isLoading by viewModel.isLoadingApps.collectAsState()

    Column(
        modifier = Modifier.fillMaxSize().imePadding().padding(horizontal = 24.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        StepTitle(stringResource(R.string.select_apps_title), stringResource(R.string.select_apps_subtitle))
        AppSearchField(query = query, onQueryChange = viewModel::setSearchQuery)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = { viewModel.setVisibleBlocked(true) }) {
                Text(stringResource(R.string.select_all))
            }
            TextButton(onClick = { viewModel.setVisibleBlocked(false) }) {
                Text(stringResource(R.string.select_none))
            }
        }
        if (isLoading) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (apps.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.no_apps_found), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                items(apps, key = { it.packageName }) { app ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .toggleable(app.packageName in blockedApps, role = Role.Checkbox) {
                                viewModel.toggleBlockedApp(app.packageName)
                            }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        AppIcon(app)
                        Text(app.label, fontSize = 16.sp, modifier = Modifier.weight(1f))
                        Checkbox(checked = app.packageName in blockedApps, onCheckedChange = null)
                    }
                }
            }
        }
        if (apps.any { it.packageName in blockedApps && BankApps.isBank(it.packageName, it.label) }) {
            Text(
                stringResource(R.string.bank_blocked_message),
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (error != null) ErrorText(error)
        PrimaryButton(stringResource(R.string.select_apps_continue), viewModel::onNext, enabled = !isLoading)
    }
}

/** Ícone do app ou, na falta dele, a inicial do nome. */
@Composable
fun AppIcon(app: AppInfo) {
    val modifier = Modifier.size(42.dp).clip(RoundedCornerShape(12.dp))
    if (app.icon != null) {
        Image(app.icon, contentDescription = null, modifier = modifier)
    } else {
        Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
            Text(app.label.take(1).uppercase(), fontWeight = FontWeight.Bold)
        }
    }
}
