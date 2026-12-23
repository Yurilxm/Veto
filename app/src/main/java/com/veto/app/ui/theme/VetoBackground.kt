package com.veto.app.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

private val VetoBackgroundBase = Color(0xFF08080A)
private val VetoBackgroundMid = Color(0xFF0C0C0E)
private val VetoBackgroundSurface = Color(0xFF121214)

/**
 * Identidade visual do Veto: fundo escuro com profundidade e tecnologia.
 *
 * - Gradiente radial sutil (centro mais claro → bordas mais escuras)
 * - Grade quadriculada ultra-sutil (alpha ~0.015) para textura tátil
 * - Refinamento inspirado no acabamento "scanner inteligente"
 */
@Composable
fun VetoBackground(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(VetoBackgroundMid, VetoBackgroundBase, VetoBackgroundSurface),
                    center = Offset(0.5f, 0.3f),
                    radius = 1.2f
                )
            )
    ) {
        VetoGridOverlay()
        content()
    }
}

/** Grade de linhas ultra-sutil para dar profundidade tátil ao fundo escuro. */
@Composable
private fun VetoGridOverlay() {
    val density = LocalDensity.current
    val spacingPx = with(density) { 28.dp.toPx() }
    val gridColor = Color(0xFF1A1A1D).copy(alpha = 0.015f)

    Box(modifier = Modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val width = size.width
            val height = size.height

            var x = spacingPx
            while (x < width) {
                drawLine(
                    color = gridColor,
                    start = Offset(x, 0f),
                    end = Offset(x, height),
                    strokeWidth = with(density) { 0.5.dp.toPx() }
                )
                x += spacingPx
            }
            var y = spacingPx
            while (y < height) {
                drawLine(
                    color = gridColor,
                    start = Offset(0f, y),
                    end = Offset(width, y),
                    strokeWidth = with(density) { 0.5.dp.toPx() }
                )
                y += spacingPx
            }
        }
    }
}

/**
 * Card surface com borda translúcida iluminada — estilo "scanner inteligente".
 * Usa surfaceVariant com outline sutil para criar profundidade sem peso visual.
 */
@Composable
fun VetoCard(
    modifier: Modifier = Modifier,
    elevated: Boolean = false,
    content: @Composable () -> Unit
) {
    val colors = androidx.compose.material3.MaterialTheme.colorScheme
    val surfaceColor = if (elevated) colors.surface else colors.surfaceVariant
    val borderColor = if (elevated) colors.outline else colors.outlineVariant

    androidx.compose.material3.Card(
        modifier = modifier,
        colors = androidx.compose.material3.CardDefaults.cardColors(
            containerColor = surfaceColor,
            contentColor = colors.onSurface
        ),
        border = androidx.compose.foundation.BorderStroke(1.dp, borderColor),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
        elevation = androidx.compose.material3.CardDefaults.cardElevation(
            defaultElevation = if (elevated) 4.dp else 0.dp
        )
    ) {
        content()
    }
}

/**
 * Banner de status com brilho de acento lateral — para Ativo/Pendente.
 */
@Composable
fun VetoStatusBanner(
    modifier: Modifier = Modifier,
    isActive: Boolean,
    content: @Composable () -> Unit
) {
    val colors = androidx.compose.material3.MaterialTheme.colorScheme
    val accentColor = if (isActive) colors.primary else colors.error

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
            .background(colors.surfaceVariant)
    ) {
        // Linha de acento lateral
        Box(
            modifier = Modifier
                .width(3.dp)
                .fillMaxHeight()
                .background(accentColor)
                .clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
        )
        content()
    }
}
