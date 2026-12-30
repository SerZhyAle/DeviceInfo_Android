package com.sza.deviceinfo.ui.systeminfo.helpers

import com.sza.deviceinfo.util.LTR_ISOLATE_START
import com.sza.deviceinfo.util.POP_DIRECTIONAL_ISOLATE
import com.sza.deviceinfo.util.ltrIsolate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Document
import org.w3c.dom.Element
import java.io.File
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Guards phone RTL/BiDi isolation and alignment rules (DEVINF-0247): About dialog version tokens
 * stay wrapped in Unicode LTR isolates, Arabic companion prose separates `و` and isolates `Wi-Fi`,
 * and layout XMLs keep subtitles, labels, values, and URLs anchored properly in RTL locales.
 */
class RtlBidiLayoutTest {

    private val resDir: File = findPhoneResDir()

    @Test
    fun `ltrIsolate wraps non-empty text in UAX 9 directional isolates`() {
        assertEquals(
            "\u20662.61.1100.000-DEBUG\u2069",
            ltrIsolate("2.61.1100.000-DEBUG"),
        )
        assertEquals(
            "${LTR_ISOLATE_START}26.11.10.00.0${POP_DIRECTIONAL_ISOLATE}",
            ltrIsolate("26.11.10.00.0"),
        )
        assertEquals("", ltrIsolate(""))
    }

    @Test
    fun `arabic and urdu about version strings preserve isolated version and build tokens`() {
        val version = ltrIsolate("2.61.1100.000-DEBUG")
        val build = ltrIsolate("26.11.10.00.0")
        for (folder in listOf("values-ar", "values-ur")) {
            val pattern = stringValue(File(resDir, "$folder/strings_systeminfo.xml"), "sysinfo_about_version")
            val formatted = String.format(Locale.US, pattern, version, build)
            assertTrue("$folder version missing isolated versionName", formatted.contains(version))
            assertTrue("$folder version missing isolated build stamp", formatted.contains(build))
        }
    }

    @Test
    fun `arabic about watch app string separates waw and isolates Wi-Fi`() {
        val watchApp = stringValue(File(resDir, "values-ar/strings_systeminfo.xml"), "sysinfo_about_watch_app")
        assertTrue("Expected isolated Wi-Fi after space: $watchApp", watchApp.contains("و \u2066Wi-Fi\u2069"))
        assertFalse("Unexpected glued waw+Wi-Fi: $watchApp", watchApp.contains("وWi-Fi"))
    }

    @Test
    fun `arabic and urdu about watch app play action isolates Google Play`() {
        for (folder in listOf("values-ar", "values-ur")) {
            val action = stringValue(File(resDir, "$folder/strings_systeminfo.xml"), "sysinfo_about_watch_app_open_play")
            assertTrue(
                "$folder missing isolated Google Play: $action",
                action.contains("\u2066Google Play\u2069"),
            )
        }
    }

    @Test
    fun `collapsible header aligns title and summary to viewStart with firstStrongLtr summary`() {
        val doc = parseXml(File(resDir, "layout/view_collapsible_section_header.xml"))
        val title = findById(doc, "csh_title")
        val summary = findById(doc, "csh_summary")

        assertEquals("viewStart", title.getAttributeNS(ANDROID_NS, "textAlignment"))
        assertFalse(title.hasAttributeNS(ANDROID_NS, "maxLines"))
        assertFalse(title.hasAttributeNS(ANDROID_NS, "ellipsize"))
        assertEquals("viewStart", summary.getAttributeNS(ANDROID_NS, "textAlignment"))
        assertEquals("firstStrongLtr", summary.getAttributeNS(ANDROID_NS, "textDirection"))
    }

    @Test
    fun `portrait and landscape field rows use locale label direction and firstStrongLtr values`() {
        for (folder in listOf("layout", "layout-land")) {
            val doc = parseXml(File(resDir, "$folder/item_system_info_field.xml"))
            val label = findById(doc, "tvFieldLabel")
            val value = findById(doc, "tvFieldValue")

            assertEquals("$folder label textAlignment", "viewStart", label.getAttributeNS(ANDROID_NS, "textAlignment"))
            assertEquals("$folder label textDirection", "locale", label.getAttributeNS(ANDROID_NS, "textDirection"))
            assertEquals("$folder value textAlignment", "viewStart", value.getAttributeNS(ANDROID_NS, "textAlignment"))
            assertEquals("$folder value textDirection", "firstStrongLtr", value.getAttributeNS(ANDROID_NS, "textDirection"))
        }
    }

    @Test
    fun `about dialog aligns prose with locale direction and urls with ltr direction`() {
        val doc = parseXml(File(resDir, "layout/dialog_about.xml"))
        val proseIds = listOf(
            "tvAboutVersion",
            "tvAboutAuthor",
            "tvAboutDescription",
            "tvAboutWatchApp",
            "tvAboutWatchAppAction",
            "tvAboutProductPageLabel",
            "tvAboutHelpLabel",
            "tvAboutPrivacyLabel",
            "tvAboutLicenseLabel",
            "tvAboutSourceLabel",
        )
        val urlIds = listOf(
            "tvAboutAuthorSite",
            "tvAboutWatchAppLink",
            "tvAboutProductPage",
            "tvAboutHelp",
            "tvAboutPrivacy",
            "tvAboutLicense",
            "tvAboutSource",
        )

        for (id in proseIds) {
            val view = findById(doc, id)
            assertEquals("$id textAlignment", "viewStart", view.getAttributeNS(ANDROID_NS, "textAlignment"))
            assertEquals("$id textDirection", "locale", view.getAttributeNS(ANDROID_NS, "textDirection"))
        }
        for (id in urlIds) {
            val view = findById(doc, id)
            assertEquals("$id textAlignment", "viewStart", view.getAttributeNS(ANDROID_NS, "textAlignment"))
            assertEquals("$id textDirection", "ltr", view.getAttributeNS(ANDROID_NS, "textDirection"))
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
        assertNotNull("Missing view @+id/$idName", null)
        error("Unreachable")
    }

    private fun stringValue(file: File, name: String): String {
        val doc = parseXml(file)
        val nodes = doc.getElementsByTagName("string")
        for (i in 0 until nodes.length) {
            val element = nodes.item(i) as? Element ?: continue
            if (element.getAttribute("name") == name) {
                return element.textContent
            }
        }
        error("Missing string $name in ${file.path}")
    }

    private fun findPhoneResDir(): File {
        val candidates = listOf(File("src/main/res"), File("phone/src/main/res"))
        return candidates.firstOrNull { it.isDirectory }
            ?: error("Could not locate phone/src/main/res from ${File("").absolutePath}")
    }

    private companion object {
        const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
    }
}
