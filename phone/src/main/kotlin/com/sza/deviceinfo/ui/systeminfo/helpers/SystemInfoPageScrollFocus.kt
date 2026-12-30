package com.sza.deviceinfo.ui.systeminfo.helpers

import android.view.View
import androidx.recyclerview.widget.RecyclerView
import com.sza.deviceinfo.R

/**
 * Decorated vertical bounds of a focusable child currently attached inside the report [RecyclerView].
 */
internal data class FocusableItemBounds(
    val index: Int,
    val top: Int,
    val bottom: Int,
)

/**
 * Pure selection math and view helpers that keep Android TV / D-pad focus on a visible report row
 * during Page/Channel scrolling so detaching a recycled item never drops focus onto the toolbar Back
 * arrow (DEVINF-0215).
 */
internal object SystemInfoPageScrollFocus {

    /**
     * Picks the candidate index to focus inside `[viewportTop, viewportBottom]`.
     *
     * Prefers completely visible items: the bottom-most row when [preferBottom] is true or the
     * top-most row otherwise, breaking multi-column grid ties by earliest [candidates] order
     * (left-most item). When no item fits completely and [requireCompletelyVisible] is false, falls
     * back to intersecting items, preferring the farthest edge in the target direction and then the
     * largest visible overlap.
     */
    fun selectTargetIndex(
        candidates: List<FocusableItemBounds>,
        viewportTop: Int,
        viewportBottom: Int,
        preferBottom: Boolean,
        requireCompletelyVisible: Boolean = false,
    ): Int? {
        if (candidates.isEmpty() || viewportBottom <= viewportTop) return null

        val completelyVisible = candidates.filter {
            isCompletelyVisible(it.top, it.bottom, viewportTop, viewportBottom)
        }
        if (completelyVisible.isNotEmpty()) {
            var best = completelyVisible.first()
            for (i in 1 until completelyVisible.size) {
                val current = completelyVisible[i]
                val isBetter = if (preferBottom) {
                    current.bottom > best.bottom
                } else {
                    current.top < best.top
                }
                if (isBetter) best = current
            }
            return best.index
        }

        if (requireCompletelyVisible) return null

        val intersecting = candidates.filter { it.bottom > viewportTop && it.top < viewportBottom }
        if (intersecting.isEmpty()) return null

        var best = intersecting.first()
        var bestOverlap = visibleOverlap(best, viewportTop, viewportBottom)
        for (i in 1 until intersecting.size) {
            val current = intersecting[i]
            val currentOverlap = visibleOverlap(current, viewportTop, viewportBottom)
            val isBetter = if (preferBottom) {
                current.bottom > best.bottom ||
                    (current.bottom == best.bottom && currentOverlap > bestOverlap)
            } else {
                current.top < best.top ||
                    (current.top == best.top && currentOverlap > bestOverlap)
            }
            if (isBetter) {
                best = current
                bestOverlap = currentOverlap
            }
        }
        return best.index
    }

    /** Returns true when `[itemTop, itemBottom]` fits completely within a non-empty viewport. */
    fun isCompletelyVisible(
        itemTop: Int,
        itemBottom: Int,
        viewportTop: Int,
        viewportBottom: Int,
    ): Boolean = viewportBottom > viewportTop && itemTop >= viewportTop && itemBottom <= viewportBottom

    /**
     * Resolves the focusable interactive view inside a report list item (`csh_toggleRow` for
     * section headers, the item root for field rows, or `null` for non-focusable empty states).
     */
    fun findFocusableTarget(itemView: View): View? {
        val toggle = itemView.findViewById<View>(R.id.csh_toggleRow)
        if (toggle != null && toggle.isFocusable && toggle.isEnabled && toggle.visibility == View.VISIBLE) {
            return toggle
        }
        if (itemView.isFocusable && itemView.isEnabled && itemView.visibility == View.VISIBLE) {
            return itemView
        }
        return null
    }

    /**
     * Moves focus to a visible focusable item inside [list]. Returns `true` if focus is on the
     * selected target (or successfully requested), `false` if no eligible target exists or
     * [onlyIfDifferentFromItemView] already matches the selected row.
     */
    fun focusVisibleItem(
        list: RecyclerView,
        preferBottom: Boolean,
        requireCompletelyVisible: Boolean = false,
        excludeItemView: View? = null,
        onlyIfDifferentFromItemView: View? = null,
    ): Boolean {
        val manager = list.layoutManager ?: return false
        val viewportTop = list.paddingTop
        val viewportBottom = (list.height - list.paddingBottom).coerceAtLeast(viewportTop)
        if (viewportBottom <= viewportTop) return false

        val childCount = list.childCount
        val candidates = ArrayList<FocusableItemBounds>(childCount)
        val targets = arrayOfNulls<View>(childCount)
        for (i in 0 until childCount) {
            val child = list.getChildAt(i) ?: continue
            if (child === excludeItemView) continue
            val target = findFocusableTarget(child) ?: continue
            targets[i] = target
            candidates.add(
                FocusableItemBounds(
                    index = i,
                    top = manager.getDecoratedTop(child),
                    bottom = manager.getDecoratedBottom(child),
                ),
            )
        }

        val selectedIndex = selectTargetIndex(
            candidates = candidates,
            viewportTop = viewportTop,
            viewportBottom = viewportBottom,
            preferBottom = preferBottom,
            requireCompletelyVisible = requireCompletelyVisible,
        ) ?: return false

        val selectedItemView = list.getChildAt(selectedIndex) ?: return false
        if (onlyIfDifferentFromItemView != null && selectedItemView === onlyIfDifferentFromItemView) {
            return false
        }
        val target = targets[selectedIndex] ?: return false
        return if (target.isFocused) true else target.requestFocus()
    }

    private fun visibleOverlap(
        bounds: FocusableItemBounds,
        viewportTop: Int,
        viewportBottom: Int,
    ): Int = (minOf(bounds.bottom, viewportBottom) - maxOf(bounds.top, viewportTop)).coerceAtLeast(0)
}
