package com.sza.deviceinfo.wear.ui.apps.systeminfo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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

    @Test
    fun `distinctCompanionUrl omits duplicate product site on non-Play installs and keeps Play Store URL on Play installs`() {
        assertNull(WearAboutLinks.distinctCompanionUrl(isGooglePlayInstall = false, language = "en"))
        assertNull(WearAboutLinks.distinctCompanionUrl(isGooglePlayInstall = false, language = "ru"))
        assertNull(WearAboutLinks.distinctCompanionUrl(isGooglePlayInstall = false, language = "uk"))
        assertNull(WearAboutLinks.distinctCompanionUrl(isGooglePlayInstall = false, language = "fr"))

        assertEquals(
            WearAboutLinks.PLAY_STORE_URL,
            WearAboutLinks.distinctCompanionUrl(isGooglePlayInstall = true, language = "en"),
        )
        assertEquals(
            WearAboutLinks.PLAY_STORE_URL,
            WearAboutLinks.distinctCompanionUrl(isGooglePlayInstall = true, language = "ru"),
        )
        assertEquals(
            WearAboutLinks.PLAY_STORE_URL,
            WearAboutLinks.distinctCompanionUrl(isGooglePlayInstall = true, language = "uk"),
        )
    }

    @Test
    fun `wrappableUrl inserts readable break points and keeps dots and hyphens joined`() {
        val zwsp = "\u200B"
        val wj = "\u2060"
        val cases = listOf(
            "" to "",
            "https://" to "https://",
            WearAboutLinks.AUTHOR_SITE_URL to "https://${zwsp}sza${wj}.${wj}od${wj}.${wj}ua",
            WearAboutLinks.productSiteUrl("en") to
                "https://${zwsp}serzhyale${wj}.${wj}github${wj}.${wj}io/${zwsp}DeviceInfo_${zwsp}Android/",
            WearAboutLinks.helpUrl("en") to
                "https://${zwsp}serzhyale${wj}.${wj}github${wj}.${wj}io/${zwsp}DeviceInfo_${zwsp}Android/${zwsp}help/${zwsp}en/",
            WearAboutLinks.privacyUrl("en") to
                "https://${zwsp}serzhyale${wj}.${wj}github${wj}.${wj}io/${zwsp}DeviceInfo_${zwsp}Android/${zwsp}privacy${wj}.${wj}html",
            WearAboutLinks.privacyUrl("ru") to
                "https://${zwsp}serzhyale${wj}.${wj}github${wj}.${wj}io/${zwsp}DeviceInfo_${zwsp}Android/${zwsp}privacy${wj}-${wj}ru${wj}.${wj}html",
            WearAboutLinks.PLAY_STORE_URL to
                "https://${zwsp}play${wj}.${wj}google${wj}.${wj}com/${zwsp}store/${zwsp}apps/${zwsp}details${zwsp}?id=${zwsp}com${wj}.${wj}sza${wj}.${wj}deviceinfo",
        )
        for ((input, expected) in cases) {
            val actual = WearAboutLinks.wrappableUrl(input)
            assertEquals(expected, actual)
            assertFalse(actual.endsWith(zwsp))
            assertEquals(input, actual.replace(zwsp, "").replace(wj, ""))
        }
    }
}
