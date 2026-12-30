package com.sza.deviceinfo.ui.systeminfo.helpers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Document
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Guards the compact portrait overflow menu layout of [com.sza.deviceinfo.R.menu.menu_system_info] (DEVINF-0146):
 * top-level overflow height stays bounded while every action ID, shortcut, and submenu grouping remains intact.
 */
class SystemInfoMenuStructureTest {

    private val document: Document = parseMenuXml()

    @Test
    fun `top-level overflow menu stays compact on portrait phones`() {
        val topItems = directChildElements(document.documentElement, "item")
        val barItems = topItems.filter { it.getAttributeNS(APP_NS, "showAsAction") == "always" }
        val overflowItems = topItems.filter { it.getAttributeNS(APP_NS, "showAsAction") != "always" }
        val defaultVisibleOverflow = overflowItems.filter { it.getAttributeNS(ANDROID_NS, "visible") != "false" }

        assertEquals(listOf("@+id/action_help"), barItems.map { it.getAttributeNS(ANDROID_NS, "id") })
        assertTrue(
            "Expected at most 8 total top-level overflow items, got ${overflowItems.size}",
            overflowItems.size <= 8,
        )
        assertTrue(
            "Expected at most 7 default-visible top-level overflow items, got ${defaultVisibleOverflow.size}",
            defaultVisibleOverflow.size <= 7,
        )
    }

    @Test
    fun `all system info action IDs remain declared in menu_system_info`() {
        val allIds = collectAllItemIds(document.documentElement)
        val expectedIds = setOf(
            "@+id/action_help",
            "@+id/action_system_info_refresh",
            "@+id/action_system_info_live",
            "@+id/action_system_info_expand_collapse",
            "@+id/action_system_info_copy",
            "@+id/action_system_info_copy_full",
            "@+id/action_system_info_save",
            "@+id/action_system_info_share",
            "@+id/action_system_info_save_snapshot",
            "@+id/action_system_info_snapshots",
            "@+id/action_system_info_watch_reports",
            "@+id/action_system_info_display_check",
            "@+id/action_system_info_rerun_benchmarks",
            "@+id/action_system_info_interface_size",
            "@+id/action_system_info_color_theme",
            "@+id/action_system_info_notifications",
            "@+id/action_system_info_about",
        )
        assertTrue("Missing expected action IDs: ${expectedIds - allIds}", allIds.containsAll(expectedIds))
    }

    @Test
    fun `secondary actions are grouped under expected title-only submenus`() {
        val expectedSubmenus = mapOf(
            "@+id/action_system_info_menu_export" to listOf(
                "@+id/action_system_info_copy",
                "@+id/action_system_info_copy_full",
                "@+id/action_system_info_save",
                "@+id/action_system_info_share",
            ),
            "@+id/action_system_info_menu_tools" to listOf(
                "@+id/action_system_info_save_snapshot",
                "@+id/action_system_info_snapshots",
                "@+id/action_system_info_watch_reports",
                "@+id/action_system_info_display_check",
                "@+id/action_system_info_rerun_benchmarks",
            ),
            "@+id/action_system_info_menu_appearance" to listOf(
                "@+id/action_system_info_interface_size",
                "@+id/action_system_info_color_theme",
            ),
        )

        val topItems = directChildElements(document.documentElement, "item")
        for ((parentId, expectedChildren) in expectedSubmenus) {
            val parent = topItems.firstOrNull { it.getAttributeNS(ANDROID_NS, "id") == parentId }
            assertNotNull("Missing submenu parent $parentId", parent)
            parent!!
            assertFalse(
                "Submenu parent $parentId should remain title-only like its overflow siblings",
                parent.hasAttributeNS(ANDROID_NS, "icon"),
            )
            val submenu = directChildElements(parent, "menu").singleOrNull()
            assertNotNull("Expected a single nested <menu> inside $parentId", submenu)
            val childIds = directChildElements(submenu!!, "item").map { it.getAttributeNS(ANDROID_NS, "id") }
            assertEquals("Unexpected children under $parentId", expectedChildren, childIds)
        }
    }

    @Test
    fun `keyboard shortcuts and conditional visibility flags are preserved`() {
        val itemsById = collectAllItems(document.documentElement).associateBy { it.getAttributeNS(ANDROID_NS, "id") }

        val refresh = checkNotNull(itemsById["@+id/action_system_info_refresh"])
        assertEquals("r", refresh.getAttributeNS(ANDROID_NS, "alphabeticShortcut"))
        assertEquals("CTRL", refresh.getAttributeNS(ANDROID_NS, "alphabeticModifiers"))

        val save = checkNotNull(itemsById["@+id/action_system_info_save"])
        assertEquals("s", save.getAttributeNS(ANDROID_NS, "alphabeticShortcut"))
        assertEquals("CTRL", save.getAttributeNS(ANDROID_NS, "alphabeticModifiers"))

        val live = checkNotNull(itemsById["@+id/action_system_info_live"])
        assertEquals("true", live.getAttributeNS(ANDROID_NS, "checkable"))

        val copyFull = checkNotNull(itemsById["@+id/action_system_info_copy_full"])
        assertEquals("false", copyFull.getAttributeNS(ANDROID_NS, "visible"))

        val notifications = checkNotNull(itemsById["@+id/action_system_info_notifications"])
        assertEquals("false", notifications.getAttributeNS(ANDROID_NS, "visible"))
    }

    private fun parseMenuXml(): Document {
        val candidates = listOf(
            File("src/main/res/menu/menu_system_info.xml"),
            File("phone/src/main/res/menu/menu_system_info.xml"),
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: error("Could not locate menu_system_info.xml from ${File(".").absolutePath}")
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        }
        return factory.newDocumentBuilder().parse(file)
    }

    private fun directChildElements(parent: Element, tagName: String): List<Element> {
        val result = mutableListOf<Element>()
        val children = parent.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node is Element && node.tagName == tagName) result.add(node)
        }
        return result
    }

    private fun collectAllItems(root: Element): List<Element> {
        val result = mutableListOf<Element>()
        val nodes = root.getElementsByTagName("item")
        for (i in 0 until nodes.length) {
            val node = nodes.item(i)
            if (node is Element) result.add(node)
        }
        return result
    }

    private fun collectAllItemIds(root: Element): Set<String> =
        collectAllItems(root).mapNotNull { it.getAttributeNS(ANDROID_NS, "id").takeIf(String::isNotEmpty) }.toSet()

    private companion object {
        const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
        const val APP_NS = "http://schemas.android.com/apk/res-auto"
    }
}
