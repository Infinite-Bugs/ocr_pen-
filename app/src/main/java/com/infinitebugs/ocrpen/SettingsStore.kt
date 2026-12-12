package com.infinitebugs.ocrpen

import android.content.Context
import androidx.core.content.edit

/** The app's stored settings (voice and camera resolution). No captured data is ever stored. */
class SettingsStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** Name of the chosen voice, or null to use the engine's default English voice. */
    var voiceName: String?
        get() = prefs.getString(KEY_VOICE, null)
        set(value) = prefs.edit { if (value == null) remove(KEY_VOICE) else putString(KEY_VOICE, value) }

    /** Preferred camera mode as written by ResolutionChooser.serialize, or null for automatic. */
    var resolution: String?
        get() = prefs.getString(KEY_RESOLUTION, null)
        set(value) = prefs.edit { if (value == null) remove(KEY_RESOLUTION) else putString(KEY_RESOLUTION, value) }

    private companion object {
        const val FILE = "settings"
        const val KEY_VOICE = "voice_name"
        const val KEY_RESOLUTION = "camera_resolution"
    }
}
