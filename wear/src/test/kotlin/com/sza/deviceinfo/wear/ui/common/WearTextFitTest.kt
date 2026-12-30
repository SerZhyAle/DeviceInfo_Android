package com.sza.deviceinfo.wear.ui.common

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class WearTextFitTest {

    @Test
    fun `keeps label beside icon unchanged when longest word fits beside lead`() {
        val base = TextStyle(fontSize = 15.sp, lineHeight = 19.sp, letterSpacing = 0.2.sp)
        val result = resolveLeadingTextFit(
            style = base,
            wordWidthPx = 150f,
            availableWidthPx = 259,
            leadWidthPx = 66,
        )
        assertFalse(result.stacked)
        assertSame(base, result.style)
    }

    @Test
    fun `stacks label under icon without shrinking when word overflows beside icon but fits full width`() {
        val base = TextStyle(fontSize = 15.sp, lineHeight = 19.sp, letterSpacing = 0.2.sp)
        val result = resolveLeadingTextFit(
            style = base,
            wordWidthPx = 210f,
            availableWidthPx = 259,
            leadWidthPx = 66,
        )
        assertTrue(result.stacked)
        assertSame(base, result.style)
    }

    @Test
    fun `stacks and shrinks proportionally with positive letterSpacing cleared when word overflows full width`() {
        val base = TextStyle(fontSize = 15.sp, lineHeight = 19.sp, letterSpacing = 0.2.sp)
        val scale = (259f / 320f) * WEAR_TEXT_SHRINK_MARGIN
        val result = resolveLeadingTextFit(
            style = base,
            wordWidthPx = 320f,
            availableWidthPx = 259,
            leadWidthPx = 66,
        )
        assertTrue(result.stacked)
        assertEquals(15f * scale, result.style.fontSize.value, 0.001f)
        assertEquals(19f * scale, result.style.lineHeight.value, 0.001f)
        assertEquals(0.sp, result.style.letterSpacing)
    }

    @Test
    fun `keeps iconless label unstacked and unchanged when longest word fits`() {
        val base = TextStyle(fontSize = 15.sp, lineHeight = 19.sp, letterSpacing = 0.2.sp)
        val result = resolveLeadingTextFit(
            style = base,
            wordWidthPx = 220f,
            availableWidthPx = 259,
            leadWidthPx = 0,
        )
        assertFalse(result.stacked)
        assertSame(base, result.style)
    }

    @Test
    fun `shrinks iconless label proportionally without stacking when word overflows`() {
        val base = TextStyle(fontSize = 15.sp, lineHeight = 19.sp, letterSpacing = 0.2.sp)
        val scale = (259f / 310f) * WEAR_TEXT_SHRINK_MARGIN
        val result = resolveLeadingTextFit(
            style = base,
            wordWidthPx = 310f,
            availableWidthPx = 259,
            leadWidthPx = 0,
        )
        assertFalse(result.stacked)
        assertEquals(15f * scale, result.style.fontSize.value, 0.001f)
        assertEquals(19f * scale, result.style.lineHeight.value, 0.001f)
        assertEquals(0.sp, result.style.letterSpacing)
    }

    @Test
    fun `returns unstacked unchanged style for non-positive width, non-finite word width, or unspecified fontSize`() {
        val base = TextStyle(fontSize = 15.sp, lineHeight = 19.sp, letterSpacing = 0.2.sp)
        listOf(
            resolveLeadingTextFit(base, wordWidthPx = 310f, availableWidthPx = 0, leadWidthPx = 66),
            resolveLeadingTextFit(base, wordWidthPx = 310f, availableWidthPx = -10, leadWidthPx = 66),
            resolveLeadingTextFit(base, wordWidthPx = Float.NaN, availableWidthPx = 259, leadWidthPx = 66),
            resolveLeadingTextFit(base, wordWidthPx = Float.POSITIVE_INFINITY, availableWidthPx = 259, leadWidthPx = 66),
        ).forEach { result ->
            assertFalse(result.stacked)
            assertSame(base, result.style)
        }

        val unspecified = TextStyle(fontSize = TextUnit.Unspecified, lineHeight = 19.sp)
        assertSame(unspecified, scaleStyleToFitWord(unspecified, wordWidthPx = 310f, availableWidthPx = 259))
    }
}
