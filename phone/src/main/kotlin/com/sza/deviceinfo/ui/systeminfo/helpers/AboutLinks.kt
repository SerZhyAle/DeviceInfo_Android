package com.sza.deviceinfo.ui.systeminfo.helpers

import android.content.Context
import android.os.Build
import java.util.Locale

/**
 * Author, product, documentation, privacy, license, source and companion addresses shown by the phone About dialog
 * (`ABOUT-PAGE` 1.1 rules 2 to 7, DEVINF-0076 / DEVINF-0077 / DEVINF-0241).
 */
object AboutLinks {
    const val AUTHOR_NAME: String = "Serhii Zhyhunenko"
    const val AUTHOR_SITE_URL: String = "https://sza.od.ua"
    const val GOOGLE_PLAY_INSTALLER: String = "com.android.vending"
    const val APPLICATION_ID: String = "com.sza.deviceinfo"
    const val PLAY_STORE_URL: String = "https://play.google.com/store/apps/details?id=$APPLICATION_ID"
    const val SITE_ROOT_URL: String = "https://serzhyale.github.io/DeviceInfo_Android/"
    const val LICENSE_URL: String = "https://github.com/SerZhyAle/DeviceInfo_Android/blob/main/LICENSE"
    const val SOURCE_URL: String = "https://github.com/SerZhyAle/DeviceInfo_Android"

    private const val ZERO_WIDTH_SPACE: Char = '\u200B'
    private const val WORD_JOINER: Char = '\u2060'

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
     * Rule 7: links the Wear OS companion's listing in the store the running build came from (Google Play),
     * or the product's own page in the interface language when installed outside Google Play.
     */
    fun companionUrl(isGooglePlayInstall: Boolean, language: String?): String =
        if (isGooglePlayInstall) PLAY_STORE_URL else productSiteUrl(language)

    /**
     * Returns the companion address only when it differs from [productSiteUrl] (Google Play installs),
     * avoiding a duplicate product website address directly above the Product page row (DEVINF-0241).
     */
    fun distinctCompanionUrl(isGooglePlayInstall: Boolean, language: String?): String? {
        val companion = companionUrl(isGooglePlayInstall, language)
        return companion.takeUnless { it == productSiteUrl(language) }
    }

    /**
     * Strips URL scheme and trailing slash for readable display in the About dialog.
     */
    fun formatDisplayUrl(url: String): String =
        url.removePrefix("https://").removePrefix("http://").removeSuffix("/")

    /**
     * Inserts invisible break opportunities after readable URL boundaries (`://`, `/`, `_`, `=`, `&`, and before `?`)
     * while joining `.` and `-` inside words/extensions with word joiners so narrow layouts never split inside a word
     * or detach a file extension such as `.html` (mirrors `WearAboutLinks.wrappableUrl`, DEVINF-0241).
     */
    fun wrappableUrl(url: String): String {
        if (url.isEmpty()) return url
        val out = StringBuilder(url.length + 16)
        val schemeEnd = url.indexOf("://")
        val bodyStart = if (schemeEnd >= 0) {
            out.append(url, 0, schemeEnd + 3)
            if (schemeEnd + 3 < url.length) {
                out.append(ZERO_WIDTH_SPACE)
            }
            schemeEnd + 3
        } else {
            0
        }
        for (i in bodyStart until url.length) {
            val ch = url[i]
            val hasNext = i < url.lastIndex
            when (ch) {
                '/', '_', '=', '&' -> {
                    out.append(ch)
                    if (hasNext) out.append(ZERO_WIDTH_SPACE)
                }
                '?' -> {
                    if (out.isNotEmpty() && out.last() != ZERO_WIDTH_SPACE) {
                        out.append(ZERO_WIDTH_SPACE)
                    }
                    out.append(ch)
                }
                '.', '-' -> {
                    if (i > bodyStart && url[i - 1].isLetterOrDigit()) out.append(WORD_JOINER)
                    out.append(ch)
                    if (hasNext && url[i + 1].isLetterOrDigit()) out.append(WORD_JOINER)
                }
                else -> out.append(ch)
            }
        }
        return out.toString()
    }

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
