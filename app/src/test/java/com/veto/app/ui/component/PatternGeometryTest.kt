package com.veto.app.ui.component

import com.veto.app.model.PatternPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PatternGeometryTest {
    @Test
    fun centroDeCadaCelulaAcertaOPonto() {
        for (x in 0..2) for (y in 0..2) {
            assertEquals(PatternPoint(x, y), PatternGeometry.pointAt((x + 0.5f) / 3, (y + 0.5f) / 3))
        }
    }

    @Test
    fun foraDaGradeENosCantosNaoAcertaNada() {
        assertNull(PatternGeometry.pointAt(-0.1f, 0.5f))
        assertNull(PatternGeometry.pointAt(0.5f, 1f))
        assertNull(PatternGeometry.pointAt(1f / 3, 1f / 3))
    }

    @Test
    fun diagonalNaoPegaOsVizinhos() {
        val visited = (0..100).mapNotNull { PatternGeometry.pointAt(it / 100f, it / 100f) }.distinct()
        assertEquals(listOf(PatternPoint(0, 0), PatternPoint(1, 1), PatternPoint(2, 2)), visited)
    }
}
