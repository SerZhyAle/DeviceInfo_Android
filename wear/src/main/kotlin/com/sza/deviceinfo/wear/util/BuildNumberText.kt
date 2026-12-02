package com.sza.deviceinfo.wear.util

/** The digits of an Android `versionCode` of this product (PACKAGE-VERSIONING, Android profile). */
private const val STAMPED_CODE_DIGITS = 9

/**
 * The build number as the app shows it (DEVINF-0091): the nine digits of the `versionCode`, which are yyMMddHH and the
 * family's minute slot, written with dots (`26.12.02.22.9`) so that they read as a date stamp and not as one long
 * number. A value of any other length is returned as it is. A deliberate difference from upstream, which prints the
 * bare integer. The phone has the same function in its own module: change both in one edit.
 */
fun dottedBuildNumber(versionCode: Long): String {
    val digits = versionCode.toString()
    if (digits.length != STAMPED_CODE_DIGITS) return digits
    return digits.dropLast(1).chunked(2).joinToString(".") + "." + digits.last()
}
