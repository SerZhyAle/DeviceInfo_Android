package com.sza.deviceinfo.wear.ui.common

import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ParagraphIntrinsics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.resolveDefaults
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import com.sza.deviceinfo.wear.R

private val INFORMATION_ROW_VERTICAL_PADDING = 2.dp
private const val INFORMATION_ROW_COLUMNS = 2

// Wide enough that a right-aligned caption and a left-aligned value read as two items on a 192 dp
// glass, where the 2 dp vertical padding used as a gap fused "Light" and "0 lx" into one word.
private val INFORMATION_ROW_COLUMN_GAP = 8.dp

private val INFORMATION_ROW_SHAPE = RoundedCornerShape(8.dp)
private val INFORMATION_ROW_MARKER_GAP = 6.dp

/**
 * What one information row's two gestures do, when either differs from the default.
 *
 * @param onClick what a tap does instead of copying. A row that declares one copies on long press.
 * @param copyText what to put in the clipboard instead of the rendered "label: value", for a row
 * whose visible value stands for content it does not itself show - a collapsed set showing its size.
 */
data class WearInformationRowGestures(
    val onClick: (() -> Unit)? = null,
    val copyText: String? = null
)

/**
 * A compact caption-value pair for watch-sized information screens.
 *
 * In the side-by-side layout, the caption and value meet at the row centre across an 8 dp gap. The
 * value wraps within its half so it stays close to the caption that explains it. When a word of
 * either one is wider than its half, the half would break it mid-word, so the pair stacks and that
 * word gets the full row width (carried from FMS_A S4738 in DEVINF-0081). Vertically the two
 * columns share a first baseline rather than a centre.
 *
 * DEVINF-0081 deliberate difference from upstream: preserves DeviceInfo's 48 dp minimum touch
 * target (`R.dimen.system_info_touch_target_min`, scaled by `WearInterfaceScaleScope`) and
 * `accessibilityState` (`stateDescription`) parameter for `EnumeratedRow`, and centers short rows
 * vertically inside the 48 dp target.
 *
 * DEVINF-0267 deliberate difference from upstream: accepts pre-measured [availableWidthPx] so
 * equal-height multi-column rows avoid nesting `BoxWithConstraints` inside `IntrinsicSize.Max`,
 * and accepts [keepValueUnbroken] so long dotted values stack and shrink cleanly without breaking
 * mid-segment.
 *
 * DEVINF-0266 deliberate difference from upstream: a copy is confirmed by a short "Copied" message,
 * the row draws its own card ([cardColor], [cardPadding]) so the press highlight follows the rounded
 * card, and [leadingMarker] shows the disclosure state of a row that opens a list.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun WearInformationRow(
    @StringRes labelRes: Int,
    value: String,
    modifier: Modifier = Modifier,
    accessibilitySuffix: String? = null,
    accessibilityState: String? = null,
    accentColor: Color? = null,
    narrow: Boolean = false,
    availableWidthPx: Int? = null,
    keepValueUnbroken: Boolean = false,
    gestures: WearInformationRowGestures = WearInformationRowGestures(),
    cardColor: Color? = null,
    cardPadding: PaddingValues = PaddingValues(),
    leadingMarker: (@Composable () -> Unit)? = null
) {
    val label = stringResource(labelRes)
    val pair = "$label: $value"
    val description = listOfNotNull(pair, accessibilitySuffix).joinToString(". ")
    val clipboard = LocalClipboardManager.current
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current
    val copiedMessage = stringResource(R.string.system_info_copied)

    val copy = {
        clipboard.setText(AnnotatedString(gestures.copyText ?: pair))
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        Toast.makeText(context, copiedMessage, Toast.LENGTH_SHORT).show()
    }
    val minimumTarget = dimensionResource(R.dimen.system_info_touch_target_min)
    // Clip and card come before the gesture, the card padding after it: the highlight covers the card.
    val interactionModifier = modifier
        .fillMaxWidth()
        .clip(INFORMATION_ROW_SHAPE)
        .then(if (cardColor != null) Modifier.background(cardColor) else Modifier)
        .combinedClickable(
            onClick = gestures.onClick ?: copy,
            onLongClick = copy
        )

    val commonModifier = interactionModifier
        .padding(cardPadding)
        .sizeIn(minWidth = minimumTarget, minHeight = minimumTarget)
        .padding(vertical = INFORMATION_ROW_VERTICAL_PADDING)
        .semantics(mergeDescendants = true) {
            contentDescription = description
            if (accessibilityState != null) stateDescription = accessibilityState
        }

    // A pre-measured width must not add a BoxWithConstraints: paired cards sit inside IntrinsicSize.Max.
    val content: @Composable (Int?) -> Unit = { widthPx ->
        if (widthPx != null) {
            MeasuredInformationRowContent(label, value, accentColor, narrow, widthPx, keepValueUnbroken)
        } else {
            BoxWithConstraints(contentAlignment = Alignment.Center) {
                MeasuredInformationRowContent(
                    label = label,
                    value = value,
                    accentColor = accentColor,
                    narrow = narrow,
                    availableWidthPx = if (constraints.hasBoundedWidth) constraints.maxWidth else null,
                    keepValueUnbroken = keepValueUnbroken
                )
            }
        }
    }

    Box(
        modifier = commonModifier,
        contentAlignment = Alignment.Center
    ) {
        if (leadingMarker == null) {
            content(availableWidthPx)
        } else {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                leadingMarker()
                Spacer(Modifier.width(INFORMATION_ROW_MARKER_GAP))
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    content(null)
                }
            }
        }
    }
}

@Composable
private fun MeasuredInformationRowContent(
    label: String,
    value: String,
    accentColor: Color?,
    narrow: Boolean,
    availableWidthPx: Int?,
    keepValueUnbroken: Boolean
) {
    val stacked = narrow || pairNeedsFullWidth(label, value, availableWidthPx, keepValueUnbroken)
    val labelStyle = if (stacked && availableWidthPx != null) {
        fitTextStyleToWidth(label, MaterialTheme.typography.caption2, availableWidthPx)
    } else {
        MaterialTheme.typography.caption2
    }
    val valueStyle = if (stacked && keepValueUnbroken && availableWidthPx != null) {
        fitSingleLineTextStyleToWidth(value, MaterialTheme.typography.body2, availableWidthPx)
    } else {
        MaterialTheme.typography.body2
    }
    InformationRowContent(label, value, accentColor, stacked, labelStyle, valueStyle)
}

@Composable
private fun pairNeedsFullWidth(
    label: String,
    value: String,
    availableWidthPx: Int?,
    keepValueUnbroken: Boolean
): Boolean {
    if (availableWidthPx == null) return false

    val columnWidth = with(LocalDensity.current) {
        (availableWidthPx - INFORMATION_ROW_COLUMN_GAP.roundToPx()).coerceAtLeast(0) / INFORMATION_ROW_COLUMNS
    }
    val captionWordWidth = longestWordWidth(label, MaterialTheme.typography.caption2)
    val valueWidth = if (keepValueUnbroken) {
        singleLineWidth(value, MaterialTheme.typography.body2)
    } else {
        longestWordWidth(value, MaterialTheme.typography.body2)
    }
    return maxOf(captionWordWidth, valueWidth) > columnWidth
}

/** The narrowest width, in pixels, at which [text] still wraps only between words. */
@Composable
internal fun longestWordWidth(text: String, style: TextStyle): Float {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val fontFamilyResolver = LocalFontFamilyResolver.current
    return remember(text, style, density, layoutDirection, fontFamilyResolver) {
        ParagraphIntrinsics(
            text = text,
            style = resolveDefaults(style, layoutDirection),
            density = density,
            fontFamilyResolver = fontFamilyResolver
        ).minIntrinsicWidth
    }
}

/** The width, in pixels, required to draw [text] on one unbroken line. */
@Composable
internal fun singleLineWidth(text: String, style: TextStyle): Float {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val fontFamilyResolver = LocalFontFamilyResolver.current
    return remember(text, style, density, layoutDirection, fontFamilyResolver) {
        ParagraphIntrinsics(
            text = text,
            style = resolveDefaults(style, layoutDirection),
            density = density,
            fontFamilyResolver = fontFamilyResolver
        ).maxIntrinsicWidth
    }
}

@Composable
private fun InformationRowContent(
    label: String,
    value: String,
    accentColor: Color?,
    stacked: Boolean,
    labelStyle: TextStyle,
    valueStyle: TextStyle,
) {
    if (stacked) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = label,
                style = labelStyle,
                color = MaterialTheme.colors.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Text(
                text = value,
                style = valueStyle,
                color = accentColor ?: Color.Unspecified,
                textAlign = TextAlign.Center
            )
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(INFORMATION_ROW_COLUMN_GAP)
        ) {
            Text(
                text = label,
                style = labelStyle,
                color = MaterialTheme.colors.onSurfaceVariant,
                textAlign = TextAlign.End,
                modifier = Modifier
                    .weight(1f)
                    .alignByBaseline()
            )
            Text(
                text = value,
                style = valueStyle,
                color = accentColor ?: Color.Unspecified,
                textAlign = TextAlign.Start,
                modifier = Modifier
                    .weight(1f)
                    .alignByBaseline()
            )
        }
    }
}
