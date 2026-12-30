package com.sza.deviceinfo.wear.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp

/** Headroom left when shrinking text so font hinting/rounding does not push a word past its edge. */
internal const val WEAR_TEXT_SHRINK_MARGIN = 0.95f

/** Result of fitting a label that may sit beside or below a leading icon or marker. */
internal data class WearLeadingTextFit(val stacked: Boolean, val style: TextStyle)

/**
 * Scales [style] down so a word measured at [wordWidthPx] fits inside [availableWidthPx] with [shrinkMargin]
 * headroom, scaling `lineHeight` proportionally and dropping positive `letterSpacing`. Returns [style] unchanged
 * when the word already fits or inputs are non-finite, non-positive, or unspecified.
 */
internal fun scaleStyleToFitWord(
    style: TextStyle,
    wordWidthPx: Float,
    availableWidthPx: Int,
    shrinkMargin: Float = WEAR_TEXT_SHRINK_MARGIN,
): TextStyle {
    if (availableWidthPx <= 0 || !wordWidthPx.isFinite() || wordWidthPx <= availableWidthPx || !style.fontSize.isSp) {
        return style
    }
    val scale = (availableWidthPx / wordWidthPx) * shrinkMargin
    if (!scale.isFinite() || scale >= 1f || scale <= 0f) {
        return style
    }
    return style.copy(
        fontSize = style.fontSize * scale,
        lineHeight = if (style.lineHeight.isSp) style.lineHeight * scale else style.lineHeight,
        letterSpacing = if (style.letterSpacing.isSp && style.letterSpacing.value > 0f) 0.sp else style.letterSpacing,
    )
}

/**
 * Chooses whether a label with a leading element of width [leadWidthPx] stays beside it or stacks beneath it,
 * and shrinks [style] only when the longest word still exceeds the full [availableWidthPx].
 */
internal fun resolveLeadingTextFit(
    style: TextStyle,
    wordWidthPx: Float,
    availableWidthPx: Int,
    leadWidthPx: Int,
    shrinkMargin: Float = WEAR_TEXT_SHRINK_MARGIN,
): WearLeadingTextFit {
    if (leadWidthPx <= 0) {
        return WearLeadingTextFit(
            stacked = false,
            style = scaleStyleToFitWord(style, wordWidthPx, availableWidthPx, shrinkMargin),
        )
    }
    if (availableWidthPx <= 0 || !wordWidthPx.isFinite()) {
        return WearLeadingTextFit(stacked = false, style = style)
    }
    val besideLeadWidthPx = (availableWidthPx - leadWidthPx).coerceAtLeast(0)
    return when {
        wordWidthPx <= besideLeadWidthPx -> WearLeadingTextFit(stacked = false, style = style)
        wordWidthPx <= availableWidthPx -> WearLeadingTextFit(stacked = true, style = style)
        else -> WearLeadingTextFit(
            stacked = true,
            style = scaleStyleToFitWord(style, wordWidthPx, availableWidthPx, shrinkMargin),
        )
    }
}

/**
 * Returns [style] shrunk just enough so the longest word of [text] stays unbroken within [availableWidthPx],
 * with a one-step re-measure guard against non-linear font hinting at smaller pixel sizes.
 */
@Composable
internal fun fitTextStyleToWidth(text: String, style: TextStyle, availableWidthPx: Int): TextStyle {
    val wordWidth = longestWordWidth(text, style)
    val firstPass = scaleStyleToFitWord(style, wordWidth, availableWidthPx)
    if (firstPass == style) {
        return style
    }
    val shrunkWidth = longestWordWidth(text, firstPass)
    return if (shrunkWidth > availableWidthPx) {
        scaleStyleToFitWord(firstPass, shrunkWidth, availableWidthPx)
    } else {
        firstPass
    }
}

/**
 * Returns [style] shrunk just enough so the entire single-line [text] stays unbroken within
 * [availableWidthPx], with a one-step re-measure guard against non-linear font hinting.
 */
@Composable
internal fun fitSingleLineTextStyleToWidth(text: String, style: TextStyle, availableWidthPx: Int): TextStyle {
    val textWidth = singleLineWidth(text, style)
    val firstPass = scaleStyleToFitWord(style, textWidth, availableWidthPx)
    if (firstPass == style) {
        return style
    }
    val shrunkWidth = singleLineWidth(text, firstPass)
    return if (shrunkWidth > availableWidthPx) {
        scaleStyleToFitWord(firstPass, shrunkWidth, availableWidthPx)
    } else {
        firstPass
    }
}

/**
 * Resolves icon/marker stacking and text scaling so the longest word of [text] stays unbroken within
 * [availableWidthPx], with a one-step re-measure guard when shrinking is needed.
 */
@Composable
internal fun fitLeadingTextStyle(
    text: String,
    style: TextStyle,
    availableWidthPx: Int,
    leadWidthPx: Int,
): WearLeadingTextFit {
    val wordWidth = longestWordWidth(text, style)
    val firstPass = resolveLeadingTextFit(style, wordWidth, availableWidthPx, leadWidthPx)
    if (firstPass.style == style) {
        return firstPass
    }
    val shrunkWidth = longestWordWidth(text, firstPass.style)
    return if (shrunkWidth > availableWidthPx) {
        firstPass.copy(style = scaleStyleToFitWord(firstPass.style, shrunkWidth, availableWidthPx))
    } else {
        firstPass
    }
}
