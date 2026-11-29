package app.goodgram

import android.content.Context
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewFeature
import org.json.JSONArray
import org.json.JSONObject

/**
 * One Instagram login kept on this phone. Each account has its own separate storage inside
 * the WebView (a "profile": its own cookies and site data), like separate browser profiles.
 * Goodgram never sees a password: the user logs in on Instagram's own page, once per account.
 *
 * The first account has an empty [id] and uses the WebView's normal storage, so a login made
 * before accounts existed is kept.
 */
data class Account(val id: String, val name: String) {

    /** Name of the WebView profile, or null for the first account (the default storage). */
    val profile: String? get() = if (id.isEmpty()) null else "gg-$id"

    companion object {
        const val EXTRA = "account"
    }
}

object AccountStore {

    private const val PREFS = "accounts"
    private const val KEY_LIST = "list"
    private const val KEY_CURRENT = "current"
    private const val KEY_REMOVED = "removed"

    /** Separate logins need a recent Android System WebView. Without it there is one account. */
    fun supported(): Boolean =
        runCatching { WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE) }.getOrDefault(false)

    fun all(context: Context): List<Account> {
        val raw = prefs(context).getString(KEY_LIST, null)
        val list = mutableListOf<Account>()
        if (raw != null) {
            runCatching {
                val arr = JSONArray(raw)
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    list += Account(o.getString("id"), o.getString("name"))
                }
            }
        }
        if (list.none { it.id.isEmpty() }) list.add(0, Account("", "Account 1"))
        return list
    }

    fun current(context: Context): Account {
        val all = all(context)
        val id = prefs(context).getString(KEY_CURRENT, "")
        return all.firstOrNull { it.id == id } ?: all.first()
    }

    fun get(context: Context, id: String?): Account =
        all(context).firstOrNull { it.id == id } ?: current(context)

    fun setCurrent(context: Context, id: String) {
        prefs(context).edit().putString(KEY_CURRENT, id).apply()
    }

    fun add(context: Context, name: String): Account {
        val account = Account(java.lang.Long.toString(System.currentTimeMillis(), 36), name)
        save(context, all(context) + account)
        setCurrent(context, account.id)
        return account
    }

    fun rename(context: Context, id: String, name: String) {
        save(context, all(context).map { if (it.id == id) it.copy(name = name) else it })
    }

    /**
     * Takes an account off the list and deletes its login from the phone. The first account
     * cannot be removed. If its storage is still in use (it was opened since the app started),
     * the deletion is finished the next time the app starts: see [finishRemovals].
     */
    fun remove(context: Context, id: String) {
        val account = all(context).firstOrNull { it.id == id && id.isNotEmpty() } ?: return
        save(context, all(context).filter { it.id != id })
        if (current(context).id == id) setCurrent(context, "")
        val pending = prefs(context).getStringSet(KEY_REMOVED, emptySet())!!.toMutableSet()
        account.profile?.let { pending += it }
        prefs(context).edit().putStringSet(KEY_REMOVED, pending).apply()
        finishRemovals(context)
    }

    /** Deletes the stored logins of removed accounts. Call on the main thread. */
    fun finishRemovals(context: Context) {
        val pending = prefs(context).getStringSet(KEY_REMOVED, emptySet())!!
        if (pending.isEmpty() || !supported()) return
        val left = pending.filterNot { name ->
            // Throws while the profile is still in use; then it stays on the list for next time.
            runCatching { ProfileStore.getInstance().deleteProfile(name); true }.getOrDefault(false)
        }.toSet()
        prefs(context).edit().putStringSet(KEY_REMOVED, left).apply()
    }

    private fun save(context: Context, accounts: List<Account>) {
        val arr = JSONArray()
        for (a in accounts) arr.put(JSONObject().put("id", a.id).put("name", a.name))
        prefs(context).edit().putString(KEY_LIST, arr.toString()).apply()
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
