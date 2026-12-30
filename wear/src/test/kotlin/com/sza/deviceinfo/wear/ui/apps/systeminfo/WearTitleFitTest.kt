package com.sza.deviceinfo.wear.ui.apps.systeminfo

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class WearTitleFitTest {

    @Test
    fun `leaves style unchanged when longest word already fits`() {
        val base = TextStyle(fontSize = 20.sp, lineHeight = 24.sp, letterSpacing = 0.2.sp)
        assertSame(base, scaleStyleToFitWord(base, wordWidthPx = 180f, availableWidthPx = 290))
        assertSame(base, scaleStyleToFitWord(base, wordWidthPx = 290f, availableWidthPx = 290))
    }

    @Test
    fun `leaves style unchanged on non-positive width, non-finite word width, or unspecified font size`() {
        val base = TextStyle(fontSize = 20.sp, lineHeight = 24.sp, letterSpacing = 0.2.sp)
        assertSame(base, scaleStyleToFitWord(base, wordWidthPx = 312f, availableWidthPx = 0))
        assertSame(base, scaleStyleToFitWord(base, wordWidthPx = 312f, availableWidthPx = -10))
        assertSame(base, scaleStyleToFitWord(base, wordWidthPx = Float.NaN, availableWidthPx = 290))
        assertSame(base, scaleStyleToFitWord(base, wordWidthPx = Float.POSITIVE_INFINITY, availableWidthPx = 290))

        val unspecified = TextStyle(fontSize = TextUnit.Unspecified, lineHeight = 24.sp)
        assertSame(unspecified, scaleStyleToFitWord(unspecified, wordWidthPx = 312f, availableWidthPx = 290))
    }

    @Test
    fun `shrinks fontSize and lineHeight proportionally and clears positive letterSpacing when word overflows`() {
        val base = TextStyle(fontSize = 20.sp, lineHeight = 24.sp, letterSpacing = 0.2.sp)

        val enScale = (290f / 312f) * 0.95f
        val enResult = scaleStyleToFitWord(base, wordWidthPx = 312f, availableWidthPx = 290)
        assertEquals(20f * enScale, enResult.fontSize.value, 0.001f)
        assertEquals(24f * enScale, enResult.lineHeight.value, 0.001f)
        assertEquals(0.sp, enResult.letterSpacing)

        val deScale = (235f / 555f) * 0.95f
        val deResult = scaleStyleToFitWord(base, wordWidthPx = 555f, availableWidthPx = 235)
        assertEquals(20f * deScale, deResult.fontSize.value, 0.001f)
        assertEquals(24f * deScale, deResult.lineHeight.value, 0.001f)
        assertEquals(0.sp, deResult.letterSpacing)
    }

    @Test
    fun `preserves unspecified lineHeight and negative or unspecified letterSpacing when shrinking`() {
        val negativeTracking = TextStyle(
            fontSize = 20.sp,
            lineHeight = TextUnit.Unspecified,
            letterSpacing = (-0.5).sp,
        )
        val scale = (200f / 400f) * 0.95f
        val negativeResult = scaleStyleToFitWord(negativeTracking, wordWidthPx = 400f, availableWidthPx = 200)
        assertEquals(20f * scale, negativeResult.fontSize.value, 0.001f)
        assertEquals(TextUnit.Unspecified, negativeResult.lineHeight)
        assertEquals((-0.5).sp, negativeResult.letterSpacing)

        val unspecifiedTracking = TextStyle(
            fontSize = 20.sp,
            lineHeight = TextUnit.Unspecified,
            letterSpacing = TextUnit.Unspecified,
        )
        val unspecifiedResult = scaleStyleToFitWord(unspecifiedTracking, wordWidthPx = 400f, availableWidthPx = 200)
        assertEquals(20f * scale, unspecifiedResult.fontSize.value, 0.001f)
        assertEquals(TextUnit.Unspecified, unspecifiedResult.lineHeight)
        assertEquals(TextUnit.Unspecified, unspecifiedResult.letterSpacing)
    }
}
