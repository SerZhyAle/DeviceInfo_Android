package com.sza.deviceinfo.wear.tile

import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DeviceParametersBuilders.DeviceParameters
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
 * The round-screen layout of the status tile (DEVINF-0110): a title, four one-line readings and a Refresh button.
 *
 * Clipping is held down three ways: every text is one line, ellipsised at the end; the side padding is a share of
 * the screen width, so a small round watch gets a narrower column than a large one; and the sizes are small enough
 * that title, four rows and the button fit the height of a 192 dp round screen. The refresh button asks the system
 * for a new tile (a [ActionBuilders.LoadAction]); a tap anywhere else opens the full watch screen.
 */
internal object StatusTileLayout {

    const val CLICK_OPEN_APP = "open_app"
    const val CLICK_REFRESH = "refresh"

    private const val SIDE_PADDING_SHARE = 0.14f
    private const val TOP_PADDING_SHARE = 0.09f
    private const val TITLE_SIZE_SP = 12f
    private const val LABEL_SIZE_SP = 11f
    private const val VALUE_SIZE_SP = 12f
    private const val BUTTON_SIZE_SP = 12f
    private const val ROW_GAP_DP = 3f
    private const val BUTTON_RADIUS_DP = 14f
    private const val BUTTON_MIN_HEIGHT_DP = 32f
    private const val BUTTON_SIDE_PADDING_DP = 14f
    private const val BUTTON_TOP_GAP_DP = 6f

    fun build(
        model: StatusTileModel,
        device: DeviceParameters,
        packageName: String,
        activityClassName: String
    ): LayoutElement {
        val palette = model.palette
        val sidePadding = dp(device.screenWidthDp * SIDE_PADDING_SHARE)
        val topPadding = dp(device.screenHeightDp * TOP_PADDING_SHARE)

        val content = Column.Builder()
            .setWidth(expand())
            .setHeight(wrap())
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .addContent(text(model.title, palette.title, TITLE_SIZE_SP, bold = true))
            .addContent(gap(ROW_GAP_DP))
        model.rows.forEach { row ->
            content.addContent(readingRow(row, palette)).addContent(gap(ROW_GAP_DP))
        }
        content.addContent(gap(BUTTON_TOP_GAP_DP)).addContent(refreshButton(model, palette))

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
        return Row.Builder()
            .setWidth(expand())
            .setHeight(wrap())
            .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
            .addContent(text(row.label, palette.label, LABEL_SIZE_SP, bold = false))
            .addContent(Spacer.Builder().setWidth(expand()).build())
            .addContent(text(row.value, valueColor, VALUE_SIZE_SP, bold = true))
            .build()
    }

    private fun refreshButton(model: StatusTileModel, palette: StatusTilePalette): LayoutElement =
        LayoutElementBuilders.Box.Builder()
            .setWidth(wrap())
            .setHeight(dp(BUTTON_MIN_HEIGHT_DP))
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
                    .setClickable(
                        ModifiersBuilders.Clickable.Builder()
                            .setId(CLICK_REFRESH)
                            .setOnClick(ActionBuilders.LoadAction.Builder().build())
                            .build()
                    )
                    .build()
            )
            .addContent(text(model.refreshLabel, palette.buttonText, BUTTON_SIZE_SP, bold = true))
            .build()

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

    private fun text(value: String, color: Int, sizeSp: Float, bold: Boolean): LayoutElement =
        Text.Builder()
            .setText(value)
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
