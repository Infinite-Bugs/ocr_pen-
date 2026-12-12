package com.infinitebugs.ocrpen.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VoiceChooserTest {

    private fun voice(name: String, tag: String, quality: Int = 300, network: Boolean = false) =
        VoiceInfo(name, tag, quality, network)

    private val region: (String) -> String = { tag ->
        when (tag) {
            "en-US" -> "English (United States)"
            "en-GB" -> "English (United Kingdom)"
            "en-IN" -> "English (India)"
            else -> tag
        }
    }

    private fun choices(vararg voices: VoiceInfo) = VoiceChooser.choices(voices.toList(), "Default", region)

    @Test
    fun noVoices_leavesOnlyTheDefault() {
        val result = choices()
        assertEquals(1, result.size)
        assertNull(result[0].name)
        assertEquals("Default", result[0].label)
    }

    @Test
    fun keepsOnlyOfflineEnglishVoices() {
        val result = choices(
            voice("en-us-local", "en-US"),
            voice("en-us-net", "en-US", network = true),
            voice("hi-in-local", "hi-IN"),
            voice("fr-fr-local", "fr-FR"),
        )
        assertEquals(listOf(null, "en-us-local"), result.map { it.name })
    }

    @Test
    fun groupsByRegionAndNumbersWithinEachRegion() {
        val result = choices(
            voice("us-b", "en-US", quality = 300),
            voice("gb-a", "en-GB", quality = 300),
            voice("us-a", "en-US", quality = 300),
        )
        assertEquals(
            listOf(
                "Default",
                "English (United Kingdom), voice 1",
                "English (United States), voice 1",
                "English (United States), voice 2",
            ),
            result.map { it.label },
        )
        assertEquals(listOf(null, "gb-a", "us-a", "us-b"), result.map { it.name })
    }

    @Test
    fun higherQualityComesFirstAndIsMarked() {
        val result = choices(
            voice("plain", "en-IN", quality = 300),
            voice("nice", "en-IN", quality = 400),
        )
        assertEquals("nice", result[1].name)
        assertEquals("English (India), voice 1, high quality", result[1].label)
        assertEquals("English (India), voice 2", result[2].label)
    }

    @Test
    fun duplicateNamesAppearOnce() {
        val result = choices(voice("same", "en-US"), voice("same", "en-US"))
        assertEquals(2, result.size)
    }

    @Test
    fun selectedIndex_findsSavedVoice_orFallsBackToDefault() {
        val result = choices(voice("a", "en-US"), voice("b", "en-US"))
        assertEquals(2, VoiceChooser.selectedIndex(result, "b"))
        assertEquals(0, VoiceChooser.selectedIndex(result, null))
        assertEquals(0, VoiceChooser.selectedIndex(result, "uninstalled-voice"))
    }
}
