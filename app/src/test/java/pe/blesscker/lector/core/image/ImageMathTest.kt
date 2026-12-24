package pe.blesscker.lector.core.image

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageMathTest {
    @Test fun smallImagesKeepTheirSize() = assertEquals(1200 to 800, ImageMath.targetSize(1200, 800))

    @Test fun bigPhotoIsCappedKeepingRatio() {
        val (w, h) = ImageMath.targetSize(8000, 6000)
        assertEquals(4096, w)
        assertEquals(3072, h)
    }

    @Test fun pixelBudgetIsRespected() {
        val (w, h) = ImageMath.targetSize(4000, 4000, maxLongSide = 4096, maxPixels = 4_000_000)
        assertTrue(w.toLong() * h <= 4_000_000)
        assertEquals(w, h)
    }

    @Test fun clampOffset() {
        // Imagen más pequeña que la pantalla: centrada.
        assertEquals(0f, ImageMath.clampOffset(300f, 500f, 1f, 1000f))
        // Con zoom 4: 2000 px de contenido en 1000 px, hasta 500 de cada lado.
        assertEquals(500f, ImageMath.clampOffset(900f, 500f, 4f, 1000f))
        assertEquals(-500f, ImageMath.clampOffset(-900f, 500f, 4f, 1000f))
        assertEquals(120f, ImageMath.clampOffset(120f, 500f, 4f, 1000f))
    }

    @Test fun fitScale() = assertEquals(0.5f, ImageMath.fitScale(2000f, 1000f, 1000f, 2000f), 0.0001f)

    @Test fun rotatedSizeSwapsOnQuarterTurns() {
        assertEquals(300f to 200f, ImageMath.rotatedSize(200f, 300f, 90))
        assertEquals(200f to 300f, ImageMath.rotatedSize(200f, 300f, 180))
        assertEquals(300f to 200f, ImageMath.rotatedSize(200f, 300f, -90))
    }
}
