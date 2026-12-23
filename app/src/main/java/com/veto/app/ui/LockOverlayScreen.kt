package com.veto.app.ui

import android.content.Context
import android.os.CountDownTimer
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextAlign
import com.veto.app.R
import com.veto.app.model.LockType
import com.veto.app.model.PatternPoint
import com.veto.app.ui.component.PinDotsDisplay
import com.veto.app.ui.component.PinPasswordField
import com.veto.app.ui.component.PatternGrid
import com.veto.app.ui.component.RecoveryCodeInput

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LockOverlayScreen(
    viewModel: LockOverlayViewModel,
    onDismiss: () -> Unit
) {
    val lockConfig by viewModel.lockConfig.collectAsState()
    val input by viewModel.input.collectAsState()
    val patternInput by viewModel.patternInput.collectAsState()
    val error by viewModel.error.collectAsState()
    val isLockedOut by viewModel.isLockedOut.collectAsState()
    val lockoutSeconds by viewModel.lockoutSeconds.collectAsState()
    val showRecoveryOption by viewModel.showRecoveryOption.collectAsState()
    val context = LocalContext.current

    var showPin by remember { mutableStateOf(false) }
    var recoveryCode by remember { mutableStateOf("") }

    // Shake animado quando uma nova mensagem de erro chega
    var lastError by remember { mutableStateOf<String?>(null) }
    val shakeOffset = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(error) {
        if (error != null && error != lastError) {
            lastError = error
            repeat(4) { i ->
                shakeOffset.animateTo(
                    targetValue = if (i % 2 == 0) 14f else -14f,
                    animationSpec = androidx.compose.animation.core.tween(durationMillis = 45)
                )
            }
            shakeOffset.animateTo(0f, animationSpec = androidx.compose.animation.core.tween(durationMillis = 45))
        } else if (error == null) {
            lastError = null
        }
    }

    val lockType = lockConfig?.lockType ?: LockType.NONE

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.7f))
            .padding(24.dp)
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 24.dp)
                .graphicsLayer { translationX = shakeOffset.value },
            colors = CardDefaults.cardColors(
                containerColor = androidx.compose.material3.MaterialTheme.colorScheme.surface
            ),
            border = androidx.compose.foundation.BorderStroke(1.dp, androidx.compose.material3.MaterialTheme.colorScheme.outlineVariant),
            shape = RoundedCornerShape(24.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Header
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = null,
                        tint = androidx.compose.material3.MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(48.dp)
                    )
                    Text(
                        stringResource(R.string.lock_screen_title),
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold
                    )
                    lockConfig?.let { config ->
                        Text(
                            text = stringResource(R.string.lock_screen_message, config.unlockDurationMinutes),
                            fontSize = 14.sp,
                            color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                        )
                    }
                }

                // Lockout indicator
                if (isLockedOut) {
                    com.veto.app.ui.component.LockoutMessage(seconds = lockoutSeconds)
                } else {
                    // Input area
                    when (lockType) {
                        LockType.PIN -> PinLockInput(
                            input = input,
                            onInputChange = { viewModel.updateInput(it) },
                            showPin = showPin,
                            onShowPinChange = { showPin = it },
                            onSubmit = { viewModel.onSubmit() },
                            error = error,
                            onRecoveryClick = { viewModel.showRecoveryOption() }
                        )
                        LockType.PATTERN -> PatternLockInput(
                            pattern = patternInput,
                            onPatternChange = { viewModel.addPatternPoint(it) },
                            onClear = { viewModel.clearPattern() },
                            onSubmit = { viewModel.onSubmit() },
                            error = error,
                            onRecoveryClick = { viewModel.showRecoveryOption() }
                        )
                        else -> {
                            Text(stringResource(R.string.lock_none_configured), color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant)
                            Button(onClick = { viewModel.onSubmit() }) {
                                Text(stringResource(R.string.lock_continuar))
                            }
                        }
                    }
                }

                // Recovery code input
                if (showRecoveryOption && !isLockedOut) {
                    RecoveryCodeInput(
                        recoveryCode = recoveryCode,
                        onRecoveryCodeChange = { recoveryCode = it },
                        onSubmit = { viewModel.onRecoveryCodeSubmit(recoveryCode) },
                        onCancel = { viewModel.hideRecoveryOption(); recoveryCode = "" },
                        error = error
                    )
                }
            }
        }
    }
}

@Composable
fun PinLockInput(
    input: String,
    onInputChange: (String) -> Unit,
    showPin: Boolean,
    onShowPinChange: (Boolean) -> Unit,
    onSubmit: () -> Unit,
    error: String?,
    onRecoveryClick: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        PinPasswordField(
            value = input,
            onValueChange = onInputChange,
            showPin = showPin,
            onShowPinChange = onShowPinChange,
            onSubmit = onSubmit,
            isError = error != null,
            modifier = Modifier.width(280.dp)
        )

        PinDotsDisplay(input.length)

        error?.let {
            Text(it, fontSize = 14.sp, color = androidx.compose.material3.MaterialTheme.colorScheme.error)
        }

        TextButton(onClick = onRecoveryClick) {
            Text(stringResource(R.string.lock_screen_use_recovery))
        }
    }
}

@Composable
fun PatternLockInput(
    pattern: List<PatternPoint>,
    onPatternChange: (PatternPoint) -> Unit,
    onClear: () -> Unit,
    onSubmit: () -> Unit,
    error: String?,
    onRecoveryClick: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        PatternGrid(
            pattern = pattern,
            onPatternChange = { newPattern ->
                if (newPattern.size > pattern.size) {
                    onPatternChange(newPattern.last())
                }
            },
            modifier = Modifier.size(280.dp)
        )

        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            TextButton(onClick = onClear) {
                Text(stringResource(R.string.lock_limpar))
            }
            TextButton(onClick = onSubmit) {
                Text(stringResource(R.string.lock_confirmar))
            }
        }

        error?.let {
            Text(it, fontSize = 14.sp, color = androidx.compose.material3.MaterialTheme.colorScheme.error)
        }

        TextButton(onClick = onRecoveryClick) {
            Text(stringResource(R.string.lock_screen_use_recovery))
        }
    }
}

