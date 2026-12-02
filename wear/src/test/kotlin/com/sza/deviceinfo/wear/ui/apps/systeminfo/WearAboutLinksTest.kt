package com.sza.deviceinfo.wear.ui.apps.systeminfo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WearAboutLinksTest {

    @Test
    fun `author block constants match ABOUT-PAGE rule 3`() {
        assertEquals("Serhii Zhyhunenko", WearAboutLinks.AUTHOR_NAME)
        assertEquals("https://sza.od.ua", WearAboutLinks.AUTHOR_SITE_URL)
    }

    @Test
    fun `product site help and privacy addresses follow en ru and uk with en fallback`() {
        assertEquals("https://serzhyale.github.io/DeviceInfo_Android/", WearAboutLinks.productSiteUrl("en"))
        assertEquals("https://serzhyale.github.io/DeviceInfo_Android/ru/", WearAboutLinks.productSiteUrl("ru"))
        assertEquals("https://serzhyale.github.io/DeviceInfo_Android/uk/", WearAboutLinks.productSiteUrl("uk"))
        assertEquals("https://serzhyale.github.io/DeviceInfo_Android/", WearAboutLinks.productSiteUrl("fr"))

        assertEquals("https://serzhyale.github.io/DeviceInfo_Android/help/en/", WearAboutLinks.helpUrl("en"))
        assertEquals("https://serzhyale.github.io/DeviceInfo_Android/help/ru/", WearAboutLinks.helpUrl("ru"))
        assertEquals("https://serzhyale.github.io/DeviceInfo_Android/help/uk/", WearAboutLinks.helpUrl("uk"))

        assertEquals("https://serzhyale.github.io/DeviceInfo_Android/privacy.html", WearAboutLinks.privacyUrl("en"))
        assertEquals("https://serzhyale.github.io/DeviceInfo_Android/privacy-ru.html", WearAboutLinks.privacyUrl("ru"))
        assertEquals("https://serzhyale.github.io/DeviceInfo_Android/privacy-uk.html", WearAboutLinks.privacyUrl("uk"))
    }

    @Test
    fun `companion link uses Play listing for Google Play installs and product site otherwise`() {
        assertTrue(WearAboutLinks.isGooglePlayInstall("com.android.vending"))
        assertFalse(WearAboutLinks.isGooglePlayInstall(null as String?))

        assertEquals(
            "https://play.google.com/store/apps/details?id=com.sza.deviceinfo",
            WearAboutLinks.companionUrl(isGooglePlayInstall = true, language = "uk"),
        )
        assertEquals(
            "https://serzhyale.github.io/DeviceInfo_Android/uk/",
            WearAboutLinks.companionUrl(isGooglePlayInstall = false, language = "uk"),
        )
        assertEquals(
            "https://serzhyale.github.io/DeviceInfo_Android/ru/",
            WearAboutLinks.companionUrl(isGooglePlayInstall = false, language = "ru"),
        )
        assertEquals(
            "https://serzhyale.github.io/DeviceInfo_Android/",
            WearAboutLinks.companionUrl(isGooglePlayInstall = false, language = "en"),
        )
    }
}
