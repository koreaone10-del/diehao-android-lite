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
        "America/Los_Angeles" to "USA West",
        "America/New_York" to "USA East",
        "Europe/London" to "UK",
        "Europe/Paris" to "EU",
        "Africa/Algiers" to "Algeria",
        "Asia/Singapore" to "Singapore",
        "Asia/Tokyo" to "Tokyo",
        "" to "System"
    )
}
