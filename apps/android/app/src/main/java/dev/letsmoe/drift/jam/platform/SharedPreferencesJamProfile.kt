package dev.letsmoe.drift.jam.platform

import android.content.Context
import android.os.Build
import androidx.core.content.edit
import dev.letsmoe.drift.jam.JamProfile

private const val PREFERENCES_NAME = "drift_jam"
private const val NAME_KEY = "name"

/** The user's jam name on Android's SharedPreferences; a new install goes by the device's model. */
class SharedPreferencesJamProfile(context: Context) : JamProfile {
    private val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    override var name: String
        get() {
            val stored = preferences.getString(NAME_KEY, null)
            if (stored == null) {
                return Build.MODEL
            }
            return stored
        }
        set(value) {
            preferences.edit { putString(NAME_KEY, value) }
        }
}
