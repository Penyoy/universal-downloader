package com.unidown.app.ui.recent

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.appcompat.widget.PopupMenu
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.unidown.app.MainActivity
import com.unidown.app.R
import com.unidown.app.data.RecentItem
import com.unidown.app.data.RecentRepository
import com.unidown.app.databinding.FragmentRecentBinding
import com.unidown.app.download.DownloadBus
import com.unidown.app.download.DownloadStage
import com.unidown.app.util.Formats
import com.unidown.app.util.MediaActions
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class RecentFragment : Fragment() {

    private var _binding: FragmentRecentBinding? = null
    private val binding get() = _binding!!

    private lateinit var repository: RecentRepository
    private lateinit var adapter: RecentAdapter
    private var loadJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repository = RecentRepository(requireContext())
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentRecentBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        adapter = RecentAdapter(
            onOpen = { openItem(it) },
            onMore = { item, anchor -> showMenu(item, anchor) }
        )
        binding.rvRecent.layoutManager = LinearLayoutManager(requireContext())
        binding.rvRecent.adapter = adapter
        binding.btnClearAll.setOnClickListener { confirmClearAll() }
        binding.btnStart.setOnClickListener {
            (activity as? MainActivity)?.selectDownloadTab()
        }
        refresh()
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                DownloadBus.state.collect { state ->
                    if (state.stage == DownloadStage.COMPLETED) refresh()
                }
            }
        }
    }

    fun refresh() {
        if (_binding == null || !isAdded) return
        loadJob?.cancel()
        loadJob = viewLifecycleOwner.lifecycleScope.launch {
            val items = repository.list()
            if (_binding == null) return@launch
            adapter.submit(items)
            renderSummary(items)
        }
    }

    private fun renderSummary(items: List<RecentItem>) {
        val b = _binding ?: return
        val empty = items.isEmpty()
        b.emptyState.isVisible = empty
        b.rvRecent.isVisible = !empty
        b.btnClearAll.isVisible = !empty
        b.tvRecentSummary.text = if (empty) {
            getString(R.string.recent_subtitle)
        } else {
            val total = items.sumOf { it.sizeBytes }
            getString(R.string.recent_storage, items.size, Formats.bytes(total))
        }
    }

    private fun showMenu(item: RecentItem, anchor: View) {
        val popup = PopupMenu(requireContext(), anchor)
        popup.menuInflater.inflate(R.menu.menu_recent, popup.menu)
        popup.setOnMenuItemClickListener { menuItem ->
            when (menuItem.itemId) {
                R.id.action_open -> {
                    openItem(item)
                    true
                }
                R.id.action_share -> {
                    shareItem(item)
                    true
                }
                R.id.action_delete -> {
                    confirmDelete(item)
                    true
                }
                else -> false
            }
        }
        popup.show()
    }

    private fun openItem(item: RecentItem) {
        if (!MediaActions.open(requireContext(), item)) {
            toast(R.string.no_app)
        }
    }

    private fun shareItem(item: RecentItem) {
        if (!MediaActions.share(requireContext(), item)) {
            toast(R.string.share_error)
        }
    }

    private fun confirmDelete(item: RecentItem) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.delete_title)
            .setMessage(getString(R.string.delete_message, item.title))
            .setNegativeButton(R.string.cancel_dialog, null)
            .setPositiveButton(R.string.yes_delete) { _, _ ->
                viewLifecycleOwner.lifecycleScope.launch {
                    repository.delete(item)
                    toast(R.string.deleted)
                    refresh()
                }
            }
            .show()
    }

    private fun confirmClearAll() {
        if (_binding == null) return
        val count = binding.rvRecent.adapter?.itemCount ?: 0
        if (count == 0) return
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.delete_all_title)
            .setMessage(R.string.delete_all_message)
            .setNegativeButton(R.string.cancel_dialog, null)
            .setPositiveButton(R.string.yes_delete) { _, _ ->
                viewLifecycleOwner.lifecycleScope.launch {
                    repository.clearAll()
                    toast(R.string.deleted)
                    refresh()
                }
            }
            .show()
    }

    private fun toast(message: Int) {
        Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        loadJob?.cancel()
        _binding = null
    }
}
