package com.unidown.app.download

enum class DownloadMode {
    VIDEO,
    AUDIO
}

data class DownloadRequest(
    val url: String,
    val mode: DownloadMode,
    val videoHeight: Int?,
    val audioFormat: String
) {
    val qualityLabel: String
        get() = when (mode) {
            DownloadMode.VIDEO -> videoHeight?.let { "${it}p" } ?: "Terbaik"
            DownloadMode.AUDIO -> audioFormat.uppercase()
        }
}

enum class DownloadStage {
    IDLE,
    PREPARING,
    ANALYZING,
    DOWNLOADING,
    PROCESSING,
    COMPLETED,
    FAILED,
    CANCELED;

    val isActive: Boolean
        get() = this == PREPARING || this == ANALYZING ||
            this == DOWNLOADING || this == PROCESSING
}

data class DownloadState(
    val stage: DownloadStage = DownloadStage.IDLE,
    val request: DownloadRequest? = null,
    val url: String = "",
    val title: String = "",
    val thumbnailUrl: String? = null,
    val platform: String = "",
    val durationSec: Int = 0,
    val progress: Int = 0,
    val speed: String = "",
    val eta: String = "",
    val message: String = "",
    val error: String? = null,
    val recentId: Long = -1L,
    val savedUri: String? = null,
    val savedMime: String? = null,
    val savedPath: String? = null
) {
    val isActive: Boolean get() = stage.isActive
}

object DownloadBus {
    private val _state = kotlinx.coroutines.flow.MutableStateFlow(DownloadState())
    val state: kotlinx.coroutines.flow.StateFlow<DownloadState> = _state

    fun update(block: (DownloadState) -> DownloadState) {
        _state.value = block(_state.value)
    }

    fun reset() {
        _state.value = DownloadState()
    }
}
