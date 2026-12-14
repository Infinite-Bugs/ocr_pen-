package com.infinitebugs.ocrpen.ocr

import org.junit.Assert.assertEquals
import org.junit.Test

class OcrTextFormatterTest {

    @Test
    fun nullOrBlank_givesEmptyString() {
        assertEquals("", OcrTextFormatter.format(null))
        assertEquals("", OcrTextFormatter.format(""))
        assertEquals("", OcrTextFormatter.format("  \n \r\n\t "))
    }

    @Test
    fun keepsLineBreaksAndTrimsEdges() {
        assertEquals("Line one\nLine two", OcrTextFormatter.format("  Line one  \nLine two \n"))
    }

    @Test
    fun normalisesWindowsAndMacLineEndings() {
        assertEquals("a\nb\nc", OcrTextFormatter.format("a\r\nb\rc"))
    }

    @Test
    fun collapsesLongBlankRuns() {
        assertEquals("a\n\nb", OcrTextFormatter.format("a\n\n\n\n\nb"))
    }
}
