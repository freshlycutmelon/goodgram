package app.goodgram

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.json.JSONObject

/**
 * Shows instagram.com inside a WebView, locked to one [Mode].
 * - Full page loads are checked in shouldOverrideUrlLoading.
 * - In-page navigation and all hiding is done by assets/goodgram.js (see CLAUDE.md).
 */
class BrowserActivity : Activity() {

    private lateinit var mode: Mode
    private lateinit var webView: WebView
    private lateinit var container: FrameLayout
    private var blockTrackers = true
    private var injectedAtDocumentStart = false
    private var script = ""

    private var fileCallback: ValueCallback<Array<Uri>>? = null
    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        mode = runCatching { Mode.valueOf(intent.getStringExtra(Mode.EXTRA) ?: "") }.getOrDefault(Mode.ALL)
        blockTrackers = Prefs.blockTrackers(this)
        script = buildScript()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(getColor(R.color.bg))
        }
        root.addView(buildTopBar(), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(36)))

        container = FrameLayout(this)
        webView = WebView(this)
        container.addView(webView, FrameLayout.LayoutParams(-1, -1))
        root.addView(container, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        Insets.padForSystemBars(root)

        configureWebView()

        if (savedInstanceState == null || webView.restoreState(savedInstanceState) == null) {
            webView.loadUrl(Mode.ORIGIN + mode.home)
        }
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
            }
            setTextColor(getColor(R.color.text_dim))
            textSize = 13f
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), 0, dp(16), 0)
        }
        bar.addView(back, FrameLayout.LayoutParams(-2, -1, Gravity.START))
        bar.addView(label, FrameLayout.LayoutParams(-2, -1, Gravity.END))
        return bar
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureWebView() {
        webView.setBackgroundColor(Color.BLACK)
        with(webView.settings) {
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

        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(webView, false)
        }

        // Preferred: run our script before any of the page's own scripts.
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(
                webView, script, setOf("https://www.instagram.com", "https://instagram.com")
            )
            injectedAtDocumentStart = true
        }

        webView.webViewClient = object : WebViewClient() {

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (!request.isForMainFrame) return false
                val uri = request.url
                val host = uri.host ?: return true

                if (isInstagramHost(host)) {
                    if (host != "www.instagram.com" && host != "instagram.com") return false
                    val target = mode.redirectFor(pathAndQuery(uri)) ?: return false
                    view.loadUrl(Mode.ORIGIN + target)
                    return true
                }
                // Facebook pages are only needed for "log in with Facebook".
                if (host == "www.facebook.com" || host == "m.facebook.com") return false

                openExternally(uri)
                return true
            }

            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                if (blockTrackers && RequestBlocker.shouldBlock(request.url.host, request.url.path)) {
                    return RequestBlocker.emptyResponse()
                }
                return null
            }

            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                if (!injectedAtDocumentStart && isInstagramUrl(url)) view.evaluateJavascript(script, null)
            }

            override fun onPageFinished(view: WebView, url: String?) {
                if (!injectedAtDocumentStart && isInstagramUrl(url)) view.evaluateJavascript(script, null)
                CookieManager.getInstance().flush()
            }
        }

        webView.webChromeClient = object : WebChromeClient() {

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
    }

    /** Config + CSS + selectors + logic, concatenated into one script. */
    private fun buildScript(): String {
        val config = JSONObject()
            .put("mode", mode.name)
            .put("home", mode.home)
            .put("rules", mode.rulesJson())
            .put("css", asset("goodgram.css"))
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
        CookieManager.getInstance().flush()
    }

    override fun onResume() {
        super.onResume()
        webView.onResume()
    }

    override fun onDestroy() {
        container.removeAllViews()
        webView.destroy()
        super.onDestroy()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private companion object {
        const val REQUEST_FILE = 1001
    }
}
