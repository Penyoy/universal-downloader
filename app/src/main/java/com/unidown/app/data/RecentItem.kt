package com.unidown.app.data

data class RecentItem(
    val id: Long = 0L,
    val title: String,
    val uri: String,
    val displayPath: String,
    val mime: String,
    val platform: String,
    val mode: String,
    val sizeBytes: Long,
    val durationSec: Int,
    val thumbnailUrl: String?,
    val createdAt: Long
) {
    val isAudio: Boolean get() = mode == MODE_AUDIO

    companion object {
        const val MODE_VIDEO = "video"
        const val MODE_AUDIO = "audio"
    }
}
