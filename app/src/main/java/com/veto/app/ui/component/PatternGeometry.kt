package com.veto.app.ui.component

import com.veto.app.model.PatternPoint
import kotlin.math.hypot

/** Converte uma posição (0..1 em cada eixo) no ponto da grade 3x3. */
object PatternGeometry {
    const val SIZE = 3

    /** Raio de toque em volta de cada ponto. Menor que a célula, para a diagonal não pegar vizinhos. */
    private const val HIT_RADIUS = 0.36f

    fun pointAt(x: Float, y: Float): PatternPoint? {
        if (x < 0f || y < 0f || x >= 1f || y >= 1f) return null
        val col = (x * SIZE).toInt()
        val row = (y * SIZE).toInt()
        val distance = hypot(x * SIZE - col - 0.5f, y * SIZE - row - 0.5f)
        return PatternPoint(col, row).takeIf { distance <= HIT_RADIUS }
    }
}
