package com.sza.deviceinfo.ui.help

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The resolver against the real shipped map (`assets/help/help-map.json`), plus the pure helpers of the page address.
 * Gradle runs a module's unit tests with the module directory as the working directory.
 */
class HelpResolverTest {

    private val shipped = File("src/main/assets/help/help-map.json").readText()
    private val resolver = HelpResolver(HelpMap.parse(shipped))

    @Test
    fun `the report window resolves to the top of its page when nothing has the focus`() {
        assertEquals(HelpTarget("system-info", null), resolver.resolve(HelpSurfaces.SYSTEM_INFO))
    }

    @Test
    fun `F1 on an element with its own entry goes to that entry`() {
        assertEquals(
            HelpTarget("system-info", "search"),
            resolver.resolve(HelpSurfaces.SYSTEM_INFO, listOf("systemInfoSearchView")),
        )
    }

    @Test
    fun `the innermost element on the way up from the focus wins`() {
        val names = listOf("tvFieldValue", "rowSystemInfoField", "systemInfoRecyclerView")
        assertEquals(HelpTarget("system-info", "field"), resolver.resolve(HelpSurfaces.SYSTEM_INFO, names))
    }

    @Test
    fun `the help action itself opens the top, never its own entry`() {
        assertEquals(HelpTarget("system-info", null), resolver.resolve(HelpSurfaces.SYSTEM_INFO, listOf("action_help")))
    }

    @Test
    fun `a view the map does not know opens the top`() {
        assertEquals(HelpTarget("system-info", null), resolver.resolve(HelpSurfaces.SYSTEM_INFO, listOf("unknown_view")))
    }

    @Test
    fun `a surface that is none has no help and so does an unknown surface`() {
        assertNull(resolver.resolve("launcher"))
        assertNull(resolver.resolve("help-viewer"))
        assertNull(resolver.resolve("notifications-prompt"))
        assertNull(resolver.resolve("no-such-surface"))
    }

    @Test
    fun `the watch row points at the watch page`() {
        assertEquals(HelpTarget("watch-system-info", null), resolver.resolve("watch-system-info"))
    }

    @Test
    fun `an inherit row answers with the parent page at its own anchor`() {
        val map = HelpMap.parse(
            """
            {"locales":["en"],"siteRoot":"https://example.invalid/help/","surfaces":[
              {"id":"main","form":"page","help":"main"},
              {"id":"rename","form":"inherit","parent":"main","anchor":"rename","reason":"x"},
              {"id":"preview","form":"inherit","parent":"main","ask":"off","reason":"x"},
              {"id":"orphan","form":"inherit","parent":"missing","reason":"x"}
            ]}
            """.trimIndent(),
        )
        val resolverUnderTest = HelpResolver(map)
        assertEquals(HelpTarget("main", "rename"), resolverUnderTest.resolve("rename"))
        assertNull(resolverUnderTest.resolve("preview"))
        assertNull(resolverUnderTest.resolve("orphan"))
    }

    @Test
    fun `every element of the map has its anchor in every shipped page of its surface`() {
        val map = HelpMap.parse(shipped)
        val surface = checkNotNull(map.surface(HelpSurfaces.SYSTEM_INFO))
        assertTrue(surface.elements.isNotEmpty())
        for (locale in map.locales) {
            val page = File("src/main/assets/help/$locale/${surface.help}.html").readText()
            for (element in surface.elements) {
                assertTrue("$locale page has no anchor ${element.id}", page.contains("id=\"${element.id}\""))
            }
        }
    }

    @Test
    fun `the page set exists in every shipped locale`() {
        val map = HelpMap.parse(shipped)
        for (locale in map.locales) {
            for (page in listOf("index", "system-info", "watch-system-info")) {
                assertTrue("missing $locale/$page.html", File("src/main/assets/help/$locale/$page.html").isFile)
            }
        }
    }

    @Test
    fun `the page language follows the app and falls back to the source language`() {
        val shippedLocales = HelpMap.parse(shipped).locales
        assertEquals("uk", HelpPages.localeFor("uk", shippedLocales))
        assertEquals("ru", HelpPages.localeFor("ru", shippedLocales))
        assertEquals("en", HelpPages.localeFor("de", shippedLocales))
        assertEquals("en", HelpPages.localeFor("", shippedLocales))
    }

    @Test
    fun `page addresses carry the locale, the help id and the anchor`() {
        assertEquals("file:///android_asset/help/ru/system-info.html", HelpPages.assetUrl("ru", "system-info", null))
        assertEquals("file:///android_asset/help/en/system-info.html#search", HelpPages.assetUrl("en", "system-info", "search"))
        val siteRoot = HelpMap.parse(shipped).siteRoot
        assertEquals("https://serzhyale.github.io/DeviceInfo_Android/help/", siteRoot)
        assertEquals(
            "https://serzhyale.github.io/DeviceInfo_Android/help/uk/system-info.html",
            HelpPages.siteUrl(siteRoot, "uk", "system-info"),
        )
        assertNotNull(HelpPages.assetUrl("en", "index", null))
    }

    @Test
    fun `only the shipped pages stay in the viewer`() {
        assertTrue(HelpPages.isInternal("file:///android_asset/help/en/index.html"))
        assertTrue(!HelpPages.isInternal("https://serzhyale.github.io/DeviceInfo_Android/"))
        assertTrue(!HelpPages.isInternal("file:///sdcard/other.html"))
    }

    @Test
    fun `TV shot height cap follows viewport height with a readable floor`() {
        assertEquals(329, HelpActivity.tvMaxShotHeightDp(422))
        assertEquals(750, HelpActivity.tvMaxShotHeightDp(962))
        assertEquals(160, HelpActivity.tvMaxShotHeightDp(100))
    }

    @Test
    fun `help id validation accepts page ids and rejects empty or traversal strings`() {
        assertTrue(HelpActivity.isValidHelpId("system-info"))
        assertTrue(HelpActivity.isValidHelpId("watch-system-info"))
        assertTrue(HelpActivity.isValidHelpId("index"))
        assertFalse(HelpActivity.isValidHelpId(null))
        assertFalse(HelpActivity.isValidHelpId(""))
        assertFalse(HelpActivity.isValidHelpId("../system-info"))
        assertFalse(HelpActivity.isValidHelpId("en/system-info"))
        assertFalse(HelpActivity.isValidHelpId("en\\system-info"))
        assertFalse(HelpActivity.isValidHelpId("%2e%2e/system-info"))
        assertFalse(HelpActivity.isValidHelpId("system..info"))
    }

    @Test
    fun `help activity locale resolution falls back to English for unknown or missing locales`() {
        val shippedLocales = HelpMap.parse(shipped).locales
        assertEquals("en", HelpActivity.resolveHelpLocale("en", shippedLocales))
        assertEquals("ru", HelpActivity.resolveHelpLocale("ru", shippedLocales))
        assertEquals("uk", HelpActivity.resolveHelpLocale("uk", shippedLocales))
        assertEquals("en", HelpActivity.resolveHelpLocale("xx", shippedLocales))
        assertEquals("en", HelpActivity.resolveHelpLocale("", shippedLocales))
        assertEquals("en", HelpActivity.resolveHelpLocale(null, shippedLocales))
        assertEquals("en", HelpActivity.resolveHelpLocale("ru", emptyList()))
    }

    @Test
    fun `TV asset path extraction accepts shipped html and rejects unsafe urls`() {
        assertEquals(
            "help/en/system-info.html",
            HelpActivity.assetPathFromInternalUrl("file:///android_asset/help/en/system-info.html#search"),
        )
        assertNull(HelpActivity.assetPathFromInternalUrl("file:///android_asset/help/en/../system-info.html"))
        assertNull(HelpActivity.assetPathFromInternalUrl("file:///android_asset/help/en/system-info-dark.png"))
        assertNull(HelpActivity.assetPathFromInternalUrl("file:///android_asset/help/en/%2e%2e/system-info.html"))
        assertNull(HelpActivity.assetPathFromInternalUrl("https://serzhyale.github.io/DeviceInfo_Android/help/en/index.html"))
    }

    @Test
    fun `TV picture sizing caps shipped help frames and keeps pins aligned`() {
        val locales = HelpMap.parse(shipped).locales
        val maxHeightDp = HelpActivity.tvMaxShotHeightDp(422)
        for (locale in locales) {
            val phoneHtml = File("src/main/assets/help/$locale/system-info.html").readText()
            val sizedPhone = HelpActivity.applyTvPictureSizing(phoneHtml, maxHeightDp)
            assertEquals(2, Regex("""max-width:147px;margin-inline:auto""").findAll(sizedPhone).count())
            assertTrue(!sizedPhone.contains("max-width:540px;margin-inline:auto"))
            assertTrue(sizedPhone.contains(".shot .pin{width:16px;height:16px;font-size:9px;border-width:1px;}"))
            assertTrue(sizedPhone.contains("@media (pointer:coarse){.shot .pin{width:16px;height:16px;font-size:9px;border-width:1px;}}"))
            assertTrue(sizedPhone.contains("""--x:80.72%;--y:9.28%"""))

            val watchHtml = File("src/main/assets/help/$locale/watch-system-info.html").readText()
            val sizedWatch = HelpActivity.applyTvPictureSizing(watchHtml, maxHeightDp)
            assertTrue(sizedWatch.contains("max-width:329px;margin-inline:auto"))
            assertTrue(!sizedWatch.contains("max-width:454px;margin-inline:auto"))
            assertEquals(watchHtml, HelpActivity.applyTvPictureSizing(watchHtml, 750))

            val indexHtml = File("src/main/assets/help/$locale/index.html").readText()
            assertEquals(indexHtml, HelpActivity.applyTvPictureSizing(indexHtml, maxHeightDp))
        }
    }
}
