package com.sza.deviceinfo.ui.common.widget

import android.content.Context
import android.text.Layout
import android.text.SpannableStringBuilder
import android.util.AttributeSet
import androidx.appcompat.widget.AppCompatTextView

/**
 * A section title that keeps its trailing "(N)" row count on the same line as the last word (DEVINF-0249).
 *
 * The space before the count becomes a no-break space, and a title whose words do not fit the column at full width
 * is condensed horizontally, never below [CountedTitleFit.MIN_SCALE_X]. When even that is not enough the plain
 * space stays, so a long word is not forced to break just to hold the count.
 */
class CountedTitleTextView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : AppCompatTextView(context, attrs) {

    private var source: CharSequence = ""

    fun setCountedTitle(title: CharSequence) {
        source = title
        textScaleX = 1f
        text = title
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec) - compoundPaddingLeft - compoundPaddingRight
        if (MeasureSpec.getMode(widthMeasureSpec) != MeasureSpec.UNSPECIFIED && width > 0) fitCount(width)
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    private fun fitCount(width: Int) {
        val separator = CountedTitleFit.separatorIndex(source)
        if (separator < 0) return
        val glued = SpannableStringBuilder(source).replace(separator, separator + 1, NO_BREAK_SPACE)
        // Measured on a copy: the view's own paint keeps the scale of the previous pass.
        val measurePaint = android.text.TextPaint(paint).apply { textScaleX = 1f }
        var needed = 0f
        var start = 0
        for (end in 0..glued.length) {
            if (end == glued.length || glued[end] == ' ') {
                needed = maxOf(needed, Layout.getDesiredWidth(glued, start, end, measurePaint))
                start = end + 1
            }
        }
        val scale = CountedTitleFit.scaleFor(width.toFloat(), needed)
        val target: CharSequence = if (scale == null) source else glued
        if (textScaleX != (scale ?: 1f)) textScaleX = scale ?: 1f
        if (text.toString() != target.toString()) text = target
    }

    private companion object {
        const val NO_BREAK_SPACE = "\u00A0"
    }
}

/** The arithmetic of [CountedTitleTextView], free of Android types. */
object CountedTitleFit {
    const val MIN_SCALE_X = 0.8f
    private const val SAFETY = 0.99f
    private val COUNT_SUFFIX = Regex(" \\(\\d+\\)$")

    /** Index of the space before a trailing "(N)", or -1. */
    fun separatorIndex(title: CharSequence): Int = COUNT_SUFFIX.find(title)?.range?.first ?: -1

    /** Horizontal scale that lets the widest unbreakable piece fit, or null when the count has to be let go. */
    fun scaleFor(availablePx: Float, neededPx: Float): Float? {
        if (neededPx <= availablePx) return 1f
        val scale = availablePx / neededPx * SAFETY
        return scale.takeIf { it >= MIN_SCALE_X }
    }
}
