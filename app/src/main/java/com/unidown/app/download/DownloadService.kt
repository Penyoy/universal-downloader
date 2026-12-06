package com.unidown.app.download

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.unidown.app.MainActivity
import com.unidown.app.R
import com.unidown.app.data.RecentItem
import com.unidown.app.data.RecentRepository
import com.unidown.app.util.NetworkUtils
import com.unidown.app.util.UrlUtils
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.IOException
import java.util.Locale

class DownloadService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    @Volatile
    private var cancelRequested = false

    private var lastUiAt = 0L
    private var lastNotificationAt = 0L
    private var notificationTitle = ""

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL -> cancelDownload()
            ACTION_START -> {
                if (job?.isActive == true || DownloadBus.state.value.isActive) {
                    return START_NOT_STICKY
                }
                val request = parseRequest(intent)
                if (request == null) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                if (!NetworkUtils.isOnline(this)) {
                    DownloadBus.update {
                        DownloadState(
                            stage = DownloadStage.FAILED,
                            request = request,
                            url = request.url,
                            title = getString(R.string.status_failed),
                            error = getString(R.string.offline),
                            message = getString(R.string.offline)
                        )
                    }
                    stopSelf()
                    return START_NOT_STICKY
                }
                cancelRequested = false
                notificationTitle = ""
                DownloadBus.update {
                    DownloadState(
                        stage = DownloadStage.PREPARING,
                        request = request,
                        url = request.url,
                        platform = UrlUtils.platformLabel(request.url),
                        title = getString(R.string.status_preparing),
                        message = getString(R.string.status_preparing)
                    )
                }
                val notification = buildProgressNotification(
                    getString(R.string.notification_preparing),
                    request.url,
                    0,
                    true
                )
                val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                } else {
                    0
                }
                try {
                    ServiceCompat.startForeground(
                        this,
                        NOTIFICATION_ID,
                        notification,
                        serviceType
                    )
                } catch (t: Throwable) {
                    Log.e(TAG, "startForeground failed", t)
                    DownloadBus.update {
                        it.copy(
                            stage = DownloadStage.FAILED,
                            error = Downloader.friendlyError(this, t),
                            message = Downloader.friendlyError(this, t)
                        )
                    }
                    stopSelf()
                    return START_NOT_STICKY
                }
                job = scope.launch { runDownload(request) }
            }
        }
        return START_NOT_STICKY
    }

    private suspend fun runDownload(request: DownloadRequest) {
        try {
            Engine.ensure(this).getOrElse { throw it }

            if (cancelRequested) return
            DownloadBus.update {
                it.copy(
                    stage = DownloadStage.ANALYZING,
                    title = getString(R.string.status_analyzing),
                    message = getString(R.string.status_analyzing),
                    progress = 0,
                    error = null
                )
            }
            pushProgressNotification(
                getString(R.string.notification_preparing),
                request.url,
                0,
                true
            )

            val info = Downloader.analyze(request.url)
            if (cancelRequested) return

            val title = Downloader.pickTitle(info)
            val thumbnail = Downloader.pickThumbnail(info)
            val platform = UrlUtils.platformLabel(request.url)
            val duration = info.duration
            notificationTitle = title

            DownloadBus.update {
                it.copy(
                    stage = DownloadStage.DOWNLOADING,
                    title = title,
                    thumbnailUrl = thumbnail,
                    platform = platform,
                    durationSec = duration,
                    message = getString(R.string.status_downloading),
                    progress = 0,
                    error = null
                )
            }

            val outDir = Downloader.tempDir(this)
            Downloader.cleanOld(outDir)
            val startedAt = System.currentTimeMillis()
            val ytRequest = Downloader.buildRequest(request, outDir)
            YoutubeDL.getInstance().execute(ytRequest, Downloader.PROCESS_ID) { progress, eta, line ->
                if (!cancelRequested) {
                    onProgress(progress, eta, line)
                }
            }
            if (cancelRequested) return

            DownloadBus.update {
                it.copy(
                    stage = DownloadStage.PROCESSING,
                    progress = 100,
                    speed = "",
                    eta = "",
                    message = getString(R.string.status_saving)
                )
            }
            pushProgressNotification(
                getString(R.string.notification_downloading),
                getString(R.string.status_saving),
                100,
                true
            )

            val file = Downloader.findOutput(outDir, startedAt, request.mode)
                ?: throw IOException(getString(R.string.error_no_file))
            val exported = Exporter.export(this, file)
            val item = RecentItem(
                title = title.ifBlank { file.nameWithoutExtension },
                uri = exported.uri,
                displayPath = exported.displayPath,
                mime = exported.mime,
                platform = platform,
                mode = if (request.mode == DownloadMode.AUDIO) {
                    RecentItem.MODE_AUDIO
                } else {
                    RecentItem.MODE_VIDEO
                },
                sizeBytes = exported.sizeBytes,
                durationSec = duration,
                thumbnailUrl = thumbnail,
                createdAt = System.currentTimeMillis()
            )
            val recentId = RecentRepository(this).insert(item)

            DownloadBus.update {
                it.copy(
                    stage = DownloadStage.COMPLETED,
                    progress = 100,
                    speed = "",
                    eta = "",
                    error = null,
                    recentId = recentId,
                    savedUri = exported.uri,
                    savedMime = exported.mime,
                    savedPath = exported.displayPath,
                    message = getString(R.string.saved_to, exported.displayPath)
                )
            }
            notifyCompleted(title)
        } catch (t: Throwable) {
            if (cancelRequested || t is CancellationException || t is YoutubeDL.CanceledException) {
                if (DownloadBus.state.value.stage != DownloadStage.CANCELED) {
                    DownloadBus.update {
                        it.copy(
                            stage = DownloadStage.CANCELED,
                            message = getString(R.string.status_canceled),
                            speed = "",
                            eta = ""
                        )
                    }
                }
            } else {
                Log.e(TAG, "Download failed", t)
                val friendly = Downloader.friendlyError(this, t)
                DownloadBus.update {
                    it.copy(
                        stage = DownloadStage.FAILED,
                        error = friendly,
                        message = friendly,
                        speed = "",
                        eta = ""
                    )
                }
            }
        } finally {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun onProgress(reported: Float, etaSeconds: Long, line: String) {
        val now = SystemClock.elapsedRealtime()
        val update = Downloader.parseProgress(line, reported, etaSeconds)
        val current = DownloadBus.state.value
        val processingLine = update.message != null &&
            (line.contains("[Merger]") || line.contains("[ExtractAudio]") ||
                line.contains("[FixupM3u8]"))
        val stage = if (current.stage == DownloadStage.PROCESSING || processingLine) {
            DownloadStage.PROCESSING
        } else {
            DownloadStage.DOWNLOADING
        }

        if (now - lastUiAt >= 300L || processingLine || update.percent >= 100) {
            lastUiAt = now
            DownloadBus.update { state ->
                state.copy(
                    stage = stage,
                    progress = update.percent,
                    speed = if (stage == DownloadStage.PROCESSING) "" else update.speed ?: state.speed,
                    eta = if (stage == DownloadStage.PROCESSING) "" else update.eta ?: state.eta,
                    message = when {
                        update.message != null -> update.message
                        stage == DownloadStage.PROCESSING -> getString(R.string.status_processing)
                        else -> getString(R.string.status_downloading)
                    }
                )
            }
        }

        if (now - lastNotificationAt >= 1000L || update.percent >= 100) {
            lastNotificationAt = now
            val text = buildString {
                append(update.percent)
                append("%")
                update.speed?.let { append(" • ").append(it) }
            }
            pushProgressNotification(
                getString(R.string.notification_downloading),
                text,
                update.percent,
                false
            )
        }
    }

    private fun cancelDownload() {
        cancelRequested = true
        runCatching { YoutubeDL.getInstance().destroyProcessById(Downloader.PROCESS_ID) }
        DownloadBus.update {
            if (!it.isActive && it.stage != DownloadStage.PREPARING) {
                it
            } else {
                it.copy(
                    stage = DownloadStage.CANCELED,
                    message = getString(R.string.status_canceled),
                    speed = "",
                    eta = ""
                )
            }
        }
        job?.cancel()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun notifyCompleted(title: String) {
        if (!canNotify()) return
        val contentIntent = PendingIntent.getActivity(
            this,
            REQUEST_CONTENT,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.notification_completed))
            .setContentText(getString(R.string.notification_completed_text, title))
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText(getString(R.string.notification_completed_text, title))
            )
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(contentIntent)
            .build()
        runCatching {
            NotificationManagerCompat.from(this).notify(COMPLETION_ID, notification)
        }
    }

    private fun pushProgressNotification(
        title: String,
        text: String,
        progress: Int,
        indeterminate: Boolean
    ) {
        if (!canNotify()) return
        runCatching {
            NotificationManagerCompat.from(this).notify(
                NOTIFICATION_ID,
                buildProgressNotification(title, text, progress, indeterminate)
            )
        }
    }

    private fun buildProgressNotification(
        title: String,
        text: String,
        progress: Int,
        indeterminate: Boolean
    ): Notification {
        val contentIntent = PendingIntent.getActivity(
            this,
            REQUEST_CONTENT,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val cancelIntent = PendingIntent.getService(
            this,
            REQUEST_CANCEL,
            Intent(this, DownloadService::class.java).setAction(ACTION_CANCEL),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setProgress(100, progress, indeterminate)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(contentIntent)
            .addAction(0, getString(R.string.notification_cancel), cancelIntent)
            .build()
    }

    private fun canNotify(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    override fun onDestroy() {
        if (DownloadBus.state.value.isActive) {
            runCatching { YoutubeDL.getInstance().destroyProcessById(Downloader.PROCESS_ID) }
            DownloadBus.update {
                if (it.isActive) {
                    it.copy(
                        stage = DownloadStage.CANCELED,
                        message = getString(R.string.status_canceled),
                        speed = "",
                        eta = ""
                    )
                } else {
                    it
                }
            }
        }
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "DownloadService"
        private const val CHANNEL_ID = "unidown_downloads"
        private const val NOTIFICATION_ID = 4001
        private const val COMPLETION_ID = 4002
        private const val REQUEST_CONTENT = 41
        private const val REQUEST_CANCEL = 42
        private const val ACTION_START = "com.unidown.app.START_DOWNLOAD"
        private const val ACTION_CANCEL = "com.unidown.app.CANCEL_DOWNLOAD"
        private const val EXTRA_URL = "url"
        private const val EXTRA_MODE = "mode"
        private const val EXTRA_HEIGHT = "height"
        private const val EXTRA_AUDIO = "audio"

        fun start(context: Context, request: DownloadRequest) {
            val intent = Intent(context, DownloadService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_URL, request.url)
                putExtra(EXTRA_MODE, request.mode.name)
                putExtra(EXTRA_HEIGHT, request.videoHeight ?: 0)
                putExtra(EXTRA_AUDIO, request.audioFormat)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun cancel(context: Context) {
            val intent = Intent(context, DownloadService::class.java)
                .setAction(ACTION_CANCEL)
            context.startService(intent)
        }

        fun createChannel(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = context.getString(R.string.notification_channel_desc)
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }

        private fun parseRequest(intent: Intent): DownloadRequest? {
            val url = UrlUtils.extractUrl(intent.getStringExtra(EXTRA_URL)) ?: return null
            val mode = runCatching {
                DownloadMode.valueOf(
                    (intent.getStringExtra(EXTRA_MODE) ?: "VIDEO").uppercase(Locale.US)
                )
            }.getOrDefault(DownloadMode.VIDEO)
            val height = intent.getIntExtra(EXTRA_HEIGHT, 0).takeIf { it > 0 }
            val audio = (intent.getStringExtra(EXTRA_AUDIO) ?: "mp3")
                .lowercase(Locale.US)
                .takeIf { it == "mp3" || it == "m4a" }
                ?: "mp3"
            return DownloadRequest(url, mode, height, audio)
        }
    }
}
