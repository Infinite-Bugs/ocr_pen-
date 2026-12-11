package com.infinitebugs.ocrpen.ocr

import kotlin.math.roundToInt

/** How trustworthy a recognition result is likely to be, shown to the user next to the text. */
data class QualityNote(
    val width: Int,
    val height: Int,
    /** Average line confidence in percent, or null when no text was found. */
    val confidencePercent: Int?,
    val lowResolution: Boolean,
    val lowConfidence: Boolean,
)

/** One recognized line: its length in characters and the recognizer's confidence (0..1). */
data class ConfidenceSample(val length: Int, val confidence: Float)

object QualityAssessor {
    /** Images with fewer pixels than 1280x720 are treated as low resolution. */
    const val LOW_RESOLUTION_PIXELS = 1280L * 720L

    /** Average confidence below this (0..1) is flagged. */
    const val LOW_CONFIDENCE = 0.75f

    fun assess(width: Int, height: Int, averageConfidence: Float?): QualityNote {
        val percent = averageConfidence?.let { (it.coerceIn(0f, 1f) * 100f).roundToInt() }
        return QualityNote(
            width = width,
            height = height,
            confidencePercent = percent,
            lowResolution = width.toLong() * height.toLong() < LOW_RESOLUTION_PIXELS,
            lowConfidence = averageConfidence != null && averageConfidence < LOW_CONFIDENCE,
        )
    }

    /** Average confidence weighted by line length; null if there is nothing to average. */
    fun weightedAverage(samples: List<ConfidenceSample>): Float? {
        val usable = samples.filter { it.length > 0 }
        val totalLength = usable.sumOf { it.length }
        if (totalLength == 0) return null
        val weighted = usable.sumOf { it.length.toDouble() * it.confidence.toDouble() }
        return (weighted / totalLength).toFloat()
    }
}
