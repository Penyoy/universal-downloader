package com.unidown.app.ui.about

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.unidown.app.BuildConfig
import com.unidown.app.R
import com.unidown.app.databinding.FragmentAboutBinding
import com.unidown.app.download.DownloadBus
import com.unidown.app.download.Engine
import com.unidown.app.download.EngineState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AboutFragment : Fragment() {

    private var _binding: FragmentAboutBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentAboutBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.tvVersion.text = getString(R.string.about_version, BuildConfig.VERSION_NAME)
        binding.btnUpdateEngine.setOnClickListener { updateEngine() }
        binding.tvGithub.setOnClickListener { openGithub() }
        observeEngine()
    }

    private fun observeEngine() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                Engine.state.collect { state ->
                    val b = _binding ?: return@collect
                    val updating = state is EngineState.Updating
                    b.updateSpinner.isVisible = updating
                    b.ivUpdate.isVisible = !updating
                    b.tvUpdateLabel.setText(
                        if (updating) R.string.engine_updating_long else R.string.engine_update
                    )
                    b.btnUpdateEngine.isEnabled = !updating
                    b.btnUpdateEngine.alpha = if (updating) 0.7f else 1f
                    when (state) {
                        is EngineState.Ready -> refreshEngineVersion()
                        is EngineState.Error -> b.tvEngineVersion.setText(
                            R.string.engine_version_unknown
                        )
                        else -> Unit
                    }
                }
            }
        }
    }

    private fun refreshEngineVersion() {
        val b = _binding ?: return
        val context = requireContext().applicationContext
        viewLifecycleOwner.lifecycleScope.launch {
            val version = withContext(Dispatchers.IO) {
                runCatching { Engine.versionLabel(context) }.getOrNull()
            }
            if (!isAdded) return@launch
            _binding?.tvEngineVersion?.text = version?.takeIf { it.isNotBlank() }
                ?: getString(R.string.engine_version_unknown)
        }
    }

    private fun updateEngine() {
        if (Engine.state.value is EngineState.Updating) return
        if (DownloadBus.state.value.isActive) {
            toast(R.string.engine_update_blocked)
            return
        }
        val context = requireContext().applicationContext
        viewLifecycleOwner.lifecycleScope.launch {
            val result = Engine.updateNow(context)
            if (!isAdded) return@launch
            if (result.isSuccess) {
                val updated = result.getOrDefault(false)
                val version = withContext(Dispatchers.IO) {
                    runCatching { Engine.versionLabel(context) }.getOrNull()
                }
                if (!isAdded) return@launch
                if (updated) {
                    toastText(
                        getString(
                            R.string.engine_updated,
                            version ?: getString(R.string.engine_version_unknown)
                        )
                    )
                } else {
                    toast(R.string.engine_up_to_date)
                }
                refreshEngineVersion()
            } else {
                val throwable = result.exceptionOrNull()
                if (throwable?.message == "download-active") {
                    toast(R.string.engine_update_blocked)
                } else {
                    toastText(
                        getString(
                            R.string.engine_update_failed,
                            throwable?.message ?: getString(R.string.error_generic)
                        )
                    )
                }
            }
        }
    }

    private fun openGithub() {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(getString(R.string.github_url)))
        runCatching { startActivity(intent) }.onFailure { toast(R.string.no_app) }
    }

    private fun toast(message: Int) {
        Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
    }

    private fun toastText(message: String) {
        Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
