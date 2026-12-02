package com.sza.deviceinfo.wear.domain.model

/**
 * The colour scheme the watch interface is drawn in (ported from FMS_A S2522).
 *
 * DEVINF-0082 deliberate difference from upstream: adds [DEFAULT] as the first entry to preserve
 * DeviceInfo's DEVINF-0058 indigo dark palette on fresh install (per DEVINF-0069 Q2), and adds [next]
 * to cycle schemes from the watch screen. Like upstream, the phone's AUTO mode is absent on Wear OS.
 *
 * [isLight] is carried on the member rather than derived where it is needed: the palette table and
 * the scaffold chrome both ask the same question, and two independent derivations of one fact drift.
 */
enum class WearColorScheme(val isLight: Boolean) {
    DEFAULT(isLight = false),
    LIGHT(isLight = true),
    DARK(isLight = false),
    DARK_GREEN(isLight = false),
    DARK_BLUE(isLight = false),
    DARK_RED(isLight = false),
    LIGHT_GREEN(isLight = true),
    LIGHT_BLUE(isLight = true),
    LIGHT_RED(isLight = true);

    companion object {

        /** Resolves [name] to a [WearColorScheme], falling back to [DEFAULT] for null or unknown values. */
        fun fromNameOrDefault(name: String?): WearColorScheme =
            entries.firstOrNull { it.name == name } ?: DEFAULT

        /** Returns the next colour scheme after [current], wrapping back to [DEFAULT]. */
        fun next(current: WearColorScheme): WearColorScheme =
            entries[(entries.indexOf(current) + 1) % entries.size]
    }
}
