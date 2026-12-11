package com.infinitebugs.ocrpen.camera

/** One preview mode reported by the camera (kept free of library types so it can be unit tested). */
data class SizeOption(val frameType: Int, val width: Int, val height: Int) {
    val pixels: Long get() = width.toLong() * height.toLong()
}

/**
 * Chooses the preview resolution.
 *
 * OCR accuracy depends mostly on how many pixels each character gets, so the app asks for the
 * largest mode the camera offers instead of the library's 640x480 default. Compressed (MJPEG)
 * modes are preferred because they fit through USB 2.0 at a usable frame rate; uncompressed
 * modes are capped lower because they are bandwidth limited.
 */
object PreviewSizeSelector {
    /** UVC "frame descriptor" subtype for MJPEG frames (UVC_VS_FRAME_MJPEG). */
    const val FRAME_TYPE_MJPEG = 0x07

    private const val MAX_MJPEG_PIXELS = 1920L * 1080L
    private const val MAX_UNCOMPRESSED_PIXELS = 1280L * 720L

    /** Returns the index of the best option in [options], or null if there is no usable one. */
    fun pick(options: List<SizeOption>): Int? {
        val usable = options.withIndex().filter { it.value.width > 0 && it.value.height > 0 }
        if (usable.isEmpty()) return null

        largestWithin(usable.filter { it.value.frameType == FRAME_TYPE_MJPEG }, MAX_MJPEG_PIXELS)
            ?.let { return it }
        largestWithin(usable, MAX_UNCOMPRESSED_PIXELS)?.let { return it }

        // Everything on offer is larger than our caps: take the smallest rather than the biggest.
        return usable.minByOrNull { it.value.pixels }?.index
    }

    private fun largestWithin(candidates: List<IndexedValue<SizeOption>>, maxPixels: Long): Int? =
        candidates
            .filter { it.value.pixels <= maxPixels }
            .maxByOrNull { it.value.pixels }
            ?.index
}
