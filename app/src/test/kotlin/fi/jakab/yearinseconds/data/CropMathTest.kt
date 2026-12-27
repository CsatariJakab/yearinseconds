package fi.jakab.yearinseconds.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CropMathTest {

    private fun assertInside(c: CropRect) {
        assertTrue("inside: $c", c.left >= -1e-6f && c.top >= -1e-6f && c.right <= 1f + 1e-6f && c.bottom <= 1f + 1e-6f)
        assertTrue("min size: $c", c.width >= MIN_CROP - 1e-6f && c.height >= MIN_CROP - 1e-6f)
    }

    @Test
    fun moveStaysInsideFrame() {
        val c = dragCrop(CropRect(0.2f, 0.2f, 0.6f, 0.6f), CropHandle.MOVE, 0.9f, -0.9f, null)
        assertEquals(0.6f, c.left, 1e-6f)
        assertEquals(0f, c.top, 1e-6f)
        assertEquals(0.4f, c.width, 1e-6f)
        assertInside(c)
    }

    @Test
    fun cornerResizesAroundOppositeCorner() {
        val c = dragCrop(CropRect(0.2f, 0.2f, 0.6f, 0.6f), CropHandle.BOTTOM_RIGHT, 0.1f, 0.2f, null)
        assertEquals(CropRect(0.2f, 0.2f, 0.7f, 0.8f).key(), c.key())
    }

    @Test
    fun cornerCannotCrossOrShrinkBelowMinimum() {
        val c = dragCrop(CropRect(0.2f, 0.2f, 0.6f, 0.6f), CropHandle.TOP_LEFT, 0.9f, 0.9f, null)
        assertEquals(0.6f, c.right, 1e-6f)
        assertEquals(0.6f, c.bottom, 1e-6f)
        assertInside(c)
    }

    @Test
    fun lockedRatioIsKept() {
        // 9:16 crop on a 16:9 video.
        val ratio = normalizedRatio(9f / 16f, 16f / 9f)
        val start = fitCrop(ratio)
        assertEquals(1f, start.height, 1e-6f)
        assertEquals(ratio, start.width / start.height, 1e-4f)
        val dragged = dragCrop(start, CropHandle.BOTTOM_RIGHT, -0.05f, 0f, ratio)
        assertEquals(ratio, dragged.width / dragged.height, 1e-4f)
        assertInside(dragged)
    }

    @Test
    fun tinyCropFromSaveDoesNotCrash() {
        val c = dragCrop(CropRect(0.95f, 0.95f, 0.99f, 0.99f), CropHandle.TOP_LEFT, 0.01f, 0.01f, null)
        assertTrue(c.right <= 1f)
    }
}
