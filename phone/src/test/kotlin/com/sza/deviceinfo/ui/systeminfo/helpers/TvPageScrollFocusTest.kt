package com.sza.deviceinfo.ui.systeminfo.helpers

import android.app.Activity
import android.app.Application
import android.view.ContextThemeWrapper
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.sza.deviceinfo.R
import com.sza.deviceinfo.ui.common.widget.CollapsibleSectionHeader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Pure JVM and Robolectric tests for TV page-scroll focus selection, target resolution, and
 * pre-detach focus retention in [SystemInfoPageScrollFocus] (DEVINF-0215).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class TvPageScrollFocusTest {

    private fun themedContext(): ContextThemeWrapper =
        ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.Theme_DeviceInfo)

    @Test
    fun `selectTargetIndex picks bottom-most or top-most completely visible item and breaks grid ties by earliest index`() {
        val candidates = listOf(
            FocusableItemBounds(index = 0, top = -40, bottom = 60),   // partially clipped top
            FocusableItemBounds(index = 1, top = 60, bottom = 140),   // top full row, left
            FocusableItemBounds(index = 2, top = 60, bottom = 140),   // top full row, right
            FocusableItemBounds(index = 3, top = 160, bottom = 240),  // bottom full row, left
            FocusableItemBounds(index = 4, top = 160, bottom = 240),  // bottom full row, right
            FocusableItemBounds(index = 5, top = 260, bottom = 360),  // partially clipped bottom
        )

        assertEquals(
            3,
            SystemInfoPageScrollFocus.selectTargetIndex(
                candidates = candidates,
                viewportTop = 0,
                viewportBottom = 300,
                preferBottom = true,
            ),
        )
        assertEquals(
            1,
            SystemInfoPageScrollFocus.selectTargetIndex(
                candidates = candidates,
                viewportTop = 0,
                viewportBottom = 300,
                preferBottom = false,
            ),
        )
    }

    @Test
    fun `selectTargetIndex handles clipped-only items according to requireCompletelyVisible`() {
        val candidates = listOf(
            FocusableItemBounds(index = 0, top = -100, bottom = 120), // overlap 120, top -100, bottom 120
            FocusableItemBounds(index = 1, top = 120, bottom = 420),  // overlap 180, top 120, bottom 420
        )

        assertNull(
            SystemInfoPageScrollFocus.selectTargetIndex(
                candidates = candidates,
                viewportTop = 0,
                viewportBottom = 300,
                preferBottom = true,
                requireCompletelyVisible = true,
            ),
        )
        assertEquals(
            1,
            SystemInfoPageScrollFocus.selectTargetIndex(
                candidates = candidates,
                viewportTop = 0,
                viewportBottom = 300,
                preferBottom = true,
                requireCompletelyVisible = false,
            ),
        )
        assertEquals(
            0,
            SystemInfoPageScrollFocus.selectTargetIndex(
                candidates = candidates,
                viewportTop = 0,
                viewportBottom = 300,
                preferBottom = false,
                requireCompletelyVisible = false,
            ),
        )
    }

    @Test
    fun `selectTargetIndex tie-breaks intersecting items with equal edge by largest overlap`() {
        val downCandidates = listOf(
            FocusableItemBounds(index = 0, top = 200, bottom = 360), // overlap 100
            FocusableItemBounds(index = 1, top = 50, bottom = 360),  // overlap 250
        )
        assertEquals(
            1,
            SystemInfoPageScrollFocus.selectTargetIndex(
                candidates = downCandidates,
                viewportTop = 0,
                viewportBottom = 300,
                preferBottom = true,
            ),
        )

        val upCandidates = listOf(
            FocusableItemBounds(index = 0, top = -60, bottom = 100), // overlap 100
            FocusableItemBounds(index = 1, top = -60, bottom = 220), // overlap 220
        )
        assertEquals(
            1,
            SystemInfoPageScrollFocus.selectTargetIndex(
                candidates = upCandidates,
                viewportTop = 0,
                viewportBottom = 300,
                preferBottom = false,
            ),
        )
    }

    @Test
    fun `selectTargetIndex and isCompletelyVisible return null or false for empty, offscreen, or invalid viewport`() {
        val offscreen = listOf(
            FocusableItemBounds(index = 0, top = -100, bottom = 0),
            FocusableItemBounds(index = 1, top = 300, bottom = 400),
        )
        assertNull(SystemInfoPageScrollFocus.selectTargetIndex(emptyList(), 0, 300, preferBottom = true))
        assertNull(SystemInfoPageScrollFocus.selectTargetIndex(offscreen, 0, 300, preferBottom = true))
        assertNull(SystemInfoPageScrollFocus.selectTargetIndex(offscreen, 0, 0, preferBottom = false))
        assertNull(SystemInfoPageScrollFocus.selectTargetIndex(offscreen, 200, 100, preferBottom = true))

        assertTrue(SystemInfoPageScrollFocus.isCompletelyVisible(0, 300, 0, 300))
        assertFalse(SystemInfoPageScrollFocus.isCompletelyVisible(-1, 200, 0, 300))
        assertFalse(SystemInfoPageScrollFocus.isCompletelyVisible(100, 301, 0, 300))
        assertFalse(SystemInfoPageScrollFocus.isCompletelyVisible(0, 0, 100, 100))
    }

    @Test
    fun `findFocusableTarget returns toggleRow for header, root for field row, and null for empty state`() {
        val context = themedContext()
        val header = CollapsibleSectionHeader(context)
        val toggle = header.findViewById<View>(R.id.csh_toggleRow)
        assertSame(toggle, SystemInfoPageScrollFocus.findFocusableTarget(header))

        val fieldRow = FrameLayout(context).apply {
            isFocusable = true
            isEnabled = true
        }
        assertSame(fieldRow, SystemInfoPageScrollFocus.findFocusableTarget(fieldRow))

        val emptyState = LinearLayout(context).apply {
            isFocusable = false
        }
        assertNull(SystemInfoPageScrollFocus.findFocusableTarget(emptyState))
    }

    @Test
    fun `detaching focused row keeps focus inside visible RecyclerView items instead of toolbar Back button`() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val context = ContextThemeWrapper(activity, R.style.Theme_DeviceInfo)
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        val backButton = ImageButton(context).apply {
            id = View.generateViewId()
            isFocusable = true
            isFocusableInTouchMode = true
            layoutParams = LinearLayout.LayoutParams(64, 64)
        }
        val manager = GridLayoutManager(context, 1)
        val recyclerView = RecyclerView(context).apply {
            id = View.generateViewId()
            layoutManager = manager
            descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
            layoutParams = LinearLayout.LayoutParams(400, 300)
            adapter = FixedHeightAdapter(itemCount = 20, rowHeightPx = 100)
        }
        recyclerView.addOnChildAttachStateChangeListener(object : RecyclerView.OnChildAttachStateChangeListener {
            override fun onChildViewAttachedToWindow(view: View) = Unit

            override fun onChildViewDetachedFromWindow(view: View) {
                if (view.hasFocus()) {
                    SystemInfoPageScrollFocus.focusVisibleItem(
                        list = recyclerView,
                        preferBottom = true,
                        requireCompletelyVisible = false,
                        excludeItemView = view,
                    )
                }
            }
        })
        root.addView(backButton)
        root.addView(recyclerView)
        activity.setContentView(root)

        val widthSpec = View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY)
        val heightSpec = View.MeasureSpec.makeMeasureSpec(364, View.MeasureSpec.EXACTLY)
        root.measure(widthSpec, heightSpec)
        root.layout(0, 0, 400, 364)

        val firstItem = recyclerView.findViewHolderForAdapterPosition(0)?.itemView
        assertNotNull(firstItem)
        assertTrue(firstItem!!.requestFocus())
        assertTrue(firstItem.isFocused)

        // Scroll past row 0 so GridLayoutManager detaches and recycles it.
        recyclerView.scrollBy(0, 250)

        assertFalse("Focus must not jump to the Back button", backButton.isFocused)
        val newFocus = recyclerView.findFocus()
        assertNotNull("Focus must stay inside RecyclerView after recycling row 0", newFocus)
        val containing = recyclerView.findContainingItemView(newFocus!!)
        assertNotNull(containing)
        assertTrue(
            "Newly focused row must intersect the visible viewport",
            manager.getDecoratedBottom(containing!!) > recyclerView.paddingTop &&
                manager.getDecoratedTop(containing) < recyclerView.height - recyclerView.paddingBottom,
        )
    }

    private class FixedHeightAdapter(
        private val itemCount: Int,
        private val rowHeightPx: Int,
    ) : RecyclerView.Adapter<FixedHeightAdapter.RowViewHolder>() {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RowViewHolder {
            val view = FrameLayout(parent.context).apply {
                isFocusable = true
                isFocusableInTouchMode = true
                isEnabled = true
                layoutParams = RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    rowHeightPx,
                )
            }
            return RowViewHolder(view)
        }

        override fun onBindViewHolder(holder: RowViewHolder, position: Int) {
            holder.itemView.tag = position
        }

        override fun getItemCount(): Int = itemCount

        class RowViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView)
    }
}
