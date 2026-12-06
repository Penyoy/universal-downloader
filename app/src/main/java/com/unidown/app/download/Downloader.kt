package com.unidown.app.download

import android.content.Context
import android.os.Environment
import com.unidown.app.R
import com.unidown.app.util.Formats
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import com.yausername.youtubedl_android.mapper.VideoInfo
import java.io.File
import java.util.Locale

data class ProgressUpdate(
    val percent: Int,
    val speed: String?,
    val eta: String?,
    val total: String?,
    val message: String?
)

object Downloader {

    const val PROCESS_ID = "unidown_download"

    private val downloadRegex = Regex(
        """\[download]\s+([\d.]+)%(?:\s+of\s+~?\s*([\d.]+\s*[KMGTPE]?i?B))?(?:\s+at\s+([\d.]+\s*[KMGTPE]?i?B/s))?(?:\s+ETA\s+([\d:]+))?""",
        RegexOption.IGNORE_CASE
    )

    fun analyze(url: String): VideoInfo {
        val request = YoutubeDLRequest(url)
        request.addOption("--no-playlist")
        request.addOption("--no-warnings")
        request.addOption("--socket-timeout", 25)
        request.addOption("--retries", 2)
        return YoutubeDL.getInstance().getInfo(request)
    }

    fun pickTitle(info: VideoInfo): String {
        return info.title?.takeIf { it.isNotBlank() }
            ?: info.fulltitle?.takeIf { it.isNotBlank() }
            ?: "Media"
    }

    fun pickThumbnail(info: VideoInfo): String? {
        return info.thumbnail?.takeIf { it.isNotBlank() }
            ?: info.thumbnails?.lastOrNull { !it.url.isNullOrBlank() }?.url
    }

    fun buildRequest(request: DownloadRequest, outDir: File): YoutubeDLRequest {
        val ytRequest = YoutubeDLRequest(request.url)
        ytRequest.addOption("--no-playlist")
        ytRequest.addOption("--newline")
        ytRequest.addOption("--no-mtime")
        ytRequest.addOption("--no-warnings")
        ytRequest.addOption("--socket-timeout", 25)
        ytRequest.addOption("--retries", 3)
        ytRequest.addOption("--fragment-retries", 3)
        ytRequest.addOption("--concurrent-fragments", 3)
        ytRequest.addOption(
            "-o",
            File(outDir, "%(title).100s [%(id)s].%(ext)s").absolutePath
        )

        when (request.mode) {
            DownloadMode.VIDEO -> {
                ytRequest.addOption("-f", videoSelector(request.videoHeight))
                ytRequest.addOption("--merge-output-format", "mp4")
                ytRequest.addOption("--embed-metadata")
            }
            DownloadMode.AUDIO -> {
                val format = request.audioFormat.lowercase(Locale.US)
                    .takeIf { it == "mp3" || it == "m4a" } ?: "mp3"
                ytRequest.addOption("-f", "ba/b")
                ytRequest.addOption("-x")
                ytRequest.addOption("--audio-format", format)
                ytRequest.addOption("--audio-quality", "0")
                ytRequest.addOption("--embed-metadata")
            }
        }
        return ytRequest
    }

    private fun videoSelector(height: Int?): String {
        return if (height == null) {
            "bv*[ext=mp4]+ba[ext=m4a]/bv*[height<=1080]+ba/b[height<=1080]/b"
        } else {
            "bv*[ext=mp4][height<=$height]+ba[ext=m4a]" +
                "/bv*[height<=$height]+ba/b[height<=$height]/b[height<=$height]/b"
        }
    }

    fun tempDir(context: Context): File {
        val base = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            ?: context.filesDir
        return File(base, "unidown_tmp").apply { mkdirs() }
    }

    fun cleanOld(dir: File) {
        val cutoff = System.currentTimeMillis() - 24 * 60 * 60 * 1000L
        runCatching {
            dir.listFiles()?.forEach { file ->
                if (file.isFile && file.lastModified() < cutoff) file.delete()
            }
        }
    }

    fun findOutput(dir: File, startedAt: Long, mode: DownloadMode): File? {
        val audioExt = setOf("mp3", "m4a", "aac", "opus", "ogg", "wav")
        val videoExt = setOf("mp4", "webm", "mkv", "mov")
        val expected = if (mode == DownloadMode.AUDIO) audioExt else videoExt
        val ignored = setOf(
            "part", "ytdl", "temp", "json", "jpg", "jpeg", "png", "webp",
            "vtt", "srt", "ass", "description", "txt"
        )
        val files = dir.listFiles()?.filter {
            it.isFile && it.length() > 0L && it.lastModified() >= startedAt - 5000L
        }.orEmpty()
        val candidates = files.filter { it.extension.lowercase(Locale.US) in expected }
            .ifEmpty { files.filter { it.extension.lowercase(Locale.US) !in ignored } }
        return candidates.maxByOrNull { it.lastModified() }
    }

    fun parseProgress(line: String, reported: Float, etaSeconds: Long): ProgressUpdate {
        val match = downloadRegex.find(line)
        val percent = match?.groupValues?.get(1)?.toFloatOrNull()?.toInt()
            ?: reported.takeIf { it >= 0f }?.toInt()
            ?: 0
        val total = match?.groupValues?.get(2)?.takeIf { it.isNotBlank() }
        val speed = match?.groupValues?.get(3)?.takeIf { it.isNotBlank() }
        val etaFromLine = match?.groupValues?.get(4)?.takeIf { it.isNotBlank() }
        val eta = etaFromLine ?: if (etaSeconds > 0) Formats.duration(etaSeconds) else null
        val message = when {
            line.contains("[ExtractAudio]") -> "Mengonversi audio…"
            line.contains("[Merger]") -> "Menggabungkan video & audio…"
            line.contains("[FixupM3u8]") -> "Memperbaiki format…"
            line.contains("[Metadata]") -> "Menambahkan metadata…"
            else -> null
        }
        return ProgressUpdate(
            percent = percent.coerceIn(0, 100),
            speed = speed,
            eta = eta,
            total = total,
            message = message
        )
    }

    fun friendlyError(context: Context, throwable: Throwable): String {
        val raw = throwable.message.orEmpty()
        val lower = raw.lowercase(Locale.US)
        return when {
            lower.contains("sign in to confirm") || lower.contains("not a bot") ->
                context.getString(R.string.error_youtube_check)
            lower.contains("login") || lower.contains("cookies") ->
                context.getString(R.string.error_sign_in)
            lower.contains("unsupported url") ->
                context.getString(R.string.error_unsupported_url)
            lower.contains("video unavailable") || lower.contains("private") ||
                lower.contains("not available") || lower.contains("been removed") ->
                context.getString(R.string.error_unavailable)
            lower.contains("http error 403") || lower.contains("403: forbidden") ||
                lower.contains("forbidden") ->
                context.getString(R.string.error_forbidden)
            lower.contains("enospc") || lower.contains("no space left") ||
                lower.contains("storage") ->
                context.getString(R.string.error_storage)
            lower.contains("timed out") || lower.contains("timeout") ->
                context.getString(R.string.error_timeout)
            lower.contains("failed to initialize") || lower.contains("unable to initialize") ->
                context.getString(R.string.error_engine)
            lower.contains("no such file") || lower.contains("file not found") ->
                context.getString(R.string.error_no_file)
            lower.isBlank() -> context.getString(R.string.error_generic)
            else -> context.getString(R.string.error_generic) + " " +
                context.getString(R.string.error_update_hint)
        }
    }
}
