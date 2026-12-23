package com.veto.app.ui.theme

import android.app.Activity
import android.graphics.Color as AndroidColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

@Composable
fun Theme(
    darkTheme: Boolean = true, // Identidade Veto: superfícies grafite + acento vermelho em todas as telas
    content: @Composable () -> Unit
) {
    val colorScheme = AppColorScheme(darkTheme)
    val view = LocalView.current
    val context = LocalContext.current
    val activity = context as? Activity

    activity?.let {
        SideEffect {
            val window = it.window
            // Barra de status na cor do fundo (grafite), coesa com a tela —
            // antes era pintada de vermelho chapado, quebrando o header.
            window.statusBarColor = colorScheme.background.toArgb()
            window.navigationBarColor = colorScheme.background.toArgb()
            WindowCompat.getInsetsController(window, view)?.isAppearanceLightStatusBars = !darkTheme
            WindowCompat.getInsetsController(window, view)?.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}

private fun Color.toArgb(): Int {
    return AndroidColor.argb(
        (this.alpha * 255).toInt(),
        (this.red * 255).toInt(),
        (this.green * 255).toInt(),
        (this.blue * 255).toInt()
    )
}
