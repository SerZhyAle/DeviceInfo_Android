package com.sza.deviceinfo.ui.common.widget

import android.app.Application
import android.view.ContextThemeWrapper
import android.view.View
import androidx.appcompat.widget.ActionMenuView
import androidx.core.view.GravityCompat
import com.sza.deviceinfo.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Verifies Android TV overflow submenu capturing, visibility toggling, END-aligned popup creation, and anchor
 * selection for [TvOverflowSubmenuController] (DEVINF-0262).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class TvOverflowSubmenuControllerTest {

    private fun themedContext(): ContextThemeWrapper =
        ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.Theme_DeviceInfo)

    private fun menuItemIds(menu: android.view.Menu): List<Int> =
        (0 until menu.size()).map { menu.getItem(it).itemId }

    @Test
    fun `attach captures all three system info submenus while preserving parent arrows and Ctrl+S lookup`() {
        val toolbar = StandardToolbar(themedContext())
        toolbar.inflateMenu(R.menu.menu_system_info)
        val originalTopLevelIds = menuItemIds(toolbar.menu)

        val controller = TvOverflowSubmenuController.attach(toolbar) { false }
        assertNotNull(controller)
        controller!!

        val expectedParentIds = setOf(
            R.id.action_system_info_menu_export,
            R.id.action_system_info_menu_tools,
            R.id.action_system_info_menu_appearance,
        )
        assertEquals(expectedParentIds, controller.submenus.keys)

        val exportChildren = controller.submenus.getValue(R.id.action_system_info_menu_export).children
        assertEquals(
            listOf(
                R.id.action_system_info_copy,
                R.id.action_system_info_copy_full,
                R.id.action_system_info_save,
                R.id.action_system_info_share,
            ),
            exportChildren.map { it.itemId },
        )
        assertFalse(exportChildren.first { it.itemId == R.id.action_system_info_copy_full }.isVisible)

        val toolsChildren = controller.submenus.getValue(R.id.action_system_info_menu_tools).children
        assertEquals(
            listOf(
                R.id.action_system_info_save_snapshot,
                R.id.action_system_info_snapshots,
                R.id.action_system_info_watch_reports,
                R.id.action_system_info_display_check,
                R.id.action_system_info_rerun_benchmarks,
            ),
            toolsChildren.map { it.itemId },
        )

        val appearanceChildren = controller.submenus.getValue(R.id.action_system_info_menu_appearance).children
        assertEquals(
            listOf(
                R.id.action_system_info_interface_size,
                R.id.action_system_info_color_theme,
            ),
            appearanceChildren.map { it.itemId },
        )

        for (parentId in expectedParentIds) {
            val parentItem = toolbar.menu.findItem(parentId)
            assertNotNull(parentItem)
            assertTrue(parentItem!!.hasSubMenu())
            assertFalse(parentItem.subMenu!!.hasVisibleItems())
        }

        assertNotNull(toolbar.menu.findItem(R.id.action_system_info_save))
        assertEquals(originalTopLevelIds, menuItemIds(toolbar.menu))
    }

    @Test
    fun `setItemVisible toggles Copy full report in captured popup without re-enabling AppCompat submenu`() {
        val toolbar = StandardToolbar(themedContext())
        toolbar.inflateMenu(R.menu.menu_system_info)
        val controller = TvOverflowSubmenuController.attach(toolbar) { false }!!
        val exportSubmenu = controller.submenus.getValue(R.id.action_system_info_menu_export)

        assertTrue(controller.setItemVisible(R.id.action_system_info_copy_full, true))
        val popupWithSensitive = controller.buildSubmenuPopup(exportSubmenu)!!
        assertEquals(GravityCompat.END, popupWithSensitive.gravity)
        assertTrue(menuItemIds(popupWithSensitive.menu).contains(R.id.action_system_info_copy_full))
        assertFalse(toolbar.menu.findItem(R.id.action_system_info_menu_export)!!.subMenu!!.hasVisibleItems())

        assertTrue(controller.setItemVisible(R.id.action_system_info_copy_full, false))
        val popupMaskedOnly = controller.buildSubmenuPopup(exportSubmenu)!!
        assertFalse(menuItemIds(popupMaskedOnly.menu).contains(R.id.action_system_info_copy_full))
    }

    @Test
    fun `buildSubmenuPopup uses GravityCompat END, preserves icon policy, and dispatches leaf clicks`() {
        val toolbar = StandardToolbar(themedContext())
        toolbar.inflateMenu(R.menu.menu_system_info)
        val clickedIds = mutableListOf<Int>()
        val controller = TvOverflowSubmenuController.attach(toolbar) { itemId ->
            clickedIds.add(itemId)
            true
        }!!

        val toolsSubmenu = controller.submenus.getValue(R.id.action_system_info_menu_tools)
        val toolsPopup = controller.buildSubmenuPopup(toolsSubmenu)!!
        assertEquals(GravityCompat.END, toolsPopup.gravity)
        assertEquals(5, toolsPopup.menu.size())
        assertFalse(TvOverflowSubmenuController.shouldForceShowSubmenuIcons(toolsSubmenu.children))
        assertTrue(toolsPopup.menu.performIdentifierAction(R.id.action_system_info_snapshots, 0))
        assertEquals(listOf(R.id.action_system_info_snapshots), clickedIds)

        val exportSubmenu = controller.submenus.getValue(R.id.action_system_info_menu_export)
        val exportPopup = controller.buildSubmenuPopup(exportSubmenu)!!
        assertEquals(GravityCompat.END, exportPopup.gravity)
        assertEquals(3, exportPopup.menu.size())
        assertTrue(TvOverflowSubmenuController.shouldForceShowSubmenuIcons(exportSubmenu.children))

        val appearanceSubmenu = controller.submenus.getValue(R.id.action_system_info_menu_appearance)
        val appearancePopup = controller.buildSubmenuPopup(appearanceSubmenu)!!
        assertEquals(GravityCompat.END, appearancePopup.gravity)
        assertEquals(2, appearancePopup.menu.size())
        assertFalse(TvOverflowSubmenuController.shouldForceShowSubmenuIcons(appearanceSubmenu.children))
    }

    @Test
    fun `attach returns null when toolbar menu has no submenus`() {
        val toolbar = StandardToolbar(themedContext())
        toolbar.inflateMenu(R.menu.menu_help)

        val controller = TvOverflowSubmenuController.attach(toolbar) { false }
        assertNull(controller)
        assertTrue(toolbar.menu.findItem(R.id.action_help_open_site)!!.isVisible)
    }

    @Test
    fun `findOverflowAnchor prefers last visible child of ActionMenuView and falls back to toolbar`() {
        val context = themedContext()
        val bareToolbar = StandardToolbar(context)
        assertSame(bareToolbar, TvOverflowSubmenuController.findOverflowAnchor(bareToolbar))

        val toolbarWithMenu = StandardToolbar(context)
        val actionMenuView = ActionMenuView(context)
        val firstVisible = View(context).apply { visibility = View.VISIBLE }
        val lastVisible = View(context).apply { visibility = View.VISIBLE }
        val trailingGone = View(context).apply { visibility = View.GONE }
        actionMenuView.addView(firstVisible)
        actionMenuView.addView(lastVisible)
        actionMenuView.addView(trailingGone)
        toolbarWithMenu.addView(actionMenuView)

        assertSame(lastVisible, TvOverflowSubmenuController.findOverflowAnchor(toolbarWithMenu))
    }
}
