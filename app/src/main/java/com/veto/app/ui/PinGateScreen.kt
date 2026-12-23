package com.veto.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veto.app.R
import com.veto.app.model.PatternPoint
import com.veto.app.ui.component.LockoutMessage
import com.veto.app.ui.component.PinDotsDisplay
import com.veto.app.ui.component.PinPasswordField
import com.veto.app.ui.component.PatternGrid
import com.veto.app.ui.component.RecoveryCodeInput

/**
 * Tela de trava do próprio app (Veto): antes de abrir o app,
 * quando um bloqueio (PIN ou padrão) foi configurado, é exigido
 * o mesmo PIN/padrão para desbloquear a tela principal.
 *
 * Agora com lockout progressivo (compartilhado com o overlay) e
 * opção de código de recuperação — antes era brute-forceável e sem saída.
 */
@Composable
fun PinGateScreen(
    viewModel: PinGateViewModel,
    onUnlock: () -> Unit
) {
    val lockConfig by viewModel.lockConfig.collectAsState()
    val input by viewModel.input.collectAsState()
    val pattern by viewModel.patternInput.collectAsState()
    val error by viewModel.error.collectAsState()
    val isLockedOut by viewModel.isLockedOut.collectAsState()
    val lockoutSeconds by viewModel.lockoutSeconds.collectAsState()
    val showRecoveryOption by viewModel.showRecoveryOption.collectAsState()
    val recoveryError by viewModel.recoveryError.collectAsState()
    val unlocked by viewModel.unlocked.collectAsState()

    val lockType = lockConfig?.lockType ?: com.veto.app.model.LockType.NONE

    var showPin by remember { mutableStateOf(false) }
    var recoveryCode by remember { mutableStateOf("") }

    LaunchedEffect(unlocked) {
        if (unlocked) onUnlock()
    }

    // Shake animado quando uma nova mensagem de erro chega
    var lastError by remember { mutableStateOf<String?>(null) }
    val shakeOffset = remember { Animatable(0f) }
    LaunchedEffect(error, recoveryError) {
        val currentError = error ?: recoveryError
        if (currentError != null && currentError != lastError) {
            lastError = currentError
            repeat(4) { i ->
                shakeOffset.animateTo(
                    targetValue = if (i % 2 == 0) 14f else -14f,
                    animationSpec = tween(durationMillis = 45)
                )
            }
            shakeOffset.animateTo(0f, animationSpec = tween(durationMillis = 45))
        } else if (currentError == null) {
            lastError = null
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.graphicsLayer { translationX = shakeOffset.value }
        ) {
            // Logo/ícone do Veto no topo, com hierarquia visual
            Box(
                modifier = Modifier
                    .size(80.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(40.dp)
                )
            }

            Text(
                text = stringResource(R.string.pin_gate_title),
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = stringResource(R.string.pin_gate_subtitle),
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (isLockedOut) {
            Spacer(modifier = Modifier.size(24.dp))
            LockoutMessage(seconds = lockoutSeconds)
        } else if (showRecoveryOption) {
            Spacer(modifier = Modifier.size(24.dp))
            RecoveryCodeInput(
                recoveryCode = recoveryCode,
                onRecoveryCodeChange = {
                    recoveryCode = it
                    viewModel.clearRecoveryError()
                },
                onSubmit = { viewModel.onRecoveryCodeSubmit(recoveryCode) },
                onCancel = {
                    viewModel.hideRecoveryOption()
                    recoveryCode = ""
                },
                error = recoveryError
            )
        } else {
            when (lockType) {
                com.veto.app.model.LockType.PIN -> {
                    Spacer(modifier = Modifier.size(24.dp))

                    PinPasswordField(
                        value = input,
                        onValueChange = { viewModel.updateInput(it) },
                        showPin = showPin,
                        onShowPinChange = { showPin = it },
                        onSubmit = { viewModel.onUnlockAttempt() },
                        isError = error != null,
                        modifier = Modifier.fillMaxWidth(),
                        label = stringResource(R.string.settings_lock_type_pin)
                    )

                    PinDotsDisplay(input.length)

                    error?.let {
                        Text(
                            it,
                            color = MaterialTheme.colorScheme.error,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    Button(
                        onClick = { viewModel.onUnlockAttempt() },
                        enabled = input.isNotEmpty(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text(stringResource(R.string.pin_gate_unlock), fontWeight = FontWeight.SemiBold)
                    }
                }
                com.veto.app.model.LockType.PATTERN -> {
                    Spacer(modifier = Modifier.size(24.dp))
                    PatternGrid(
                        pattern = pattern,
                        onPatternChange = { newPattern: List<PatternPoint> ->
                            viewModel.updatePattern(newPattern)
                        },
                        modifier = Modifier.size(240.dp)
                    )
                    error?.let {
                        Text(
                            it,
                            color = MaterialTheme.colorScheme.error,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    Button(
                        onClick = { viewModel.onUnlockAttempt() },
                        enabled = pattern.isNotEmpty(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                    ) {
                        Text(stringResource(R.string.pin_gate_unlock))
                    }
                }
                else -> Button(onClick = onUnlock) {
                    Text(stringResource(R.string.pin_gate_unlock))
                }
            }

            // Saída de emergência: código de recuperação também abre o app
            if (lockType != com.veto.app.model.LockType.NONE) {
                TextButton(onClick = { viewModel.showRecoveryOption() }) {
                    Text(stringResource(R.string.lock_screen_use_recovery))
                }
            }
        }
    }
}
