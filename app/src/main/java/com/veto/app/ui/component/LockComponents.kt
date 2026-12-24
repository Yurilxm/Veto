package com.veto.app.ui.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veto.app.R
import com.veto.app.model.PatternPoint
import com.veto.app.util.PinRules

/** Um ponto por dígito; os 4 primeiros (tamanho mínimo) ficam destacados. */
@Composable
fun PinDots(length: Int, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val description = stringResource(R.string.pin_dots_description, length)
    Row(
        modifier = modifier.clearAndSetSemantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        repeat(PinRules.MAX_LENGTH) { index ->
            val filled = index < length
            Box(
                Modifier
                    .size(14.dp)
                    .clip(CircleShape)
                    .background(if (filled) colors.primary else Color.Transparent)
                    .border(
                        2.dp,
                        if (filled || index < PinRules.MIN_LENGTH) colors.primary else colors.outline,
                        CircleShape
                    )
            )
        }
    }
}

/**
 * Teclado numérico próprio. Só produz dígitos e respeita o tamanho máximo, então
 * não há como cadastrar um PIN impossível de digitar depois.
 *
 * [onEdit] recebe a edição, e não o PIN pronto: ela deve ser aplicada ao valor
 * atual do estado. Partir do [pin] já desenhado perdia dígitos em toques rápidos.
 */
@Composable
fun PinPad(
    pin: String,
    onEdit: (edit: (String) -> String) -> Unit,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val canSubmit = enabled && pin.length >= PinRules.MIN_LENGTH
    Column(modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        listOf("123", "456", "789").forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                row.forEach { digit ->
                    PinKey(enabled = enabled, onClick = { onEdit { PinRules.sanitize(it + digit) } }) {
                        Text(digit.toString(), fontSize = 26.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            PinKey(enabled = enabled && pin.isNotEmpty(), onClick = { onEdit { it.dropLast(1) } }) {
                Icon(Icons.AutoMirrored.Outlined.Backspace, stringResource(R.string.pin_pad_delete))
            }
            PinKey(enabled = enabled, onClick = { onEdit { PinRules.sanitize(it + "0") } }) {
                Text("0", fontSize = 26.sp, fontWeight = FontWeight.Medium)
            }
            PinKey(enabled = canSubmit, highlighted = canSubmit, onClick = onSubmit) {
                Icon(Icons.Default.Check, stringResource(R.string.dialog_ok), Modifier.size(28.dp))
            }
        }
    }
}

@Composable
private fun PinKey(
    enabled: Boolean,
    onClick: () -> Unit,
    highlighted: Boolean = false,
    content: @Composable () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(72.dp),
        shape = CircleShape,
        color = if (highlighted) colors.primary else colors.surface,
        contentColor = when {
            highlighted -> colors.onPrimary
            enabled -> colors.onSurface
            else -> colors.onSurface.copy(alpha = 0.35f)
        },
        border = if (highlighted) null else BorderStroke(1.dp, colors.outlineVariant)
    ) {
        Box(contentAlignment = Alignment.Center) { content() }
    }
}

/** Campo do padrão 3x3. Tocar de novo começa outro desenho. */
@OptIn(ExperimentalComposeUiApi::class) // PointerInputChange.historical
@Composable
fun PatternGrid(
    pattern: List<PatternPoint>,
    onPatternChange: (List<PatternPoint>) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val colors = MaterialTheme.colorScheme
    val haptics = LocalHapticFeedback.current
    val currentOnChange by rememberUpdatedState(onPatternChange)
    val description = stringResource(R.string.pattern_grid_description, pattern.size)

    Canvas(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(colors.surface)
            .border(1.dp, colors.outlineVariant, RoundedCornerShape(20.dp))
            .semantics { contentDescription = description }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    // Acumula no próprio gesto: vários toques podem chegar entre
                    // duas composições, e partir do estado da tela perdia pontos.
                    val drawn = mutableListOf<PatternPoint>()
                    fun visit(position: Offset) {
                        val point = PatternGeometry.pointAt(position.x / size.width, position.y / size.height)
                        if (point != null && point !in drawn) {
                            drawn += point
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            currentOnChange(drawn.toList())
                        }
                    }

                    val down = awaitFirstDown()
                    down.consume()
                    visit(down.position)
                    do {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                        change?.historical?.forEach { visit(it.position) }
                        change?.let {
                            visit(it.position)
                            it.consume()
                        }
                    } while (change?.pressed == true)
                }
            }
    ) {
        val cell = size.width / PatternGeometry.SIZE
        fun center(point: PatternPoint) = Offset((point.x + 0.5f) * cell, (point.y + 0.5f) * cell)

        if (pattern.size > 1) {
            val path = Path().apply {
                pattern.forEachIndexed { index, point ->
                    val c = center(point)
                    if (index == 0) moveTo(c.x, c.y) else lineTo(c.x, c.y)
                }
            }
            drawPath(
                path,
                colors.primary.copy(alpha = 0.6f),
                style = Stroke(6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }
        for (x in 0 until PatternGeometry.SIZE) {
            for (y in 0 until PatternGeometry.SIZE) {
                val point = PatternPoint(x, y)
                if (point in pattern) {
                    drawCircle(colors.primary.copy(alpha = 0.2f), 24.dp.toPx(), center(point))
                    drawCircle(colors.primary, 10.dp.toPx(), center(point))
                } else {
                    drawCircle(colors.onSurfaceVariant.copy(alpha = 0.6f), 6.dp.toPx(), center(point))
                }
            }
        }
    }
}

/** Mensagem de erro com altura reservada, para o conteúdo não pular quando ela aparece. */
@Composable
fun ErrorText(message: String?, modifier: Modifier = Modifier) {
    Text(
        text = message.orEmpty(),
        modifier = modifier.fillMaxWidth().heightIn(min = 20.dp),
        color = MaterialTheme.colorScheme.error,
        fontSize = 14.sp,
        fontWeight = FontWeight.Medium,
        textAlign = TextAlign.Center
    )
}

/** Entrada do código de recuperação. */
@Composable
fun RecoveryCodeInput(
    code: String,
    onCodeChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onCancel: () -> Unit,
    enabled: Boolean
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        OutlinedTextField(
            value = code,
            onValueChange = onCodeChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.lock_screen_recovery_hint)) },
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Characters,
                autoCorrectEnabled = false,
                imeAction = ImeAction.Done
            ),
            keyboardActions = KeyboardActions(onDone = { onSubmit() }),
            singleLine = true,
            shape = RoundedCornerShape(14.dp)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 4.dp)) {
            TextButton(onClick = onCancel) { Text(stringResource(R.string.dialog_cancel)) }
            Button(onClick = onSubmit, enabled = enabled && code.isNotBlank()) {
                Text(stringResource(R.string.dialog_ok))
            }
        }
    }
}
