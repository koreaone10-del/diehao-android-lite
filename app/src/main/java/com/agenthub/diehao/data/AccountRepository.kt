```kotlin
package com.agenthub.diehao.data

import android.content.Context
import com.agenthub.diehao.model.AccountItem
import com.agenthub.diehao.model.PlatformType
import org.json.JSONArray
import org.json.JSONObject

class AccountRepository(context: Context) {
    private val prefs = context.getSharedPreferences("diehao_accounts_prefs", Context.MODE_PRIVATE)

    fun loadAccounts(): List<AccountItem> {
        val raw = prefs.getString(KEY_ACCOUNTS, null)
        if (raw.isNullOrBlank()) {
            val defaults = listOf(
                AccountItem(
                    name = "muse-01",
                    platform = PlatformType.MUSE,
                    url = "https://muse.ai",
                    timezoneOverride = "America/Los_Angeles",
                    isPinned = true,
                    note = "Default isolated Muse account"
                ),
                AccountItem(
                    name = "muse-02",
                    platform = PlatformType.MUSE,
                    url = "https://muse.ai",
                    timezoneOverride = "Asia/Singapore",
                    note = "Secondary isolated profile"
                )
            )
            saveAccounts(defaults)
            return defaults
        }
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val platformName = obj.optString("platform", PlatformType.MUSE.name)
                    val platform = PlatformType.entries.firstOrNull { it.name == platformName }
                        ?: PlatformType.CUSTOM
                    add(
                        AccountItem(
                            id = obj.optString("id"),
                            name = obj.optString("name", "Account ${i + 1}"),
                            platform = platform,
                            url = obj.optString("url", platform.defaultUrl),
                            timezoneOverride = obj.optString("timezoneOverride", ""),
                            proxyLabel = obj.optString("proxyLabel", "Direct connection"),
                            note = obj.optString("note", ""),
                            isPinned = obj.optBoolean("isPinned", false),
                            desktopMode = obj.optBoolean("desktopMode", false),
                            createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                        )
                    )
                }
            }
        }.getOrElse { emptyList() }
    }

    fun saveAccounts(accounts: List<AccountItem>) {
        val arr = JSONArray()
        accounts.forEach { acc ->
            val obj = JSONObject().apply {
                put("id", acc.id)
                put("name", acc.name)
                put("platform", acc.platform.name)
                put("url", acc.url)
                put("timezoneOverride", acc.timezoneOverride)
                put("proxyLabel", acc.proxyLabel)
                put("note", acc.note)
                put("isPinned", acc.isPinned)
                put("desktopMode", acc.desktopMode)
                put("createdAt", acc.createdAt)
            }
            arr.put(obj)
        }
        prefs.edit().putString(KEY_ACCOUNTS, arr.toString()).apply()
    }

    fun exportJson(accounts: List<AccountItem>): String {
        val arr = JSONArray()
        accounts.forEach { acc ->
            arr.put(
                JSONObject().apply {
                    put("id", acc.id)
                    put("name", acc.name)
                    put("platform", acc.platform.name)
                    put("url", acc.url)
                    put("timezoneOverride", acc.timezoneOverride)
                    put("proxyLabel", acc.proxyLabel)
                    put("note", acc.note)
                    put("isPinned", acc.isPinned)
                    put("desktopMode", acc.desktopMode)
                }
            )
        }
        return arr.toString(2)
    }

    fun loadLastSelectedId(): String? = prefs.getString(KEY_LAST_SELECTED, null)

    fun saveLastSelectedId(id: String) {
        prefs.edit().putString(KEY_LAST_SELECTED, id).apply()
    }

    companion object {
        private const val KEY_ACCOUNTS = "accounts_json_v1"
        private const val KEY_LAST_SELECTED = "last_selected_id"
    }
}
```
