package com.sza.deviceinfo.ui.systeminfo.helpers

import com.sza.deviceinfo.ui.systeminfo.model.SystemInfoListItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SystemInfoGridColumnsTest {

    @Test
    fun `portrait uses two equal columns at ordinary phone widths and steps down when narrow`() {
        assertEquals(2, SystemInfoGridColumns.spanCountFor(usableWidthPx = 1080, minTileWidthPx = 540, isLandscape = false))
        assertEquals(2, SystemInfoGridColumns.spanCountFor(usableWidthPx = 1236, minTileWidthPx = 540, isLandscape = false))
        assertEquals(1, SystemInfoGridColumns.spanCountFor(usableWidthPx = 960, minTileWidthPx = 540, isLandscape = false))
    }

    @Test
    fun `landscape caps at four columns and steps down when width or text scale cannot fit them`() {
        assertEquals(4, SystemInfoGridColumns.spanCountFor(usableWidthPx = 2400, minTileWidthPx = 540, isLandscape = true))
        assertEquals(4, SystemInfoGridColumns.spanCountFor(usableWidthPx = 2160, minTileWidthPx = 540, isLandscape = true))
        assertEquals(3, SystemInfoGridColumns.spanCountFor(usableWidthPx = 1920, minTileWidthPx = 540, isLandscape = true))
        assertEquals(2, SystemInfoGridColumns.spanCountFor(usableWidthPx = 2160, minTileWidthPx = 750, isLandscape = true))
        assertEquals(1, SystemInfoGridColumns.spanCountFor(usableWidthPx = 2160, minTileWidthPx = 1200, isLandscape = true))
    }

    @Test
    fun `non-positive width or tile minimum falls back to one column`() {
        assertEquals(1, SystemInfoGridColumns.spanCountFor(usableWidthPx = 0, minTileWidthPx = 540, isLandscape = false))
        assertEquals(1, SystemInfoGridColumns.spanCountFor(usableWidthPx = -10, minTileWidthPx = 540, isLandscape = true))
        assertEquals(1, SystemInfoGridColumns.spanCountFor(usableWidthPx = 1080, minTileWidthPx = 0, isLandscape = false))
    }

    @Test
    fun `a caption may break once so a long word does not cost a column`() {
        assertEquals(164, SystemInfoGridColumns.captionFloorPx(captionMinPx = 147, longestWordPx = 245))
        assertEquals(147, SystemInfoGridColumns.captionFloorPx(captionMinPx = 147, longestWordPx = 210))
        assertEquals(147, SystemInfoGridColumns.captionFloorPx(captionMinPx = 147, longestWordPx = 0))
    }

    @Test
    fun `an item is found by its group and label and not by its position`() {
        val items = listOf(
            header("device"),
            field("device", "Model"),
            field("device", "Brand"),
            header("battery"),
            field("battery", "Level"),
        )

        assertEquals(2, items.indexOfAnchor("f:device/Brand"))
        assertEquals(3, items.indexOfAnchor("h:battery"))
        assertNull(SystemInfoListItem.EmptyState("nothing").anchorKey())
    }

    @Test
    fun `a field that is no longer listed falls back to its group and a retired group restores nothing`() {
        val items = listOf(header("device"), field("device", "Model"), header("a/b"))

        assertEquals(0, items.indexOfAnchor("f:device/Brand"))
        assertEquals(2, items.indexOfAnchor("f:a/b/Label"))
        assertEquals(-1, items.indexOfAnchor("f:retired/Label"))
        assertEquals(-1, items.indexOfAnchor("h:retired"))
    }

    private fun header(stateKey: String) =
        SystemInfoListItem.SectionHeader(title = stateKey, stateKey = stateKey, count = 2, isExpanded = true, iconRes = null)

    private fun field(sectionKey: String, label: String) =
        SystemInfoListItem.Field(sectionKey = sectionKey, label = label, value = "v", isShaded = false)
}
