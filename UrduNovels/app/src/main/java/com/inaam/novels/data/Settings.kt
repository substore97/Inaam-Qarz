package com.inaam.novels.data

import android.content.Context

class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** "en" (default) or "ur". */
    var language: String
        get() = prefs.getString("language", "en") ?: "en"
        set(value) = prefs.edit().putString("language", value).apply()

    var nightReading: Boolean
        get() = prefs.getBoolean("night_reading", false)
        set(value) = prefs.edit().putBoolean("night_reading", value).apply()

    var zoomHintShown: Boolean
        get() = prefs.getBoolean("zoom_hint_shown", false)
        set(value) = prefs.edit().putBoolean("zoom_hint_shown", value).apply()
}
