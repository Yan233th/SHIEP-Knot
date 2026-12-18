package io.github.yan233th.shiepknot.campus

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.os.Bundle
import android.view.MenuItem
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.LinearLayout
import android.widget.Toast
import android.widget.Toolbar
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import io.github.yan233th.shiepknot.R
import io.github.yan233th.shiepknot.config.AppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URI
import java.security.MessageDigest
import kotlin.math.roundToInt

internal class CampusWebActivity : ComponentActivity() {
    private var page: WebView? = null
    private var allowInitialSignIn = true
    private var signIn: Job? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        allowInitialSignIn = savedInstanceState?.getBoolean(STATE_INITIAL_SIGN_IN, true) ?: true
        val site = CampusWebSite.entries.firstOrNull { it.name == intent.getStringExtra(EXTRA_SITE) }
        val profile = intent.getStringExtra(EXTRA_PROFILE)
        val port = intent.getIntExtra(EXTRA_PROXY_PORT, -1)
        if (site == null || profile == null || port !in 0..65535) {
            finish()
            return
        }
        val payment = site == CampusWebSite.EPAY
        if (WebView.getCurrentWebViewPackage() == null ||
            !WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE) ||
            !WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) {
            if (payment) {
                // A browser fallback could display a different account's payment code.
                Toast.makeText(this, R.string.payment_webview_required, Toast.LENGTH_SHORT).show()
            } else {
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(site.entry)))
                } catch (_: ActivityNotFoundException) {
                    Toast.makeText(this, R.string.shortcut_open_failed, Toast.LENGTH_SHORT).show()
                }
            }
            finish()
            return
        }

        if (payment) setRecentsScreenshotEnabled(false)
        val web = WebView(this)
        page = web
        WebViewCompat.setProfile(web, profile)
        val webProfile = WebViewCompat.getProfile(web)
        val cookies = webProfile.cookieManager
        val proxy = if (port == 0) Proxy.NO_PROXY else Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", port))
        val workerSettings = webProfile.serviceWorkerController.serviceWorkerWebSettings
        workerSettings.blockNetworkLoads = true
        workerSettings.allowFileAccess = false
        workerSettings.allowContentAccess = false
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            if (payment) cacheMode = WebSettings.LOAD_NO_CACHE
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            setSupportMultipleWindows(false)
            useWideViewPort = true
            loadWithOverviewMode = true
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
        }
        val toolbar = Toolbar(this).apply {
            setNavigationIcon(R.drawable.ic_close)
            setNavigationContentDescription(R.string.detail_close)
            setNavigationOnClickListener { finish() }
        }
        var signOut = AcademicSignOut.IDLE
        fun addAction(@StringRes title: Int, @DrawableRes icon: Int, navigate: () -> Unit) {
            toolbar.menu.add(title).apply {
                setIcon(icon)
                setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
                setOnMenuItemClickListener {
                    signIn?.cancel()
                    signOut = AcademicSignOut.IDLE
                    navigate()
                    true
                }
            }
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(toolbar, LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            addView(web, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        }
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or
                WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime())
            root.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        web.webViewClient = object : WebViewClient() {
            private var pageFailed = false
            private var paymentLoginSelected = false

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val address = request.url.address()
                if (request.isForMainFrame) signIn?.cancel()
                if (site == CampusWebSite.ACADEMIC && request.isForMainFrame) {
                    signOut = signOut.next(address, request.method, request.isRedirect, request.hasGesture())
                    if (signOut == AcademicSignOut.COMPLETE) {
                        finish()
                        return true
                    }
                }
                if (address == null) return true
                // WebView only intercepts the first URL in a redirect chain.
                if (request.isRedirect && site.needsFullDocument(address, request.isForMainFrame, request.method)) {
                    view.loadUrl(address.toASCIIString())
                    return true
                }
                if (allowInitialSignIn && request.isForMainFrame && request.method == "GET" && site.isIdsLogin(address)) {
                    signInBeforeNavigation(view, site, address, cookies, proxy)
                    return true
                }
                val upgraded = site.upgradeCallback(address)
                if (upgraded != null && request.isForMainFrame && request.method == "GET") {
                    view.loadUrl(upgraded)
                    return true
                }
                return !site.allows(address)
            }

            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                val address = request.url.address() ?: return blocked()
                if (!site.allows(address)) return blocked()
                if (!site.needsFullDocument(address, request.isForMainFrame, request.method)) return null
                return academicHomeDocument(cookies, proxy, request.requestHeaders["User-Agent"])
            }

            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                pageFailed = false
                val address = Uri.parse(url).address()
                if (address == null || !site.allows(address)) {
                    view.stopLoading()
                    finish()
                    return
                }
                if (site == CampusWebSite.ACADEMIC) {
                    // WebView's initial scale is a percentage in device pixels.
                    val scale = resources.displayMetrics.density * ACADEMIC_DP_PER_CSS_PX
                    view.setInitialScale(if (address == academicHome) (scale * 100).roundToInt() else 0)
                }
                toolbar.title = "${address.scheme}://${address.host}"
            }

            override fun onPageCommitVisible(view: WebView, url: String) {
                // The previous /plat/pay document can redirect again and cancel IDS until the chooser commits.
                if (!payment || !allowInitialSignIn || paymentLoginSelected) return
                if (pageFailed || isFinishing || isDestroyed || view.url != url) return
                if (Uri.parse(url).address() != epayLoginChoice) return
                paymentLoginSelected = true
                view.loadUrl(EPAY_CAS_LOGIN)
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) pageFailed = true
            }

            override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
                if (request.isForMainFrame) pageFailed = true
            }

            override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
                pageFailed = true
                handler.cancel()
            }

            override fun onPageFinished(view: WebView, url: String) {
                if (pageFailed || view.url != url || isFinishing || isDestroyed) return
                val address = Uri.parse(url).address() ?: return
                // The service now owns subsequent navigation, including sign-out.
                if (site.endsInitialSignIn(address)) allowInitialSignIn = false
            }
        }
        setContentView(root)
        onBackPressedDispatcher.addCallback(this) {
            if (!payment && web.canGoBack()) web.goBack() else finish()
        }
        val rules = ProxyConfig.Builder().apply {
            if (port == 0) addDirect() else addProxyRule("socks5://127.0.0.1:$port")
        }.build()
        ProxyController.getInstance().setProxyOverride(rules, mainExecutor) {
            if (isFinishing || isDestroyed) return@setProxyOverride
            addAction(R.string.web_home, R.drawable.ic_home) { web.loadUrl(site.home) }
            addAction(R.string.web_refresh, R.drawable.ic_refresh) {
                if (web.url == null) web.loadUrl(site.entry) else web.reload()
            }
            web.loadUrl(site.entry)
        }
    }

    private fun signInBeforeNavigation(
        view: WebView, site: CampusWebSite, login: URI, cookies: CookieManager, proxy: Proxy,
    ) {
        allowInitialSignIn = false
        signIn = lifecycleScope.launch {
            val callback = withContext(Dispatchers.IO) {
                try {
                    val config = AppSettings(this@CampusWebActivity).load()
                    if (profileFor(config.username) != intent.getStringExtra(EXTRA_PROFILE)) null
                    else signInCampusWeb(login, site, config, cookies, proxy)
                } catch (_: java.io.IOException) { null }
                catch (_: IllegalArgumentException) { null }
            }
            if (!isFinishing && !isDestroyed) {
                view.loadUrl((callback ?: login).toASCIIString())
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_INITIAL_SIGN_IN, allowInitialSignIn)
    }

    override fun onDestroy() {
        page?.let { web ->
            (web.parent as? LinearLayout)?.removeView(web)
            web.stopLoading()
            web.destroy()
        }
        page = null
        super.onDestroy()
    }

    private fun Uri.address(): URI? = runCatching { URI(toString()) }.getOrNull()

    private fun blocked() = WebResourceResponse("text/plain", "UTF-8", 403, "Forbidden",
        emptyMap(), ByteArrayInputStream(byteArrayOf()))

    companion object {
        private const val ACADEMIC_DP_PER_CSS_PX = 0.75f
        private const val STATE_INITIAL_SIGN_IN = "initialSignIn"
        private const val EXTRA_SITE = "site"
        private const val EXTRA_PROXY_PORT = "proxyPort"
        private const val EXTRA_PROFILE = "profile"

        fun intent(context: Context, site: CampusWebSite, proxy: Proxy, account: String): Intent {
            val address = proxy.address() as? InetSocketAddress
            val port = if (proxy.type() == Proxy.Type.DIRECT) 0 else
                address?.takeIf { proxy.type() == Proxy.Type.SOCKS && it.address?.isLoopbackAddress == true }?.port ?: -1
            return Intent(context, CampusWebActivity::class.java)
                .apply { if (site == CampusWebSite.EPAY) addFlags(Intent.FLAG_ACTIVITY_NO_HISTORY) }
                .putExtra(EXTRA_SITE, site.name)
                .putExtra(EXTRA_PROXY_PORT, port)
                .putExtra(EXTRA_PROFILE, profileFor(account))
        }

        private fun profileFor(account: String): String {
            val hash = MessageDigest.getInstance("SHA-256").digest(account.toByteArray())
            return "campus-${java.util.HexFormat.of().formatHex(hash)}"
        }
    }
}
