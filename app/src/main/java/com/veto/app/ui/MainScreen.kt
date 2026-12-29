package com.veto.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.TabRowDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veto.app.R
import com.veto.app.model.AppInfo
import com.veto.app.service.BlockHost
import com.veto.app.ui.component.AppSearchField
import com.veto.app.ui.theme.VetoBackground

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    viewModel: MainViewModel,
    onSettingsClick: () -> Unit
) {
    val apps by viewModel.filteredApps.collectAsState()
    val selectedTab by viewModel.selectedTab.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val error by viewModel.error.collectAsState()
    val blockedApps by viewModel.blockedApps.collectAsState()
    val protectionStatus by viewModel.protectionStatus.collectAsState()
    val notice by viewModel.notice.collectAsState()
    val blockedBank by viewModel.blockedBank.collectAsState()

    val snackbarHostState = remember { SnackbarHostState() }
    val blockedMessage = stringResource(R.string.feedback_app_blocked)
    val unblockedMessage = stringResource(R.string.feedback_app_unblocked)

    // Reavalia as permissões ao voltar das configurações do sistema: o Android
    // não notifica o app quando o usuário concede lá fora — só ao resumir.
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                viewModel.refreshPermissions()
                viewModel.refreshApps()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        viewModel.feedback.collect { feedback ->
            snackbarHostState.showSnackbar(
                if (feedback.isNowBlocked) {
                    "\"${feedback.appLabel}\" $blockedMessage"
                } else {
                    "\"${feedback.appLabel}\" $unblockedMessage"
                }
            )
        }
    }

    val saveFailedMessage = stringResource(R.string.feedback_save_failed)
    LaunchedEffect(Unit) {
        viewModel.saveFailed.collect { snackbarHostState.showSnackbar(saveFailedMessage) }
    }

    blockedBank?.let { bank ->
        AlertDialog(
            onDismissRequest = viewModel::keepBankBlocked,
            title = { Text(stringResource(R.string.bank_blocked_title, bank.label)) },
            text = { Text(stringResource(R.string.bank_blocked_message)) },
            confirmButton = {
                TextButton(onClick = viewModel::keepBankBlocked) { Text(stringResource(R.string.bank_blocked_keep)) }
            },
            dismissButton = {
                TextButton(onClick = viewModel::unblockBank) { Text(stringResource(R.string.bank_blocked_undo)) }
            }
        )
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name), fontWeight = FontWeight.Bold) },
                modifier = Modifier.fillMaxWidth(),
                actions = {
                    IconButton(onClick = onSettingsClick) {
                        Icon(
                            Icons.Default.Settings,
                            contentDescription = stringResource(R.string.content_description_settings),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                )
            )
        }
    ) { innerPadding ->
        VetoBackground(
            modifier = Modifier.padding(innerPadding)
        ) {
        Column(
            modifier = Modifier
                .fillMaxSize(),
            verticalArrangement = Arrangement.Top
        ) {
            // Banner de status: Ativo vs Pendente de permissão — nunca deixa
            // o usuário acreditar que está protegido quando não está.
            ProtectionStatusBanner(
                status = protectionStatus,
                onOpenAccessibilitySettings = { viewModel.openAccessibilitySettings() },
                onOpenOverlaySettings = { viewModel.openOverlayPermissionSettings() },
                onRestart = viewModel::restartProtection
            )
            notice?.let { current ->
                NoticeCard(
                    notice = current,
                    onAccept = { viewModel.acceptNotice(current) },
                    onDismiss = { viewModel.dismissNotice(current) }
                )
            }

            AppSearchField(
                query = searchQuery,
                onQueryChange = viewModel::setSearchQuery,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )

            // Tabs
            val tabTitles = listOf(
                stringResource(R.string.apps_tab_unblocked),
                stringResource(R.string.apps_tab_blocked)
            )
            val tabIcons = listOf(Icons.Default.LockOpen, Icons.Default.Lock)
            val selectedTabIndex = if (selectedTab == MainViewModel.AppTab.UNBLOCKED) 0 else 1

            SecondaryTabRow(
                selectedTabIndex = selectedTabIndex,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                containerColor = MaterialTheme.colorScheme.background,
                divider = { },
                indicator = {
                    TabRowDefaults.SecondaryIndicator(
                        modifier = Modifier.tabIndicatorOffset(selectedTabIndex),
                        height = 3.dp,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            ) {
                tabTitles.forEachIndexed { index, title ->
                    Tab(
                        selected = selectedTabIndex == index,
                        onClick = { viewModel.setSelectedTab(if (index == 0) MainViewModel.AppTab.UNBLOCKED else MainViewModel.AppTab.BLOCKED) },
                        text = {
                            Text(
                                title,
                                fontWeight = if (selectedTabIndex == index) FontWeight.Bold else FontWeight.Medium,
                                color = if (selectedTabIndex == index) MaterialTheme.colorScheme.onSurface
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        icon = {
                            Icon(
                                tabIcons[index],
                                contentDescription = null,
                                tint = if (selectedTabIndex == index) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    )
                }
            }

            // Content
            Box(modifier = Modifier.fillMaxSize().weight(1f)) {
                when {
                    isLoading -> Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    }

                    error != null -> Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            error.orEmpty(),
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(24.dp)
                        )
                    }

                    apps.isEmpty() -> Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = if (selectedTab == MainViewModel.AppTab.BLOCKED) Icons.Default.Lock else Icons.Default.LockOpen,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.outline,
                            modifier = Modifier.size(56.dp)
                        )
                        Text(
                            stringResource(R.string.no_apps_found),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 16.dp)
                        )
                    }

                    else -> LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(
                            start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(apps, key = { it.packageName }) { app ->
                            val isBlocked = app.packageName in blockedApps
                            AppListItem(
                                app = app,
                                isBlocked = isBlocked,
                                onToggle = { viewModel.toggleAppBlocked(app) }
                            )
                        }
                    }
                }
            }
        }
    }
}
}

@Composable
fun ProtectionStatusBanner(
    status: ProtectionStatus,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onRestart: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val missingAccessibility = status == ProtectionStatus.PENDENTE_ACESSIBILIDADE || status == ProtectionStatus.PENDENTE_AMBAS
    val missingOverlay = status == ProtectionStatus.PENDENTE_OVERLAY || status == ProtectionStatus.PENDENTE_AMBAS

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Card(
            colors = CardDefaults.cardColors(
                containerColor = if (status == ProtectionStatus.ATIVO) {
                    colors.primaryContainer
                } else {
                    colors.errorContainer
                },
                contentColor = MaterialTheme.colorScheme.onSurface
            ),
            shape = RoundedCornerShape(12.dp)
        ) {
            Row(
                modifier = Modifier.padding(vertical = 10.dp, horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (status == ProtectionStatus.ATIVO) Icons.Default.Lock else Icons.Default.LockOpen,
                    contentDescription = stringResource(R.string.content_description_protection_status),
                    tint = if (status == ProtectionStatus.ATIVO) colors.primary else colors.onSurfaceVariant
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (status == ProtectionStatus.ATIVO) {
                            stringResource(R.string.protection_active_title)
                        } else if (status == ProtectionStatus.MONITOR_PARADO) {
                            stringResource(R.string.protection_stopped_title)
                        } else {
                            stringResource(R.string.protection_pending_title)
                        },
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = when (status) {
                            ProtectionStatus.ATIVO -> stringResource(R.string.protection_active_message)
                            ProtectionStatus.PENDENTE_ACESSIBILIDADE -> stringResource(R.string.protection_pending_accessibility)
                            ProtectionStatus.PENDENTE_OVERLAY -> stringResource(R.string.protection_pending_overlay)
                            ProtectionStatus.PENDENTE_AMBAS -> stringResource(R.string.protection_pending_both)
                            ProtectionStatus.MONITOR_PARADO -> stringResource(R.string.protection_stopped_message)
                        },
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
                if (status != ProtectionStatus.ATIVO) {
                    Column {
                        if (missingAccessibility) {
                            PermissionActionRow(
                                text = stringResource(R.string.protection_open_accessibility),
                                onClick = onOpenAccessibilitySettings,
                                color = colors.onSurface
                            )
                        }
                        if (missingOverlay) {
                            PermissionActionRow(
                                text = stringResource(R.string.protection_open_overlay),
                                onClick = onOpenOverlaySettings,
                                color = colors.onSurface
                            )
                        }
                        if (status == ProtectionStatus.MONITOR_PARADO) {
                            PermissionActionRow(
                                text = stringResource(R.string.protection_restart),
                                onClick = onRestart,
                                color = colors.onSurface
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NoticeCard(notice: Notice, onAccept: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val (title, message) = when (notice) {
        is Notice.Gap -> stringResource(R.string.notice_gap_title) to
            stringResource(R.string.notice_gap_message, BlockHost.gapPeriod(context, notice.gap))
        Notice.Battery -> stringResource(R.string.notice_battery_title) to stringResource(R.string.notice_battery_message)
        Notice.Notifications ->
            stringResource(R.string.notice_notifications_title) to stringResource(R.string.notice_notifications_message)
    }
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(Modifier.padding(start = 12.dp, end = 12.dp, top = 10.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(message, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.align(Alignment.End)) {
                if (notice !is Notice.Gap) {
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.notice_not_now)) }
                }
                TextButton(onClick = onAccept) {
                    Text(stringResource(if (notice is Notice.Gap) R.string.notice_ok else R.string.notice_allow))
                }
            }
        }
    }
}

@Composable
private fun PermissionActionRow(
    text: String,
    onClick: () -> Unit,
    color: androidx.compose.ui.graphics.Color
) {
    TextButton(onClick = onClick) {
        Text(text, fontWeight = FontWeight.Medium, color = color)
    }
}

@Composable
fun AppListItem(
    app: AppInfo,
    isBlocked: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val lockTint by animateColorAsState(
        targetValue = if (isBlocked) colors.primary else colors.onSurfaceVariant,
        label = "lockTint"
    )

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = colors.surface,
            contentColor = colors.onSurface
        ),
        border = BorderStroke(1.dp, colors.outlineVariant),
        shape = RoundedCornerShape(16.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppIcon(app)

            // App name + status
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = app.label,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface
                )
                Text(
                    text = if (isBlocked) stringResource(R.string.app_state_blocked)
                    else stringResource(R.string.app_state_unblocked),
                    fontSize = 12.sp,
                    color = if (isBlocked) colors.primary else colors.onSurfaceVariant
                )
            }

            // Lock toggle — o ícone reflete fielmente o estado:
            // cadeado FECHADO = bloqueado, cadeado ABERTO = desbloqueado.
            IconButton(onClick = onToggle) {
                val icon: ImageVector = if (isBlocked) Icons.Default.Lock else Icons.Default.LockOpen
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(
                            if (isBlocked) colors.primaryContainer
                            else colors.surfaceVariant
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = if (isBlocked) stringResource(R.string.lock_tooltip_blocked)
                        else stringResource(R.string.lock_tooltip_unblocked),
                        tint = lockTint,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}
