package com.unidown.app.ui.download

import android.content.ClipboardManager
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.bumptech.glide.Glide
import com.unidown.app.MainActivity
import com.unidown.app.R
import com.unidown.app.data.RecentItem
import com.unidown.app.databinding.FragmentDownloadBinding
import com.unidown.app.download.DownloadBus
import com.unidown.app.download.DownloadMode
import com.unidown.app.download.DownloadRequest
import com.unidown.app.download.DownloadService
import com.unidown.app.download.DownloadStage
import com.unidown.app.download.DownloadState
import com.unidown.app.download.Engine
import com.unidown.app.download.EngineState
import com.unidown.app.util.Formats
import com.unidown.app.util.MediaActions
import com.unidown.app.util.NetworkUtils
import com.unidown.app.util.UrlUtils
import kotlinx.coroutines.launch
import java.util.Locale

class DownloadFragment : Fragment() {

    private var _binding: FragmentDownloadBinding? = null
    private val binding get() = _binding!!

    private var mode = DownloadMode.VIDEO
    private var selectedHeight: Int? = null
    private var audioFormat = "mp3"
    private var pendingUrl: String? = null
    private var lastThumbnail: String? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentDownloadBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setupInput()
        setupFormat()
        setupActions()
        updateModeUi()
        renderEngine(Engine.state.value)
        renderDownload(DownloadBus.state.value)
        pendingUrl?.let {
            binding.etUrl.setText(it)
            pendingUrl = null
        }
        observeState()
    }

    fun prefill(url: String) {
        pendingUrl = url
        _binding?.let {
            it.etUrl.setText(url)
            it.etUrl.setSelection(url.length)
            pendingUrl = null
        }
    }

    private fun setupInput() {
        binding.btnPaste.setOnClickListener { pasteFromClipboard() }
    }

    private fun setupFormat() {
        binding.tabVideo.setOnClickListener { switchMode(DownloadMode.VIDEO) }
        binding.tabAudio.setOnClickListener { switchMode(DownloadMode.AUDIO) }
    }

    private fun setupActions() {
        binding.btnDownload.setOnClickListener { startDownload() }
        binding.btnCancel.setOnClickListener { DownloadService.cancel(requireContext()) }
        binding.btnHistory.setOnClickListener {
            (activity as? MainActivity)?.selectRecentTab()
        }
        binding.btnOpen.setOnClickListener {
            val item = DownloadBus.state.value.toRecentItem()
            if (item == null) {
                toast(R.string.file_missing)
                return@setOnClickListener
            }
            if (!MediaActions.open(requireContext(), item)) {
                toast(R.string.no_app)
            }
        }
        binding.enginePill.setOnClickListener {
            if (Engine.state.value is EngineState.Error) {
                Engine.retry(requireContext())
            }
        }
    }

    private fun observeState() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { Engine.state.collect { renderEngine(it) } }
                launch { DownloadBus.state.collect { renderDownload(it) } }
            }
        }
    }

    private fun switchMode(newMode: DownloadMode) {
        if (mode == newMode) return
        mode = newMode
        if (newMode == DownloadMode.VIDEO) {
            selectedHeight = null
        } else {
            audioFormat = "mp3"
        }
        updateModeUi()
    }

    private fun updateModeUi() {
        val b = _binding ?: return
        b.tabVideo.isSelected = mode == DownloadMode.VIDEO
        b.tabAudio.isSelected = mode == DownloadMode.AUDIO
        if (mode == DownloadMode.VIDEO) {
            val label = selectedHeight?.let { "${it}p" } ?: getString(R.string.quality_best)
            b.tvFormatValue.text = getString(R.string.format_value_video, label)
            b.tvFormatHint.setText(R.string.hint_video)
        } else {
            b.tvFormatValue.text = getString(
                R.string.format_value_audio,
                audioFormat.uppercase(Locale.US)
            )
            b.tvFormatHint.setText(
                if (audioFormat == "m4a") R.string.hint_audio_m4a else R.string.hint_audio_mp3
            )
        }
        rebuildQualityChips()
    }

    private fun rebuildQualityChips() {
        val b = _binding ?: return
        b.qualityContainer.removeAllViews()
        if (mode == DownloadMode.VIDEO) {
            val heights = listOf<Int?>(null, 1080, 720, 480)
            heights.forEach { height ->
                val label = height?.let { "${it}p" } ?: getString(R.string.quality_best)
                addChip(label, selectedHeight == height) {
                    selectedHeight = height
                    updateModeUi()
                }
            }
        } else {
            listOf("mp3", "m4a").forEach { format ->
                addChip(format.uppercase(Locale.US), audioFormat == format) {
                    audioFormat = format
                    updateModeUi()
                }
            }
        }
    }

    private fun addChip(label: String, selected: Boolean, onSelect: () -> Unit) {
        val context = requireContext()
        val chip = TextView(context).apply {
            text = label
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.CENTER
            setTextColor(
                ContextCompat.getColor(context, if (selected) R.color.accent else R.color.text_secondary)
            )
            setBackgroundResource(
                if (selected) R.drawable.bg_chip_selected else R.drawable.bg_chip
            )
            setPadding(dp(16), dp(9), dp(16), dp(9))
            isClickable = true
            isFocusable = true
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(8) }
            setOnClickListener { onSelect() }
        }
        binding.qualityContainer.addView(chip)
    }

    private fun pasteFromClipboard() {
        val clipboard = requireContext()
            .getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clip = clipboard?.primaryClip
        if (clip == null || clip.itemCount == 0) {
            toast(R.string.paste_empty)
            return
        }
        val text = clip.getItemAt(0).coerceToText(requireContext()).toString()
        val url = UrlUtils.extractSupportedUrl(text)
        if (url == null) {
            toast(R.string.paste_invalid)
            return
        }
        binding.etUrl.setText(url)
        binding.etUrl.setSelection(url.length)
    }

    private fun startDownload() {
        val raw = binding.etUrl.text?.toString().orEmpty()
        val url = UrlUtils.extractUrl(raw)
        if (url == null) {
            toast(R.string.link_invalid)
            return
        }
        if (!UrlUtils.isSupported(url)) {
            toast(R.string.link_unsupported)
            return
        }
        if (DownloadBus.state.value.isActive) return
        if (!NetworkUtils.isOnline(requireContext())) {
            toast(R.string.offline)
            return
        }

        (activity as? MainActivity)?.requestDownloadPermissions()
        val request = DownloadRequest(
            url = url,
            mode = mode,
            videoHeight = if (mode == DownloadMode.VIDEO) selectedHeight else null,
            audioFormat = audioFormat
        )
        val started = runCatching { DownloadService.start(requireContext(), request) }
        if (started.isFailure) {
            toast(R.string.error_generic)
            return
        }
        binding.etUrl.clearFocus()
        val imm = requireContext()
            .getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(binding.etUrl.windowToken, 0)
    }

    private fun renderEngine(state: EngineState) {
        val b = _binding ?: return
        val bgColor: Int
        val fgColor: Int
        val label: Int
        when (state) {
            is EngineState.Ready -> {
                bgColor = R.color.success_soft
                fgColor = R.color.success
                label = R.string.engine_ready
            }
            is EngineState.Error -> {
                bgColor = R.color.danger_soft
                fgColor = R.color.danger
                label = R.string.engine_error
            }
            else -> {
                bgColor = R.color.warning_soft
                fgColor = R.color.warning
                label = if (state is EngineState.Updating) {
                    R.string.engine_updating
                } else {
                    R.string.engine_preparing
                }
            }
        }
        val context = requireContext()
        b.enginePill.backgroundTintList =
            ColorStateList.valueOf(ContextCompat.getColor(context, bgColor))
        b.engineDot.backgroundTintList =
            ColorStateList.valueOf(ContextCompat.getColor(context, fgColor))
        b.tvEngineStatus.setText(label)
        val textColor = when (state) {
            is EngineState.Ready -> R.color.success_text
            is EngineState.Error -> R.color.danger_text
            else -> R.color.warning_text
        }
        b.tvEngineStatus.setTextColor(ContextCompat.getColor(context, textColor))
        b.enginePill.isClickable = state is EngineState.Error
    }

    private fun renderDownload(state: DownloadState) {
        val b = _binding ?: return
        val active = state.isActive
        b.btnDownload.isEnabled = !active
        b.btnDownload.alpha = if (active) 0.68f else 1f
        b.downloadSpinner.isVisible = active
        b.ivDownloadIcon.isVisible = !active
        b.tvDownloadLabel.setText(if (active) R.string.downloading else R.string.download_now)

        val showCard = state.request != null && state.stage != DownloadStage.IDLE
        b.cardDownload.isVisible = showCard
        if (!showCard) {
            lastThumbnail = null
            return
        }

        b.tvTitle.text = state.title.ifBlank { getString(R.string.preview_unknown) }
        val meta = buildList {
            if (state.platform.isNotBlank()) add(state.platform)
            add(
                getString(
                    if (state.request?.mode == DownloadMode.AUDIO) {
                        R.string.media_audio
                    } else {
                        R.string.media_video
                    }
                )
            )
            state.request?.qualityLabel?.let { add(it) }
            if (state.durationSec > 0) add(Formats.duration(state.durationSec.toLong()))
        }
        b.tvMeta.text = meta.joinToString(" • ")

        if (state.thumbnailUrl != lastThumbnail) {
            lastThumbnail = state.thumbnailUrl
            if (state.thumbnailUrl.isNullOrBlank()) {
                Glide.with(this).clear(b.ivThumb)
                b.ivThumb.setImageResource(R.drawable.thumb_placeholder)
            } else {
                Glide.with(this)
                    .load(state.thumbnailUrl)
                    .placeholder(R.drawable.thumb_placeholder)
                    .error(R.drawable.thumb_placeholder)
                    .centerCrop()
                    .into(b.ivThumb)
            }
        }

        val percent = state.progress.coerceIn(0, 100)
        b.progressBar.progress = percent
        b.tvPercent.text = getString(R.string.downloaded_percent, percent)
        b.tvSpeed.text = state.speed
        b.tvEta.text = state.eta.takeIf { it.isNotBlank() }?.let {
            getString(R.string.eta, it)
        }.orEmpty()

        b.tvStatus.text = state.message.takeIf { it.isNotBlank() }
            ?: when (state.stage) {
                DownloadStage.COMPLETED -> getString(R.string.status_completed)
                DownloadStage.FAILED -> state.error ?: getString(R.string.status_failed)
                DownloadStage.CANCELED -> getString(R.string.status_canceled)
                DownloadStage.PROCESSING -> getString(R.string.status_processing)
                DownloadStage.ANALYZING -> getString(R.string.status_analyzing)
                DownloadStage.PREPARING -> getString(R.string.status_preparing)
                DownloadStage.DOWNLOADING -> getString(R.string.status_downloading)
                DownloadStage.IDLE -> ""
            }
        val statusColor = when (state.stage) {
            DownloadStage.FAILED -> R.color.danger
            DownloadStage.COMPLETED -> R.color.success_text
            else -> R.color.text_secondary
        }
        b.tvStatus.setTextColor(ContextCompat.getColor(requireContext(), statusColor))

        b.btnCancel.isVisible = active
        b.actionsRow.isVisible = state.stage == DownloadStage.COMPLETED
        b.btnOpen.isVisible = state.savedUri != null
    }

    private fun DownloadState.toRecentItem(): RecentItem? {
        val storedUri = savedUri ?: return null
        val name = savedPath?.substringAfterLast('/')?.ifBlank { null } ?: "media"
        return RecentItem(
            title = title.ifBlank { name },
            uri = storedUri,
            displayPath = savedPath ?: name,
            mime = savedMime ?: Formats.mimeFor(name),
            platform = platform,
            mode = if (request?.mode == DownloadMode.AUDIO) {
                RecentItem.MODE_AUDIO
            } else {
                RecentItem.MODE_VIDEO
            },
            sizeBytes = 0L,
            durationSec = durationSec,
            thumbnailUrl = thumbnailUrl,
            createdAt = System.currentTimeMillis()
        )
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun toast(message: Int) {
        Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
