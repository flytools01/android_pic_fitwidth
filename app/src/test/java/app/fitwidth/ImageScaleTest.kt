package app.fitwidth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageScaleTest {
    @Test
    fun scaleBytesUsesBinaryUnits() {
        assertEquals(ScaledBytes.Unavailable, ImageScale.scaleBytes(-1))
        assertEquals(ScaledBytes.Bytes(0), ImageScale.scaleBytes(0))
        assertEquals(ScaledBytes.Bytes(1023), ImageScale.scaleBytes(1023))
        assertEquals(ScaledBytes.Kilobytes(1.0), ImageScale.scaleBytes(1024))
        assertEquals(ScaledBytes.Kilobytes(1.5), ImageScale.scaleBytes(1536))
        assertEquals(ScaledBytes.Megabytes(1.0), ImageScale.scaleBytes(1024L * 1024L))
        assertEquals(ScaledBytes.Megabytes(5.0), ImageScale.scaleBytes(5L * 1024L * 1024L))
        val gigabytes = ImageScale.scaleBytes(1024L * 1024L * 1024L * 3 / 2)
        assertTrue(gigabytes is ScaledBytes.Gigabytes)
        assertEquals(1.50, (gigabytes as ScaledBytes.Gigabytes).value, 0.001)
    }

    @Test
    fun sampleSizeIsPowerOfTwoAndStaysAboveRequest() {
        val sample = ImageScale.inSampleSize(5000, 4000, 1024, 768)
        assertEquals(4, sample)
        assertTrue(sample > 0 && sample and (sample - 1) == 0)
        assertEquals(2, ImageScale.inSampleSize(2048, 1536, 1024, 768))
        assertEquals(1, ImageScale.inSampleSize(2048, 1536, 1025, 769))
        assertEquals(1, ImageScale.inSampleSize(1800, 1200, 1024, 683))
    }

    @Test
    fun orientationSwapsAxesOnlyForQuarterTurns() {
        assertEquals(4000 to 3000, ImageScale.orientedDimensions(4000, 3000, 1))
        assertEquals(3000 to 4000, ImageScale.orientedDimensions(4000, 3000, 6))
        assertEquals(3000 to 4000, ImageScale.orientedDimensions(4000, 3000, 8))
        assertEquals(false, ImageScale.swapsAxes(3))
        assertEquals(true, ImageScale.swapsAxes(5))
    }

    @Test
    fun doesNotPlanAnUpscale() {
        assertNull(ImageScale.planDownscale(800, 600, 1))
        assertNull(ImageScale.planDownscale(1024, 768, 1))
        assertNull(ImageScale.planDownscale(2000, 1000, 6))
    }

    @Test
    fun plansFilteredDownscaleFromAPowerOfTwoAboveTarget() {
        val landscape = ImageScale.planDownscale(4000, 3000, 1)
        assertNotNull(landscape)
        assertEquals(2, landscape!!.inSampleSize)
        assertEquals(1024, landscape.targetWidth)
        assertEquals(768, landscape.targetHeight)
        assertEquals(4000, landscape.sourceWidth)

        val almostSquareStep = ImageScale.planDownscale(1800, 1200, 1)
        assertNotNull(almostSquareStep)
        assertEquals(1, almostSquareStep!!.inSampleSize)
        assertEquals(1024, almostSquareStep.targetWidth)
        assertEquals(683, almostSquareStep.targetHeight)

        val rotated = ImageScale.planDownscale(3000, 4000, 6)
        assertNotNull(rotated)
        assertEquals(4000, rotated!!.sourceWidth)
        assertEquals(3000, rotated.sourceHeight)
        assertEquals(2, rotated.inSampleSize)
        assertEquals(1024, rotated.targetWidth)
        assertEquals(768, rotated.targetHeight)
    }
}
