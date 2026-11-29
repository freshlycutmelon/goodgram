package app.goodgram

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.json.JSONObject

/**
 * Shows instagram.com inside a WebView, locked to one [Mode].
 * - Full page loads are checked in shouldOverrideUrlLoading.
 * - In-page navigation and all hiding is done by assets/goodgram.js (see CLAUDE.md).
 * - While you swipe through a list of reels, a second WebView ([spare]) opens the next reel's
 *   page ahead of time so the swipe shows it at once. The spare is kept INVISIBLE, which makes
 *   its page a hidden one (like a background browser tab): nothing in it plays until shown.
 */
class BrowserActivity : Activity() {

    private lateinit var mode: Mode
    private var currentTag: Tag? = null
    private lateinit var gate: Gate
    private lateinit var webView: WebView   // the one on screen
    private var spare: WebView? = null      // holds the next reel, behind [webView]
    private lateinit var container: FrameLayout
    private var injectedAtDocumentStart = false
    private var script = ""

    // Which login is used (see Account.kt). [profileName] == null means the normal storage.
    private lateinit var account: Account
    private var profileName: String? = null
    private lateinit var cookies: CookieManager

    // Swiping through a list (see "swipe" in goodgram.js).
    @Volatile private var sparePath: String? = null // the reel the spare WebView has loaded
    private var swapped = false                     // true once a swipe has switched WebViews
    private var listPage: String? = null            // the grid/feed the list came from
    private var clearHistoryWhenLoaded = false

    private var fileCallback: ValueCallback<Array<Uri>>? = null
    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        mode = runCatching { Mode.valueOf(intent.getStringExtra(Mode.EXTRA) ?: "") }.getOrDefault(Mode.ALL)
        if (mode == Mode.TAG) {
            currentTag = TagStore.get(this, intent.getStringExtra(Tag.EXTRA))
            if (currentTag == null) { finish(); return }
        }
        gate = currentTag?.gate() ?: mode.gate

        account = AccountStore.get(this, intent.getStringExtra(Account.EXTRA))
        profileName = account.profile?.takeIf { AccountStore.supported() }
        cookies = profileName?.let { ProfileStore.getInstance().getOrCreateProfile(it).cookieManager }
            ?: CookieManager.getInstance()
        script = buildScript()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(getColor(R.color.bg))
        }
        root.addView(buildTopBar(), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(36)))
        currentTag?.let { root.addView(buildTagRow(it), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46))) }

        container = FrameLayout(this)
        webView = newWebView()
        container.addView(webView, FrameLayout.LayoutParams(-1, -1))
        root.addView(container, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        Insets.padForSystemBars(root)

        if (savedInstanceState == null || webView.restoreState(savedInstanceState) == null) {
            webView.loadUrl(Mode.ORIGIN + gate.home)
        }
    }

    /** Inside a tag: one button per person (their reels) and one for topic reels. */
    private fun buildTagRow(tag: Tag): View {
        val chips = mutableListOf<TextView>()
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), 0, dp(10), 0)
        }
        fun select(chip: TextView) = chips.forEach { styleChip(it, it === chip) }
        fun addChip(label: String, path: String) {
            val chip = TextView(this).apply {
                text = label
                textSize = 14f
                gravity = Gravity.CENTER
                setPadding(dp(14), 0, dp(14), 0)
                setOnClickListener { select(this); leaveList(); webView.loadUrl(Mode.ORIGIN + path) }
            }
            chips += chip
            row.addView(chip, LinearLayout.LayoutParams(-2, dp(32)).apply { marginEnd = dp(8) })
        }
        tag.people.forEach { addChip("@$it", Tag.reelsOf(it)) }
        if (tag.hasTopic) addChip("🔎 " + tag.topicWords.trim(), tag.topicPath)
        chips.firstOrNull()?.let { select(it) }

        return HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            setBackgroundColor(getColor(R.color.bg))
            addView(row, FrameLayout.LayoutParams(-2, -1))
        }
    }

    private fun styleChip(chip: TextView, selected: Boolean) {
        chip.background = GradientDrawable().apply {
            cornerRadius = dp(16).toFloat()
            setColor(getColor(if (selected) R.color.accent else R.color.surface))
        }
        chip.setTextColor(getColor(if (selected) R.color.bg else R.color.text))
    }

    private fun buildTopBar(): View {
        val bar = FrameLayout(this).apply { setBackgroundColor(getColor(R.color.bg)) }
        val back = TextView(this).apply {
            text = getString(R.string.back_to_modes)
            setTextColor(getColor(R.color.accent))
            textSize = 14f
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), 0, dp(16), 0)
            setOnClickListener { finish() }
        }
        val label = TextView(this).apply {
            text = when (mode) {
                Mode.DMS -> getString(R.string.mode_dms)
                Mode.FEED -> getString(R.string.mode_feed)
                Mode.REELS -> getString(R.string.mode_reels)
                Mode.ALL -> getString(R.string.mode_all)
                Mode.TAG -> currentTag?.name ?: ""
            } + if (AccountStore.all(this@BrowserActivity).size > 1) "  ·  " + account.name else ""
            setTextColor(getColor(R.color.text_dim))
            textSize = 13f
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), 0, dp(16), 0)
        }
        bar.addView(back, FrameLayout.LayoutParams(-2, -1, Gravity.START))
        bar.addView(label, FrameLayout.LayoutParams(-2, -1, Gravity.END))
        return bar
    }

    /** Both WebViews (the one on screen and the spare) are set up exactly the same way. */
    @SuppressLint("SetJavaScriptEnabled")
    private fun newWebView(): WebView {
        val view = WebView(this)
        // Must be the first thing done with a new WebView: which account's storage it uses.
        profileName?.let { WebViewCompat.setProfile(view, it) }
        view.setBackgroundColor(Color.BLACK)
        with(view.settings) {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            setGeolocationEnabled(false)
            setSupportMultipleWindows(false)
            allowFileAccess = false
            allowContentAccess = false
            // Present as a normal mobile browser so the regular mobile site is served.
            userAgentString = userAgentString.replace("; wv", "").replace(Regex("Version/\\S+\\s"), "")
        }

        cookies.apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(view, true)
        }

        // Lets goodgram.js ask for the next reel to be opened ahead of time. Nothing else.
        view.addJavascriptInterface(Bridge(view), "GGNative")

        // Preferred: run our script before any of the page's own scripts.
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(
                view, script, setOf("https://www.instagram.com", "https://instagram.com")
            )
            injectedAtDocumentStart = true
        }

        view.webViewClient = object : WebViewClient() {

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (!request.isForMainFrame) return false
                val uri = request.url
                val host = uri.host ?: return true

                if (isInstagramHost(host)) {
                    if (host != "www.instagram.com" && host != "instagram.com") return false
                    val target = gate.redirectFor(pathAndQuery(uri)) ?: return false
                    view.loadUrl(Mode.ORIGIN + target)
                    return true
                }
                // Facebook pages are only needed for "log in with Facebook".
                if (host == "www.facebook.com" || host == "m.facebook.com") return false

                if (view === webView) openExternally(uri)
                return true
            }

            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                if (!injectedAtDocumentStart && isInstagramUrl(url)) view.evaluateJavascript(script, null)
            }

            override fun onPageFinished(view: WebView, url: String?) {
                if (!injectedAtDocumentStart && isInstagramUrl(url)) view.evaluateJavascript(script, null)
                if (view === webView && clearHistoryWhenLoaded) {
                    clearHistoryWhenLoaded = false
                    view.clearHistory()
                }
                cookies.flush()
            }
        }

        view.webChromeClient = object : WebChromeClient() {

            // Photo/video picker for posting. This is the only device access the app allows.
            override fun onShowFileChooser(
                view: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams
            ): Boolean {
                fileCallback?.onReceiveValue(null)
                fileCallback = callback
                return try {
                    @Suppress("DEPRECATION")
                    startActivityForResult(params.createIntent(), REQUEST_FILE)
                    true
                } catch (e: ActivityNotFoundException) {
                    fileCallback = null
                    false
                }
            }

            // Camera, microphone and location are always refused.
            override fun onPermissionRequest(request: PermissionRequest) = request.deny()

            override fun onGeolocationPermissionsShowPrompt(origin: String, callback: GeolocationPermissions.Callback) =
                callback.invoke(origin, false, false)

            override fun onShowCustomView(view: View, callback: CustomViewCallback) {
                if (customView != null) {
                    callback.onCustomViewHidden()
                    return
                }
                customView = view
                customViewCallback = callback
                container.addView(view, FrameLayout.LayoutParams(-1, -1))
                webView.visibility = View.GONE
            }

            override fun onHideCustomView() {
                customView?.let { container.removeView(it) }
                customView = null
                customViewCallback?.onCustomViewHidden()
                customViewCallback = null
                webView.visibility = View.VISIBLE
            }
        }
        return view
    }

    /* ---------- swiping through a list: the next reel is opened ahead of time ---------- */

    /**
     * What goodgram.js may ask for. Each WebView gets its own Bridge, so a request is only
     * honoured when it comes from the WebView that is on screen. Only single reel/post
     * addresses that the current mode allows are ever loaded.
     */
    private inner class Bridge(private val owner: WebView) {

        /** True when this page is the one on screen (a page loaded ahead of time stays quiet). */
        @JavascriptInterface
        fun isFront(): Boolean = owner === webView

        /** Open [path] (the next reel in the list) in the hidden spare WebView. */
        @JavascriptInterface
        fun preload(path: String?, fromPage: String?) {
            if (path == null || !isAllowedItem(path)) return
            runOnUiThread {
                if (owner !== webView || isDestroyed) return@runOnUiThread
                if (fromPage != null && fromPage.startsWith("/") && gate.redirectFor(fromPage) == null) listPage = fromPage
                if (sparePath == path) return@runOnUiThread
                val view = spare ?: newWebView().also {
                    spare = it
                    it.visibility = View.INVISIBLE
                    container.addView(it, 0, FrameLayout.LayoutParams(-1, -1)) // index 0 = behind
                }
                sparePath = path
                view.loadUrl(Mode.ORIGIN + path + PRELOAD_MARK)
            }
        }

        /** The user swiped to [path]. Returns true if it was loaded ahead and is now shown. */
        @JavascriptInterface
        fun advance(path: String?): Boolean {
            if (path == null || sparePath != path || owner !== webView || customView != null) return false
            runOnUiThread {
                // If anything changed in between, fall back to opening the reel the plain way.
                if (owner === webView && sparePath == path) swapToSpare()
                else if (isAllowedItem(path)) owner.loadUrl(Mode.ORIGIN + path)
            }
            return true
        }
    }

    private fun isAllowedItem(path: String) = ITEM_PATH.matches(path) && gate.redirectFor(path) == null

    private fun swapToSpare() {
        val next = spare ?: return
        val old = webView
        next.visibility = View.VISIBLE
        next.bringToFront()
        webView = next
        spare = old
        sparePath = null
        swapped = true
        next.evaluateJavascript("window.__ggActivate && window.__ggActivate()", null)
        // The reel that was on screen is dropped at once, so it cannot keep playing behind.
        old.visibility = View.INVISIBLE
        old.loadUrl("about:blank")
    }

    /** Stop using the spare (leaving the list): whatever it holds is dropped. */
    private fun leaveList() {
        sparePath = null
        swapped = false
        spare?.loadUrl("about:blank")
    }

    /** Config + CSS + selectors + logic, concatenated into one script. */
    private fun buildScript(): String {
        val config = JSONObject()
            .put("mode", mode.name)
            .put("home", gate.home)
            .put("rules", gate.rulesJson())
            .put("css", asset("goodgram.css"))
            .put("session", SESSION)
        return "window.__GG_CONFIG = $config;\n" + asset("selectors.js") + "\n" + asset("goodgram.js")
    }

    private fun asset(name: String): String = assets.open(name).bufferedReader().use { it.readText() }

    private fun pathAndQuery(uri: Uri): String {
        val path = uri.encodedPath?.takeIf { it.isNotEmpty() } ?: "/"
        val query = uri.encodedQuery
        return if (query.isNullOrEmpty()) path else "$path?$query"
    }

    private fun isInstagramHost(host: String) = host == "instagram.com" || host.endsWith(".instagram.com")

    private fun isInstagramUrl(url: String?): Boolean {
        val host = url?.let { runCatching { Uri.parse(it).host }.getOrNull() } ?: return false
        return host == "www.instagram.com" || host == "instagram.com"
    }

    private fun openExternally(uri: Uri) {
        if (uri.scheme != "https" && uri.scheme != "http") return
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (e: ActivityNotFoundException) {
            // No browser installed; nothing to do.
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == REQUEST_FILE) {
            fileCallback?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(resultCode, data))
            fileCallback = null
            return
        }
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when {
            customView != null -> webView.webChromeClient?.onHideCustomView()
            // After swiping through reels the WebViews have swapped places, so their own
            // history no longer leads back: go straight to the grid or feed the list came from.
            swapped -> {
                val page = listPage ?: gate.home
                leaveList()
                clearHistoryWhenLoaded = true
                webView.loadUrl(Mode.ORIGIN + page)
            }
            webView.canGoBack() -> webView.goBack()
            else -> finish()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        webView.saveState(outState)
    }

    override fun onPause() {
        super.onPause()
        webView.onPause()
        spare?.onPause()
        cookies.flush()
    }

    override fun onResume() {
        super.onResume()
        webView.onResume()
        spare?.onResume()
    }

    override fun onDestroy() {
        if (::webView.isInitialized) { // not set if a deleted tag was opened
            container.removeAllViews()
            webView.destroy()
            spare?.destroy()
        }
        super.onDestroy()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private companion object {
        const val REQUEST_FILE = 1001

        // Changes every time the app is started; goodgram.js uses it to forget the sound choice.
        val SESSION = System.currentTimeMillis().toString()

        // Added to the address of a page opened ahead of time, so goodgram.js keeps it quiet.
        const val PRELOAD_MARK = "#gg-preload"

        // One reel or post: /reel/<id>/, /p/<id>/ or the same with a username in front.
        val ITEM_PATH = Regex("^/([A-Za-z0-9._]+/)?(p|reel)/[A-Za-z0-9_-]+/?$")
    }
}
