package dev.letsmoe.drift.importing.platform

import android.webkit.CookieManager
import android.webkit.WebStorage
import dev.letsmoe.drift.importing.YouTubeBrowserSession
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

private const val MUSIC_ORIGIN = "https://music.youtube.com"

/** The cookies of the sign-in [android.webkit.WebView], read through the process-wide [CookieManager]. */
class WebViewYouTubeSession : YouTubeBrowserSession {
    override fun cookieHeader(): String = CookieManager.getInstance().getCookie(MUSIC_ORIGIN).orEmpty()

    override suspend fun clear() {
        suspendCancellableCoroutine { continuation ->
            CookieManager.getInstance().removeAllCookies { continuation.resume(Unit) }
        }
        CookieManager.getInstance().flush()
        WebStorage.getInstance().deleteAllData()
    }
}
