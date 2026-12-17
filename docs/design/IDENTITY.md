# IDENTITY - the look the phone app and the watch app share (S0022)

The owner's position is that the two apps "look more or less the same", develop together and belong to one family.
They are built differently - the phone is View-based, the watch is Compose for Wear OS - so the look is shared as
**tokens**, not as code: one source of values, mapped to the phone resources and to the watch theme, and a check that
holds the three equal.

| What | Where |
| --- | --- |
| The values (colors in day and night, the glyph table, the type roles) | `docs/design/tokens.json` - the one source |
| The rules and the mapping to both apps | this file |
| The check | `pwsh -NoProfile -File scripts/design/check-tokens.ps1` and its self-test `scripts/design/test-check-tokens.ps1` |

## 1. Basis

The identity follows the **Android family look** (FastMediaSorter Android), by the owner's decision of 2026-11-13: the
accent - since DEVINF-0058, the owner's order of 2026-11-19 that the product inherit the idea of FastMediaSorter's
Device Information sub-program on every surface - is that sub-program's indigo (`color_program_accent_indigo`: day
`#303F9F`, night `#9FA8DA`; it replaces the family blue of 2026-11-13; `ICON-RENDER` section 10 item D leaves `accent`
to the product), and the
glyphs come from the shared vocabulary (`dev/contracts/ICONOGRAPHY.md`). The launcher (S0050, the owner's order of
2026-11-16: the main icon resembles FastMediaSorter's Device Information block) is the block's own inheritance: the
glyph is the `ic_info` drawing carried verbatim and the plate is the block's indigo (`color_program_accent_indigo`,
`#303F9F`), which replaces the deep blue of 2026-11-13. The product
site keeps the web family kit of `PAGE-STYLE` (Pine and Gold); that difference between the apps and the site is
deliberate and is recorded here, not removed.

## 2. Color tokens

Every token has a day and a night member in `tokens.json`. The phone carries both; the watch carries the night member
as its default palette (section 6).

| Token | Role | Phone resource | Phone theme attributes | Watch constant | Watch role |
| --- | --- | --- | --- | --- | --- |
| `accent` | the product's one hue: marker, group glyph, focus ring | `identity_accent` | `colorPrimary`, `colorSecondary` | `IdentityAccent` | `primary`, `secondary` |
| `onAccent` | content on an accent fill | `identity_on_accent` | `colorOnPrimary`, `colorOnSecondary` | `IdentityOnAccent` | `onPrimary`, `onSecondary` |
| `accentContainer` | a quiet accent fill | `identity_accent_container` | `colorPrimaryContainer`, `colorSecondaryContainer` | `IdentityAccentContainer` | `primaryVariant`, `secondaryVariant` |
| `onAccentContainer` | content on that fill | `identity_on_accent_container` | `colorOnPrimaryContainer`, `colorOnSecondaryContainer` | - | - (no such role in the toolkit) |
| `surface` | the screen | `identity_surface` | `colorSurface`, `android:colorBackground` | - | - (the watch background is not a token, section 6) |
| `onSurface` | title and value text | `identity_on_surface` | `colorOnSurface`, `colorOnBackground` | `IdentityOnSurface` | `onBackground`, `onSurface` |
| `surfaceVariant` | the section header band | `identity_surface_variant` | `colorSurfaceVariant` | `IdentitySurfaceVariant` | `surface` |
| `onSurfaceVariant` | field label and secondary text | `identity_on_surface_variant` | `colorOnSurfaceVariant` | `IdentityOnSurfaceVariant` | `onSurfaceVariant` |
| `error` | a value the report hints at | `identity_error` | `colorError` | `IdentityError` | `error` |
| `onError` | content on an error fill | `identity_on_error` | `colorOnError` | `IdentityOnError` | `onError` |

The phone resources are `phone/src/main/res/values/colors.xml` (day) and `values-night/colors.xml` (night), applied by
`Theme.DeviceInfo` in `themes.xml`; the older `focus_button_stroke` is an alias of `identity_accent`. The watch theme is
`wear/.../ui/theme/DeviceInfoWearTheme.kt`, set in `MainActivity`. The check also holds the contrast pairs of
`tokens.json` (3:1 for a marker or glyph on its surface, 4.5:1 for text) in both themes, and the watch's accent and
text roles on its black background.

On the phone (`DEVINF-0069`), `ColorThemePicker` in the System information overflow menu lets the user keep the
default indigo palette (`AUTO`, `LIGHT`, `DARK`) or layer one of six FastMediaSorter tinted `ThemeOverlay` palettes
(`color_themes.xml` and `theme_overlays.xml`: `DARK_GREEN`, `DARK_BLUE`, `DARK_RED`, `LIGHT_GREEN`, `LIGHT_BLUE`,
`LIGHT_RED`) onto the phone System information and Help screens. On the watch (`DEVINF-0082`), `ColorSchemeEntry` at the
end of `SystemInfoScreen` (`WearColorSchemeStore`) defaults to the `DEVINF-0058` indigo dark palette on black glass
(`WearColorScheme.DEFAULT`, verified against `tokens.json` by `check-tokens.ps1`) and lets the user cycle through the
eight optional `FMS_A` Wear palettes (`LIGHT`, `DARK`, `DARK_GREEN`, `DARK_BLUE`, `DARK_RED`, `LIGHT_GREEN`,
`LIGHT_BLUE`, `LIGHT_RED` in `WearColorSchemePalettes.kt`, with all 13 `Colors` roles explicit and
`LocalContentColor provides palette.onBackground` in `DeviceInfoWearTheme.kt`). Those optional palettes leave
`tokens.json`, the default `identity_*` resources, `DeviceInfoWearColors`, launcher artwork, and Play graphics
unchanged.

## 3. Type roles

Typography is shared as roles; each side names its own style. The check holds every name to code that uses it.

| Role | Phone | Watch |
| --- | --- | --- |
| screen title | the toolbar's `textAppearanceTitleMedium` | `title2` |
| section header (open) | `csh_title`, 16 sp bold | `title3`, bold |
| section header (collapsed) | the same header | `caption2` |
| field label | `TextAppearance.DeviceInfo.Item.Subtitle`, in `onSurfaceVariant` | `caption2`, in `onSurfaceVariant` |
| field value | `TextAppearance.DeviceInfo.Item.Title`, in `onSurface` | `body2` |
| note or empty reason | `TextAppearance.DeviceInfo.Dialog.Body` | `caption2`, in `onSurfaceVariant` |

## 4. Section header treatment

Phone: a header band in `surfaceVariant`; the disclosure marker (a solid triangle, pointing down open and to the
reading-start side collapsed) and the group glyph in `accent`; the title in `onSurface` (`CollapsibleSectionHeader`,
`view_collapsible_section_header.xml`). Watch (`DEVINF-0081`): collapsed section chips (`SectionChip` inside
`SectionChipCloud`) use the `surfaceVariant` (`surface`) chip fill with `GroupStateMarker`, the group glyph and
`caption2` title in `accent`, while open headers (`SectionTitle`) sit directly on the watch background as clean
full-width `title3` bold `accent` headings with `GroupStateMarker` and the group glyph so open sections stand apart
from collapsed chips. The marker is the one of `COLLAPSIBLE-GROUP`; the touch targets and the remembered expansion are
`UNIFIED-UI` matters and are not repeated here.

## 5. Group glyphs

One meaning has one glyph and one drawable name on both sides. The table is `tokens.json` (`glyphs`): each phone group
with its drawable and its `ICON-SET` meaning, the watch sections that carry the same glyph, and the watch headers that
have no phone group (`watchOnly`). The watch headers - the nine report sections and the Help row of the same list - are
one sibling set, so every one has a glyph (`ICON-RENDER` 0.25 section 25 rule 1, S0035): Device draws `ic_watch`
(`device.watch`, proposed), Health a pulse trace (`ic_sysinfo_health`, `system.health`, proposed), Environment a leaf
(`ic_sysinfo_environment`, `system.environment`, proposed) and the Help row the question mark of `app.help`
(`ic_help_outline`, the phone's drawing). `check-tokens.ps1` fails when a title string the watch draws as a header has
no glyph. Two phone glyphs (`ic_sysinfo_hardware`, `ic_sysinfo_memory`) map to the entered `system.hardware` and
`system.memory` records, which remain `proposed` in the vocabulary; three belong to the restricted build only. Adoption
of the contract, the proposal and what is not yet measured:
`dev/contracts/ICONOGRAPHY.md`.

## 6. The watch's default dark palette and optional themes

By default, the watch carries the night member of every token on pure black glass (`#000000`, in `tokens.json` under
`watchOverrides`), which is deliberately not a token because the phone's night surface is a dark grey, lighter than
the black glass the watch is built for. `DeviceInfoWearColors` keeps that `DEVINF-0058` indigo dark palette as
`WearColorScheme.DEFAULT`, while `DEVINF-0082` adds eight optional `FMS_A` light and dark palettes (`LIGHT`, `DARK`,
`DARK_GREEN`, `DARK_BLUE`, `DARK_RED`, `LIGHT_GREEN`, `LIGHT_BLUE`, `LIGHT_RED`) via `WearColorSchemePalettes.kt`
and `LocalContentColor` propagation in `DeviceInfoWearTheme.kt`.

## 7. The product mark

The [master and renditions](../../assets/identity/README.md) preserve the decorated `app.info` heredity
(`ICON-RENDER` section 10 items B and E) while elevating full-color launcher, splash, store, site, and help
surfaces (`DEVINF-0074`) with a layered hardware and telemetry emblem (`0..100` master generated from code per
`PRODUCT-IDENTITY` rule 33) on the shared `#303F9F` indigo plate. The phone and watch adaptive launchers draw
the layered master at `0.78x` inside the 108 dp adaptive canvas safe circle. Release builds use dedicated
`ic_launcher_monochrome.xml` layers carrying the clean 44 dp `app.info` silhouette (`master.small` /
`master.mono`); debug builds overlay generated foreground (`#F3821D` corner badge disc at `(36.5, 36.5)` dp,
radius `4` dp) and badged monochrome layers in `src/debug/res/` (`PRODUCT-IDENTITY` rules 5 and 23) so
side-by-side debug installs (`com.sza.deviceinfo.debug`) stand apart from Google Play builds. The phone
status bar notification icon (`ic_notification.xml`) keeps the clean 24 dp white `app.info` silhouette so
Android can tint it.

`scripts/identity/build-identity.ps1` generates the master SVG, the Android artwork, the Play graphics, the site
icons and favicon, the GitHub social preview and the help title picture. The help generator shows the
vocabulary glyphs beside the control names.

## 8. Changing the identity

Change a value in `tokens.json`, then in the phone colors (day and night) and in `DeviceInfoWearTheme.kt`, in one edit,
and run the check (0.2 s). After a product mark or launcher plate change, run `scripts/identity/build-identity.ps1` and its `-Check`.
Changing an in-app glyph means changing the drawable in both modules and the row in `tokens.json`.
A new glyph picks an existing meaning of the vocabulary or is proposed first (`dev/contracts/ICONOGRAPHY.md`).
Both apps change in the same ticket; a one-sided change records why in `docs/PARITY_MATRIX.md` (rows PM-040 and PM-041).

## 9. Evidence still owed

The same three screens (the report, a collapsed group, an expanded group) on the phone in light and dark and on the
watch in dark, from a device or an emulator, do not exist yet. They are an open manual check of S0007's device run, not
a pass; the check above proves the values and the drawings are the same, not that the rendered screens look the same.
