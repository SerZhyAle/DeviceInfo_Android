package com.sza.deviceinfo.ui.systeminfo.helpers

import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.color.MaterialColors
import com.sza.deviceinfo.ui.common.widget.CollapsibleSectionHeader
import kotlin.math.roundToInt
import com.google.android.material.R as MaterialR

/**
 * The rule at the top edge of every group header that follows content (COLLAPSIBLE-GROUP section 10 item I), in the
 * theme's separator role. The headers of the first grid row stand directly under the page header and get none; in a
 * packed row the rule stands above each header of the row.
 */
class SystemInfoHeaderRule(context: android.content.Context) : RecyclerView.ItemDecoration() {

    private val height = context.resources.displayMetrics.density.roundToInt().coerceAtLeast(1).toFloat()
    private val paint = Paint().apply {
        color = MaterialColors.getColor(context, MaterialR.attr.colorOutlineVariant, 0)
    }

    override fun onDrawOver(canvas: Canvas, parent: RecyclerView, state: RecyclerView.State) {
        val grid = parent.layoutManager as? GridLayoutManager ?: return
        for (index in 0 until parent.childCount) {
            val child: View = parent.getChildAt(index)
            if (child !is CollapsibleSectionHeader) continue
            val position = parent.getChildAdapterPosition(child)
            if (position == RecyclerView.NO_POSITION) continue
            if (grid.spanSizeLookup.getSpanGroupIndex(position, grid.spanCount) == 0) continue
            val top = child.top + child.translationY
            canvas.drawRect(child.left.toFloat(), top, child.right.toFloat(), top + height, paint)
        }
    }
}
