package com.infinitebugs.ocrpen.camera

/** One preview mode reported by the camera (kept free of library types so it can be unit tested). */
data class SizeOption(val frameType: Int, val width: Int, val height: Int) {
    val pixels: Long get() = width.toLong() * height.toLong()
}

/** One row in the resolution picker. A null [mode] means "automatic": the library's default mode. */
data class ResolutionChoice(val mode: SizeOption?, val label: String)

/**
 * Logic behind the "Camera resolution" setting.
 *
 * The app starts in the library's default mode (640x480) because many endoscopes advertise
 * high-resolution modes that their USB link cannot carry cleanly: frames arrive torn or shifted.
 * Higher modes read small print better, so the user can opt in and step back if the image glitches.
 */
object ResolutionChooser {
    /** UVC "frame descriptor" subtype for MJPEG frames (UVC_VS_FRAME_MJPEG). */
    const val FRAME_TYPE_MJPEG = 0x07

    /** Automatic first, then every distinct mode from smallest to largest. */
    fun choices(modes: List<SizeOption>, automaticLabel: String): List<ResolutionChoice> {
        val result = mutableListOf(ResolutionChoice(null, automaticLabel))
        modes
            .filter { it.width > 0 && it.height > 0 }
            .distinct()
            .sortedWith(compareBy<SizeOption> { it.pixels }.thenBy { it.frameType })
            .forEach { result += ResolutionChoice(it, label(it)) }
        return result
    }

    fun label(mode: SizeOption): String {
        val size = "${mode.width} × ${mode.height}"
        return if (mode.frameType == FRAME_TYPE_MJPEG) size else "$size, uncompressed (slower)"
    }

    /** Index of the saved mode in [choices], or 0 (automatic) if the camera does not offer it. */
    fun selectedIndex(choices: List<ResolutionChoice>, saved: SizeOption?): Int {
        if (saved == null) return 0
        val index = choices.indexOfFirst { it.mode == saved }
        return if (index >= 0) index else 0
    }

    /** Index into [modes] of [wanted], or null if the camera does not offer exactly that mode. */
    fun indexOf(modes: List<SizeOption>, wanted: SizeOption?): Int? {
        if (wanted == null) return null
        return modes.indexOf(wanted).takeIf { it >= 0 }
    }

    fun serialize(mode: SizeOption?): String? =
        mode?.let { "${it.frameType}:${it.width}x${it.height}" }

    fun parse(text: String?): SizeOption? {
        val match = Regex("""(\d+):(\d+)x(\d+)""").matchEntire(text.orEmpty()) ?: return null
        val (type, width, height) = match.destructured
        val option = SizeOption(type.toIntOrNull() ?: return null, width.toIntOrNull() ?: return null, height.toIntOrNull() ?: return null)
        return option.takeIf { it.width > 0 && it.height > 0 }
    }
}
