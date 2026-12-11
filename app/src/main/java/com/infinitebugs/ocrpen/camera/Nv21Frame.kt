package com.infinitebugs.ocrpen.camera

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.Rect
import android.graphics.YuvImage
import java.io.ByteArrayOutputStream

/** One uncompressed camera frame in NV21 layout, held in memory only. */
class Nv21Frame(val data: ByteArray, val width: Int, val height: Int) {

    /**
     * Converts the frame to a bitmap in memory (never touching storage).
     * Returns null if the data is malformed or decoding fails.
     */
    fun toBitmap(): Bitmap? {
        if (width <= 0 || height <= 0 || data.size < expectedSize(width, height)) return null
        return try {
            val yuv = YuvImage(data, ImageFormat.NV21, width, height, null)
            val jpeg = ByteArrayOutputStream(data.size / 2)
            // Quality 100 keeps compression artefacts from adding to an already low-quality image.
            if (!yuv.compressToJpeg(Rect(0, 0, width, height), 100, jpeg)) return null
            val bytes = jpeg.toByteArray()
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (e: Exception) {
            null
        } catch (e: OutOfMemoryError) {
            null
        }
    }

    companion object {
        /** Number of bytes in a tightly packed NV21 frame. */
        fun expectedSize(width: Int, height: Int): Int = width * height * 3 / 2
    }
}
