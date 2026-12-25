package io.github.buwe.trashure.photos

import android.content.SharedPreferences
import androidx.core.content.edit

/** Remembers what Android itself does not report: whether and how the app has asked before. */
interface AskedStore {
    /** The app has shown the system dialog at least once. */
    var asked: Boolean

    /** Android has reported a rationale once, i.e. the user really refused at least once. */
    var sawRationale: Boolean
}

class SharedPreferencesAskedStore(
    private val preferences: SharedPreferences,
) : AskedStore {
    override var asked: Boolean
        get() = preferences.getBoolean(KEY_ASKED, false)
        set(value) = preferences.edit { putBoolean(KEY_ASKED, value) }

    override var sawRationale: Boolean
        get() = preferences.getBoolean(KEY_SAW_RATIONALE, false)
        set(value) = preferences.edit { putBoolean(KEY_SAW_RATIONALE, value) }

    private companion object {
        const val KEY_ASKED = "asked"
        const val KEY_SAW_RATIONALE = "saw_rationale"
    }
}
