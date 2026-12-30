package com.sza.deviceinfo.ui.common.widget

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.drawable.Drawable
import android.view.ContextThemeWrapper
import android.view.Menu
import android.view.View
import androidx.appcompat.widget.ActionMenuView
import androidx.appcompat.widget.PopupMenu
import androidx.appcompat.widget.Toolbar
import androidx.core.view.GravityCompat
import androidx.core.view.MenuItemCompat
import androidx.core.view.children

internal data class SubmenuChildState(
    val groupId: Int,
    val itemId: Int,
    val order: Int,
    val title: CharSequence?,
    val icon: Drawable?,
    var isVisible: Boolean,
    val isEnabled: Boolean,
    val isCheckable: Boolean,
    val isChecked: Boolean,
    val tooltipText: CharSequence?,
    val contentDescription: CharSequence?,
)

internal data class CapturedSubmenu(
    val parentItemId: Int,
    val children: MutableList<SubmenuChildState>,
)

/**
 * Opens nested overflow submenus on Android TV via a [GravityCompat.END] [PopupMenu] anchored to the toolbar's
 * overflow button using `actionOverflowMenuStyle` (DEVINF-0262).
 *
 * On 1080p TV (`smallestWidth = 540 dp < 720 dp`), AppCompat 1.7.1 uses `StandardMenuPopup`, whose
 * `onSubMenuSelected` builds the child popup without forwarding `mDropDownGravity` (leaving it `Gravity.START`)
 * while still adding `mAnchorView.width` to `horizontalOffset`, pushing nested submenus off the TV overscan inset
 * to the physical right display edge.
 *
 * Keeping each underlying `SubMenu` attached with all children hidden preserves the parent `>` submenu arrow,
 * top-level order, and `toolbar.menu.findItem(...)` lookup (e.g. `Ctrl+S`), while suppressing AppCompat's own
 * clipped submenu popup (`subMenu.hasVisibleItems() == false`). Uses public AppCompat APIs only.
 */
class TvOverflowSubmenuController internal constructor(
    private val toolbar: Toolbar,
    internal val submenus: Map<Int, CapturedSubmenu>,
    private val onLeafAction: (Int) -> Boolean,
) {
    private var activePopup: PopupMenu? = null

    /**
     * Updates visibility of a captured submenu item without modifying the underlying `toolbar.menu` `SubMenu`,
     * so AppCompat never opens a duplicate clipped submenu.
     */
    fun setItemVisible(itemId: Int, visible: Boolean): Boolean {
        for (submenu in submenus.values) {
            val child = submenu.children.firstOrNull { it.itemId == itemId }
            if (child != null) {
                child.isVisible = visible
                return true
            }
        }
        return false
    }

    /**
     * Closes the parent overflow popup and schedules the replacement [GravityCompat.END] submenu popup on the next
     * UI turn so the parent popup finishes dismissing cleanly first.
     */
    fun openSubmenu(parentItemId: Int): Boolean {
        val submenu = submenus[parentItemId] ?: return false
        if (submenu.children.none { it.isVisible }) return false
        toolbar.dismissPopupMenus()
        dismiss()
        toolbar.post {
            if (canShowWindow(toolbar)) {
                showSubmenuPopup(submenu)
            }
        }
        return true
    }

    internal fun buildSubmenuPopup(submenu: CapturedSubmenu): PopupMenu? {
        val visibleChildren = submenu.children.filter { it.isVisible }
        if (visibleChildren.isEmpty()) return null

        val anchor = findOverflowAnchor(toolbar)
        val popupContext = if (toolbar.popupTheme != 0) {
            ContextThemeWrapper(toolbar.context, toolbar.popupTheme)
        } else {
            toolbar.context
        }
        val popup = PopupMenu(
            popupContext,
            anchor,
            GravityCompat.END,
            androidx.appcompat.R.attr.actionOverflowMenuStyle,
            0,
        )
        visibleChildren.forEachIndexed { index, child ->
            val added = popup.menu.add(child.groupId, child.itemId, index, child.title)
            added.isEnabled = child.isEnabled
            added.isCheckable = child.isCheckable
            added.isChecked = child.isChecked
            added.icon = child.icon?.constantState?.newDrawable(popupContext.resources)?.mutate() ?: child.icon
            MenuItemCompat.setTooltipText(added, child.tooltipText)
            MenuItemCompat.setContentDescription(added, child.contentDescription)
        }
        if (shouldForceShowSubmenuIcons(visibleChildren)) {
            popup.setForceShowIcon(true)
        }
        popup.setOnMenuItemClickListener { clicked -> onLeafAction(clicked.itemId) }
        popup.setOnDismissListener {
            if (activePopup === popup) {
                activePopup = null
            }
        }
        return popup
    }

    private fun showSubmenuPopup(submenu: CapturedSubmenu) {
        val popup = buildSubmenuPopup(submenu) ?: return
        activePopup = popup
        popup.show()
    }

    fun dismiss() {
        activePopup?.dismiss()
        activePopup = null
    }

    companion object {
        fun attach(toolbar: Toolbar, onLeafAction: (Int) -> Boolean): TvOverflowSubmenuController? {
            val captured = captureAndHideSubmenus(toolbar.menu)
            if (captured.isEmpty()) return null
            return TvOverflowSubmenuController(toolbar, captured, onLeafAction)
        }

        internal fun captureAndHideSubmenus(menu: Menu): Map<Int, CapturedSubmenu> {
            val captured = LinkedHashMap<Int, CapturedSubmenu>()
            for (i in 0 until menu.size()) {
                val item = menu.getItem(i)
                if (!item.hasSubMenu()) continue
                val subMenu = item.subMenu ?: continue
                val children = mutableListOf<SubmenuChildState>()
                for (j in 0 until subMenu.size()) {
                    val child = subMenu.getItem(j)
                    children.add(
                        SubmenuChildState(
                            groupId = child.groupId,
                            itemId = child.itemId,
                            order = child.order,
                            title = child.title,
                            icon = child.icon,
                            isVisible = child.isVisible,
                            isEnabled = child.isEnabled,
                            isCheckable = child.isCheckable,
                            isChecked = child.isChecked,
                            tooltipText = MenuItemCompat.getTooltipText(child),
                            contentDescription = MenuItemCompat.getContentDescription(child),
                        ),
                    )
                    child.isVisible = false
                }
                captured[item.itemId] = CapturedSubmenu(item.itemId, children)
            }
            return captured
        }

        internal fun findOverflowAnchor(toolbar: Toolbar): View {
            val actionMenuView = toolbar.children.filterIsInstance<ActionMenuView>().firstOrNull()
            return actionMenuView?.children?.lastOrNull { it.visibility == View.VISIBLE }
                ?: actionMenuView
                ?: toolbar
        }

        internal fun shouldForceShowSubmenuIcons(children: List<SubmenuChildState>): Boolean =
            children.any { it.isVisible && it.icon != null }

        private fun canShowWindow(view: View): Boolean {
            if (!view.isAttachedToWindow || view.windowToken == null) return false
            var ctx: Context? = view.context
            while (ctx is ContextWrapper) {
                if (ctx is Activity) {
                    return !ctx.isFinishing && !ctx.isDestroyed
                }
                ctx = ctx.baseContext
            }
            return true
        }
    }
}
