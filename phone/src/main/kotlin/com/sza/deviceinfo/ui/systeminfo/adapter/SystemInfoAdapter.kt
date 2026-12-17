package com.sza.deviceinfo.ui.systeminfo.adapter

import android.graphics.Typeface
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextPaint
import android.text.style.ForegroundColorSpan
import android.text.style.MetricAffectingSpan
import android.text.style.RelativeSizeSpan
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import androidx.appcompat.content.res.AppCompatResources
import androidx.appcompat.widget.TooltipCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.color.MaterialColors
import com.sza.deviceinfo.R
import com.sza.deviceinfo.databinding.ItemSystemInfoEmptyBinding
import com.sza.deviceinfo.databinding.ItemSystemInfoFieldBinding
import com.sza.deviceinfo.ui.common.widget.CollapsibleSectionHeader
import com.sza.deviceinfo.ui.systeminfo.model.SystemInfoListItem
import com.google.android.material.R as MaterialR

/**
 * Adapter for the System information report list.
 *
 * DEVINF-0069 / CANONR-0181: aligns with the equal-width collapsed grid without caching packed header widths, while
 * preserving the full 48 dp copy target (`system_info_group_copy_button_width`), tooltip, focus ring, and unbounded
 * wrapped captions. DEVINF-0096 deliberate difference from upstream: a caption word that does not fit its tile is
 * hyphenated.
 */
class SystemInfoAdapter(
    private val onToggleSection: (String) -> Unit,
    private val onCopySection: (String) -> Unit,
    private val onCopyField: (String, String) -> Unit,
) : ListAdapter<SystemInfoListItem, RecyclerView.ViewHolder>(DIFF) {

    override fun getItemViewType(position: Int): Int = when (getItem(position)) {
        is SystemInfoListItem.SectionHeader -> TYPE_HEADER
        is SystemInfoListItem.Field -> TYPE_FIELD
        is SystemInfoListItem.EmptyState -> TYPE_EMPTY
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            TYPE_HEADER -> HeaderViewHolder(
                header = CollapsibleSectionHeader(parent.context).apply {
                    val margin = resources.getDimensionPixelSize(R.dimen.margin_tiny)
                    layoutParams = RecyclerView.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ).apply {
                        setMargins(margin, margin, margin, margin)
                    }
                },
                onToggleSection = onToggleSection,
                onCopySection = onCopySection,
            )
            TYPE_FIELD -> FieldViewHolder(
                binding = ItemSystemInfoFieldBinding.inflate(inflater, parent, false),
                onCopyField = onCopyField,
            )
            else -> EmptyViewHolder(
                binding = ItemSystemInfoEmptyBinding.inflate(inflater, parent, false),
            )
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val item = getItem(position)) {
            is SystemInfoListItem.SectionHeader -> (holder as HeaderViewHolder).bind(item)
            is SystemInfoListItem.Field -> (holder as FieldViewHolder).bind(item)
            is SystemInfoListItem.EmptyState -> (holder as EmptyViewHolder).bind(item)
        }
    }

    private class HeaderViewHolder(
        private val header: CollapsibleSectionHeader,
        private val onToggleSection: (String) -> Unit,
        private val onCopySection: (String) -> Unit,
    ) : RecyclerView.ViewHolder(header) {

        private val copyButton: ImageButton = ImageButton(header.context).apply {
            layoutParams = ViewGroup.LayoutParams(
                header.resources.getDimensionPixelSize(R.dimen.system_info_group_copy_button_width),
                header.resources.getDimensionPixelSize(R.dimen.touch_target_min_height),
            )
            setImageDrawable(AppCompatResources.getDrawable(context, R.drawable.ic_copy))
            background = AppCompatResources.getDrawable(context, R.drawable.focus_button_background)
            contentDescription = context.getString(R.string.sysinfo_action_copy_section)
            TooltipCompat.setTooltipText(this, contentDescription)
            isFocusable = true
            isClickable = true
            id = View.generateViewId()
            // DeviceInfo keeps csh_toggleRow as the focusable sibling of csh_trailingSlot (DEVINF-0084/DEVINF-0088).
            nextFocusLeftId = R.id.csh_toggleRow
        }

        init {
            header.setTrailingControl(copyButton)
            header.setHeaderNextFocusRightId(copyButton.id)
            header.setHeaderPadding(
                header.resources.getDimensionPixelSize(R.dimen.system_info_group_padding_horizontal),
                header.resources.getDimensionPixelSize(R.dimen.system_info_group_padding_vertical),
            )
            header.setLeadingSpacing(header.resources.getDimensionPixelSize(R.dimen.system_info_group_leading_spacing))
            header.setTitleTextSizePx(header.resources.getDimension(R.dimen.system_info_group_title_text_size))
            header.setTitleBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE)
            header.setTitleHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_FULL)
            header.setTitleUnbounded()
        }

        fun bind(item: SystemInfoListItem.SectionHeader) {
            header.setTitle(titleWithCount(item))
            header.setSummary(null)
            val iconRes = item.iconRes
            if (iconRes != null) header.setIcon(iconRes) else header.setIcon(null)
            header.setExpanded(item.isExpanded, notify = false)
            header.setOnExpandedChangeListener {
                onToggleSection(item.stateKey)
            }
            copyButton.setOnClickListener {
                onCopySection(item.stateKey)
            }
        }

        private fun titleWithCount(item: SystemInfoListItem.SectionHeader): CharSequence {
            val countColor = MaterialColors.getColor(header, MaterialR.attr.colorOnSurfaceVariant)
            return SpannableStringBuilder(item.title).apply {
                append(' ')
                val countStart = length
                append("(${item.count})")
                setSpan(RelativeSizeSpan(COUNT_RELATIVE_SIZE), countStart, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                setSpan(ForegroundColorSpan(countColor), countStart, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                setSpan(BodyWeightSpan(), countStart, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }

        /** Takes the count out of the caption's bold (COLLAPSIBLE-GROUP section 10 item J). */
        private class BodyWeightSpan : MetricAffectingSpan() {
            override fun updateDrawState(paint: TextPaint) = updateMeasureState(paint)

            override fun updateMeasureState(paint: TextPaint) {
                paint.typeface = Typeface.create(paint.typeface, Typeface.NORMAL)
                paint.isFakeBoldText = false
            }
        }

        private companion object {
            const val COUNT_RELATIVE_SIZE = 0.8f
        }
    }

    private class FieldViewHolder(
        private val binding: ItemSystemInfoFieldBinding,
        private val onCopyField: (String, String) -> Unit,
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(item: SystemInfoListItem.Field) {
            val labelText = if (item.label.endsWith(":")) item.label else "${item.label}:"
            binding.tvFieldLabel.text = labelText
            binding.tvFieldValue.text = item.value
            binding.viewRowShade.isVisible = item.isShaded

            binding.root.setOnClickListener {
                onCopyField(item.label, item.value)
            }
        }
    }

    private class EmptyViewHolder(
        private val binding: ItemSystemInfoEmptyBinding,
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(item: SystemInfoListItem.EmptyState) {
            binding.tvEmptyMessage.text = item.message
        }
    }

    companion object {
        private const val TYPE_HEADER = 0
        private const val TYPE_FIELD = 1
        private const val TYPE_EMPTY = 2

        private val DIFF = object : DiffUtil.ItemCallback<SystemInfoListItem>() {
            override fun areItemsTheSame(
                oldItem: SystemInfoListItem,
                newItem: SystemInfoListItem,
            ): Boolean = when {
                oldItem is SystemInfoListItem.SectionHeader && newItem is SystemInfoListItem.SectionHeader ->
                    oldItem.stateKey == newItem.stateKey
                oldItem is SystemInfoListItem.Field && newItem is SystemInfoListItem.Field ->
                    oldItem.sectionKey == newItem.sectionKey && oldItem.label == newItem.label
                oldItem is SystemInfoListItem.EmptyState && newItem is SystemInfoListItem.EmptyState ->
                    oldItem.message == newItem.message
                else -> false
            }

            override fun areContentsTheSame(
                oldItem: SystemInfoListItem,
                newItem: SystemInfoListItem,
            ): Boolean = oldItem == newItem
        }
    }
}
