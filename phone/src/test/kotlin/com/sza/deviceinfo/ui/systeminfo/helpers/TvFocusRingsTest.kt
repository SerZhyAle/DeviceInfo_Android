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
 * Pure JVM guards for Android TV focus-ring resources and descendant-focus helper logic (DEVINF-0261).
 */
class TvFocusRingsTest {

    private val resDir: File = findPhoneResDir()

    @Test
    fun `isDescendantOrSelf returns true for self and nested descendants`() {
        val root = Node("root")
        val child = Node("child", root)
        val grandChild = Node("grandChild", child)

        assertTrue(isDescendantOrSelf(root, root) { it.parent })
        assertTrue(isDescendantOrSelf(root, child) { it.parent })
        assertTrue(isDescendantOrSelf(root, grandChild) { it.parent })
    }

    @Test
    fun `isDescendantOrSelf returns false for null, unrelated node, and cyclic parents`() {
        val root = Node("root")
        val other = Node("other")
        val cycleA = Node("cycleA")
        val cycleB = Node("cycleB", cycleA)
        cycleA.parent = cycleB

        assertFalse(isDescendantOrSelf(root, null) { it.parent })
        assertFalse(isDescendantOrSelf(root, other) { it.parent })
        assertFalse(isDescendantOrSelf(root, cycleB) { it.parent })
    }

    @Test
    fun `focus_button_background includes focused, activated, and hovered 2dp stroke states`() {
        val doc = parseXml(File(resDir, "drawable/focus_button_background.xml"))
        val items = doc.getElementsByTagName("item")
        val stateItems = mutableMapOf<String, Element>()
        var defaultItem: Element? = null

        for (i in 0 until items.length) {
            val item = items.item(i) as? Element ?: continue
            when {
                item.getAttributeNS(ANDROID_NS, "state_focused") == "true" -> stateItems["state_focused"] = item
                item.getAttributeNS(ANDROID_NS, "state_activated") == "true" -> stateItems["state_activated"] = item
                item.getAttributeNS(ANDROID_NS, "state_hovered") == "true" -> stateItems["state_hovered"] = item
                !item.hasAttributes() -> defaultItem = item
            }
        }

        for (state in listOf("state_focused", "state_activated", "state_hovered")) {
            val item = stateItems[state]
            assertNotNull("Missing $state item in focus_button_background.xml", item)
            val stroke = firstChildByTag(item!!, "stroke")
            assertNotNull("Missing stroke in $state item", stroke)
            assertEquals("2dp", stroke!!.getAttributeNS(ANDROID_NS, "width"))
            assertEquals("@color/focus_button_stroke", stroke.getAttributeNS(ANDROID_NS, "color"))
        }

        assertNotNull("Missing default fallback item in focus_button_background.xml", defaultItem)
        val defaultSolid = firstChildByTag(defaultItem!!, "solid")
        assertNotNull("Missing solid in default fallback item", defaultSolid)
        assertEquals("@android:color/transparent", defaultSolid!!.getAttributeNS(ANDROID_NS, "color"))
    }

    @Test
    fun `focus_card_stroke maps focused and hovered states to focus_button_stroke`() {
        val doc = parseXml(File(resDir, "color/focus_card_stroke.xml"))
        val items = doc.getElementsByTagName("item")
        var focusedColor: String? = null
        var hoveredColor: String? = null
        var defaultColor: String? = null

        for (i in 0 until items.length) {
            val item = items.item(i) as? Element ?: continue
            when {
                item.getAttributeNS(ANDROID_NS, "state_focused") == "true" ->
                    focusedColor = item.getAttributeNS(ANDROID_NS, "color")
                item.getAttributeNS(ANDROID_NS, "state_hovered") == "true" ->
                    hoveredColor = item.getAttributeNS(ANDROID_NS, "color")
                !item.hasAttributeNS(ANDROID_NS, "state_focused") &&
                    !item.hasAttributeNS(ANDROID_NS, "state_hovered") ->
                    defaultColor = item.getAttributeNS(ANDROID_NS, "color")
            }
        }

        assertEquals("@color/focus_button_stroke", focusedColor)
        assertEquals("@color/focus_button_stroke", hoveredColor)
        assertEquals("@android:color/transparent", defaultColor)
    }

    @Test
    fun `about watch card uses stateful MaterialCardView stroke instead of foreground`() {
        val doc = parseXml(File(resDir, "layout/dialog_about.xml"))
        val card = findById(doc, "cardAboutWatchApp")

        assertEquals("com.google.android.material.card.MaterialCardView", card.tagName)
        assertEquals("true", card.getAttributeNS(ANDROID_NS, "focusable"))
        assertEquals("true", card.getAttributeNS(ANDROID_NS, "clickable"))
        assertEquals("@color/focus_card_stroke", card.getAttributeNS(APP_NS, "strokeColor"))
        assertEquals("2dp", card.getAttributeNS(APP_NS, "strokeWidth"))
        assertEquals("12dp", card.getAttributeNS(APP_NS, "cardCornerRadius"))
        assertFalse(
            "MaterialCardView overwrites android:foreground; remove it",
            card.hasAttributeNS(ANDROID_NS, "foreground"),
        )
    }

    @Test
    fun `portrait and landscape search views keep focus_button_background foreground`() {
        for (folder in listOf("layout", "layout-land")) {
            val doc = parseXml(File(resDir, "$folder/activity_system_info.xml"))
            val searchView = findById(doc, "systemInfoSearchView")
            assertEquals(
                "$folder search view foreground",
                "@drawable/focus_button_background",
                searchView.getAttributeNS(ANDROID_NS, "foreground"),
            )
        }
    }

    private fun parseXml(file: File): Document {
        assertTrue("Missing file: ${file.path}", file.isFile)
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
        }
        return factory.newDocumentBuilder().parse(file)
    }

    private fun findById(doc: Document, idName: String): Element {
        val nodes = doc.getElementsByTagName("*")
        for (i in 0 until nodes.length) {
            val element = nodes.item(i) as? Element ?: continue
            if (element.getAttributeNS(ANDROID_NS, "id") == "@+id/$idName") {
                return element
            }
        }
        error("Missing view @+id/$idName")
    }

    private fun firstChildByTag(parent: Element, tagName: String): Element? {
        val nodes = parent.getElementsByTagName(tagName)
        return if (nodes.length > 0) nodes.item(0) as? Element else null
    }

    private fun findPhoneResDir(): File {
        val candidates = listOf(File("src/main/res"), File("phone/src/main/res"))
        return candidates.firstOrNull { it.isDirectory }
            ?: error("Could not locate phone/src/main/res from ${File("").absolutePath}")
    }

    private class Node(
        @Suppress("unused") val name: String,
        var parent: Node? = null,
    )

    private companion object {
        const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
        const val APP_NS = "http://schemas.android.com/apk/res-auto"
    }
}
