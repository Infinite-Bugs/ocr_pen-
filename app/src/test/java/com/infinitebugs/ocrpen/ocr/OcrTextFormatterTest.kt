package com.infinitebugs.ocrpen.ocr

import org.junit.Assert.assertEquals
import org.junit.Test

class OcrTextFormatterTest {

    private val none = "No text found"

    @Test
    fun nullOrBlank_givesNoTextMessage() {
        assertEquals(none, OcrTextFormatter.format(null, none))
        assertEquals(none, OcrTextFormatter.format("", none))
        assertEquals(none, OcrTextFormatter.format("  \n \r\n\t ", none))
    }

    @Test
    fun keepsLineBreaksAndTrimsEdges() {
        assertEquals("Line one\nLine two", OcrTextFormatter.format("  Line one  \nLine two \n", none))
    }

    @Test
    fun normalisesWindowsAndMacLineEndings() {
        assertEquals("a\nb\nc", OcrTextFormatter.format("a\r\nb\rc", none))
    }

    @Test
    fun collapsesLongBlankRuns() {
        assertEquals("a\n\nb", OcrTextFormatter.format("a\n\n\n\n\nb", none))
    }
}
