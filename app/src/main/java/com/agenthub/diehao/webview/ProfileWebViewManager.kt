```kotlin
package com.agenthub.diehao.webview

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.agenthub.diehao.model.AccountItem
import java.util.TimeZone

object ProfileWebViewManager {

    val isMultiProfileSupported: Boolean
        get() = WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)

    /**
     * Attaches an isolated WebView profile when Chromium 119+ MULTI_PROFILE is available.
     * Returns true when true container isolation is active.
     */
    fun applyIsolatedProfile(webView: WebView, account: AccountItem): Boolean {
        return if (isMultiProfileSupported) {
            runCatching {
                WebViewCompat.setProfile(webView, account.profileKey)
                val profile = ProfileStore.getInstance().getOrCreateProfile(account.profileKey)
                profile.cookieManager.setAcceptCookie(true)
                profile.cookieManager.setAcceptThirdPartyCookies(webView, true)
                true
            }.getOrDefault(false)
        } else {
            CookieManager.getInstance().apply {
                setAcceptCookie(true)
                setAcceptThirdPartyCookies(webView, true)
            }
            false
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun configureSettings(webView: WebView, desktopMode: Boolean) {
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            allowFileAccess = true
            allowContentAccess = true
            mediaPlaybackRequiresUserGesture = false
            cacheMode = WebSettings.LOAD_DEFAULT
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            useWideViewPort = desktopMode
            loadWithOverviewMode = desktopMode
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
            if (desktopMode) {
                userAgentString =
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
            }
        }
    }

    fun getCookieString(account: AccountItem, url: String): String {
        return runCatching {
            if (isMultiProfileSupported) {
                ProfileStore.getInstance()
                    .getProfile(account.profileKey)
                    ?.cookieManager
                    ?.getCookie(url)
                    .orEmpty()
            } else {
                CookieManager.getInstance().getCookie(url).orEmpty()
            }
        }.getOrDefault("")
    }

    fun setCookieString(account: AccountItem, url: String, rawCookies: String): Boolean {
        return runCatching {
            val manager = if (isMultiProfileSupported) {
                ProfileStore.getInstance()
                    .getOrCreateProfile(account.profileKey)
                    .cookieManager
            } else {
                CookieManager.getInstance()
            }
            rawCookies.split(";")
                .map { it.trim() }
                .filter { it.contains("=") }
                .forEach { manager.setCookie(url, it) }
            manager.flush()
            true
        }.getOrDefault(false)
    }

    fun deleteProfile(account: AccountItem) {
        if (isMultiProfileSupported) {
            runCatching {
                ProfileStore.getInstance().deleteProfile(account.profileKey)
            }
        }
    }

    /**
     * Generates a lightweight JS snippet that overrides Intl timezone & getTimezoneOffset()
     * so sites like Muse see the configured region timezone.
     */
    fun buildTimezoneOverrideScript(timezoneId: String): String? {
        if (timezoneId.isBlank()) return null
        val tz = TimeZone.getTimeZone(timezoneId)
        // JS getTimezoneOffset() returns minutes *west* of UTC (opposite sign of Java offset)
        val offsetMinutes = -(tz.getOffset(System.currentTimeMillis()) / 60000)
        val safeTz = timezoneId.replace("'", "")
        return """
            (function() {
              try {
                const targetTz = '$safeTz';
                const targetOffset = $offsetMinutes;
                const origResolved = Intl.DateTimeFormat.prototype.resolvedOptions;
                Intl.DateTimeFormat.prototype.resolvedOptions = function() {
                  const res = origResolved.apply(this, arguments);
                  return Object.assign({}, res, { timeZone: targetTz });
                };
                Date.prototype.getTimezoneOffset = function() {
                  return targetOffset;
                };
              } catch (e) {}
            })();
        """.trimIndent()
    }
}
```
