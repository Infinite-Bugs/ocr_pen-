package com.infinitebugs.ocrpen

import android.app.Application
import android.util.Log
import com.serenegiant.utils.UVCUtils

class OcrApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // The UVC library needs an Application context. Handing it over explicitly avoids the
        // reflection on hidden framework APIs that it would otherwise fall back to.
        try {
            UVCUtils.init(this)
        } catch (t: Throwable) {
            Log.e("OcrApplication", "UVC library init failed", t)
        }
    }
}
