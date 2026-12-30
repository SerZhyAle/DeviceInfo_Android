package com.sza.deviceinfo.ui.common.widget

import android.app.Application
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.widget.TextView
import com.sza.deviceinfo.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Unit and Robolectric layout tests for phone field row adaptive stacking (DEVINF-0213). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
// The inflated-row cases depend on real glyph widths; legacy graphics measures about one pixel per character.
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AdaptiveFieldPairLayoutTest {

    @Test
    fun `short label and short value stay inline`() {
        assertFalse(
            SystemInfoFieldLayout.shouldStack(
                availableWidthPx = 922,
                horizontalGapPx = 16,
                labelWidthPx = 140,
                valueWidthPx = 120,
                valueWidestRunPx = 120,
            ),
        )
    }

    @Test
    fun `long label and short single-line value stay inline when value fits`() {
        assertFalse(
            SystemInfoFieldLayout.shouldStack(
                availableWidthPx = 922,
                horizontalGapPx = 16,
                labelWidthPx = 700,
                valueWidthPx = 180,
                valueWidestRunPx = 180,
            ),
        )
    }

    @Test
    fun `EC-10 link bandwidth at 150 percent and fontScale 1_3 stacks vertically`() {
        assertTrue(
            SystemInfoFieldLayout.shouldStack(
                availableWidthPx = 922,
                horizontalGapPx = 16,
                labelWidthPx = 795,
                valueWidthPx = 520,
                valueWidestRunPx = 200,
            ),
        )
    }

    @Test
    fun `EC-10 IPv6 redacted value at 150 percent and fontScale 1_5 stacks even above 40 percent floor`() {
        assertTrue(
            SystemInfoFieldLayout.shouldStack(
                availableWidthPx = 922,
                horizontalGapPx = 16,
                labelWidthPx = 445,
                valueWidthPx = 480,
                valueWidestRunPx = 480,
            ),
        )
    }

    @Test
    fun `wrapping multi-word value squeezed below 40 percent width stacks vertically`() {
        assertTrue(
            SystemInfoFieldLayout.shouldStack(
                availableWidthPx = 1000,
                horizontalGapPx = 16,
                labelWidthPx = 600,
                valueWidthPx = 500,
                valueWidestRunPx = 150,
            ),
        )
    }

    @Test
    fun `wrapping multi-word value at or above 40 percent width with fitting words stays inline`() {
        assertFalse(
            SystemInfoFieldLayout.shouldStack(
                availableWidthPx = 1000,
                horizontalGapPx = 16,
                labelWidthPx = 500,
                valueWidthPx = 600,
                valueWidestRunPx = 150,
            ),
        )
    }

    @Test
    fun `label filling or exceeding available width stacks vertically`() {
        assertTrue(
            SystemInfoFieldLayout.shouldStack(
                availableWidthPx = 500,
                horizontalGapPx = 16,
                labelWidthPx = 510,
                valueWidthPx = 100,
                valueWidestRunPx = 100,
            ),
        )
    }

    @Test
    fun `explicit line break stacks in narrow column and stays inline in wide column`() {
        assertTrue(
            SystemInfoFieldLayout.shouldStack(
                availableWidthPx = 1000,
                horizontalGapPx = 16,
                labelWidthPx = 684,
                valueWidthPx = 200,
                valueWidestRunPx = 150,
                valueHasExplicitLineBreak = true,
            ),
        )
        assertFalse(
            SystemInfoFieldLayout.shouldStack(
                availableWidthPx = 1000,
                horizontalGapPx = 16,
                labelWidthPx = 500,
                valueWidthPx = 200,
                valueWidestRunPx = 150,
                valueHasExplicitLineBreak = true,
            ),
        )
    }

    @Test
    fun `non-positive available width does not stack`() {
        assertFalse(
            SystemInfoFieldLayout.shouldStack(
                availableWidthPx = 0,
                horizontalGapPx = 16,
                labelWidthPx = 200,
                valueWidthPx = 200,
                valueWidestRunPx = 200,
            ),
        )
        assertFalse(
            SystemInfoFieldLayout.shouldStack(
                availableWidthPx = -10,
                horizontalGapPx = 16,
                labelWidthPx = 200,
                valueWidthPx = 200,
                valueWidestRunPx = 200,
            ),
        )
    }

    @Test
    fun `wide inflated row lays out label and value horizontally in LTR`() {
        val (container, label, value) = inflateFieldPair("Type:", "Wi-Fi", View.LAYOUT_DIRECTION_LTR)
        measureAndLayout(container, widthPx = 1200)

        assertFalse(container.isStacked)
        assertTrue("Expected value right of label: ${value.left} vs ${label.right}", value.left >= label.right)
        assertTrue(
            "Expected vertical overlap: label=[${label.top},${label.bottom}] value=[${value.top},${value.bottom}]",
            label.top < value.bottom && value.top < label.bottom,
        )
    }

    @Test
    fun `narrow inflated row stacks link bandwidth vertically at full container width`() {
        val (container, label, value) = inflateFieldPair(
            "Link bandwidth (down / up):",
            "30000 / 12000 kbps",
            View.LAYOUT_DIRECTION_LTR,
        )
        measureAndLayout(container, widthPx = 240)

        assertTrue(container.isStacked)
        assertTrue("Expected value below label: ${value.top} vs ${label.bottom}", value.top >= label.bottom)
        assertEquals(container.width, label.width)
        assertEquals(container.width, value.width)
    }

    @Test
    fun `RTL horizontal row places label to the right of value and RTL narrow row stacks full width`() {
        val (wideContainer, wideLabel, wideValue) = inflateFieldPair("Type:", "Wi-Fi", View.LAYOUT_DIRECTION_RTL)
        measureAndLayout(wideContainer, widthPx = 1200)

        assertFalse(wideContainer.isStacked)
        assertTrue(
            "Expected RTL label right of value: ${wideLabel.left} vs ${wideValue.right}",
            wideLabel.left >= wideValue.right,
        )

        val (narrowContainer, narrowLabel, narrowValue) = inflateFieldPair(
            "Link bandwidth (down / up):",
            "30000 / 12000 kbps",
            View.LAYOUT_DIRECTION_RTL,
        )
        measureAndLayout(narrowContainer, widthPx = 240)

        assertTrue(narrowContainer.isStacked)
        assertTrue(
            "Expected RTL value below label: ${narrowValue.top} vs ${narrowLabel.bottom}",
            narrowValue.top >= narrowLabel.bottom,
        )
        assertEquals(narrowContainer.width, narrowLabel.width)
        assertEquals(narrowContainer.width, narrowValue.width)
    }

    private fun inflateFieldPair(
        labelText: String,
        valueText: String,
        direction: Int,
    ): Triple<AdaptiveFieldPairLayout, TextView, TextView> {
        val themedContext = ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.Theme_DeviceInfo)
        val row = LayoutInflater.from(themedContext).inflate(R.layout.item_system_info_field, null, false)
        val container = row.findViewById<AdaptiveFieldPairLayout>(R.id.fieldPairContainer)
        val label = row.findViewById<TextView>(R.id.tvFieldLabel)
        val value = row.findViewById<TextView>(R.id.tvFieldValue)
        label.text = labelText
        value.text = valueText
        container.layoutDirection = direction
        return Triple(container, label, value)
    }

    private fun measureAndLayout(container: AdaptiveFieldPairLayout, widthPx: Int) {
        val widthSpec = View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY)
        val heightSpec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        container.measure(widthSpec, heightSpec)
        container.layout(0, 0, container.measuredWidth, container.measuredHeight)
    }
}
