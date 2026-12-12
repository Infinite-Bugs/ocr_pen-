package com.infinitebugs.ocrpen.speech

import java.util.Locale

/** A voice reported by the text-to-speech engine (kept free of Android types for unit tests). */
data class VoiceInfo(
    val name: String,
    val languageTag: String,
    /** android.speech.tts.Voice quality: 100 (very low) to 500 (very high). */
    val quality: Int,
    val requiresNetwork: Boolean,
)

/** One row in the voice picker. A null [name] means "let the engine pick an English voice". */
data class VoiceChoice(val name: String?, val label: String)

object VoiceChooser {
    private const val HIGH_QUALITY = 400

    /**
     * Builds the picker list: the default entry first, then every English voice that works offline,
     * grouped by region (for example "English (United States)") and numbered within the group.
     * Voices that need a network connection are left out because the app is offline by design.
     */
    fun choices(
        voices: List<VoiceInfo>,
        defaultLabel: String,
        regionName: (String) -> String = { tag -> Locale.forLanguageTag(tag).getDisplayName(Locale.ENGLISH) },
    ): List<VoiceChoice> {
        val english = voices
            .filter { !it.requiresNetwork && Locale.forLanguageTag(it.languageTag).language == "en" }
            .distinctBy { it.name }

        val result = mutableListOf(VoiceChoice(null, defaultLabel))
        english
            .groupBy { regionName(it.languageTag) }
            .toSortedMap()
            .forEach { (region, group) ->
                group
                    .sortedWith(compareByDescending<VoiceInfo> { it.quality }.thenBy { it.name })
                    .forEachIndexed { index, voice ->
                        val quality = if (voice.quality >= HIGH_QUALITY) ", high quality" else ""
                        result += VoiceChoice(voice.name, "$region, voice ${index + 1}$quality")
                    }
            }
        return result
    }

    /** Index of the saved voice in [choices], or 0 (the default entry) if it is not installed. */
    fun selectedIndex(choices: List<VoiceChoice>, savedName: String?): Int {
        if (savedName == null) return 0
        val index = choices.indexOfFirst { it.name == savedName }
        return if (index >= 0) index else 0
    }
}
