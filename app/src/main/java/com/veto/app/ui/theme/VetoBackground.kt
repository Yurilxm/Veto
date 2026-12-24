package com.veto.app.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.compositeOver

/** Fundo do Veto: quase preto, com um brilho vermelho muito leve no topo. */
@Composable
fun VetoBackground(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val glow = colors.primary.copy(alpha = 0.07f).compositeOver(colors.background)
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(0f to glow, 0.45f to colors.background))
    ) {
        content()
    }
}
