package com.sza.deviceinfo.ui.common.widget

import android.content.Context
import android.text.Layout
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.sza.deviceinfo.R
import com.sza.deviceinfo.util.widestUnbreakableRunPx
import kotlin.math.ceil

/**
 * Decides whether a phone System Info field row keeps its label and value side by side or stacks them vertically
 * (DEVINF-0213). Pure Kotlin so the thresholds are testable without Android framework layout.
 */
object SystemInfoFieldLayout {
    /** Minimum share of row width reserved for a multi-line value before the row stacks vertically. */
    const val MIN_WRAPPING_VALUE_SHARE = 0.40f

    fun shouldStack(
        availableWidthPx: Int,
        horizontalGapPx: Int,
        labelWidthPx: Int,
        valueWidthPx: Int,
        valueWidestRunPx: Int,
        valueHasExplicitLineBreak: Boolean = false,
    ): Boolean {
        if (availableWidthPx <= 0) return false
        val remainingValueWidthPx = availableWidthPx - labelWidthPx - horizontalGapPx
        if (!valueHasExplicitLineBreak && valueWidthPx <= remainingValueWidthPx) return false
        if (remainingValueWidthPx <= 0) return true
        if (valueWidestRunPx > remainingValueWidthPx) return true
        val minWrappingValueWidthPx = (availableWidthPx * MIN_WRAPPING_VALUE_SHARE).toInt()
        return remainingValueWidthPx < minWrappingValueWidthPx
    }
}

/**
 * Lays out a System Info field label and value pair side by side when the value fits comfortably beside the label,
 * and stacks them vertically when high interface/font scale or a long label would squeeze the value or break an
 * unbreakable token mid-word or mid-digit (DEVINF-0213).
 *
 * Phone-only counterpart to Wear OS `WearInformationRow` auto-stacking (DEVINF-0081). Both child [TextView]s keep
 * their own `textAlignment`/`textDirection` attributes so LTR and RTL rendering remain aligned (`DEVINF-0247`).
 */
class AdaptiveFieldPairLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : ViewGroup(context, attrs, defStyleAttr) {

    private val horizontalGapPx: Int = resources.getDimensionPixelSize(R.dimen.margin_small)
    private val verticalGapPx: Int = resources.getDimensionPixelSize(R.dimen.margin_tiny)

    var isStacked: Boolean = false
        private set

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val label = if (childCount == 2) getChildAt(0) as? TextView else null
        val value = if (childCount == 2) getChildAt(1) as? TextView else null
        if (label == null || value == null || label.visibility == View.GONE || value.visibility == View.GONE) {
            isStacked = false
            measureFallback(widthMeasureSpec, heightMeasureSpec)
            return
        }

        val widthMode = MeasureSpec.getMode(widthMeasureSpec)
        val widthSize = MeasureSpec.getSize(widthMeasureSpec)
        val availableWidth = (widthSize - paddingLeft - paddingRight).coerceAtLeast(0)
        val unspecified = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)

        label.measure(unspecified, unspecified)
        val labelSingleLineWidth = label.measuredWidth

        val valueText = value.text ?: ""
        val valueHasNewline = valueText.indexOf('\n') >= 0
        val valuePaddingX = value.compoundPaddingLeft + value.compoundPaddingRight
        val valueSingleLineWidth = ceil(Layout.getDesiredWidth(valueText, value.paint)).toInt() + valuePaddingX
        val valueWidestRun = ceil(value.widestUnbreakableRunPx(valueText)).toInt() + valuePaddingX

        val stacked = widthMode != MeasureSpec.UNSPECIFIED && SystemInfoFieldLayout.shouldStack(
            availableWidthPx = availableWidth,
            horizontalGapPx = horizontalGapPx,
            labelWidthPx = labelSingleLineWidth,
            valueWidthPx = valueSingleLineWidth,
            valueWidestRunPx = valueWidestRun,
            valueHasExplicitLineBreak = valueHasNewline,
        )
        isStacked = stacked

        val contentWidth: Int
        val contentHeight: Int
        if (stacked) {
            val fullWidthSpec = MeasureSpec.makeMeasureSpec(availableWidth, MeasureSpec.EXACTLY)
            label.measure(fullWidthSpec, unspecified)
            value.measure(fullWidthSpec, unspecified)
            contentWidth = availableWidth
            contentHeight = label.measuredHeight + verticalGapPx + value.measuredHeight
        } else {
            if (widthMode == MeasureSpec.UNSPECIFIED) {
                value.measure(unspecified, unspecified)
                contentWidth = labelSingleLineWidth + horizontalGapPx + value.measuredWidth
            } else {
                val valueWidth = (availableWidth - labelSingleLineWidth - horizontalGapPx).coerceAtLeast(0)
                value.measure(MeasureSpec.makeMeasureSpec(valueWidth, MeasureSpec.EXACTLY), unspecified)
                contentWidth = availableWidth
            }
            val labelBaseline = label.baseline
            val valueBaseline = value.baseline
            contentHeight = if (labelBaseline >= 0 && valueBaseline >= 0) {
                maxOf(labelBaseline, valueBaseline) +
                    maxOf(label.measuredHeight - labelBaseline, value.measuredHeight - valueBaseline)
            } else {
                maxOf(label.measuredHeight, value.measuredHeight)
            }
        }

        val measuredWidth = resolveSize(contentWidth + paddingLeft + paddingRight, widthMeasureSpec)
        val measuredHeight = resolveSize(contentHeight + paddingTop + paddingBottom, heightMeasureSpec)
        setMeasuredDimension(measuredWidth, measuredHeight)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val label = if (childCount == 2) getChildAt(0) as? TextView else null
        val value = if (childCount == 2) getChildAt(1) as? TextView else null
        if (label == null || value == null || label.visibility == View.GONE || value.visibility == View.GONE) {
            layoutFallback()
            return
        }

        val innerLeft = paddingLeft
        val innerTop = paddingTop
        val innerRight = r - l - paddingRight
        val innerHeight = (b - t - paddingTop - paddingBottom).coerceAtLeast(0)

        if (isStacked) {
            val totalHeight = label.measuredHeight + verticalGapPx + value.measuredHeight
            val labelTop = innerTop + ((innerHeight - totalHeight) / 2).coerceAtLeast(0)
            label.layout(innerLeft, labelTop, innerLeft + label.measuredWidth, labelTop + label.measuredHeight)
            val valueTop = labelTop + label.measuredHeight + verticalGapPx
            value.layout(innerLeft, valueTop, innerLeft + value.measuredWidth, valueTop + value.measuredHeight)
            return
        }

        val labelBaseline = label.baseline
        val valueBaseline = value.baseline
        val labelTop: Int
        val valueTop: Int
        if (labelBaseline >= 0 && valueBaseline >= 0) {
            val maxAscent = maxOf(labelBaseline, valueBaseline)
            val maxDescent = maxOf(label.measuredHeight - labelBaseline, value.measuredHeight - valueBaseline)
            val baselineY = innerTop + ((innerHeight - (maxAscent + maxDescent)) / 2).coerceAtLeast(0) + maxAscent
            labelTop = baselineY - labelBaseline
            valueTop = baselineY - valueBaseline
        } else {
            labelTop = innerTop + ((innerHeight - label.measuredHeight) / 2).coerceAtLeast(0)
            valueTop = innerTop + ((innerHeight - value.measuredHeight) / 2).coerceAtLeast(0)
        }

        if (layoutDirection == LAYOUT_DIRECTION_RTL) {
            val labelLeft = innerRight - label.measuredWidth
            label.layout(labelLeft, labelTop, innerRight, labelTop + label.measuredHeight)
            val valueRight = labelLeft - horizontalGapPx
            value.layout(valueRight - value.measuredWidth, valueTop, valueRight, valueTop + value.measuredHeight)
        } else {
            label.layout(innerLeft, labelTop, innerLeft + label.measuredWidth, labelTop + label.measuredHeight)
            val valueLeft = innerLeft + label.measuredWidth + horizontalGapPx
            value.layout(valueLeft, valueTop, valueLeft + value.measuredWidth, valueTop + value.measuredHeight)
        }
    }

    private fun measureFallback(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        var maxWidth = 0
        var totalHeight = 0
        var visibleCount = 0
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (child.visibility == View.GONE) continue
            measureChild(child, widthMeasureSpec, heightMeasureSpec)
            maxWidth = maxOf(maxWidth, child.measuredWidth)
            totalHeight += child.measuredHeight
            if (visibleCount > 0) totalHeight += verticalGapPx
            visibleCount++
        }
        setMeasuredDimension(
            resolveSize(maxWidth + paddingLeft + paddingRight, widthMeasureSpec),
            resolveSize(totalHeight + paddingTop + paddingBottom, heightMeasureSpec),
        )
    }

    private fun layoutFallback() {
        var top = paddingTop
        var visibleCount = 0
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (child.visibility == View.GONE) continue
            if (visibleCount > 0) top += verticalGapPx
            child.layout(paddingLeft, top, paddingLeft + child.measuredWidth, top + child.measuredHeight)
            top += child.measuredHeight
            visibleCount++
        }
    }
}
