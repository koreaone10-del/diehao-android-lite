package com.agenthub.diehao.webview

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.agenthub.diehao.model.AccountItem
import org.json.JSONArray
import java.util.TimeZone

object ProfileWebViewManager {

    val isMultiProfileSupported: Boolean
        get() = WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)

    val isDocumentStartScriptSupported: Boolean
        get() = WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)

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

    /**
     * Registers timezone override at document start so sites see the target timezone
     * BEFORE their bootstrap JS executes.
     */
    fun attachTimezoneOverride(webView: WebView, timezoneId: String) {
        val script = buildTimezoneOverrideScript(timezoneId) ?: return
        if (isDocumentStartScriptSupported) {
            runCatching {
                WebViewCompat.addDocumentStartJavaScript(webView, script, setOf("*"))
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

    /**
     * Parses cookies from:
     *  - Raw HTTP Cookie header: "a=1; b=2"
     *  - EditThisCookie JSON array: [{"name":"a","value":"1","domain":".muse.ai"}]
     *  - Netscape cookies.txt tab-separated lines
     */
    fun setCookiesFlexible(account: AccountItem, url: String, rawInput: String): Int {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return 0

        val manager = runCatching {
            if (isMultiProfileSupported) {
                ProfileStore.getInstance().getOrCreateProfile(account.profileKey).cookieManager
            } else {
                CookieManager.getInstance()
            }
        }.getOrNull() ?: return 0

        var count = 0
        when {
            trimmed.startsWith("[") -> {
                runCatching {
                    val arr = JSONArray(trimmed)
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        val name = o.optString("name")
                        val value = o.optString("value")
                        val domain = o.optString("domain")
                        val path = o.optString("path", "/")
                        if (name.isNotBlank()) {
                            val cookieStr = buildString {
                                append("$name=$value; Path=$path")
                                if (domain.isNotBlank()) append("; Domain=$domain")
                                if (o.optBoolean("secure", false)) append("; Secure")
                            }
                            manager.setCookie(url, cookieStr)
                            count++
                        }
                    }
                }
            }
            trimmed.contains("	") -> {
                trimmed.lines()
                    .map { it.trim() }
                    .filter { it.isNotBlank() && !it.startsWith("#") }
                    .forEach { line ->
                        val parts = line.split("	")
                        if (parts.size >= 7) {
                            val domain = parts[0]
                            val path = parts[2]
                            val secure = parts[3].equals("TRUE", ignoreCase = true)
                            val name = parts[5]
                            val value = parts[6]
                            val cookieStr = buildString {
                                append("$name=$value; Path=$path; Domain=$domain")
                                if (secure) append("; Secure")
                            }
                            manager.setCookie(url, cookieStr)
                            count++
                        }
                    }
            }
            else -> {
                val clean = trimmed.removePrefix("Cookie:").removePrefix("cookie:").trim()
                clean.split(";")
                    .map { it.trim() }
                    .filter { it.contains("=") }
                    .forEach { pair ->
                        manager.setCookie(url, pair)
                        count++
                    }
            }
        }
        manager.flush()
        return count
    }

    fun clearProfileCookies(account: AccountItem) {
        runCatching {
            val manager = if (isMultiProfileSupported) {
                ProfileStore.getInstance().getProfile(account.profileKey)?.cookieManager
            } else {
                CookieManager.getInstance()
            }
            manager?.removeAllCookies(null)
            manager?.flush()
        }
    }

    fun deleteProfile(account: AccountItem) {
        if (isMultiProfileSupported) {
            runCatching {
                ProfileStore.getInstance().deleteProfile(account.profileKey)
            }
        }
    }

    fun buildTimezoneOverrideScript(timezoneId: String): String? {
        if (timezoneId.isBlank()) return null
        val tz = TimeZone.getTimeZone(timezoneId)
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
