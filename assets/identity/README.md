# DeviceInfo artwork

The product mark is based on ICON-SET meaning `app.info`. The flat glyph in `glyphs/app.info.svg` is copied
byte for byte from the shared glyph library, pinned by SHA-256, and serves as `master.small` and `master.mono`
for small and single-color surfaces. The full master in `master/mark.svg` is generated from code
(`PRODUCT-IDENTITY` rule 33) as a layered hardware and telemetry emblem on the `#303F9F` `launcherPlate` token
from [tokens.json](../../docs/design/tokens.json), preserving the `app.info` circle-and-`i` silhouette
(`DEVINF-0074`).

Run `pwsh -NoProfile -File scripts/identity/build-identity.ps1` from the repository root on Windows. It writes
the master, launcher layers, notification silhouette, site favicon, help marks, splash artwork and
PNG renditions, then records their SHA-256 in [identity-manifest.json](identity-manifest.json).
Use `-Check` to compare with the current inputs.

## Fonts

The generators use files in [font/](font/) under the SIL Open Font License 1.1.
[Manrope ExtraBold](font/OFL-Manrope.txt) supplies the DeviceInfo wordmark on the phone splash,
the Play feature graphic, both social cards and the Android TV banners (320 x 180 and 1280 x 720).
The store and TV renderers load `Manrope-ExtraBold.ttf` directly and draw the letter outlines in white.

Splash slogans use [Noto Serif Italic](font/OFL-NotoSerif.txt) for Latin and Cyrillic,
[Noto Naskh Arabic](font/OFL-NotoNaskhArabic.txt) for Arabic and Urdu,
[Noto Sans SC](font/OFL-NotoSansCJK.txt) for Simplified Chinese,
[Noto Sans Bengali](font/OFL-NotoSansBengali.txt) for Bengali and
[Noto Sans Devanagari](font/OFL-NotoSansDevanagari.txt) for Hindi.

## Surfaces

| Surface | Source of the picture |
| --- | --- |
| Phone and Wear OS launchers | Generated Android layered foreground and plate resources (`0.78x` on the 108 dp canvas). Release builds use `ic_launcher_monochrome.xml` (44 dp `app.info` silhouette) as their themed layer; debug builds overlay `src/debug/res/` foreground and monochrome layers carrying the `PRODUCT-IDENTITY` rule 23 orange (`#F3821D`) corner badge disc. |
| Phone notification and splash | The 24 dp `app.info` status icon (`ic_notification.xml`) and the localized splash vectors (`ic_splash_app_brand.xml`) in the phone resources. |
| Google Play | Play listing icon (512 x 512) and feature graphic (1024 x 500) rendered into local `publishing/play/listing/`. |
| GitHub | [Repository social preview](../../docs/github/social-preview-1280x640.png). |
| Landing, privacy pages and hub card | The [site icon](../../site/assets/icon-512.png) serves the landing identity, the privacy link preview and the hub card. The landing link preview is the [social card](../../site/assets/social-card-1200x630.png). All six pages link the [favicon](../../site/assets/favicon.svg). |
| Help | Both help roots contain a byte-identical copy of the favicon for the title image and tab icon. The element glyphs come from the `glyphs/` files named by vocabulary id in the help sources. |

The vendored help glyphs are `action.copy`, `action.refresh`, `action.save`, `action.search`,
`action.send-to`, `action.share`, `app.help`, `nav.collapse` and `nav.expand`.
The icon vocabulary records their provenance. The in-app controls retain their existing glyphs.

The help screenshots come from `scripts/help/capture-help.ps1` and are kept under `scripts/help/captures/`, and the
Google Play listing screenshots come from `scripts/store/capture-play-screenshots.ps1` under `scripts/store/captures/`
(`PRODUCT-IDENTITY` rule 16, verified by `scripts/store/check-play-screenshots.ps1`). The README, internal
documentation, help and site contain no diagrams.
