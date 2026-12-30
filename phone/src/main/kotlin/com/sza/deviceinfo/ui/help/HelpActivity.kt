package com.sza.deviceinfo.ui.help

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import com.sza.deviceinfo.R
import com.sza.deviceinfo.databinding.ActivityHelpBinding
import com.sza.deviceinfo.ui.common.ColorThemePrefs
import com.sza.deviceinfo.ui.common.InterfaceScale
import com.sza.deviceinfo.ui.common.RemoteAction
import com.sza.deviceinfo.ui.common.TvDevice
import com.sza.deviceinfo.util.applySystemBarInsetPadding
import timber.log.Timber
import java.io.IOException
import kotlin.math.roundToInt

/**
 * Shows one help page (CONTEXT-HELP rule 7 and section 2.5, Android): the page is an asset of the app, shown in a
 * WebView with JavaScript off, so it opens with no network and makes no request (rule 12). Back returns to the screen
 * the help was opened from. A link to another shipped page stays here; every other address, and the "Open on the
 * site" action, leave for the system browser.
 */
class HelpActivity : AppCompatActivity() {

    private lateinit var binding: ActivityHelpBinding
    private var siteUrl: String? = null
    private var isTv = false
    private var currentAssetUrl: String? = null
    private var hasLoadedInitialTvPage = false
    private var pendingTvLayoutListener: View.OnLayoutChangeListener? = null

    // S0023, exception E1: the page is shown at the interface scale the user chose (UI-SIZING 1.2 section 2).
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(InterfaceScale.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        ColorThemePrefs.applyThemeOverlay(this)
        binding = ActivityHelpBinding.inflate(layoutInflater)
        setContentView(binding.root)
        isTv = TvDevice.isTelevision(this)
        if (isTv) {
            val h = resources.getDimensionPixelSize(R.dimen.tv_overscan_horizontal)
            val v = resources.getDimensionPixelSize(R.dimen.tv_overscan_vertical)
            binding.root.setPadding(h, v, h, v)
        }
        binding.root.applySystemBarInsetPadding()
        binding.helpToolbar.setUpNavigation(this)
        binding.helpToolbar.applyFocusHighlights()
        binding.helpToolbar.setOnMenuItemClickListener { item -> onAction(item.itemId) }

        val helpId = intent.getStringExtra(EXTRA_HELP_ID)
        val rawLocale = intent.getStringExtra(EXTRA_LOCALE)
        siteUrl = intent.getStringExtra(EXTRA_SITE_URL)
        if (helpId == null || !isValidHelpId(helpId)) {
            Timber.w("HelpActivity: started with invalid help id: %s", helpId)
            finish()
            return
        }
        val shippedLocales = HelpLauncher.loadMap(this)?.locales.orEmpty()
        val locale = resolveHelpLocale(rawLocale, shippedLocales)
        configure(binding.helpWebView)
        val initialUrl = HelpPages.assetUrl(locale, helpId, intent.getStringExtra(EXTRA_ANCHOR))
        // A rotation keeps the page and its scroll position instead of reloading the top of the page.
        val restored = savedInstanceState != null && binding.helpWebView.restoreState(savedInstanceState) != null
        if (!restored) {
            if (isTv) {
                loadInitialTvPage(initialUrl)
            } else {
                binding.helpWebView.loadUrl(initialUrl)
            }
        } else if (isTv) {
            hasLoadedInitialTvPage = true
            currentAssetUrl = binding.helpWebView.url?.substringBefore('#')
        }
        if (isTv) {
            binding.helpWebView.requestFocus()
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        val repeatCount = event?.repeatCount ?: 0
        when (TvDevice.resolveRemoteAction(keyCode, repeatCount)) {
            RemoteAction.OPEN_MENU -> {
                binding.helpToolbar.showOverflowMenu()
                return true
            }
            RemoteAction.PAGE_UP -> {
                scrollHelpWebView(up = true, fraction = PAGE_SCROLL_FRACTION)
                return true
            }
            RemoteAction.PAGE_DOWN -> {
                scrollHelpWebView(up = false, fraction = PAGE_SCROLL_FRACTION)
                return true
            }
            else -> Unit
        }
        if (binding.helpWebView.hasFocus()) {
            when (keyCode) {
                KeyEvent.KEYCODE_DPAD_DOWN -> {
                    if (binding.helpWebView.canScrollVertically(1)) {
                        scrollHelpWebView(up = false, fraction = DPAD_SCROLL_FRACTION)
                        return true
                    }
                }
                KeyEvent.KEYCODE_DPAD_UP -> {
                    if (binding.helpWebView.scrollY > 0) {
                        scrollHelpWebView(up = true, fraction = DPAD_SCROLL_FRACTION)
                        return true
                    }
                }
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun scrollHelpWebView(up: Boolean, fraction: Float) {
        val webView = binding.helpWebView
        val step = (webView.height * fraction).toInt().coerceAtLeast(1)
        val targetY = if (up) (webView.scrollY - step).coerceAtLeast(0) else webView.scrollY + step
        webView.scrollTo(webView.scrollX, targetY)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        binding.helpWebView.saveState(outState)
    }

    override fun onDestroy() {
        pendingTvLayoutListener?.let { binding.helpWebView.removeOnLayoutChangeListener(it) }
        pendingTvLayoutListener = null
        binding.helpWebView.destroy()
        super.onDestroy()
    }

    private fun loadInitialTvPage(url: String) {
        if (binding.helpWebView.height > 0) {
            hasLoadedInitialTvPage = true
            loadTvAssetUrl(url)
            return
        }
        val listener = object : View.OnLayoutChangeListener {
            override fun onLayoutChange(
                v: View,
                left: Int,
                top: Int,
                right: Int,
                bottom: Int,
                oldLeft: Int,
                oldTop: Int,
                oldRight: Int,
                oldBottom: Int,
            ) {
                if (bottom - top <= 0) return
                v.removeOnLayoutChangeListener(this)
                if (pendingTvLayoutListener === this) pendingTvLayoutListener = null
                if (isDestroyed || isFinishing || hasLoadedInitialTvPage) return
                hasLoadedInitialTvPage = true
                loadTvAssetUrl(url)
            }
        }
        pendingTvLayoutListener = listener
        binding.helpWebView.addOnLayoutChangeListener(listener)
    }

    private fun loadTvAssetUrl(url: String) {
        val baseUrl = url.substringBefore('#')
        val assetPath = assetPathFromInternalUrl(url)
        if (assetPath == null) {
            currentAssetUrl = baseUrl
            binding.helpWebView.loadUrl(url)
            return
        }
        val html = try {
            assets.open(assetPath).bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (e: IOException) {
            Timber.w(e, "HelpActivity: could not read %s for TV sizing; loading asset directly", assetPath)
            currentAssetUrl = baseUrl
            binding.helpWebView.loadUrl(url)
            return
        }
        val sizedHtml = applyTvPictureSizing(html, resolveTvMaxShotHeightDp())
        currentAssetUrl = baseUrl
        binding.helpWebView.loadDataWithBaseURL(baseUrl, sizedHtml, "text/html", "UTF-8", url)
    }

    private fun resolveTvMaxShotHeightDp(): Int {
        val webViewHeightPx = binding.helpWebView.height
        if (webViewHeightPx > 0) {
            val density = resources.displayMetrics.density.let { if (it > 0f) it else 1f }
            return tvMaxShotHeightDp((webViewHeightPx / density).roundToInt())
        }
        val fallbackHeightDp = resources.configuration.screenHeightDp.takeIf { it > 0 } ?: TV_FALLBACK_VIEWPORT_HEIGHT_DP
        return tvMaxShotHeightDp((fallbackHeightDp - TV_CHROME_HEIGHT_RESERVE_DP).coerceAtLeast(1))
    }

    private fun configure(webView: WebView) {
        with(webView.settings) {
            javaScriptEnabled = false
            allowFileAccess = false
            allowContentAccess = false
            blockNetworkLoads = true
        }
        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url?.toString() ?: return true
                if (HelpPages.isInternal(url)) {
                    val pageUrl = url.substringBefore('#')
                    if (isTv && pageUrl != currentAssetUrl) {
                        loadTvAssetUrl(url)
                        return true
                    }
                    return false
                }
                openInBrowser(url)
                return true
            }
        }
    }

    private fun onAction(itemId: Int): Boolean {
        when (itemId) {
            R.id.action_help_open_site -> siteUrl?.let(::openInBrowser)
            else -> return false
        }
        return true
    }

    /** Only web addresses leave the viewer; anything else a page might name is dropped. */
    private fun openInBrowser(url: String) {
        val uri = Uri.parse(url)
        if (uri.scheme != "https" && uri.scheme != "http") return
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (e: ActivityNotFoundException) {
            Timber.w(e, "HelpActivity: no app opens %s", url)
            Toast.makeText(this, R.string.help_open_site_failed, Toast.LENGTH_LONG).show()
        }
    }

    companion object {
        private const val EXTRA_HELP_ID = "help_id"
        private const val EXTRA_ANCHOR = "help_anchor"
        private const val EXTRA_LOCALE = "help_locale"
        private const val EXTRA_SITE_URL = "help_site_url"
        private const val PAGE_SCROLL_FRACTION = 0.75f
        private const val DPAD_SCROLL_FRACTION = 0.25f
        private const val ASSET_URL_PREFIX = "file:///android_asset/"
        private const val TV_MAX_SHOT_HEIGHT_FRACTION = 0.78f
        private const val TV_MIN_SHOT_HEIGHT_DP = 160
        private const val TV_FALLBACK_VIEWPORT_HEIGHT_DP = 540
        private const val TV_CHROME_HEIGHT_RESERVE_DP = 118
        private const val TV_PIN_SIZE_FRACTION = 0.048f
        private const val TV_MIN_PIN_PX = 14
        private const val TV_MAX_PIN_PX = 28
        private const val TV_PIN_FONT_FRACTION = 0.56f
        private const val TV_MIN_PIN_FONT_PX = 9
        private const val TV_MAX_PIN_FONT_PX = 13
        private val FRAME_WITH_IMG_REGEX = Regex(
            """(<div\s+class="frame"\s+style="max-width:)(\d+)(px;margin-inline:auto">)(\s*<img\b[^>]*>)""",
        )
        private val WIDTH_ATTR_REGEX = Regex("""\bwidth="(\d+)"""")
        private val HEIGHT_ATTR_REGEX = Regex("""\bheight="(\d+)"""")

        internal fun tvMaxShotHeightDp(viewportHeightDp: Int): Int =
            (viewportHeightDp * TV_MAX_SHOT_HEIGHT_FRACTION).roundToInt().coerceAtLeast(TV_MIN_SHOT_HEIGHT_DP)

        internal fun isValidHelpId(helpId: String?): Boolean =
            !helpId.isNullOrEmpty() &&
                !helpId.contains("..") &&
                !helpId.contains('/') &&
                !helpId.contains('\\') &&
                !helpId.contains('%')

        internal fun resolveHelpLocale(requestedLocale: String?, shippedLocales: List<String>): String =
            HelpPages.localeFor(requestedLocale.orEmpty(), shippedLocales)

        internal fun assetPathFromInternalUrl(url: String): String? {
            if (!HelpPages.isInternal(url)) return null
            val withoutQueryOrFragment = url.substringBefore('#').substringBefore('?')
            val path = withoutQueryOrFragment.removePrefix(ASSET_URL_PREFIX)
            if (path.isEmpty() || !path.endsWith(".html") || path.contains("..") || path.contains('\\') || path.contains('%')) {
                return null
            }
            return path
        }

        /**
         * Caps screenshot `.frame` max-width on Android TV so portrait captures fit the landscape viewport while keeping
         * `.frame` and `<img>` at the exact same box size for percentage-positioned `.pin` markers (no JS required).
         */
        internal fun applyTvPictureSizing(html: String, maxShotHeightDp: Int): String {
            if (maxShotHeightDp <= 0) return html
            var changed = false
            val updated = FRAME_WITH_IMG_REGEX.replace(html) { match ->
                val originalMaxWidth = match.groupValues[2].toIntOrNull() ?: return@replace match.value
                val imgTag = match.groupValues[4]
                val imgWidth = WIDTH_ATTR_REGEX.find(imgTag)?.groupValues?.get(1)?.toIntOrNull() ?: return@replace match.value
                val imgHeight = HEIGHT_ATTR_REGEX.find(imgTag)?.groupValues?.get(1)?.toIntOrNull() ?: return@replace match.value
                if (imgWidth <= 0 || imgHeight <= 0) return@replace match.value
                val cappedWidth = minOf(
                    originalMaxWidth,
                    ((maxShotHeightDp.toFloat() * imgWidth) / imgHeight).roundToInt().coerceAtLeast(1),
                )
                if (cappedWidth >= originalMaxWidth) return@replace match.value
                changed = true
                "${match.groupValues[1]}$cappedWidth${match.groupValues[3]}$imgTag"
            }
            if (!changed) return html
            val headClose = updated.indexOf("</head>")
            if (headClose < 0) return updated
            val pinSizePx = (maxShotHeightDp * TV_PIN_SIZE_FRACTION).roundToInt().coerceIn(TV_MIN_PIN_PX, TV_MAX_PIN_PX)
            val pinFontPx = (pinSizePx * TV_PIN_FONT_FRACTION).roundToInt().coerceIn(TV_MIN_PIN_FONT_PX, TV_MAX_PIN_FONT_PX)
            val tvStyle = "<style>.shot .pin{width:${pinSizePx}px;height:${pinSizePx}px;font-size:${pinFontPx}px;border-width:1px;}" +
                "@media (pointer:coarse){.shot .pin{width:${pinSizePx}px;height:${pinSizePx}px;font-size:${pinFontPx}px;border-width:1px;}}</style>\n"
            return updated.substring(0, headClose) + tvStyle + updated.substring(headClose)
        }

        fun createIntent(context: Context, helpId: String, anchor: String?, locale: String, siteUrl: String): Intent =
            Intent(context, HelpActivity::class.java)
                .putExtra(EXTRA_HELP_ID, helpId)
                .putExtra(EXTRA_ANCHOR, anchor)
                .putExtra(EXTRA_LOCALE, locale)
                .putExtra(EXTRA_SITE_URL, siteUrl)
    }
}
