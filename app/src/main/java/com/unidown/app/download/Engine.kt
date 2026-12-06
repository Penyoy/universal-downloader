package com.unidown.app.download

import android.content.Context
import android.util.Log
import com.unidown.app.util.NetworkUtils
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

sealed class EngineState {
    object Idle : EngineState()
    object Preparing : EngineState()
    data class Updating(val message: String = "") : EngineState()
    object Ready : EngineState()
    data class Error(val message: String) : EngineState()
}

object Engine {

    private const val TAG = "UniDownEngine"
    private const val PREFS = "engine_prefs"
    private const val KEY_LAST_CHECK = "last_check"
    private const val CHECK_INTERVAL_MS = 22 * 60 * 60 * 1000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val initMutex = Mutex()
    private val updateMutex = Mutex()
    private val started = AtomicBoolean(false)

    @Volatile
    private var ready = false

    private val _state = MutableStateFlow<EngineState>(EngineState.Idle)
    val state: StateFlow<EngineState> = _state

    fun warmUp(context: Context) {
        val app = context.applicationContext
        if (!started.compareAndSet(false, true)) return
        scope.launch {
            val result = ensure(app)
            if (result.isSuccess) maybeAutoUpdate(app)
        }
    }

    fun retry(context: Context) {
        val app = context.applicationContext
        scope.launch {
            val result = ensure(app)
            if (result.isSuccess && shouldCheck(app)) maybeAutoUpdate(app)
        }
    }

    suspend fun ensure(context: Context): Result<Unit> = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        var failure: Throwable? = null
        if (!ready) {
            initMutex.withLock {
                if (!ready) {
                    _state.value = EngineState.Preparing
                    try {
                        YoutubeDL.getInstance().init(app)
                        FFmpeg.getInstance().init(app)
                        ready = true
                        _state.value = EngineState.Ready
                    } catch (t: Throwable) {
                        failure = t
                        Log.e(TAG, "Gagal menyiapkan mesin unduh", t)
                        _state.value = EngineState.Error(t.message ?: "init failed")
                    }
                }
            }
        }
        if (!ready) {
            return@withContext Result.failure(
                failure ?: IllegalStateException("engine not ready")
            )
        }
        // Jangan mulai mengunduh saat mesin sedang diperbarui.
        updateMutex.withLock { }
        Result.success(Unit)
    }

    private suspend fun maybeAutoUpdate(context: Context) {
        if (!shouldCheck(context)) return
        if (!NetworkUtils.isOnline(context)) return
        if (DownloadBus.state.value.isActive) return

        updateMutex.withLock {
            if (!shouldCheck(context) || DownloadBus.state.value.isActive) {
                return@withLock
            }
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            prefs.edit().putLong(KEY_LAST_CHECK, System.currentTimeMillis()).apply()
            _state.value = EngineState.Updating("Memeriksa pembaruan mesin…")
            try {
                runCatching {
                    YoutubeDL.getInstance()
                        .updateYoutubeDL(context, YoutubeDL.UpdateChannel.NIGHTLY)
                }.onFailure {
                    Log.w(TAG, "Pembaruan nightly gagal, mencoba stable", it)
                    YoutubeDL.getInstance()
                        .updateYoutubeDL(context, YoutubeDL.UpdateChannel.STABLE)
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Pembaruan otomatis gagal", t)
            } finally {
                _state.value = EngineState.Ready
            }
        }
    }

    suspend fun updateNow(context: Context): Result<Boolean> = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        if (DownloadBus.state.value.isActive) {
            return@withContext Result.failure(IllegalStateException("download-active"))
        }
        if (ensure(app).isFailure) {
            return@withContext Result.failure(IllegalStateException("engine-failed"))
        }
        updateMutex.withLock {
            if (DownloadBus.state.value.isActive) {
                return@withLock Result.failure(IllegalStateException("download-active"))
            }
            _state.value = EngineState.Updating("Memperbarui mesin…")
            try {
                val status = runCatching {
                    YoutubeDL.getInstance()
                        .updateYoutubeDL(app, YoutubeDL.UpdateChannel.NIGHTLY)
                }.getOrElse {
                    Log.w(TAG, "Pembaruan nightly gagal, mencoba stable", it)
                    YoutubeDL.getInstance()
                        .updateYoutubeDL(app, YoutubeDL.UpdateChannel.STABLE)
                }
                Result.success(status == YoutubeDL.UpdateStatus.DONE)
            } catch (t: Throwable) {
                Log.w(TAG, "Pembaruan manual gagal", t)
                Result.failure(t)
            } finally {
                _state.value = EngineState.Ready
            }
        }
    }

    fun versionLabel(context: Context): String? {
        return runCatching {
            YoutubeDL.version(context.applicationContext)
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    private fun shouldCheck(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val last = prefs.getLong(KEY_LAST_CHECK, 0L)
        return System.currentTimeMillis() - last > CHECK_INTERVAL_MS
    }
}
