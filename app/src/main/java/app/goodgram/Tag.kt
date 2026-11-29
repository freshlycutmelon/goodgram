package app.goodgram

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * A tag the user made, such as "Gym motivation": a few hand-picked accounts and, if
 * [topicOn], reels from anyone that Instagram's own search finds for [topicWords].
 * Inside a tag only those pages can be reached (see [gate]).
 */
data class Tag(
    val id: String,
    val name: String,
    val people: List<String>,
    val topicOn: Boolean,
    val topicWords: String,
) {
    val hasTopic: Boolean get() = topicOn && topicWords.isNotBlank()

    /** Instagram's search results page for the topic words (a grid of posts and reels). */
    val topicPath: String get() = "/explore/search/keyword/?q=" + Uri.encode(topicWords.trim())

    /** The first person's reels, or the topic page when the tag has no people. */
    val home: String get() = people.firstOrNull()?.let { reelsOf(it) } ?: topicPath

    fun gate(): Gate {
        val rules = Mode.commonRules(home).toMutableList()
        if (hasTopic) {
            // The owner's choice for topic tags: a reel opens in Instagram's own full-screen
            // viewer (/reels/<id>/), which scrolls on into reels Instagram picks. This rule sits
            // before the Reels-tab block; the bare /reels/ tab itself stays blocked.
            rules.add(1, Rule("^/reels/[A-Za-z0-9_-]+/?(\\?|$)", null))
            rules += Rule("^/explore/search/keyword(/|\\?|$)", null)
            rules += Rule("^/explore/tags/", null)
        }
        rules += Rule("^/(explore|direct)(/|\\?|$)", home)
        if (people.isNotEmpty()) {
            // Usernames only contain a-z 0-9 . _ (see cleanUsername), so only "." needs escaping.
            val names = people.joinToString("|") { it.replace(".", "\\.") }
            rules += Rule("^/($names)(/|\\?|$)", null)          // their profile and its tabs
            rules += Rule("^/stories/($names|highlights)/", null) // their stories
        }
        rules += Rule("^/([A-Za-z0-9._]+/)?(p|reel)/", null) // one post or reel, opened from a grid
        rules += Rule(".*", home)
        return Gate(home, rules)
    }

    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("name", name)
        .put("people", JSONArray(people))
        .put("topicOn", topicOn)
        .put("topicWords", topicWords)

    companion object {
        const val EXTRA = "tag"

        fun reelsOf(user: String) = "/$user/reels/"

        fun newId(): String = UUID.randomUUID().toString()

        fun fromJson(o: JSONObject): Tag {
            val arr = o.optJSONArray("people") ?: JSONArray()
            return Tag(
                id = o.getString("id"),
                name = o.optString("name"),
                people = (0 until arr.length()).map { arr.getString(it) },
                topicOn = o.optBoolean("topicOn"),
                topicWords = o.optString("topicWords"),
            )
        }

        // Addresses on instagram.com that are pages, not people.
        private val RESERVED = setOf(
            "reels", "reel", "p", "tv", "explore", "direct", "accounts", "stories", "challenge",
            "about", "legal", "privacy", "terms", "session", "emails", "oauth", "auth_platform", "two_factor",
        )
        private val USERNAME = Regex("^[a-z0-9._]{1,30}$")

        /** "@Name", "name" or a profile link -> "name". Null if it isn't a username. */
        fun cleanUsername(raw: String): String? {
            var s = raw.trim()
            val at = s.indexOf("instagram.com/")
            if (at >= 0) s = s.substring(at + "instagram.com/".length)
            s = s.removePrefix("@").substringBefore('/').substringBefore('?').trim().lowercase()
            return s.takeIf { USERNAME.matches(it) && it !in RESERVED }
        }
    }
}

/** Tags are kept on the phone only, in the app's private storage. */
object TagStore {
    private const val PREFS = "tags"
    private const val KEY = "list"

    fun all(context: Context): List<Tag> {
        val text = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
            ?: return emptyList()
        return runCatching {
            val arr = JSONArray(text)
            (0 until arr.length()).map { Tag.fromJson(arr.getJSONObject(it)) }
        }.getOrDefault(emptyList())
    }

    fun get(context: Context, id: String?): Tag? = all(context).firstOrNull { it.id == id }

    /** Adds the tag, or replaces the one with the same id (keeping its place in the list). */
    fun save(context: Context, tag: Tag) {
        val list = all(context).toMutableList()
        val index = list.indexOfFirst { it.id == tag.id }
        if (index >= 0) list[index] = tag else list += tag
        write(context, list)
    }

    fun delete(context: Context, id: String) = write(context, all(context).filter { it.id != id })

    private fun write(context: Context, list: List<Tag>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, arr.toString()).apply()
    }
}
