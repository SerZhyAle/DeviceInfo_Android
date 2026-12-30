package com.sza.deviceinfo.ui.watchreports

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.FormatStyle
import java.util.Locale

/**
 * Turns the compact capture stamp of a stored watch report into a date a person can read (DEVINF-0270). The stored
 * text and the file name keep the stamp; only the screen changes.
 */
internal object WatchReportDates {

    private val stampPattern = Regex("\\d{8}_\\d{6}")
    private val stampFormat = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss", Locale.US)

    /** The stamp inside a report file name, for a report whose text has no `captured:` line. */
    fun stampOf(fileName: String): String? = stampPattern.find(fileName)?.value

    /** [captured] as a localized date and time with seconds; anything that is not a stamp is returned as it is. */
    fun display(captured: String, locale: Locale = Locale.getDefault()): String =
        try {
            LocalDateTime.parse(captured, stampFormat)
                .format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM).withLocale(locale))
        } catch (_: DateTimeParseException) {
            captured
        }
}
