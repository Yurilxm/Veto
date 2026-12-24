package com.veto.app.ui.component

import android.text.format.DateUtils
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veto.app.R
import com.veto.app.model.LockType
import com.veto.app.ui.UnlockViewModel
import com.veto.app.ui.theme.VetoBackground

/** Conteúdo comum da tela de bloqueio e da trava do Veto. */
@Composable
fun UnlockContent(
    viewModel: UnlockViewModel,
    title: String,
    subtitle: String,
    onCancel: (() -> Unit)? = null
) {
    val config by viewModel.lockConfig.collectAsState()
    val input by viewModel.input.collectAsState()
    val pattern by viewModel.patternInput.collectAsState()
    val error by viewModel.error.collectAsState()
    val isLockedOut by viewModel.isLockedOut.collectAsState()
    val lockoutSeconds by viewModel.lockoutSeconds.collectAsState()
    val showRecovery by viewModel.showRecoveryOption.collectAsState()
    val isChecking by viewModel.isChecking.collectAsState()
    var recoveryCode by remember { mutableStateOf("") }

    // Balança o conteúdo quando chega um erro novo
    val shake = remember { Animatable(0f) }
    LaunchedEffect(error) {
        if (error != null) {
            listOf(14f, -14f, 10f, -10f, 0f).forEach { shake.animateTo(it, tween(45)) }
        }
    }

    VetoBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            LockBadge()
            Spacer(Modifier.height(16.dp))
            Text(title, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
            Text(
                subtitle,
                modifier = Modifier.padding(top = 4.dp),
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(24.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { translationX = shake.value },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                when {
                    isLockedOut -> ErrorText(
                        stringResource(
                            R.string.lock_screen_locked_out,
                            DateUtils.formatElapsedTime(lockoutSeconds.toLong())
                        )
                    )
                    showRecovery -> {
                        RecoveryCodeInput(
                            code = recoveryCode,
                            onCodeChange = { recoveryCode = it },
                            onSubmit = { viewModel.submitRecoveryCode(recoveryCode) },
                            onCancel = {
                                recoveryCode = ""
                                viewModel.hideRecoveryOption()
                            },
                            enabled = !isChecking
                        )
                        ErrorText(error, Modifier.padding(top = 12.dp))
                    }
                    else -> when (config.lockType) {
                        LockType.PIN -> {
                            PinDots(input.length)
                            ErrorText(error, Modifier.padding(vertical = 12.dp))
                            PinPad(
                                pin = input,
                                onEdit = viewModel::editInput,
                                onSubmit = viewModel::submit,
                                enabled = !isChecking
                            )
                        }
                        LockType.PATTERN -> {
                            PatternGrid(
                                pattern = pattern,
                                onPatternChange = viewModel::updatePattern,
                                modifier = Modifier.size(280.dp),
                                enabled = !isChecking
                            )
                            ErrorText(error, Modifier.padding(vertical = 12.dp))
                            Button(
                                onClick = viewModel::submit,
                                enabled = pattern.isNotEmpty() && !isChecking,
                                modifier = Modifier.size(width = 280.dp, height = 52.dp)
                            ) { Text(stringResource(R.string.pin_gate_unlock)) }
                        }
                        LockType.NONE -> Button(onClick = viewModel::submit, enabled = !isChecking) {
                            Text(stringResource(R.string.lock_continuar))
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            if (!isLockedOut && !showRecovery && config.lockType != LockType.NONE) {
                TextButton(onClick = viewModel::showRecoveryOption) {
                    Text(stringResource(R.string.lock_screen_use_recovery))
                }
            }
            if (onCancel != null) {
                TextButton(onClick = onCancel) { Text(stringResource(R.string.dialog_cancel)) }
            }
        }
    }
}

/** Selo com o cadeado, usado no topo das telas de bloqueio e de boas-vindas. */
@Composable
fun LockBadge(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .size(64.dp)
            .background(colors.primaryContainer, CircleShape)
            .border(1.dp, colors.primary.copy(alpha = 0.5f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(Icons.Outlined.Lock, contentDescription = null, tint = colors.primary, modifier = Modifier.size(30.dp))
    }
}
