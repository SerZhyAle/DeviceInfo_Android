package com.sza.deviceinfo.ui.systeminfo.helpers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Document
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class AboutLinksTest {

    @Test
    fun `author block constants match ABOUT-PAGE rule 3`() {
        assertEquals("Serhii Zhyhunenko", AboutLinks.AUTHOR_NAME)
        assertEquals("https://sza.od.ua", AboutLinks.AUTHOR_SITE_URL)
    }

    @Test
    fun `product site help and privacy addresses follow en ru and uk with en fallback`() {
        assertEquals("https://serzhyale.github.io/DeviceInfo_Android/", AboutLinks.productSiteUrl("en"))
        assertEquals("https://serzhyale.github.io/DeviceInfo_Android/ru/", AboutLinks.productSiteUrl("ru"))
        assertEquals("https://serzhyale.github.io/DeviceInfo_Android/uk/", AboutLinks.productSiteUrl("uk"))
        assertEquals("https://serzhyale.github.io/DeviceInfo_Android/", AboutLinks.productSiteUrl("de"))

        assertEquals("https://serzhyale.github.io/DeviceInfo_Android/help/en/", AboutLinks.helpUrl("en"))
        assertEquals("https://serzhyale.github.io/DeviceInfo_Android/help/ru/", AboutLinks.helpUrl("ru"))
        assertEquals("https://serzhyale.github.io/DeviceInfo_Android/help/uk/", AboutLinks.helpUrl("uk"))

        assertEquals("https://serzhyale.github.io/DeviceInfo_Android/privacy.html", AboutLinks.privacyUrl("en"))
        assertEquals("https://serzhyale.github.io/DeviceInfo_Android/privacy-ru.html", AboutLinks.privacyUrl("ru"))
        assertEquals("https://serzhyale.github.io/DeviceInfo_Android/privacy-uk.html", AboutLinks.privacyUrl("uk"))
    }

    @Test
    fun `companion link uses Play listing for Google Play installs and product site otherwise`() {
        assertTrue(AboutLinks.isGooglePlayInstall("com.android.vending"))
        assertFalse(AboutLinks.isGooglePlayInstall(null as String?))
        assertFalse(AboutLinks.isGooglePlayInstall("com.google.android.packageinstaller"))

        assertEquals(
            "https://play.google.com/store/apps/details?id=com.sza.deviceinfo",
            AboutLinks.companionUrl(isGooglePlayInstall = true, language = "ru"),
        )
        assertEquals(
            "https://serzhyale.github.io/DeviceInfo_Android/ru/",
            AboutLinks.companionUrl(isGooglePlayInstall = false, language = "ru"),
        )
        assertEquals(
            "https://serzhyale.github.io/DeviceInfo_Android/uk/",
            AboutLinks.companionUrl(isGooglePlayInstall = false, language = "uk"),
        )
        assertEquals(
            "https://serzhyale.github.io/DeviceInfo_Android/",
            AboutLinks.companionUrl(isGooglePlayInstall = false, language = "en"),
        )
    }

    @Test
    fun `distinctCompanionUrl omits duplicate product site on non-Play installs and keeps Play Store URL on Play installs`() {
        assertNull(AboutLinks.distinctCompanionUrl(isGooglePlayInstall = false, language = "en"))
        assertNull(AboutLinks.distinctCompanionUrl(isGooglePlayInstall = false, language = "ru"))
        assertNull(AboutLinks.distinctCompanionUrl(isGooglePlayInstall = false, language = "uk"))
        assertNull(AboutLinks.distinctCompanionUrl(isGooglePlayInstall = false, language = "de"))

        assertEquals(
            AboutLinks.PLAY_STORE_URL,
            AboutLinks.distinctCompanionUrl(isGooglePlayInstall = true, language = "en"),
        )
        assertEquals(
            AboutLinks.PLAY_STORE_URL,
            AboutLinks.distinctCompanionUrl(isGooglePlayInstall = true, language = "ru"),
        )
        assertEquals(
            AboutLinks.PLAY_STORE_URL,
            AboutLinks.distinctCompanionUrl(isGooglePlayInstall = true, language = "uk"),
        )
    }

    @Test
    fun `formatDisplayUrl strips scheme and trailing slash`() {
        assertEquals("sza.od.ua", AboutLinks.formatDisplayUrl("https://sza.od.ua"))
        assertEquals("sza.od.ua", AboutLinks.formatDisplayUrl("http://sza.od.ua/"))
        assertEquals(
            "serzhyale.github.io/DeviceInfo_Android",
            AboutLinks.formatDisplayUrl(AboutLinks.productSiteUrl("en")),
        )
        assertEquals(
            "serzhyale.github.io/DeviceInfo_Android/help/en",
            AboutLinks.formatDisplayUrl(AboutLinks.helpUrl("en")),
        )
        assertEquals(
            "play.google.com/store/apps/details?id=com.sza.deviceinfo",
            AboutLinks.formatDisplayUrl(AboutLinks.PLAY_STORE_URL),
        )
    }

    @Test
    fun `wrappableUrl inserts readable break points and keeps dots and hyphens joined`() {
        val zwsp = "\u200B"
        val wj = "\u2060"
        val cases = listOf(
            "" to "",
            "https://" to "https://",
            AboutLinks.AUTHOR_SITE_URL to "https://${zwsp}sza${wj}.${wj}od${wj}.${wj}ua",
            AboutLinks.formatDisplayUrl(AboutLinks.productSiteUrl("en")) to
                "serzhyale${wj}.${wj}github${wj}.${wj}io/${zwsp}DeviceInfo_${zwsp}Android",
            AboutLinks.formatDisplayUrl(AboutLinks.helpUrl("en")) to
                "serzhyale${wj}.${wj}github${wj}.${wj}io/${zwsp}DeviceInfo_${zwsp}Android/${zwsp}help/${zwsp}en",
            AboutLinks.formatDisplayUrl(AboutLinks.privacyUrl("en")) to
                "serzhyale${wj}.${wj}github${wj}.${wj}io/${zwsp}DeviceInfo_${zwsp}Android/${zwsp}privacy${wj}.${wj}html",
            AboutLinks.formatDisplayUrl(AboutLinks.privacyUrl("ru")) to
                "serzhyale${wj}.${wj}github${wj}.${wj}io/${zwsp}DeviceInfo_${zwsp}Android/${zwsp}privacy${wj}-${wj}ru${wj}.${wj}html",
            AboutLinks.formatDisplayUrl(AboutLinks.LICENSE_URL) to
                "github${wj}.${wj}com/${zwsp}SerZhyAle/${zwsp}DeviceInfo_${zwsp}Android/${zwsp}blob/${zwsp}main/${zwsp}LICENSE",
            AboutLinks.formatDisplayUrl(AboutLinks.SOURCE_URL) to
                "github${wj}.${wj}com/${zwsp}SerZhyAle/${zwsp}DeviceInfo_${zwsp}Android",
            AboutLinks.formatDisplayUrl(AboutLinks.PLAY_STORE_URL) to
                "play${wj}.${wj}google${wj}.${wj}com/${zwsp}store/${zwsp}apps/${zwsp}details${zwsp}?id=${zwsp}com${wj}.${wj}sza${wj}.${wj}deviceinfo",
        )
        for ((input, expected) in cases) {
            val actual = AboutLinks.wrappableUrl(input)
            assertEquals(expected, actual)
            assertFalse(actual.endsWith(zwsp))
            assertEquals(input, actual.replace(zwsp, "").replace(wj, ""))
        }
    }

    @Test
    fun `dialog_about xml enables persistent scroll cues and unwrapped boundary-friendly links`() {
        val doc = parseXml(File(findPhoneResDir(), "layout/dialog_about.xml"))
        val scrollView = findById(doc, "aboutScrollView")
        assertEquals("vertical", scrollView.getAttributeNS(ANDROID_NS, "scrollbars"))
        assertEquals("false", scrollView.getAttributeNS(ANDROID_NS, "fadeScrollbars"))
        assertEquals("outsideOverlay", scrollView.getAttributeNS(ANDROID_NS, "scrollbarStyle"))
        assertEquals("vertical", scrollView.getAttributeNS(ANDROID_NS, "requiresFadingEdge"))
        assertEquals("24dp", scrollView.getAttributeNS(ANDROID_NS, "fadingEdgeLength"))
        assertEquals("top|bottom", scrollView.getAttributeNS(ANDROID_NS, "scrollIndicators"))

        val urlIds = listOf(
            "tvAboutAuthorSite",
            "tvAboutWatchAppLink",
            "tvAboutProductPage",
            "tvAboutHelp",
            "tvAboutPrivacy",
            "tvAboutLicense",
            "tvAboutSource",
        )
        val labelIds = listOf(
            "tvAboutWatchAppAction",
            "tvAboutProductPageLabel",
            "tvAboutHelpLabel",
            "tvAboutPrivacyLabel",
            "tvAboutLicenseLabel",
            "tvAboutSourceLabel",
        )
        for (id in urlIds + labelIds) {
            val view = findById(doc, id)
            assertFalse("$id must not cap maxLines", view.hasAttributeNS(ANDROID_NS, "maxLines"))
            assertFalse("$id must not ellipsize", view.hasAttributeNS(ANDROID_NS, "ellipsize"))
        }
        for (id in urlIds) {
            val view = findById(doc, id)
            assertEquals("$id hyphenationFrequency", "none", view.getAttributeNS(ANDROID_NS, "hyphenationFrequency"))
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

    private fun findPhoneResDir(): File {
        val candidates = listOf(File("src/main/res"), File("phone/src/main/res"))
        return candidates.firstOrNull { it.isDirectory }
            ?: error("Could not locate phone/src/main/res from ${File("").absolutePath}")
    }

    private companion object {
        const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
    }
}
