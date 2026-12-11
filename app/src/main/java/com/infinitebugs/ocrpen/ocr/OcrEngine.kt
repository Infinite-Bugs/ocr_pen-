package com.infinitebugs.ocrpen.ocr

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions

/**
 * On-device English (Latin script) text recognition with ML Kit. The model is bundled in the APK,
 * so it works offline and does not depend on Google Play services. The image never leaves the phone.
 */
class OcrEngine {

    data class Result(val text: String, val averageConfidence: Float?)

    private val recognizer: TextRecognizer =
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    /** Callbacks run on the main thread. */
    fun recognize(bitmap: Bitmap, onSuccess: (Result) -> Unit, onFailure: (Exception) -> Unit) {
        try {
            recognizer.process(InputImage.fromBitmap(bitmap, 0))
                .addOnSuccessListener { onSuccess(toResult(it)) }
                .addOnFailureListener { onFailure(it) }
        } catch (e: Exception) {
            onFailure(e)
        }
    }

    fun close() {
        runCatching { recognizer.close() }
    }

    private fun toResult(text: Text): Result {
        val samples = text.textBlocks
            .flatMap { it.lines }
            .map { ConfidenceSample(it.text.length, it.confidence) }
        return Result(text.text, QualityAssessor.weightedAverage(samples))
    }
}
