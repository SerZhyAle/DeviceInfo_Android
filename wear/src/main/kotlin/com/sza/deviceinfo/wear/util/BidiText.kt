package com.sza.deviceinfo.wear.util

/**
 * Unicode BiDi isolation helpers (UAX #9) for embedding technical LTR tokens (version names,
 * dotted build stamps) inside RTL UI copy (`ar`, `ur`) without reordering hyphenated tokens or
 * bleeding directional state into adjacent punctuation.
 */
internal const val LTR_ISOLATE_START: Char = '\u2066'
internal const val POP_DIRECTIONAL_ISOLATE: Char = '\u2069'

/**
 * Wraps [text] in Unicode Left-to-Right Isolate (`U+2066`..`U+2069`) so mixed numeric/hyphen/Latin
 * tokens such as `2.61.1100.000-DEBUG` keep their exact left-to-right order in RTL locales while
 * remaining invisible in LTR locales.
 */
internal fun ltrIsolate(text: String): String =
    if (text.isEmpty()) text else "$LTR_ISOLATE_START$text$POP_DIRECTIONAL_ISOLATE"
