package com.veto.app.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Identidade Veto (vermelho) sobre a base do Scanner Inteligente: fundo quase
// preto, painéis neutros e bordas brancas translúcidas. Branco e cinza para a
// informação; vermelho só para ação e estado de bloqueio.
private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFFE53935),           // Vermelho vibrante - acento principal
    primaryContainer = Color(0xFF2A1112),  // Vermelho profundo - containers ativos
    onPrimary = Color(0xFFFFFFFF),
    onPrimaryContainer = Color(0xFFFFCDD2),
    secondary = Color(0xFF8A8A8A),         // Cinza médio - elementos secundários
    secondaryContainer = Color(0xFF1E1E22), // Grafite elevado - cards/surfaces
    onSecondary = Color(0xFFFFFFFF),
    onSecondaryContainer = Color(0xFFB8B8B8),
    tertiary = Color(0xFF6E6E73),          // Cinza mais frio - tertiary
    tertiaryContainer = Color(0xFF1E1E22),
    onTertiary = Color(0xFFFFFFFF),
    onTertiaryContainer = Color(0xFFB8B8B8),
    error = Color(0xFFEF5350),
    errorContainer = Color(0xFF7F1D1D),
    onError = Color(0xFFFFFFFF),
    onErrorContainer = Color(0xFFEF9A9A),
    background = Color(0xFF050506),        // Quase preto - base
    onBackground = Color(0xFFFFFFFF),
    surface = Color(0xFF141416),           // Grafite profundo - surface principal
    onSurface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFF1E1E21),    // Grafite elevado - cards
    onSurfaceVariant = Color(0xFFA8A8AD),
    outline = Color(0x3DFFFFFF),           // Borda sutil iluminada
    outlineVariant = Color(0x1FFFFFFF),    // Borda interna
    surfaceContainerLowest = Color(0xFF0C0C0E),
    surfaceContainerLow = Color(0xFF141416),
    surfaceContainer = Color(0xFF18181B),
    surfaceContainerHigh = Color(0xFF1A1A1D), // Diálogos
    surfaceContainerHighest = Color(0xFF1E1E21),
    inverseSurface = Color(0xFFE9E9EB),
    inverseOnSurface = Color(0xFF141416),
    inversePrimary = Color(0xFFE53935)
)

private val LightColorScheme = lightColorScheme(
    primary = Color(0xFFD32F2F),
    primaryContainer = Color(0xFFFFCDD2),
    onPrimary = Color(0xFFFFFFFF),
    onPrimaryContainer = Color(0xFF4E1414),
    secondary = Color(0xFF6E6E73),
    secondaryContainer = Color(0xFFF0F0F2),
    onSecondary = Color(0xFFFFFFFF),
    onSecondaryContainer = Color(0xFF3A3A3E),
    tertiary = Color(0xFF6E6E73),
    tertiaryContainer = Color(0xFFF0F0F2),
    onTertiary = Color(0xFFFFFFFF),
    onTertiaryContainer = Color(0xFF3A3A3E),
    error = Color(0xFFEF5350),
    errorContainer = Color(0xFFFFCDD2),
    onError = Color(0xFFFFFFFF),
    onErrorContainer = Color(0xFF7F1D1D),
    background = Color(0xFFFAFAFA),
    onBackground = Color(0xFF1C1B1F),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1C1B1F),
    surfaceVariant = Color(0xFFF0F0F2),
    onSurfaceVariant = Color(0xFF424242),
    outline = Color(0xFFCAC4D0),
    outlineVariant = Color(0xFFE8E8EA),
    inverseSurface = Color(0xFF1C1B1F),
    inverseOnSurface = Color(0xFFF4EFF4),
    inversePrimary = Color(0xFFD32F2F)
)

@Composable
fun AppColorScheme(isDark: Boolean = false) = if (isDark) DarkColorScheme else LightColorScheme
