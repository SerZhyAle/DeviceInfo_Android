package com.sza.deviceinfo.wear.ui.apps.systeminfo

import android.content.Context
import android.os.Build
import java.util.Locale

/**
 * Author, product, help, privacy and parent-phone companion addresses shown as readable text on the Wear OS About
 * panel (`ABOUT-PAGE` 1.1 rules 2 to 7, DEVINF-0076 / DEVINF-0077).
 */
object WearAboutLinks {
    const val AUTHOR_NAME: String = "Serhii Zhyhunenko"
    const val AUTHOR_SITE_URL: String = "https://sza.od.ua"
    const val GOOGLE_PLAY_INSTALLER: String = "com.android.vending"
    const val APPLICATION_ID: String = "com.sza.deviceinfo"
    const val PLAY_STORE_URL: String = "https://play.google.com/store/apps/details?id=$APPLICATION_ID"
    const val SITE_ROOT_URL: String = "https://serzhyale.github.io/DeviceInfo_Android/"

    fun normalizeLocale(language: String?): String = when (language?.lowercase(Locale.ROOT)) {
        "ru" -> "ru"
        "uk" -> "uk"
        else -> "en"
    }

    fun productSiteUrl(language: String?): String = when (normalizeLocale(language)) {
        "ru" -> "${SITE_ROOT_URL}ru/"
        "uk" -> "${SITE_ROOT_URL}uk/"
        else -> SITE_ROOT_URL
    }

    fun helpUrl(language: String?): String = "${SITE_ROOT_URL}help/${normalizeLocale(language)}/"

    fun privacyUrl(language: String?): String = when (normalizeLocale(language)) {
        "ru" -> "${SITE_ROOT_URL}privacy-ru.html"
        "uk" -> "${SITE_ROOT_URL}privacy-uk.html"
        else -> "${SITE_ROOT_URL}privacy.html"
    }

    /**
     * Rule 7: returns the parent phone app's Google Play listing address when the watch build was installed from
     * Google Play, or the product's own page in the interface language otherwise.
     */
    fun companionUrl(isGooglePlayInstall: Boolean, language: String?): String =
        if (isGooglePlayInstall) PLAY_STORE_URL else productSiteUrl(language)

    fun isGooglePlayInstall(installerPackageName: String?): Boolean =
        installerPackageName == GOOGLE_PLAY_INSTALLER

    fun isGooglePlayInstall(context: Context): Boolean =
        isGooglePlayInstall(installerPackageName(context))

    fun installerPackageName(context: Context): String? = runCatching {
        val pm = context.packageManager
        val pkg = context.packageName
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            pm.getInstallSourceInfo(pkg).installingPackageName
        } else {
            @Suppress("DEPRECATION")
            pm.getInstallerPackageName(pkg)
        }
    }.getOrNull()
}
