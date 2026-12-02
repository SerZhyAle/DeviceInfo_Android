package com.sza.deviceinfo.util

import android.content.res.Resources
import android.text.TextPaint
import android.util.TypedValue
import android.view.View
import android.widget.TextView
import androidx.annotation.DimenRes
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnPreDraw
import androidx.core.view.updatePadding
import java.text.BreakIterator
import kotlin.math.ceil

/**
 * Applies system bar inset padding to this view to ensure edge-to-edge support.
 */
fun View.applySystemBarInsetPadding(
    applyLeft: Boolean = true,
    applyTop: Boolean = true,
    applyRight: Boolean = true,
    applyBottom: Boolean = true,
) {
    val initialLeft = paddingLeft
    val initialTop = paddingTop
    val initialRight = paddingRight
    val initialBottom = paddingBottom

    ViewCompat.setOnApplyWindowInsetsListener(this) { v, insets ->
        val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
        val cutout = insets.getInsets(WindowInsetsCompat.Type.displayCutout())

        val left = if (applyLeft) maxOf(systemBars.left, cutout.left) else 0
        val top = if (applyTop) maxOf(systemBars.top, cutout.top) else 0
        val right = if (applyRight) maxOf(systemBars.right, cutout.right) else 0
        val bottom = if (applyBottom) maxOf(systemBars.bottom, cutout.bottom) else 0

        v.updatePadding(
            left = initialLeft + left,
            top = initialTop + top,
            right = initialRight + right,
            bottom = initialBottom + bottom,
        )
        insets
    }
}

/**
 * Shrinks the text until its widest unbreakable run fits on one line, never below [minTextSizePx]
 * (carried from FMS_A S5045).
 */
fun TextView.keepLongestWordOnOneLine(minTextSizePx: Float) {
    val fitter = LongestWordFitter(minTextSizePx)
    removeOnLayoutChangeListener(fitter)
    addOnLayoutChangeListener(fitter)
}

private data class LongestWordFitter(
    val minTextSizePx: Float,
    val fitsHint: Boolean = false,
) : View.OnLayoutChangeListener {
    override fun onLayoutChange(
        view: View,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        oldLeft: Int,
        oldTop: Int,
        oldRight: Int,
        oldBottom: Int,
    ) {
        view.doOnPreDraw {
            val textView = view as? TextView ?: return@doOnPreDraw
            if (fitsHint) {
                textView.shrinkHintToWidth(minTextSizePx)
            } else {
                textView.shrinkLongestWordToWidth(minTextSizePx)
            }
        }
    }
}

private fun TextView.shrinkLongestWordToWidth(minTextSizePx: Float) {
    val available = width - totalPaddingLeft - totalPaddingRight
    if (available <= 0 || textSize <= minTextSizePx) return
    val probe = TextPaint(paint)
    var size = textSize
    while (size > minTextSizePx && probe.widestUnbreakableRun(text) > available) {
        size = (size - 1f).coerceAtLeast(minTextSizePx)
        probe.textSize = size
    }
    if (size < textSize) setTextSize(TypedValue.COMPLEX_UNIT_PX, size)
}

/**
 * Shrinks the hint until it fits the field on one line, never below [minTextSizePx]
 * (carried from FMS_A S5045).
 */
fun TextView.keepHintOnOneLine(minTextSizePx: Float) {
    val fitter = LongestWordFitter(minTextSizePx, fitsHint = true)
    removeOnLayoutChangeListener(fitter)
    addOnLayoutChangeListener(fitter)
}

private fun TextView.shrinkHintToWidth(minTextSizePx: Float) {
    val hintText = hint?.toString().orEmpty()
    val available = width - totalPaddingLeft - totalPaddingRight
    if (hintText.isEmpty() || available <= 0 || textSize <= minTextSizePx) return
    val probe = TextPaint(paint)
    var size = textSize
    while (size > minTextSizePx && probe.measureText(hintText) > available) {
        size = (size - 1f).coerceAtLeast(minTextSizePx)
        probe.textSize = size
    }
    if (size < textSize) setTextSize(TypedValue.COMPLEX_UNIT_PX, size)
}

/** Width in px of the widest run of [text] the line breaker cannot split, at this view's text size. */
internal fun TextView.widestUnbreakableRunPx(text: CharSequence): Float = TextPaint(paint).widestUnbreakableRun(text)

private fun TextPaint.widestUnbreakableRun(text: CharSequence): Float {
    val source = text.toString()
    val breaker = BreakIterator.getLineInstance().apply { setText(source) }
    var widest = 0f
    var start = breaker.first()
    var end = breaker.next()
    while (end != BreakIterator.DONE) {
        widest = maxOf(widest, measureText(source.substring(start, end).trimEnd()))
        start = end
        end = breaker.next()
    }
    return widest
}

/** The narrowest width the text can wrap into without a word being split, padding included. */
fun TextView.widestUnbreakableRunPx(): Int =
    ceil(paint.widestUnbreakableRun(text)).toInt() + compoundPaddingLeft + compoundPaddingRight

/**
 * A size floor that must not grow with the system font scale (carried from FMS_A S4788/S5045).
 *
 * An `sp` value is read as the same number of `dp`; any other unit has no font scale to ignore
 * and is returned as it is.
 */
fun Resources.dimenIgnoringFontScale(@DimenRes id: Int): Float {
    val value = TypedValue()
    getValue(id, value, true)
    if (value.type != TypedValue.TYPE_DIMENSION || value.complexUnit != TypedValue.COMPLEX_UNIT_SP) {
        return getDimension(id)
    }
    val number = TypedValue.complexToFloat(value.data)
    return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, number, displayMetrics)
}
