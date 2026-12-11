package com.infinitebugs.ocrpen.ocr

import com.infinitebugs.ocrpen.camera.Nv21Frame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QualityAssessorTest {

    @Test
    fun vgaImage_isFlaggedLowResolution() {
        val note = QualityAssessor.assess(640, 480, 0.9f)
        assertTrue(note.lowResolution)
        assertFalse(note.lowConfidence)
        assertEquals(90, note.confidencePercent)
    }

    @Test
    fun hdImage_isNotFlaggedLowResolution() {
        assertFalse(QualityAssessor.assess(1280, 720, 0.9f).lowResolution)
        assertFalse(QualityAssessor.assess(1920, 1080, 0.9f).lowResolution)
    }

    @Test
    fun lowConfidence_isFlagged() {
        val note = QualityAssessor.assess(1920, 1080, 0.5f)
        assertTrue(note.lowConfidence)
        assertEquals(50, note.confidencePercent)
    }

    @Test
    fun noConfidence_meansNoPercentAndNoLowConfidenceFlag() {
        val note = QualityAssessor.assess(640, 480, null)
        assertNull(note.confidencePercent)
        assertFalse(note.lowConfidence)
    }

    @Test
    fun confidenceIsClampedToValidRange() {
        assertEquals(100, QualityAssessor.assess(1920, 1080, 1.4f).confidencePercent)
        assertEquals(0, QualityAssessor.assess(1920, 1080, -0.2f).confidencePercent)
    }

    @Test
    fun weightedAverage_weighsByLineLength() {
        val average = QualityAssessor.weightedAverage(
            listOf(ConfidenceSample(10, 1.0f), ConfidenceSample(30, 0.6f)),
        )
        assertEquals(0.7f, average!!, 0.0001f)
    }

    @Test
    fun weightedAverage_ofNothing_isNull() {
        assertNull(QualityAssessor.weightedAverage(emptyList()))
        assertNull(QualityAssessor.weightedAverage(listOf(ConfidenceSample(0, 0.9f))))
    }

    @Test
    fun nv21FrameSize_isOneAndAHalfBytesPerPixel() {
        assertEquals(460_800, Nv21Frame.expectedSize(640, 480))
        assertEquals(1_382_400, Nv21Frame.expectedSize(1280, 720))
    }
}
