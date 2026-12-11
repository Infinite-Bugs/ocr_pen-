package com.infinitebugs.ocrpen.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PreviewSizeSelectorTest {

    private val mjpeg = PreviewSizeSelector.FRAME_TYPE_MJPEG
    private val raw = 0x05

    @Test
    fun emptyList_returnsNull() {
        assertNull(PreviewSizeSelector.pick(emptyList()))
    }

    @Test
    fun ignoresModesWithNoPixels() {
        val options = listOf(SizeOption(mjpeg, 0, 0), SizeOption(mjpeg, 640, 480))
        assertEquals(1, PreviewSizeSelector.pick(options))
    }

    @Test
    fun picksLargestMjpegMode() {
        val options = listOf(
            SizeOption(mjpeg, 640, 480),
            SizeOption(mjpeg, 1280, 720),
            SizeOption(mjpeg, 320, 240),
        )
        assertEquals(1, PreviewSizeSelector.pick(options))
    }

    @Test
    fun mjpegIsCappedAtFullHd() {
        val options = listOf(
            SizeOption(mjpeg, 1920, 1080),
            SizeOption(mjpeg, 3840, 2160),
            SizeOption(mjpeg, 1280, 720),
        )
        assertEquals(0, PreviewSizeSelector.pick(options))
    }

    @Test
    fun prefersMjpegOverLargerUncompressedMode() {
        val options = listOf(
            SizeOption(raw, 1280, 720),
            SizeOption(mjpeg, 640, 480),
        )
        assertEquals(1, PreviewSizeSelector.pick(options))
    }

    @Test
    fun uncompressedOnly_isCappedAtHd() {
        val options = listOf(
            SizeOption(raw, 1920, 1080),
            SizeOption(raw, 1280, 720),
            SizeOption(raw, 640, 480),
        )
        assertEquals(1, PreviewSizeSelector.pick(options))
    }

    @Test
    fun everythingTooLarge_takesSmallest() {
        val options = listOf(
            SizeOption(mjpeg, 3840, 2160),
            SizeOption(mjpeg, 2592, 1944),
        )
        assertEquals(1, PreviewSizeSelector.pick(options))
    }
}
