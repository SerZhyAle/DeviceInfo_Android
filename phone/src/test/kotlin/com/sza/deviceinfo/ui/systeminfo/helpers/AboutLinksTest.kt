package com.sza.deviceinfo.ui.systeminfo.helpers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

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
}
