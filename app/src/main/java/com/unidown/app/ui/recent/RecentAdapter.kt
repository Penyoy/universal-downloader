package com.unidown.app.ui.recent

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.unidown.app.R
import com.unidown.app.data.RecentItem
import com.unidown.app.databinding.ItemRecentBinding
import com.unidown.app.util.Formats
import java.util.Locale

class RecentAdapter(
    private val onOpen: (RecentItem) -> Unit,
    private val onMore: (RecentItem, View) -> Unit
) : RecyclerView.Adapter<RecentAdapter.Holder>() {

    private val items = mutableListOf<RecentItem>()

    fun submit(newItems: List<RecentItem>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val inflater = LayoutInflater.from(parent.context)
        return Holder(ItemRecentBinding.inflate(inflater, parent, false))
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class Holder(val binding: ItemRecentBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(item: RecentItem) {
            val context = binding.root.context
            binding.tvTitle.text = item.title
            val parts = buildList {
                if (item.platform.isNotBlank()) add(item.platform)
                add(
                    context.getString(
                        if (item.isAudio) R.string.media_audio else R.string.media_video
                    )
                )
                add(Formats.bytes(item.sizeBytes))
                add(Formats.date(item.createdAt))
            }
            binding.tvMeta.text = parts.joinToString(" • ")

            val colorRes = when (item.platform.lowercase(Locale.US)) {
                "youtube" -> R.color.youtube
                "tiktok" -> R.color.tiktok
                "instagram" -> R.color.instagram
                else -> R.color.accent
            }
            binding.platformDot.backgroundTintList = ColorStateList.valueOf(
                ContextCompat.getColor(context, colorRes)
            )

            if (item.thumbnailUrl.isNullOrBlank()) {
                Glide.with(binding.root).clear(binding.ivThumb)
                binding.ivThumb.setImageResource(R.drawable.thumb_placeholder)
            } else {
                Glide.with(binding.root)
                    .load(item.thumbnailUrl)
                    .placeholder(R.drawable.thumb_placeholder)
                    .error(R.drawable.thumb_placeholder)
                    .centerCrop()
                    .into(binding.ivThumb)
            }

            binding.root.setOnClickListener { onOpen(item) }
            binding.btnMore.setOnClickListener { onMore(item, it) }
        }
    }
}
