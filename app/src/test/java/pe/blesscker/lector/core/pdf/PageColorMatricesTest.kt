package pe.blesscker.lector.core.pdf

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class PageColorMatricesTest {
    private fun close(expected: IntArray, actual: IntArray, tol: Int = 2) =
        assertTrue("esperado ${expected.toList()} y salió ${actual.toList()}", expected.indices.all { abs(expected[it] - actual[it]) <= tol })

    @Test fun normalHasNoFilter() = assertNull(PageColorMatrices.forColor(PageColor.NORMAL))

    @Test fun sepiaPaperAndInk() {
        val m = PageColorMatrices.forColor(PageColor.SEPIA)!!
        close(intArrayOf(0xF4, 0xEC, 0xD8), PageColorMatrices.apply(m, 255, 255, 255))
        close(intArrayOf(0x3B, 0x2F, 0x20), PageColorMatrices.apply(m, 0, 0, 0))
    }

    @Test fun nightTurnsWhitePaperDarkAndBlackTextLight() {
        val m = PageColorMatrices.forColor(PageColor.NIGHT)!!
        close(intArrayOf(0x2A, 0x2C, 0x30), PageColorMatrices.apply(m, 255, 255, 255))
        close(intArrayOf(0xEC, 0xEC, 0xEC), PageColorMatrices.apply(m, 0, 0, 0))
    }

    @Test fun nightKeepsHueOfColors() {
        val m = PageColorMatrices.forColor(PageColor.NIGHT)!!
        val red = PageColorMatrices.apply(m, 220, 30, 30)
        assertTrue("el rojo debe seguir siendo rojizo: ${red.toList()}", red[0] > red[1] && red[0] > red[2])
        val blue = PageColorMatrices.apply(m, 30, 60, 220)
        assertTrue("el azul debe seguir siendo azulado: ${blue.toList()}", blue[2] > blue[0])
    }

    @Test fun alphaUntouched() {
        val m = PageColorMatrices.forColor(PageColor.NIGHT)!!
        assertArrayEquals(floatArrayOf(0f, 0f, 0f, 1f, 0f), m.copyOfRange(15, 20), 0f)
    }
}
