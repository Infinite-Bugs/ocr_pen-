package com.infinitebugs.ocrpen.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ResolutionChooserTest {

    private val mjpeg = ResolutionChooser.FRAME_TYPE_MJPEG
    private val raw = 0x05

    @Test
    fun noModes_leavesOnlyAutomatic() {
        val result = ResolutionChooser.choices(emptyList(), "Automatic")
        assertEquals(1, result.size)
        assertNull(result[0].mode)
        assertEquals("Automatic", result[0].label)
    }

    @Test
    fun listsDistinctModesSmallestFirst_afterAutomatic() {
        val result = ResolutionChooser.choices(
            listOf(
                SizeOption(mjpeg, 1280, 720),
                SizeOption(mjpeg, 640, 480),
                SizeOption(mjpeg, 1280, 720),
                SizeOption(mjpeg, 1920, 1080),
            ),
            "Automatic",
        )
        assertEquals(
            listOf("Automatic", "640 × 480", "1280 × 720", "1920 × 1080"),
            result.map { it.label },
        )
    }

    @Test
    fun uncompressedModesAreLabelled() {
        val result = ResolutionChooser.choices(listOf(SizeOption(raw, 640, 480)), "Automatic")
        assertEquals("640 × 480, uncompressed (slower)", result[1].label)
    }

    @Test
    fun ignoresModesWithNoPixels() {
        val result = ResolutionChooser.choices(listOf(SizeOption(mjpeg, 0, 0)), "Automatic")
        assertEquals(1, result.size)
    }

    @Test
    fun selectedIndex_findsSavedMode_orFallsBackToAutomatic() {
        val modes = listOf(SizeOption(mjpeg, 640, 480), SizeOption(mjpeg, 1280, 720))
        val result = ResolutionChooser.choices(modes, "Automatic")
        assertEquals(2, ResolutionChooser.selectedIndex(result, SizeOption(mjpeg, 1280, 720)))
        assertEquals(0, ResolutionChooser.selectedIndex(result, null))
        assertEquals(0, ResolutionChooser.selectedIndex(result, SizeOption(mjpeg, 1920, 1080)))
    }

    @Test
    fun indexOf_needsAnExactMatch() {
        val modes = listOf(SizeOption(mjpeg, 640, 480), SizeOption(mjpeg, 1280, 720))
        assertEquals(1, ResolutionChooser.indexOf(modes, SizeOption(mjpeg, 1280, 720)))
        assertNull(ResolutionChooser.indexOf(modes, SizeOption(raw, 1280, 720)))
        assertNull(ResolutionChooser.indexOf(modes, null))
    }

    @Test
    fun serializeAndParse_roundTrip() {
        val mode = SizeOption(mjpeg, 1280, 720)
        assertEquals("7:1280x720", ResolutionChooser.serialize(mode))
        assertEquals(mode, ResolutionChooser.parse("7:1280x720"))
        assertNull(ResolutionChooser.serialize(null))
    }

    @Test
    fun parse_rejectsGarbage() {
        assertNull(ResolutionChooser.parse(null))
        assertNull(ResolutionChooser.parse(""))
        assertNull(ResolutionChooser.parse("1280x720"))
        assertNull(ResolutionChooser.parse("7:0x0"))
        assertNull(ResolutionChooser.parse("7:99999999999x720"))
    }
}
