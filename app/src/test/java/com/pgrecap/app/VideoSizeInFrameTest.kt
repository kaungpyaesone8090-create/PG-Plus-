package com.pgrecap.app

import com.pgrecap.app.data.style.FillMode
import com.pgrecap.app.ui.style.videoSizeInFrame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoSizeInFrameTest {

    private fun size(fw: Float, fh: Float, aspect: Float, mode: FillMode, zoom: Float = 1f) =
        videoSizeInFrame(fw, fh, aspect, mode, zoom)

    @Test
    fun fitLetterboxesAWideVideoInATallFrame() {
        // 16:9 video inside a 9:16 frame -> as wide as the frame, short
        val (w, h) = size(360f, 640f, 16f / 9f, FillMode.FIT)
        assertEquals(360f, w, 0.1f)
        assertEquals(202.5f, h, 0.1f)
        assertTrue("must fit inside the frame", h <= 640f + 0.1f)
    }

    @Test
    fun fillCoversTheFrameAndCrops() {
        val (w, h) = size(360f, 640f, 16f / 9f, FillMode.FILL)
        assertEquals(640f, h, 0.1f)
        assertEquals(1137.8f, w, 0.5f)
        assertTrue("must cover the frame", w >= 360f && h >= 640f)
    }

    @Test
    fun fitAndFillMatchWhenTheShapesMatch() {
        val fit = size(320f, 180f, 16f / 9f, FillMode.FIT)
        val fill = size(320f, 180f, 16f / 9f, FillMode.FILL)
        assertEquals(fit.first, fill.first, 0.1f)
        assertEquals(fit.second, fill.second, 0.1f)
    }

    @Test
    fun zoomScalesBothSides() {
        val (w1, h1) = size(360f, 640f, 16f / 9f, FillMode.FIT, zoom = 1f)
        val (w2, h2) = size(360f, 640f, 16f / 9f, FillMode.FIT, zoom = 2f)
        assertEquals(w1 * 2, w2, 0.1f)
        assertEquals(h1 * 2, h2, 0.1f)
    }

    @Test
    fun badInputGivesZeroRatherThanCrashing() {
        assertEquals(0f to 0f, size(0f, 640f, 1.78f, FillMode.FIT))
        assertEquals(0f to 0f, size(360f, 640f, 0f, FillMode.FIT))
    }
}
