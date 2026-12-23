package com.veto.app.ui.component

import android.view.MotionEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veto.app.model.PatternPoint
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.ExperimentalComposeUiApi
import kotlin.OptIn
import androidx.compose.material3.TextButton

@Composable
fun PinDotsDisplay(length: Int) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val outlineColor = MaterialTheme.colorScheme.outline
    Row(
        modifier = Modifier.padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        repeat(8) { index ->
            val isFilled = index < length
            Canvas(modifier = Modifier.size(16.dp)) {
                val color = if (isFilled) primaryColor else outlineColor
                val center = Offset(size.width / 2f, size.height / 2f)
                val radius = 8.dp.toPx()
                drawCircle(
                    color = color,
                    center = center,
                    radius = radius,
                    style = if (isFilled) androidx.compose.ui.graphics.drawscope.Fill else androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx())
                )
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun PatternGrid(
    pattern: List<PatternPoint>,
    onPatternChange: (List<PatternPoint>) -> Unit,
    modifier: Modifier = Modifier
) {
    val gridSize = 3
    val pointRadius = 24f

    val primaryColor = MaterialTheme.colorScheme.primary
    val surfaceVariantColor = MaterialTheme.colorScheme.surfaceVariant
    val onSurfaceVariantColor = MaterialTheme.colorScheme.onSurfaceVariant
    val onPrimaryColor = MaterialTheme.colorScheme.onPrimary

    // Get TextMeasurer from composition context for drawing text on Canvas
    val textMeasurer = rememberTextMeasurer()

    // Pre-measure text for selected points
    val textLayoutResults = remember(pattern) {
        pattern.mapIndexed { index, _ ->
            val annotatedString = AnnotatedString("${index + 1}")
            val style = TextStyle(
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
                color = onPrimaryColor
            )
            textMeasurer.measure(annotatedString, style)
        }
    }

    // Use a BoxWithConstraints to get the size, then use pointerInteropFilter for touch handling
    BoxWithConstraints(
        modifier = modifier
            .background(surfaceVariantColor, RoundedCornerShape(16.dp))
    ) {
        val width = constraints.maxWidth.toFloat()
        val height = constraints.maxHeight.toFloat()
        val cellWidth = width / gridSize.toFloat()
        val cellHeight = height / gridSize.toFloat()

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInteropFilter { event: MotionEvent ->
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN,
                        MotionEvent.ACTION_MOVE -> {
                            val pos = Offset(event.x, event.y)
                            val col = (pos.x / cellWidth).toInt().coerceIn(0, gridSize - 1)
                            val row = (pos.y / cellHeight).toInt().coerceIn(0, gridSize - 1)
                            val point = PatternPoint(col, row)

                            if (!pattern.contains(point)) {
                                onPatternChange(pattern + point)
                            }
                            true
                        }
                        else -> false
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                // Draw lines between points
                val path = Path()
                var first = true
                pattern.forEach { point ->
                    val x = (point.x.toFloat() + 0.5f) * cellWidth
                    val y = (point.y.toFloat() + 0.5f) * cellHeight
                    if (first) {
                        path.moveTo(x, y)
                        first = false
                    } else {
                        path.lineTo(x, y)
                    }
                }
                drawPath(
                    path = path,
                    color = primaryColor,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 4f)
                )

                // Draw points
                for (row in 0 until gridSize) {
                    for (col in 0 until gridSize) {
                        val point = PatternPoint(col, row)
                        val isSelected = pattern.contains(point)
                        val x = (col.toFloat() + 0.5f) * cellWidth
                        val y = (row.toFloat() + 0.5f) * cellHeight
                        val color = if (isSelected) primaryColor else onSurfaceVariantColor.copy(alpha = 0.4f)
                        drawCircle(
                            color = color,
                            center = Offset(x, y),
                            radius = pointRadius,
                            style = if (isSelected) androidx.compose.ui.graphics.drawscope.Fill else androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx())
                        )
                        if (isSelected) {
                            val index = pattern.indexOfFirst { it == point }
                            // Draw point number using pre-measured TextLayoutResult
                            val textLayout = textLayoutResults[index]
                            val textSize = textLayout.size
                            drawText(
                                textLayoutResult = textLayout,
                                color = onPrimaryColor,
                                topLeft = Offset(x - textSize.width / 2f, y - textSize.height / 2f)
                            )
                        }
                    }
                }
            }
        }
    }
}
// ---------------------------------------------------------------------
// Componentes compartilhados entre PinGateScreen e LockOverlayScreen
// (antes havia três cópias divergentes do mesmo campo/recado/lockout).
// ---------------------------------------------------------------------

/** Recado de lockout progressivo — usado no overlay e no gate do app. */
@Composable
fun LockoutMessage(seconds: Int) {
    Text(
        text = androidx.compose.ui.res.stringResource(com.veto.app.R.string.lock_screen_locked_out, seconds),
        fontSize = 14.sp,
        color = MaterialTheme.colorScheme.error,
        fontWeight = FontWeight.Medium
    )
}

/** Campo de PIN com máscara + alternar visibilidade, usado nos dois gates. */
@Composable
fun PinPasswordField(
    value: String,
    onValueChange: (String) -> Unit,
    showPin: Boolean,
    onShowPinChange: (Boolean) -> Unit,
    onSubmit: () -> Unit,
    isError: Boolean,
    modifier: Modifier = Modifier,
    label: String? = null
) {
    androidx.compose.material3.OutlinedTextField(
        value = value,
        onValueChange = { if (it.length <= 8 && it.all(Char::isDigit)) onValueChange(it) },
        modifier = modifier,
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
            keyboardType = androidx.compose.ui.text.input.KeyboardType.NumberPassword,
            imeAction = androidx.compose.ui.text.input.ImeAction.Done
        ),
        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { onSubmit() }),
        visualTransformation = if (showPin) androidx.compose.ui.text.input.VisualTransformation.None
        else androidx.compose.ui.text.input.PasswordVisualTransformation(),
        singleLine = true,
        maxLines = 1,
        isError = isError,
        label = label?.let { { Text(it) } },
        trailingIcon = {
            androidx.compose.material3.IconButton(onClick = { onShowPinChange(!showPin) }) {
                androidx.compose.material3.Icon(
                    imageVector = if (showPin) Icons.Default.VisibilityOff
                    else Icons.Default.Visibility,
                    contentDescription = if (showPin) androidx.compose.ui.res.stringResource(com.veto.app.R.string.lock_hide)
                    else androidx.compose.ui.res.stringResource(com.veto.app.R.string.lock_show),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    )
}

/** Entrada do código de recuperação — usada no overlay e no gate do app. */
@Composable
fun RecoveryCodeInput(
    recoveryCode: String,
    onRecoveryCodeChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onCancel: () -> Unit,
    error: String?
) {
    androidx.compose.foundation.layout.Column(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            androidx.compose.ui.res.stringResource(com.veto.app.R.string.lock_screen_recovery_hint),
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        androidx.compose.material3.OutlinedTextField(
            value = recoveryCode,
            onValueChange = onRecoveryCodeChange,
            modifier = Modifier.fillMaxWidth(),
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                keyboardType = androidx.compose.ui.text.input.KeyboardType.Text,
                imeAction = androidx.compose.ui.text.input.ImeAction.Done
            ),
            keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { onSubmit() }),
            singleLine = true,
            maxLines = 1,
            isError = error != null
        )

        error?.let {
            Text(it, fontSize = 14.sp, color = MaterialTheme.colorScheme.error)
        }

        androidx.compose.foundation.layout.Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            TextButton(onClick = onCancel) {
                Text(androidx.compose.ui.res.stringResource(com.veto.app.R.string.dialog_cancel))
            }
            androidx.compose.material3.Button(onClick = onSubmit) {
                Text(androidx.compose.ui.res.stringResource(com.veto.app.R.string.dialog_ok))
            }
        }
    }
}
