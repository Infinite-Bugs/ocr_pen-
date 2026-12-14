package com.infinitebugs.ocrpen

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import androidx.annotation.StringRes
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import com.infinitebugs.ocrpen.camera.Nv21Frame
import com.infinitebugs.ocrpen.ocr.OcrEngine
import com.infinitebugs.ocrpen.ocr.OcrTextFormatter
import com.infinitebugs.ocrpen.ocr.QualityAssessor
import com.infinitebugs.ocrpen.ocr.QualityNote
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException

/** What the camera area is currently able to do. */
enum class CameraStatus {
    NO_USB_HOST,
    NO_DEVICE,
    NEEDS_CAMERA_PERMISSION,
    CAMERA_PERMISSION_DENIED,
    WAITING_USB_PERMISSION,
    CONNECTING,
    USB_PERMISSION_DENIED,
    BUSY,
    ERROR,
    PREVIEWING,
}

/** Where the user is in the capture flow. */
enum class Phase {
    /** Live preview. */
    LIVE,

    /** A frame was captured and is being converted and recognized. */
    PROCESSING,

    /** The still and its recognized text are on screen. */
    CAPTURED,
}

/**
 * Holds the UI state across configuration changes. The captured image and the recognized text live
 * only in memory here; nothing is written to disk or sent anywhere.
 */
class MainViewModel : ViewModel() {

    val cameraStatus = MutableLiveData(CameraStatus.NO_DEVICE)
    val phase = MutableLiveData(Phase.LIVE)
    val stillImage = MutableLiveData<Bitmap?>(null)
    val text = MutableLiveData("")
    val quality = MutableLiveData<QualityNote?>(null)

    /** True when OCR ran successfully but recognized no text (the box stays empty). */
    val noTextFound = MutableLiveData(false)

    /** One-shot message for the user (string resource id); the activity clears it once shown. */
    val message = MutableLiveData<Int?>(null)

    private val mainHandler = Handler(Looper.getMainLooper())
    private val converter: ExecutorService = Executors.newSingleThreadExecutor()
    private val ocr = OcrEngine()

    /** Incremented on Retake so that results of an abandoned capture are dropped. */
    private var generation = 0

    /** Called with the grabbed frame (or null if the camera delivered none). */
    fun onFrameCaptured(frame: Nv21Frame?) {
        if (phase.value != Phase.LIVE) return
        if (frame == null) {
            showMessage(R.string.status_capture_failed)
            return
        }
        val myGeneration = ++generation
        phase.value = Phase.PROCESSING
        text.value = ""
        noTextFound.value = false
        quality.value = null
        try {
            converter.execute {
                val bitmap = frame.toBitmap()
                mainHandler.post { onBitmapReady(myGeneration, bitmap) }
            }
        } catch (e: RejectedExecutionException) {
            fail(myGeneration, R.string.ocr_failed)
        }
    }

    private fun onBitmapReady(myGeneration: Int, bitmap: Bitmap?) {
        if (myGeneration != generation) return
        if (bitmap == null) {
            fail(myGeneration, R.string.ocr_failed)
            return
        }
        stillImage.value = bitmap
        ocr.recognize(
            bitmap,
            onSuccess = { result ->
                if (myGeneration == generation) {
                    val formatted = OcrTextFormatter.format(result.text)
                    text.value = formatted
                    noTextFound.value = formatted.isEmpty()
                    quality.value = QualityAssessor.assess(
                        bitmap.width,
                        bitmap.height,
                        result.averageConfidence.takeIf { result.text.isNotBlank() },
                    )
                    phase.value = Phase.CAPTURED
                }
            },
            onFailure = {
                if (myGeneration == generation) {
                    quality.value = QualityAssessor.assess(bitmap.width, bitmap.height, null)
                    phase.value = Phase.CAPTURED
                    showMessage(R.string.ocr_failed)
                }
            },
        )
    }

    private fun fail(myGeneration: Int, @StringRes messageRes: Int) {
        if (myGeneration != generation) return
        phase.value = Phase.LIVE
        stillImage.value = null
        showMessage(messageRes)
    }

    /** Back to the live preview, discarding the still and its text. */
    fun retake() {
        generation++
        stillImage.value = null
        text.value = ""
        noTextFound.value = false
        quality.value = null
        phase.value = Phase.LIVE
    }

    fun showMessage(@StringRes messageRes: Int) {
        message.value = messageRes
    }

    fun consumeMessage() {
        message.value = null
    }

    override fun onCleared() {
        generation++
        converter.shutdownNow()
        ocr.close()
        stillImage.value = null
    }
}
