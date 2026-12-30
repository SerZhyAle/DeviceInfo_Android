package com.sza.deviceinfo.wear.tile

import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DeviceParametersBuilders.DeviceParameters
import androidx.wear.protolayout.DeviceParametersBuilders.SCREEN_SHAPE_RECT
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.DimensionBuilders.sp
import androidx.wear.protolayout.DimensionBuilders.wrap
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.LayoutElementBuilders.Column
import androidx.wear.protolayout.LayoutElementBuilders.FontStyle
import androidx.wear.protolayout.LayoutElementBuilders.LayoutElement
import androidx.wear.protolayout.LayoutElementBuilders.Row
import androidx.wear.protolayout.LayoutElementBuilders.Spacer
import androidx.wear.protolayout.LayoutElementBuilders.Text
import androidx.wear.protolayout.ModifiersBuilders

/** The tile's colours as ARGB ints, resolved from the selected watch colour scheme by the service. */
internal data class StatusTilePalette(
    val background: Int,
    val label: Int,
    val value: Int,
    val title: Int,
    val elevated: Int,
    val buttonBackground: Int,
    val buttonText: Int
)

/** One reading line: [label] on the left, [value] on the right, drawn in the elevated colour when [elevated]. */
internal data class StatusTileRow(val label: String, val value: String, val elevated: Boolean = false)

/** Everything the layout draws. Already localised, so the layout holds no `Context`. */
internal data class StatusTileModel(
    val title: String,
    val rows: List<StatusTileRow>,
    val refreshLabel: String,
    val palette: StatusTilePalette
)

/**
 * The layout of the status tile (DEVINF-0110, DEVINF-0167): a title, four one-line readings and a Refresh button.
 *
 * Padding adapts to [DeviceParameters.getScreenShape]: round screens (and unknown shapes, as a safe fallback) use
 * fractional insets matching `WearScreenScaffold` horizontally, while rectangular/square screens use fixed insets
 * wide enough for the top reading row to clear the rounded display corners (DEVINF-0224). Each label carries a small
 * end padding so the overhang of its last glyph is not cut at the text bounds. In each reading row the label sits in an expanding start-aligned
 * box followed by a fixed gap, so values keep their units intact and labels ellipsize cleanly before touching the
 * reading even at `fontScale=1.3`. The Refresh button draws a 36 dp pill inside a 48 dp clickable touch container
 * (so the 48 dp target holds on every ProtoLayout schema version); a tap anywhere else opens the full watch screen.
 */
internal object StatusTileLayout {

    const val CLICK_OPEN_APP = "open_app"
    const val CLICK_REFRESH = "refresh"

    private const val ROUND_SIDE_PADDING_SHARE = 0.10f
    private const val ROUND_TOP_PADDING_SHARE = 0.08f
    private const val SQUARE_SIDE_PADDING_DP = 14f
    private const val SQUARE_TOP_PADDING_DP = 6f
    private const val TITLE_SIZE_SP = 12f
    private const val LABEL_SIZE_SP = 11f
    private const val VALUE_SIZE_SP = 12f
    private const val BUTTON_SIZE_SP = 12f
    private const val LABEL_VALUE_GAP_DP = 6f
    private const val ROW_GAP_DP = 2f
    private const val LABEL_END_BEARING_DP = 2f
    private const val BUTTON_PILL_HEIGHT_DP = 36f
    private const val BUTTON_RADIUS_DP = 18f
    private const val BUTTON_MIN_TARGET_HEIGHT_DP = 48f
    private const val BUTTON_SIDE_PADDING_DP = 14f

    fun build(
        model: StatusTileModel,
        device: DeviceParameters,
        packageName: String,
        activityClassName: String
    ): LayoutElement {
        val palette = model.palette
        val isSquare = device.screenShape == SCREEN_SHAPE_RECT
        val sidePadding = dp(if (isSquare) SQUARE_SIDE_PADDING_DP else device.screenWidthDp * ROUND_SIDE_PADDING_SHARE)
        val topPadding = dp(if (isSquare) SQUARE_TOP_PADDING_DP else device.screenHeightDp * ROUND_TOP_PADDING_SHARE)

        val content = Column.Builder()
            .setWidth(expand())
            .setHeight(wrap())
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .addContent(text(model.title, palette.title, TITLE_SIZE_SP, bold = true))
            .addContent(gap(ROW_GAP_DP))
        model.rows.forEach { row ->
            content.addContent(readingRow(row, palette)).addContent(gap(ROW_GAP_DP))
        }
        // The last row gap (2 dp) plus the centered 36 dp pill inside the 48 dp touch target (6 dp) gives an 8 dp visual gap.
        content.addContent(refreshButton(model, palette))

        return LayoutElementBuilders.Box.Builder()
            .setWidth(expand())
            .setHeight(expand())
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
            .setModifiers(
                ModifiersBuilders.Modifiers.Builder()
                    .setBackground(
                        ModifiersBuilders.Background.Builder().setColor(argb(palette.background)).build()
                    )
                    .setPadding(
                        ModifiersBuilders.Padding.Builder()
                            .setStart(sidePadding)
                            .setEnd(sidePadding)
                            .setTop(topPadding)
                            .setBottom(topPadding)
                            .build()
                    )
                    .setClickable(
                        ModifiersBuilders.Clickable.Builder()
                            .setId(CLICK_OPEN_APP)
                            .setOnClick(openApp(packageName, activityClassName))
                            .build()
                    )
                    .build()
            )
            .addContent(content.build())
            .build()
    }

    private fun readingRow(row: StatusTileRow, palette: StatusTilePalette): LayoutElement {
        val valueColor = if (row.elevated) palette.elevated else palette.value
        val labelContainer = LayoutElementBuilders.Box.Builder()
            .setWidth(expand())
            .setHeight(wrap())
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_START)
            .addContent(text(row.label, palette.label, LABEL_SIZE_SP, bold = false, endPaddingDp = LABEL_END_BEARING_DP))
            .build()
        return Row.Builder()
            .setWidth(expand())
            .setHeight(wrap())
            .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
            .addContent(labelContainer)
            .addContent(Spacer.Builder().setWidth(dp(LABEL_VALUE_GAP_DP)).build())
            .addContent(text(row.value, valueColor, VALUE_SIZE_SP, bold = true))
            .build()
    }

    private fun refreshButton(model: StatusTileModel, palette: StatusTilePalette): LayoutElement {
        val pill = LayoutElementBuilders.Box.Builder()
            .setWidth(wrap())
            .setHeight(dp(BUTTON_PILL_HEIGHT_DP))
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
            .setModifiers(
                ModifiersBuilders.Modifiers.Builder()
                    .setBackground(
                        ModifiersBuilders.Background.Builder()
                            .setColor(argb(palette.buttonBackground))
                            .setCorner(ModifiersBuilders.Corner.Builder().setRadius(dp(BUTTON_RADIUS_DP)).build())
                            .build()
                    )
                    .setPadding(
                        ModifiersBuilders.Padding.Builder()
                            .setStart(dp(BUTTON_SIDE_PADDING_DP))
                            .setEnd(dp(BUTTON_SIDE_PADDING_DP))
                            .build()
                    )
                    .build()
            )
            .addContent(text(model.refreshLabel, palette.buttonText, BUTTON_SIZE_SP, bold = true))
            .build()

        return LayoutElementBuilders.Box.Builder()
            .setWidth(wrap())
            .setHeight(dp(BUTTON_MIN_TARGET_HEIGHT_DP))
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
            .setModifiers(
                ModifiersBuilders.Modifiers.Builder()
                    .setClickable(
                        ModifiersBuilders.Clickable.Builder()
                            .setId(CLICK_REFRESH)
                            .setOnClick(ActionBuilders.LoadAction.Builder().build())
                            .build()
                    )
                    .build()
            )
            .addContent(pill)
            .build()
    }

    private fun openApp(packageName: String, activityClassName: String): ActionBuilders.Action =
        ActionBuilders.LaunchAction.Builder()
            .setAndroidActivity(
                ActionBuilders.AndroidActivity.Builder()
                    .setPackageName(packageName)
                    .setClassName(activityClassName)
                    .build()
            )
            .build()

    private fun gap(heightDp: Float): LayoutElement = Spacer.Builder().setHeight(dp(heightDp)).build()

    private fun text(
        value: String,
        color: Int,
        sizeSp: Float,
        bold: Boolean,
        endPaddingDp: Float = 0f
    ): LayoutElement =
        Text.Builder()
            .setText(value)
            .setModifiers(
                ModifiersBuilders.Modifiers.Builder()
                    .setPadding(ModifiersBuilders.Padding.Builder().setEnd(dp(endPaddingDp)).build())
                    .build()
            )
            .setMaxLines(1)
            .setOverflow(LayoutElementBuilders.TEXT_OVERFLOW_ELLIPSIZE_END)
            .setFontStyle(
                FontStyle.Builder()
                    .setSize(sp(sizeSp))
                    .setColor(argb(color))
                    .setWeight(
                        if (bold) LayoutElementBuilders.FONT_WEIGHT_BOLD else LayoutElementBuilders.FONT_WEIGHT_NORMAL
                    )
                    .build()
            )
            .build()
}
