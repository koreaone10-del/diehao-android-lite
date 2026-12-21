```kotlin
package com.agenthub.diehao.model

import java.util.UUID

enum class PlatformType(val label: String, val defaultUrl: String, val badgeColorHex: Long) {
    MUSE("Muse", "https://muse.ai", 0xFF2563EB),
    HARK("Hark", "https://hark.com", 0xFF7C3AED),
    CUE("Cue", "https://cue.im", 0xFF0D9488),
    CHATGPT("ChatGPT", "https://chatgpt.com", 0xFF10A37F),
    CLAUDE("Claude", "https://claude.ai", 0xFFD97706),
    GEMINI("Gemini", "https://gemini.google.com", 0xFF4285F4),
    CUSTOM("Custom", "https://", 0xFF475569)
}

data class AccountItem(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val platform: PlatformType = PlatformType.MUSE,
    val url: String = platform.defaultUrl,
    val timezoneOverride: String = "America/Los_Angeles",
    val proxyLabel: String = "Direct connection",
    val note: String = "",
    val isPinned: Boolean = false,
    val desktopMode: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
) {
    val profileKey: String
        get() = "acc_${id.replace("-", "").take(16)}"
}

object TimezonePresets {
    val options = listOf(
        "America/Los_Angeles" to "UTC-8/-7",
        "America/New_York" to "UTC-5/-4",
        "Europe/London" to "UTC+0/+1",
        "Europe/Paris" to "UTC+1/+2",
        "Africa/Algiers" to "UTC+1",
        "Asia/Singapore" to "UTC+8",
        "Asia/Tokyo" to "UTC+9",
        "Australia/Sydney" to "UTC+10/+11",
        "" to "System"
    )
}
```
