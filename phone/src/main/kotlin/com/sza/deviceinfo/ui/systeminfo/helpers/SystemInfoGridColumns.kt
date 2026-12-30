package com.sza.deviceinfo.ui.systeminfo.helpers

/**
 * Responsive equal-column grid calculation for collapsed System information group headers (DEVINF-0069,
 * COLLAPSIBLE-GROUP 1.3 permanent supported variant CANONR-0181).
 *
 * Orientation sets the ceiling (two columns in portrait, four in landscape), and available width together with the
 * text/interface-scaled minimum tile width can lower it so a tile always fits its disclosure marker, category glyph,
 * readable wrapped caption, and 48 dp copy button without clipping.
 *
 * DEVINF-0096 deliberate difference from upstream: the caption floor is two thirds of the longest title word, not the
 * whole word, so a long word may break once with a hyphen. With the whole word as the floor the Russian titles
 * lowered a 411 dp portrait phone to one column.
 * DEVINF-0170: that relaxation is for portrait only. Landscape has width to spare, so its floor is the whole word
 * and the grid gives up a column before a title breaks inside a word.
 * DEVINF-0240: `system_info_group_caption_min_width` is `74sp` so 130 % and 150 % portrait interface sizes on ~411 dp
 * phones switch to one full-width column instead of squeezing titles into ~58 dp, while 100 %/115 % portrait on
 * 411 dp, 100 % on 360 dp, and 4-column landscape grids keep their multi-column packing.
 *
 * Pure on purpose: no Android types, so the arithmetic is testable without a device.
 */
object SystemInfoGridColumns {
    const val SPAN_COUNT_PORTRAIT = 2
    const val SPAN_COUNT_LANDSCAPE = 4

    /** The narrowest caption column of a collapsed tile, in the units of the arguments. */
    fun captionFloorPx(captionMinPx: Int, longestWordPx: Int, isLandscape: Boolean = false): Int =
        maxOf(captionMinPx, if (isLandscape) longestWordPx else (longestWordPx * 2 + 2) / 3)

    fun spanCountFor(usableWidthPx: Int, minTileWidthPx: Int, isLandscape: Boolean): Int {
        val maxColumns = if (isLandscape) SPAN_COUNT_LANDSCAPE else SPAN_COUNT_PORTRAIT
        if (usableWidthPx <= 0 || minTileWidthPx <= 0) return 1
        return (usableWidthPx / minTileWidthPx).coerceIn(1, maxColumns)
    }
}
