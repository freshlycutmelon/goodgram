package app.goodgram

import org.json.JSONArray
import org.json.JSONObject

/**
 * One navigation rule. [pattern] is matched against "path + query" of an instagram.com URL
 * (for example "/explore/?foo=1"). The first rule that matches wins.
 * [redirect] == null means "allowed"; otherwise the app goes to that path instead.
 *
 * The same rules are used natively (full page loads) and are handed to the injected
 * JavaScript (in-page navigation), so this file is the single source of truth.
 */
data class Rule(val pattern: String, val redirect: String?) {
    val regex: Regex by lazy { Regex(pattern) }
}

enum class Mode(val home: String) {
    DMS("/direct/inbox/"),
    FEED("/?variant=following"),
    REELS("/?variant=following"),
    // Everything = Instagram's normal home page (it has the upload button and stories).
    // Posts from accounts you don't follow are hidden there by goodgram.js.
    ALL("/");

    val rules: List<Rule> by lazy { buildRules() }

    /** Returns the path to go to instead, or null if [pathAndQuery] is allowed in this mode. */
    fun redirectFor(pathAndQuery: String): String? {
        for (rule in rules) {
            if (rule.regex.containsMatchIn(pathAndQuery)) return rule.redirect
        }
        return null
    }

    fun rulesJson(): JSONArray {
        val arr = JSONArray()
        for (rule in rules) {
            arr.put(
                JSONObject()
                    .put("pattern", rule.pattern)
                    .put("redirect", rule.redirect ?: JSONObject.NULL)
            )
        }
        return arr
    }

    private fun buildRules(): List<Rule> {
        val rules = mutableListOf<Rule>()

        // Login, security checks and account pages must never be blocked.
        rules += Rule(
            "^/(accounts|challenge|auth_platform|oauth|two_factor|legal|privacy|terms|about|session|emails)(/|\\?|$)",
            null
        )

        // The algorithmic Reels tab. A single reel lives at /reel/<id>/ and stays allowed.
        rules += Rule("^/reels(/|\\?|$)", home)

        // Explore. Search lives at /explore/search/ on the mobile site, so "Everything"
        // keeps that one page and nothing else under /explore/.
        if (this == ALL) {
            rules += Rule("^/explore/search(/|\\?|$)", null)
            rules += Rule("^/explore(/|\\?|$)", "/explore/search/")
        } else {
            rules += Rule("^/explore(/|\\?|$)", home)
        }

        when (this) {
            DMS -> {
                rules += Rule("^/direct(/|\\?|$)", null)
                // Posts and reels that someone sent you can be opened.
                rules += Rule("^/(p|reel)/", null)
                rules += Rule(".*", home)
            }
            FEED, REELS -> {
                rules += Rule("^/direct(/|\\?|$)", home)
                rules += homeFeedRule()
            }
            ALL -> {
                // Nothing else is restricted.
            }
        }
        return rules
    }

    /** The bare home page ("/" without variant=following) is the ranked feed: send it to Following. */
    private fun homeFeedRule() = Rule("^/(\\?(?!.*variant=following).*)?$", "/?variant=following")

    companion object {
        const val EXTRA = "mode"
        const val ORIGIN = "https://www.instagram.com"
    }
}
