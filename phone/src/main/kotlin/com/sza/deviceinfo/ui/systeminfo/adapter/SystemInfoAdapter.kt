package com.sza.deviceinfo.ui.systeminfo.adapter

import android.content.Context
import android.graphics.Typeface
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextPaint
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.text.style.MetricAffectingSpan
import android.text.style.RelativeSizeSpan
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import androidx.appcompat.content.res.AppCompatResources
import androidx.appcompat.widget.TooltipCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.color.MaterialColors
import com.sza.deviceinfo.R
import com.sza.deviceinfo.core.systeminfo.REDACTED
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
 * hyphenated. DEVINF-0235 deliberate difference from upstream: when a section header is filtered by an active search,
 * its copy button tooltip and accessibility label name the matching-row count (`sysinfo_action_copy_matching_rows`).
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

        private val countColor: Int =
            MaterialColors.getColor(header, MaterialR.attr.colorOnSurfaceVariant)
        private val countSizeSpan = RelativeSizeSpan(COUNT_RELATIVE_SIZE)
        private val countColorSpan = ForegroundColorSpan(countColor)
        private val bodyWeightSpan = BodyWeightSpan()
        private var boundStateKey: String? = null
        private var lastTitle: String? = null
        private var lastCount: Int = -1
        private var lastFormattedTitle: CharSequence? = null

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
            header.setOnExpandedChangeListener {
                boundStateKey?.let(onToggleSection)
            }
            copyButton.setOnClickListener {
                boundStateKey?.let(onCopySection)
            }
        }

        fun bind(item: SystemInfoListItem.SectionHeader) {
            boundStateKey = item.stateKey
            header.setTitle(titleWithCount(item))
            header.setSummary(if (item.isExpanded) null else item.summaryRes?.let(header.context::getString))
            val iconRes = item.iconRes
            if (iconRes != null) header.setIcon(iconRes) else header.setIcon(null)
            header.setExpanded(item.isExpanded, notify = false)
            val copyLabel = copySectionDescription(header.context, item)
            if (!TextUtils.equals(copyButton.contentDescription, copyLabel)) {
                copyButton.contentDescription = copyLabel
                TooltipCompat.setTooltipText(copyButton, copyLabel)
            }
        }

        private fun titleWithCount(item: SystemInfoListItem.SectionHeader): CharSequence {
            val cached = lastFormattedTitle
            if (cached != null && lastTitle == item.title && lastCount == item.count) {
                return cached
            }
            return SpannableStringBuilder(item.title).apply {
                append(' ')
                val countStart = length
                append("(${item.count})")
                setSpan(countSizeSpan, countStart, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                setSpan(countColorSpan, countStart, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                setSpan(bodyWeightSpan, countStart, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }.also {
                lastTitle = item.title
                lastCount = item.count
                lastFormattedTitle = it
            }
        }

        /** Takes the count out of the caption's bold (COLLAPSIBLE-GROUP section 10 item J). */
        private class BodyWeightSpan : MetricAffectingSpan() {
            private var cachedSource: Typeface? = null
            private var cachedNormal: Typeface? = null

            override fun updateDrawState(paint: TextPaint) = updateMeasureState(paint)

            override fun updateMeasureState(paint: TextPaint) {
                val source = paint.typeface
                val normal = if (source === cachedSource && cachedNormal != null) {
                    cachedNormal
                } else {
                    Typeface.create(source, Typeface.NORMAL).also {
                        cachedSource = source
                        cachedNormal = it
                    }
                }
                paint.typeface = normal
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

        private var boundLabel: String? = null
        private var boundValue: String? = null

        init {
            // Tell TalkBack users that activating a field row copies its value (DEVINF-0159).
            ViewCompat.replaceAccessibilityAction(
                binding.root,
                AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_CLICK,
                binding.root.context.getString(R.string.copy),
                null,
            )
            binding.root.setOnClickListener {
                val label = boundLabel ?: return@setOnClickListener
                val value = boundValue ?: return@setOnClickListener
                onCopyField(label, value)
            }
        }

        fun bind(item: SystemInfoListItem.Field) {
            boundLabel = item.label
            boundValue = item.value
            val labelText = if (item.label.endsWith(":")) item.label else "${item.label}:"
            if (!TextUtils.equals(binding.tvFieldLabel.text, labelText)) {
                binding.tvFieldLabel.text = labelText
            }
            // A masked value shows a localized hint instead of the technical token; the bound value
            // (copy, search) keeps the token, so exported text is unchanged (SYSTEM-INFO-REPORT rule 2).
            val shownValue = if (item.value == REDACTED) {
                binding.root.context.getString(R.string.system_info_value_hidden)
            } else {
                item.value
            }
            if (!TextUtils.equals(binding.tvFieldValue.text, shownValue)) {
                binding.tvFieldValue.text = shownValue
            }
            binding.viewRowShade.isVisible = item.isShaded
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

internal fun copySectionDescription(context: Context, item: SystemInfoListItem.SectionHeader): String =
    if (item.isFiltered) {
        context.getString(R.string.sysinfo_action_copy_matching_rows, item.title, item.count)
    } else {
        context.getString(R.string.sysinfo_action_copy_section)
    }
