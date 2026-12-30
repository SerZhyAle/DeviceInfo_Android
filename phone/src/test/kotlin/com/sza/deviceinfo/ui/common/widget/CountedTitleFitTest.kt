package com.sza.deviceinfo.ui.common.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CountedTitleFitTest {

    @Test
    fun `separator is the space before a trailing count`() {
        assertEquals(13, CountedTitleFit.separatorIndex("Media & Audio (6)"))
        assertEquals(-1, CountedTitleFit.separatorIndex("Memory (RAM)"))
        assertEquals(-1, CountedTitleFit.separatorIndex("Device"))
    }

    @Test
    fun `title that fits keeps full width`() {
        assertEquals(1f, CountedTitleFit.scaleFor(256f, 200f))
    }

    @Test
    fun `slightly wide title is condensed`() {
        assertEquals(256f / 306f * 0.99f, CountedTitleFit.scaleFor(256f, 306f)!!, 0.0001f)
    }

    @Test
    fun `far too wide title gives up the glue`() {
        assertNull(CountedTitleFit.scaleFor(225f, 306f))
    }
}
