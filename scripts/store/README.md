# Store graphics and Google Play listing screenshots

`scripts/store/` holds the scripts and recipes for store-facing graphics outside the app UI (`PRODUCT-IDENTITY` rules 7 and 16):

| File | Role |
| --- | --- |
| `render-store-assets.ps1` | Renders the Play listing icon (512 x 512) and feature graphic (1024 x 500) under local `publishing/play/listing/`, plus `docs/github/social-preview-1280x640.png` from the vector identity master (`-Check` verifies decoded pixels). |
| `test-render-store-assets.ps1` | Isolated self-test of `render-store-assets.ps1`. |
| `play-capture-recipes.json` | Repeatable Google Play screenshot recipe across `en-US`, `ru-RU` and `uk` for `phone` (`store` flavor) and `wear`. |
| `capture-play-screenshots.ps1` | Drives emulators in controlled demo state, screens UI dumps for exposed identifiers, converts to 24-bit RGB PNG and writes provenance to `scripts/store/captures/screenshots-manifest.json`. Supports `-DryRun`. |
| `check-play-screenshots.ps1` | Static gate checking manifest provenance, Play dimensions/aspect/count bounds, 24-bit RGB format, SHA-256 hashes, input hash currency and PII verdicts (`NOT HELD` exit 0 before capture; `-Require` fails if absent). |
| `test-capture-play-screenshots.ps1` | Fast isolated self-test covering `-DryRun`, positive/negative Play checks, PII dump screening and CLI exit codes. |

## Capturing Play screenshots at release

1. Validate the recipe offline (no device required):
   `pwsh -NoProfile -File scripts/store/capture-play-screenshots.ps1 -DryRun`
2. Build or locate pinned non-sentinel `phone` (`store` flavor) and `wear` APKs, claim an unused API 33+ phone emulator (`Pixel_9`) and Wear OS round emulator (`Wear_OS_Large_Round`), then capture all authored locales:
   `pwsh -NoProfile -File scripts/store/capture-play-screenshots.ps1 -PhoneSerial <serial> -WearSerial <serial> -ProductVersion <versionName>`
3. Verify the resulting PNGs under `scripts/store/captures/<surface>/<listing-locale>/<shot>.png` and manifest provenance:
   `pwsh -NoProfile -File scripts/store/check-play-screenshots.ps1 -Require -ExpectVersion <versionName>`
4. Visually inspect every captured image, then complete Google Play Console upload manually as an owner-authorized release step.
