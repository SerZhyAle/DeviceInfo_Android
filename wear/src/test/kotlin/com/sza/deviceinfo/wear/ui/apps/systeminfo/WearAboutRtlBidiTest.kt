package com.sza.deviceinfo.wear.ui.apps.systeminfo

import com.sza.deviceinfo.wear.util.LTR_ISOLATE_START
import com.sza.deviceinfo.wear.util.POP_DIRECTIONAL_ISOLATE
import com.sza.deviceinfo.wear.util.dottedBuildNumber
import com.sza.deviceinfo.wear.util.ltrIsolate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Document
import org.w3c.dom.Element
import java.io.File
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Guards Wear OS About panel RTL/BiDi isolation rules (DEVINF-0274): version and dotted build
 * tokens stay wrapped in Unicode LTR isolates, and Arabic About description copy separates `و`
 * from isolated `Wi-Fi`.
 */
class WearAboutRtlBidiTest {

    private val resDir: File = findWearResDir()

    @Test
    fun `ltrIsolate wraps non-empty text in UAX 9 directional isolates`() {
        assertEquals(
            "\u20662.61.1100.000-DEBUG\u2069",
            ltrIsolate("2.61.1100.000-DEBUG"),
        )
        assertEquals(
            "${LTR_ISOLATE_START}26.12.02.22.9${POP_DIRECTIONAL_ISOLATE}",
            ltrIsolate(dottedBuildNumber(261202229L)),
        )
        assertEquals("", ltrIsolate(""))
    }

    @Test
    fun `arabic and urdu about version strings preserve isolated version and build tokens`() {
        val version = ltrIsolate("2.61.1100.000-DEBUG")
        val build = ltrIsolate(dottedBuildNumber(261202229L))
        for (folder in listOf("values-ar", "values-ur")) {
            val pattern = stringValue(File(resDir, "$folder/strings_systeminfo.xml"), "system_info_about_version")
            val formatted = String.format(Locale.US, pattern, version, build)
            assertTrue("$folder version missing isolated versionName", formatted.contains(version))
            assertTrue("$folder version missing isolated build stamp", formatted.contains(build))
        }
    }

    @Test
    fun `arabic about description separates waw and isolates Wi-Fi`() {
        val description = stringValue(File(resDir, "values-ar/strings_systeminfo.xml"), "system_info_about_description")
        assertTrue("Expected isolated Wi-Fi after space: $description", description.contains("و \u2066Wi-Fi\u2069"))
        assertFalse("Unexpected glued waw+Wi-Fi: $description", description.contains("وWi-Fi"))
    }

    private fun parseXml(file: File): Document {
        assertTrue("Missing file: ${file.path}", file.isFile)
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
        }
        return factory.newDocumentBuilder().parse(file)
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

    private fun findWearResDir(): File {
        val candidates = listOf(File("src/main/res"), File("wear/src/main/res"))
        return candidates.firstOrNull { it.isDirectory }
            ?: error("Could not locate wear/src/main/res from ${File("").absolutePath}")
    }
}
