package com.sza.deviceinfo.ui.common.widget

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.drawable.Drawable
import android.os.Build
import android.provider.Settings
import android.util.AttributeSet
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.content.res.use
import androidx.core.view.ViewCompat
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import com.sza.deviceinfo.R
import timber.log.Timber

/**
 * Reusable header for collapsible sections and group tiles.
 *
 * Owns only its visual expanded state and notifies callers when clicked.
 *
 * DEVINF-0084 deliberate differences from upstream: omits inline HelpableRow/HelpRowDelegate
 * (DeviceInfo uses HelpLauncher + toolbar/F1 help), guards the 150 ms chevron rotation with
 * ValueAnimator.areAnimatorsEnabled() (falling back to ANIMATOR_DURATION_SCALE below API 26,
 * DEVINF-0148) instead of FMS_A's AnimationPolicy, keeps marker rotation
 * angles inline without CollapsibleMarker, and keeps csh_toggleRow separate from csh_trailingSlot
 * per COLLAPSIBLE-GROUP 1.3 and PhoneUiSizingResources.
 */
class CollapsibleSectionHeader @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : LinearLayout(context, attrs, defStyleAttr) {

    private val headerRow: LinearLayout
    private val chevronView: ImageView
    private val iconView: ImageView
    private val prefixView: TextView
    private val titleView: CountedTitleTextView
    private val summaryView: TextView
    private val trailingSlot: FrameLayout

    private var expanded = false
    private var titleText: CharSequence = ""
    private var summaryText: CharSequence? = null
    private var currentIconRes: Int = 0
    private var expandContentDescriptionText: CharSequence? = null
    private var collapseContentDescriptionText: CharSequence? = null
    private var expandedChangeListener: ((Boolean) -> Unit)? = null

    init {
        orientation = VERTICAL
        LayoutInflater.from(context).inflate(R.layout.view_collapsible_section_header, this, true)

        headerRow = findViewById(R.id.csh_toggleRow)
        chevronView = findViewById(R.id.csh_chevron)
        iconView = findViewById(R.id.csh_icon)
        prefixView = findViewById(R.id.csh_prefix)
        titleView = findViewById(R.id.csh_title)
        summaryView = findViewById(R.id.csh_summary)
        trailingSlot = findViewById(R.id.csh_trailingSlot)
        forwardNextFocusIds()

        headerRow.setOnClickListener {
            setExpanded(!expanded, notify = true)
        }
        ViewCompat.setAccessibilityHeading(headerRow, true)

        attrs?.let { applyAttributes(it, defStyleAttr) }
        updateChevron(animate = false)
        updateStateDescription()
    }

    private fun applyAttributes(attrs: AttributeSet, defStyleAttr: Int) {
        context.obtainStyledAttributes(attrs, R.styleable.CollapsibleSectionHeader, defStyleAttr, 0).use { a ->
            a.getText(R.styleable.CollapsibleSectionHeader_cshTitle)?.let { setTitle(it) }
            a.getText(R.styleable.CollapsibleSectionHeader_cshSummary)?.let { setSummary(it) }
            val iconRes = a.getResourceId(R.styleable.CollapsibleSectionHeader_cshIcon, 0)
            if (iconRes != 0) setIcon(iconRes)
            val isExp = a.getBoolean(R.styleable.CollapsibleSectionHeader_cshExpanded, false)
            setExpanded(isExp, notify = false)
        }
    }

    fun setTitle(text: CharSequence) {
        if (titleText === text) return
        titleText = text
        titleView.setCountedTitle(text)
        updateStateDescription()
    }

    fun setTitle(@StringRes resId: Int) {
        setTitle(context.getText(resId))
    }

    fun setSummary(text: CharSequence?) {
        if (text.isNullOrBlank()) {
            if (summaryText.isNullOrBlank() && summaryView.visibility == View.GONE) return
            summaryText = null
            summaryView.text = ""
            summaryView.visibility = View.GONE
        } else {
            if (summaryText == text && summaryView.visibility == View.VISIBLE) return
            summaryText = text
            summaryView.text = text
            summaryView.visibility = View.VISIBLE
        }
        updateStateDescription()
    }

    fun setSummary(@StringRes resId: Int) {
        setSummary(context.getText(resId))
    }

    fun setIcon(icon: Drawable?) {
        currentIconRes = 0
        iconView.setImageDrawable(icon)
        iconView.visibility = if (icon == null) View.GONE else View.VISIBLE
    }

    fun setIcon(@DrawableRes resId: Int) {
        if (currentIconRes == resId && iconView.visibility == View.VISIBLE) return
        currentIconRes = resId
        iconView.setImageResource(resId)
        iconView.visibility = View.VISIBLE
    }

    fun setExpanded(expanded: Boolean, notify: Boolean = true) {
        if (this.expanded == expanded) return
        this.expanded = expanded
        updateChevron(animate = notify)
        updateStateDescription()
        if (notify) {
            expandedChangeListener?.invoke(expanded)
        }
    }

    fun isExpanded(): Boolean = expanded

    fun setOnExpandedChangeListener(listener: ((Boolean) -> Unit)?) {
        this.expandedChangeListener = listener
    }

    fun setExpandCollapseContentDescriptions(
        expandDescription: CharSequence?,
        collapseDescription: CharSequence?,
    ) {
        expandContentDescriptionText = expandDescription
        collapseContentDescriptionText = collapseDescription
        updateStateDescription()
    }

    fun setExpandCollapseContentDescriptions(
        @StringRes expandResId: Int,
        @StringRes collapseResId: Int,
    ) {
        setExpandCollapseContentDescriptions(
            context.getText(expandResId),
            context.getText(collapseResId),
        )
    }

    fun setTrailingControl(view: View?) {
        trailingSlot.removeAllViews()
        if (view == null) {
            trailingSlot.visibility = View.GONE
            return
        }
        (view.parent as? ViewGroup)?.removeView(view)
        trailingSlot.addView(view)
        trailingSlot.visibility = View.VISIBLE
    }

    fun setHeaderPadding(horizontal: Int, vertical: Int) {
        headerRow.updatePadding(left = horizontal, right = horizontal, top = vertical, bottom = vertical)
    }

    fun setHeaderNextFocusUpId(id: Int) {
        headerRow.nextFocusUpId = id
    }

    fun setHeaderNextFocusDownId(id: Int) {
        headerRow.nextFocusDownId = id
    }

    /**
     * Sets where D-pad right leaves the header. Explicit focus wiring keeps keyboard/D-pad
     * navigation predictable between the toggle row and a trailing control.
     */
    fun setHeaderNextFocusRightId(id: Int) {
        headerRow.nextFocusRightId = id
    }

    private fun forwardNextFocusIds() {
        if (nextFocusUpId != NO_ID) headerRow.nextFocusUpId = nextFocusUpId
        if (nextFocusDownId != NO_ID) headerRow.nextFocusDownId = nextFocusDownId
        if (nextFocusLeftId != NO_ID) headerRow.nextFocusLeftId = nextFocusLeftId
        if (nextFocusRightId != NO_ID) headerRow.nextFocusRightId = nextFocusRightId
        if (nextFocusForwardId != NO_ID) headerRow.nextFocusForwardId = nextFocusForwardId
    }

    fun setLeadingSpacing(spacing: Int) {
        chevronView.updateLayoutParams<MarginLayoutParams> {
            marginEnd = spacing
        }
        iconView.updateLayoutParams<MarginLayoutParams> {
            marginEnd = spacing
        }
    }

    fun setTitleTextSizePx(sizePx: Float) {
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_PX, sizePx)
        prefixView.setTextSize(TypedValue.COMPLEX_UNIT_PX, sizePx)
    }

    fun setTitleBreakStrategy(strategy: Int) {
        titleView.breakStrategy = strategy
    }

    fun setTitleHyphenationFrequency(frequency: Int) {
        titleView.hyphenationFrequency = frequency
    }

    fun setTitleUnbounded() {
        titleView.maxLines = Int.MAX_VALUE
        titleView.ellipsize = null
    }

    private fun updateChevron(animate: Boolean) {
        val targetRotation = if (expanded) 0f else if (layoutDirection == View.LAYOUT_DIRECTION_RTL) 90f else -90f
        if (animate && animatorsEnabled()) {
            chevronView.animate()
                .rotation(targetRotation)
                .setDuration(ROTATION_ANIMATION_DURATION_MS)
                .start()
        } else {
            chevronView.animate().cancel()
            chevronView.rotation = targetRotation
        }
    }

    private fun animatorsEnabled(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ValueAnimator.areAnimatorsEnabled()
        } else {
            runCatching {
                Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f
            }.getOrDefault(true)
        }

    override fun onRtlPropertiesChanged(layoutDirection: Int) {
        super.onRtlPropertiesChanged(layoutDirection)
        findViewById<ImageView>(R.id.csh_chevron)?.let {
            it.animate().cancel()
            it.rotation = if (expanded) 0f else if (layoutDirection == View.LAYOUT_DIRECTION_RTL) 90f else -90f
        }
    }

    private fun updateStateDescription() {
        val baseDescription = if (expanded) {
            collapseContentDescriptionText ?: titleText
        } else {
            expandContentDescriptionText ?: titleText
        }
        val state = context.getString(if (expanded) R.string.sysinfo_group_expanded else R.string.sysinfo_group_collapsed)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            headerRow.contentDescription = listOfNotNull(baseDescription, summaryText)
                .filter { it.isNotBlank() }
                .joinToString(", ")
                .ifEmpty { null }
            ViewCompat.setStateDescription(headerRow, state)
        } else {
            // TalkBack on older Android versions does not consistently announce stateDescription.
            headerRow.contentDescription = listOfNotNull(baseDescription, summaryText, state)
                .filter { it.isNotBlank() }
                .joinToString(", ")
        }
    }

    companion object {
        private const val ROTATION_ANIMATION_DURATION_MS = 150L
    }
}
