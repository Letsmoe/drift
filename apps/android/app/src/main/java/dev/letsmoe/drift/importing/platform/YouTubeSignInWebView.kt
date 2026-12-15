package dev.letsmoe.drift.importing.platform

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView

// Signing in on YouTube Music's own page sets the cookies the core needs; the redirect lands there.
private const val SIGN_IN_URL = "https://accounts.google.com/ServiceLogin?service=youtube&continue=https%3A%2F%2Fmusic.youtube.com%2F"

// Google refuses logins from WebViews, which it spots by "; wv" and "Version/x.y" in the user agent.
private val WebViewUserAgentMarkers = listOf(Regex("; wv"), Regex(" Version/\\d+\\.\\d+"))

/** Google's login page followed by YouTube Music; [onPageChanged] fires whenever the page or its cookies may have changed. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YouTubeSignInWebView(onPageChanged: () -> Unit, modifier: Modifier = Modifier) {
    val latestOnPageChanged by rememberUpdatedState(onPageChanged)
    AndroidView(
        modifier = modifier,
        factory = { context ->
            WebView(context).apply {
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.userAgentString = browserLikeUserAgent(settings.userAgentString)
                CookieManager.getInstance().setAcceptCookie(true)
                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                webViewClient = PageChangeClient { latestOnPageChanged() }
                loadUrl(SIGN_IN_URL)
            }
        },
        onRelease = { webView ->
            CookieManager.getInstance().flush()
            webView.destroy()
        },
    )
}

private fun browserLikeUserAgent(webViewUserAgent: String): String {
    var userAgent = webViewUserAgent
    for (marker in WebViewUserAgentMarkers) {
        userAgent = userAgent.replace(marker, "")
    }
    return userAgent
}

private class PageChangeClient(private val onPageChanged: () -> Unit) : WebViewClient() {
    override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
        onPageChanged()
    }

    override fun onPageFinished(view: WebView, url: String?) {
        onPageChanged()
    }

    override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
        onPageChanged()
    }
}
