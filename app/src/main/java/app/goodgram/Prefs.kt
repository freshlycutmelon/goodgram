package app.goodgram

import android.content.Context

object Prefs {
    private const val FILE = "goodgram"
    private const val KEY_BLOCK_TRACKERS = "block_trackers"

    fun blockTrackers(context: Context): Boolean =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getBoolean(KEY_BLOCK_TRACKERS, true)

    fun setBlockTrackers(context: Context, value: Boolean) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putBoolean(KEY_BLOCK_TRACKERS, value).apply()
    }
}
