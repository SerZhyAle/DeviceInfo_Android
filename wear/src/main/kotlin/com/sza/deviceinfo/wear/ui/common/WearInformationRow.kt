package com.sza.deviceinfo.wear.ui.common

import androidx.annotation.StringRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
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
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import com.sza.deviceinfo.wear.R
import timber.log.Timber

private val INFORMATION_ROW_VERTICAL_PADDING = 2.dp
private const val INFORMATION_ROW_COLUMNS = 2

// Wide enough that a right-aligned caption and a left-aligned value read as two items on a 192 dp
// glass, where the 2 dp vertical padding used as a gap fused "Light" and "0 lx" into one word.
private val INFORMATION_ROW_COLUMN_GAP = 8.dp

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
    gestures: WearInformationRowGestures = WearInformationRowGestures()
) {
    val label = stringResource(labelRes)
    val pair = "$label: $value"
    val description = listOfNotNull(pair, accessibilitySuffix).joinToString(". ")
    val clipboard = LocalClipboardManager.current
    val haptic = LocalHapticFeedback.current

    val copy = {
        clipboard.setText(AnnotatedString(gestures.copyText ?: pair))
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
    }
    val minimumTarget = dimensionResource(R.dimen.system_info_touch_target_min)
    val interactionModifier = modifier
        .fillMaxWidth()
        .sizeIn(minWidth = minimumTarget, minHeight = minimumTarget)
        .combinedClickable(
            onClick = gestures.onClick ?: copy,
            onLongClick = copy
        )

    val commonModifier = interactionModifier
        .padding(vertical = INFORMATION_ROW_VERTICAL_PADDING)
        .semantics(mergeDescendants = true) {
            contentDescription = description
            if (accessibilityState != null) stateDescription = accessibilityState
        }

    BoxWithConstraints(
        modifier = commonModifier,
        contentAlignment = Alignment.Center
    ) {
        val stacked = narrow || pairNeedsFullWidth(label, value, constraints)
        LaunchedEffect(label, stacked) {
            Timber.d("DEVINF-0081: information row caption=%s stacked=%b", label, stacked)
        }
        InformationRowContent(label, value, accentColor, stacked)
    }
}

@Composable
private fun pairNeedsFullWidth(label: String, value: String, constraints: Constraints): Boolean {
    if (!constraints.hasBoundedWidth) return false

    val columnWidth = with(LocalDensity.current) {
        (constraints.maxWidth - INFORMATION_ROW_COLUMN_GAP.roundToPx()).coerceAtLeast(0) / INFORMATION_ROW_COLUMNS
    }
    val captionWordWidth = longestWordWidth(label, MaterialTheme.typography.caption2)
    val valueWordWidth = longestWordWidth(value, MaterialTheme.typography.body2)
    return maxOf(captionWordWidth, valueWordWidth) > columnWidth
}

/** The narrowest width, in pixels, at which [text] still wraps only between words. */
@Composable
private fun longestWordWidth(text: String, style: TextStyle): Float {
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

@Composable
private fun InformationRowContent(label: String, value: String, accentColor: Color?, stacked: Boolean) {
    if (stacked) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.caption2,
                color = MaterialTheme.colors.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Text(
                text = value,
                style = MaterialTheme.typography.body2,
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
                style = MaterialTheme.typography.caption2,
                color = MaterialTheme.colors.onSurfaceVariant,
                textAlign = TextAlign.End,
                modifier = Modifier
                    .weight(1f)
                    .alignByBaseline()
            )
            Text(
                text = value,
                style = MaterialTheme.typography.body2,
                color = accentColor ?: Color.Unspecified,
                textAlign = TextAlign.Start,
                modifier = Modifier
                    .weight(1f)
                    .alignByBaseline()
            )
        }
    }
}
