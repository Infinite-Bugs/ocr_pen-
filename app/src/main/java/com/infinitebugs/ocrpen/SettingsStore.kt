package com.infinitebugs.ocrpen

import android.content.Context
import androidx.core.content.edit

/** The app's only stored setting: which text-to-speech voice to use. No captured data is stored. */
class SettingsStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** Name of the chosen voice, or null to use the engine's default English voice. */
    var voiceName: String?
        get() = prefs.getString(KEY_VOICE, null)
        set(value) = prefs.edit { if (value == null) remove(KEY_VOICE) else putString(KEY_VOICE, value) }

    private companion object {
        const val FILE = "settings"
        const val KEY_VOICE = "voice_name"
    }
}
