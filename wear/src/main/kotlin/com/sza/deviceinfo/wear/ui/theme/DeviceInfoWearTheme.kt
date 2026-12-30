package com.sza.deviceinfo.wear.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.wear.compose.material.Colors
import com.sza.deviceinfo.wear.domain.model.WearColorScheme
import com.sza.ui.wear.WearAppTheme
import com.sza.ui.wear.WearColorScheme as KitWearColorScheme
import com.sza.ui.wear.paletteFor as kitPaletteFor

/*
 * The product identity on the watch (S0022). The values are the night members of the tokens in
 * docs/design/tokens.json: Compose for Wear has no light palette and the display is black glass, so the watch
 * carries one dark palette. The phone carries the same tokens as identity_* color resources, and
 * tools/design/check-tokens.ps1 holds the three equal. Change a value in tokens.json, then here and in the phone
 * colors, in one edit.
 */
internal val IdentityAccent = Color(0xFF9FA8DA)
internal val IdentityOnAccent = Color(0xFF1A237E)
internal val IdentityAccentContainer = Color(0xFF283593)
internal val IdentityOnSurface = Color(0xFFE3E2E6)
internal val IdentitySurfaceVariant = Color(0xFF2B3138)
internal val IdentityOnSurfaceVariant = Color(0xFFC3C7CF)
internal val IdentityError = Color(0xFFFFB4AB)
internal val IdentityOnError = Color(0xFF690005)

/** The one display background that is not a token: pure black on an OLED watch (tokens.json, watchOverrides). */
private val WatchBackground = Color(0xFF000000)

internal val DeviceInfoWearColors = Colors(
    primary = IdentityAccent,
    primaryVariant = IdentityAccentContainer,
    secondary = IdentityAccent,
    secondaryVariant = IdentityAccentContainer,
    background = WatchBackground,
    surface = IdentitySurfaceVariant,
    error = IdentityError,
    onPrimary = IdentityOnAccent,
    onSecondary = IdentityOnAccent,
    onBackground = IdentityOnSurface,
    onSurface = IdentityOnSurface,
    onSurfaceVariant = IdentityOnSurfaceVariant,
    onError = IdentityOnError
)

/** Whether the active watch colour scheme is a light palette (carried from [WearColorScheme.isLight]). */
val LocalWearColorSchemeIsLight = staticCompositionLocalOf { false }

/**
 * The palette [scheme] is drawn in.
 *
 * DEVINF-0230 deliberate difference from upstream: delegates the 8 shared palettes, typography, and theme locals
 * to com.sza.ui:wear-kit-core while keeping DeviceInfoWearColors for DEFAULT.
 */
fun paletteFor(scheme: WearColorScheme): Colors = when (scheme) {
    WearColorScheme.DEFAULT -> DeviceInfoWearColors
    WearColorScheme.DARK -> kitPaletteFor(KitWearColorScheme.DARK)
    WearColorScheme.LIGHT -> kitPaletteFor(KitWearColorScheme.LIGHT)
    WearColorScheme.DARK_GREEN -> kitPaletteFor(KitWearColorScheme.DARK_GREEN)
    WearColorScheme.DARK_BLUE -> kitPaletteFor(KitWearColorScheme.DARK_BLUE)
    WearColorScheme.DARK_RED -> kitPaletteFor(KitWearColorScheme.DARK_RED)
    WearColorScheme.LIGHT_GREEN -> kitPaletteFor(KitWearColorScheme.LIGHT_GREEN)
    WearColorScheme.LIGHT_BLUE -> kitPaletteFor(KitWearColorScheme.LIGHT_BLUE)
    WearColorScheme.LIGHT_RED -> kitPaletteFor(KitWearColorScheme.LIGHT_RED)
}

/**
 * The watch app's Material theme: the selected [WearColorScheme] palette over the shared kit's
 * typography and locals, plus [LocalWearColorSchemeIsLight].
 *
 * DEVINF-0230 deliberate difference from upstream: delegates the 8 shared palettes, typography, and theme locals
 * to com.sza.ui:wear-kit-core while keeping DeviceInfoWearColors for DEFAULT.
 */
@Composable
fun DeviceInfoWearTheme(
    scheme: WearColorScheme = WearColorScheme.DEFAULT,
    content: @Composable () -> Unit
) {
    val palette = paletteFor(scheme)
    CompositionLocalProvider(LocalWearColorSchemeIsLight provides scheme.isLight) {
        WearAppTheme(
            colors = palette,
            isLight = scheme.isLight,
            content = content,
        )
    }
}
