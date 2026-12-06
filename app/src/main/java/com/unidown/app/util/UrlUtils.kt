package com.unidown.app.util

import android.net.Uri

object UrlUtils {

    private val urlRegex = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE)

    private val supportedHosts = setOf(
        "youtube.com", "m.youtube.com", "music.youtube.com", "youtube-nocookie.com",
        "youtu.be", "tiktok.com", "vt.tiktok.com", "vm.tiktok.com",
        "instagram.com", "instagr.am"
    )

    fun extractUrl(text: String?): String? {
        if (text.isNullOrBlank()) return null
        val match = urlRegex.find(text)?.value ?: return null
        return clean(match)
    }

    fun extractSupportedUrl(text: String?): String? {
        if (text.isNullOrBlank()) return null
        val urls = urlRegex.findAll(text).map { clean(it.value) }.toList()
        return urls.firstOrNull { isSupported(it) } ?: urls.firstOrNull()
    }

    private fun clean(value: String): String {
        return value.trim().trimEnd('.', ',', ';', ')', ']', '}', '>', '"', '\'')
    }

    fun isSupported(url: String): Boolean {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase() ?: return false
        if (scheme != "http" && scheme != "https") return false
        val host = uri.host?.lowercase() ?: return false
        if (host in supportedHosts) return true
        return supportedHosts.any { host.endsWith(".$it") }
    }

    fun platformKey(url: String): String {
        val host = runCatching { Uri.parse(url).host?.lowercase() }.getOrNull().orEmpty()
        return when {
            host.contains("youtube") || host == "youtu.be" -> "youtube"
            host.contains("tiktok") -> "tiktok"
            host.contains("instagram") || host == "instagr.am" -> "instagram"
            else -> "other"
        }
    }

    fun platformLabel(url: String): String = when (platformKey(url)) {
        "youtube" -> "YouTube"
        "tiktok" -> "TikTok"
        "instagram" -> "Instagram"
        else -> "Media"
    }
}
