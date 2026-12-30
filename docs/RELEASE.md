# Release procedure - DeviceInfo for Android and Wear OS

The first release went to Google Play, phone and watch in one listing, under the application id `com.sza.deviceinfo`.
Google Play is the install channel; the GitHub release APKs and their SourceForge mirror are side copies, and
`INSTALL-TRUST` and `UPDATE-MANIFEST` stay unbound. **A release is run only on the owner's order**: nothing here tags,
pushes, uploads or publishes by itself, and the build side never does either.

## Owner decisions this procedure carries out (S0008, 2026-11-13)

- Application id `com.sza.deviceinfo`, shared by phone and watch, frozen since the Play Console app was created with it
  (2026-11-13).
- Signing: the key directory `$HOME/.sza/secrets/deviceinfo-mob/` is outside this repository (`REPO-LAYOUT` 0.13 rule 10; the legacy directory `P:\ANDROID\DeviceInfo_credentials` stays on disk until a release signs from the vault). Play App Signing: the
  product's own key is imported as the app signing key (possible only at the first release, so it is one-way) and a separate
  upload key signs the bundles. No key material, password or `keystore.properties` ever enters this tree.
- Public remote `SerZhyAle/DeviceInfo_Android`; the hosted privacy pages under `site/` are published from there.
- License MIT; store name `DeviceInfo`.
- Beside Google Play, each release publishes a GitHub Release of its tag with the phone and watch release APKs and their
  `.sha256` files, signed with the **upload key** (as the 2.61.1151.340 preview was); its notes say that they are not
  signature-compatible with the Google Play install (owner, 2026-12-02, DEVINF-0054).
- SourceForge mirror (owner, 2026-11-28 and 2026-12-05, DEVINF-0060): https://sourceforge.net/projects/deviceinfo-android/
  holds the GitHub releases through the one-time import (`SOURCEFORGE-CHANNEL`). It does not follow later releases: each
  later import, default-download change and metadata edit waits for the owner's go, and every imported APK is hashed
  against its `.sha256`.

## Owner-only steps

These need the owner's hands, a console account or a physical device; the build side cannot do them.

1. **Create the upload key.** Done on 2026-11-14 by S0029, migrated to `$HOME/.sza/secrets/deviceinfo-mob/` on 2026-12-15 (`DEVINF-0116`, keeping `P:\ANDROID\DeviceInfo_credentials` until a release signs from the vault): the vault holds `upload-keystore.p12`
   (alias `upload`) with `keystore.properties` beside it, and the app signing key `app-signing-keystore.p12` (alias
   `appsigning`) with `app-signing.properties`; both are PKCS12, RSA 2048, valid 10000 days, and their passwords are only
   in those two properties files. The `keystore.properties` format: `storeFile` (a file name relative to that directory,
   or an absolute path), `storePassword`, `keyAlias`, `keyPassword`. The off-machine copy of the whole directory is still
   the owner's step: it is the only copy of both keys.
2. **Tell Gradle where the key is.** Done on 2026-11-14 by S0029, repointed on 2026-12-15: `deviceinfo.signing.dir=C:/Users/serzh/.sza/secrets/deviceinfo-mob`
   is in `%USERPROFILE%\.gradle\gradle.properties`. The same line, or the environment variable `DEVICEINFO_SIGNING_DIR`,
   is how another machine is set, the way the build JDK is set. Without it every release packaging task stops with a
   message that says exactly this.
3. **The Play Console app** `com.sza.deviceinfo` was created on 2026-11-13 on the owner's order (personal account, App,
   Free; the package name is bound to the account from that day). Done there: every App content declaration from
   `publishing/play/listing/PLAY_DATA_SAFETY.md` (privacy URL, no restricted access, no ads, audience 18 and over, no advertising ID, not a
   government app, no financial or health features, Data safety "no data collected or shared", a fresh IARC questionnaire:
   ESRB Everyone, ClassInd L), store settings (Tools, `sza@ukr.net`, the landing as website), the default listing saved as
   a draft in en-US, ru-RU and uk from `publishing/play/listing/PLAY_LISTING.md` with the icon and the feature graphic, and the Wear OS
   form factor added. On 2026-11-15 (S0029) four phone screenshots and three watch screenshots per listing language were
   uploaded from the `Pixel_9` and `Wear_OS_Large_Round` emulators and the listing saved, so all setup tasks are done and the
   Wear OS form reads "1 of 3 complete". On 2026-11-15 (S0014) the Google-generated app signing key that the console
   created with the app was replaced by the product's own key (SHA-256 `25:2C:D1..`) through App signing > Change key,
   the upload key was registered, both bundles went to internal testing, the Wear OS opt-in was accepted and the first
   production release was sent for review. `pepk.jar` does not run on an Oracle JDK (its JCE refuses the unsigned
   BouncyCastle inside the jar: `NoSuchAlgorithmException: RSA/NONE/OAEPWithSHA1AndMGF1Padding`); put a signed
   `bcprov-jdk18on` jar (the Gradle cache holds one) first on the classpath and run the main class
   `com.google.wireless.android.vending.developer.signing.tools.extern.export.ExportEncryptedPrivateKeyTool`, or use an
   OpenJDK.
4. **The remote** `SerZhyAle/DeviceInfo_Android` (public, created 2026-11-13, branch `main`) deploys `site/` to its Pages
   address (`https://serzhyale.github.io/DeviceInfo_Android/`) through `.github/workflows/pages.yml` on every push to `main`
   that touches `site/` or `scripts/site/`, so the privacy URL answers before the Play submission. The same deploy publishes
   the landing in three locales (S0012); the workflow runs `pwsh -NoProfile -File scripts/site/render-landing.ps1 -Check`
   first and refuses to deploy unless it exits 0 - run it locally before the push too. The landing's Google Play button names the listing of the application id, so it answers only once
   the listing is published (see "After the site and the listing are live").
5. **Screenshots** of the phone (`store` flavor) and the watch app across `en-US`, `ru-RU` and `uk`, generated reproducibly via `scripts/store/capture-play-screenshots.ps1`, visually reviewed, and uploaded by the owner to Google Play Console.

## The release run

Take the Build lock first (`Enter-BuildLockOrExit` of the canon's `locks/agent-lock.ps1`); another session may build at the
same moment.

**One command for steps 1 to 8 (DEVINF-0127).** `pwsh -NoProfile -File scripts/release/prepare.ps1 -BundletoolJar <jar>
-PhoneSerial <serial> -WearSerial <serial> -PriorPhoneApk <published phone APK> -PriorWearApk <published watch APK>` runs
the steps below in order without further input (gates, contract catch-up report, tests, pin, dependencies, bundles,
package and Play pre-upload checks, dex coverage, stale screenshot slices, the walk of the minified build from
`scripts/release/walk-recipe.json` with the crash buffer read, the update over the published build, a release notes
draft) and writes `preflight.json` into the release folder. It is release tier: in an agent shell it refuses (exit 6)
without `DEVICEINFO_TIER=Release`. A re-run after a failure keeps the pin (`-NewPin` cuts a new one) and reuses every step
whose recorded input hash is unchanged and which passed, naming it `reused` in the sweep; `-Force <step>` reruns one,
`-Plan` only lists what would run. For each stale screenshot slice it drafts an attestation into
`carry-forward-draft-help.json` and `carry-forward-draft-store.json`; after looking at the changed inputs, the release
session carries the slices nothing visible changed in with `-CarrySlice <slices> -CarryReason "<why>"`, and the rest are
recaptured on the devices. Steps 3a and 3b's visual review, Send to phone on a paired pair, and the ru-RU and uk release
notes stay with the release session; nothing is dropped and the ship step (9) is not part of it.

1. **Fast gates**, all must exit 0:
   `pwsh -NoProfile -File scripts/harness.ps1 spec_catalog/validate`,
   `pwsh -NoProfile -File scripts/harness.ps1 spec_catalog/release-queue -Validate`,
   `pwsh -NoProfile -File scripts/port-ledger/check-drift.ps1`,
   `pwsh -NoProfile -File scripts/port-ledger/check-scope.ps1`,
   `pwsh -NoProfile -File scripts/port-ledger/check-local-divergence.ps1 -RequireClassified`,
   `pwsh -NoProfile -File scripts/docs/check-surfaces.ps1`,
   `pwsh -NoProfile -File scripts/docs/check-docs.ps1` (exit 0; a `PASS WITH ADVISORIES` verdict is read, not skipped: each advisory is a rule 4 gap the release notes),
   `pwsh -NoProfile -File scripts/identity/build-identity.ps1 -Check` (exit 0 when the master, manifest and renditions agree),
   `pwsh -NoProfile -File scripts/parity/check-matrix.ps1`,
   `pwsh -NoProfile -File scripts/design/check-tokens.ps1`,
   `pwsh -NoProfile -File scripts/contracts/check-pointers.ps1`,
   `java phone/src/test/java/com/sza/deviceinfo/ui/PhoneUiSizingResources.java`,
   `java wear/src/test/java/com/sza/deviceinfo/wear/ui/WearUiSizingResources.java`,
   `pwsh -NoProfile -File scripts/release/check-version-parity.ps1`,
   `pwsh -NoProfile -File scripts/harness.ps1 releases/release-ledger show`,
   `pwsh -NoProfile -File scripts/harness.ps1 releases/release-ledger probe` (reads the declared Play tracks through a transient edit that it opens and deletes, so it is an edit user of `com.sza.deviceinfo`: run it only while no publishing edit, Console write or other probe of the app is open, `GOOGLE-PLAY` 0.4 rule 19; `unverified` when `SZA_PLAY_SERVICE_ACCOUNT_JSON` is unset; a track read is read access only, never write access),
   `java phone/src/test/java/com/sza/deviceinfo/service/WearPayloadParity.java phone/src/main/kotlin/com/sza/deviceinfo/domain/model/WearSystemInfoReportPayload.kt wear/src/main/kotlin/com/sza/deviceinfo/wear/data/wear/WearSystemInfoReportPayload.kt`,
   `pwsh -NoProfile -File <canon>/tools/check-wear-listing-surfaces.ps1 -RepoRoot .` (verifies that every listing language in `publishing/play/listing/PLAY_LISTING.md` names every Wear OS surface declared in the watch manifest, such as the status tile, and claims none it does not ship; `GOOGLE-PLAY` section F),
   and the canon compliance gate `tools/check-compliance.ps1`
   from the installed plugin root. The **contract gate** is the first step of the release, before the version is cut
   (CONTRACTS section 6 item 6, the owner's order of 2026-11-15; the `contract-sync` catch-up). Run
   `contract-lag.ps1 -Product deviceinfo-mob -EmitSpec -OutFile temp/contract-catchup-deviceinfo-mob.md` from the
   plugin root's `tools/` folder (it lists this repository's rows in the catalog's registry): read every document-log
   entry between each row's version and the contract's current one against the code, fix a real divergence or record it as
   a dated exception (`_meta/RULES.md` section 7), then move this product's own rows to the current versions with a fresh
   `Verified` date and re-run `contract-lag.ps1 -Product deviceinfo-mob`. A release is not cut on a row that is
   behind, partial, pending or unparsed without a dated reason in the row naming what is not yet taken; the remaining count
   goes into the release verdict. Nothing above 5 seconds runs here between releases: a build or a suite with no fast form
   is a `RELEASE` item in that step's record, not a silent wait.
2. **Tests.** `.\gradlew.bat -p buildSrc test` (the fixed-instant vectors of `VersionStampTest` and `ReleaseSigningTest`),
   `.\gradlew.bat :phone:testStoreDebugUnitTest :phone:testRestrictedDebugUnitTest :wear:testDebugUnitTest` (the bare `:phone:testDebugUnitTest` is ambiguous under the `distribution` flavors).
3. **Pin the version.** `pwsh -NoProfile -File scripts/release/new-version-pin.ps1` prints the three Gradle properties and the
   tag name for the instant of the run: `-Pdeviceinfo.pin.versionName=.. -Pdeviceinfo.pin.versionCode.phone=..
   -Pdeviceinfo.pin.versionCode.wear=..` and `tag v<versionName>`. The versionName is byte-identical in both packages, the
   codes sit in the disjoint bands of the two families, and buildSrc stops a pin that is not one instant of each partition.
3a. **Help screenshots (S0032, CONTEXT-HELP rung 2).** The help pages carry a picture of the real screen per locale and
   theme, and the phone page a second one with the overflow menu open and notifications off (the recipe's `shots`,
   DEVINF-0090), captured against the pinned version, so this step needs the pin of step 3 and a device. Build the debug
   packages with the pin (`.\gradlew.bat :phone:assembleDebug :wear:assembleDebug` with the three pin properties); start a
   phone or emulator on API 33 or newer (the per-app language) and a Wear OS device or emulator; run
   `pwsh -NoProfile -File scripts/help/capture-help.ps1 -PhoneSerial <serial> -WearSerial <serial> -ProductVersion <versionName>`
   (it refuses to record the build sentinel, and stops without writing when a capture fails its own proof of language or theme),
   then `pwsh -NoProfile -File scripts/help/render-help.ps1`. On the first adoption read what the capture recorded as absent
   (parts no picture shows, such as the watch's Help row at the end of the list), then
   `pwsh -NoProfile -File scripts/help/check-help-captures.ps1 -WriteBaseline` once. The first run that takes the menu
   picture also shrinks the baseline: the gate names each menu entry of `system-info` it still lists as absent, so run
   `-WriteBaseline` once more, then close registry exception E7 of `CONTEXT-HELP`, move this product's registry row and
   the pointer `dev/contracts/CONTEXT-HELP.md`, and record the run in DEVINF-0090. Then
   `pwsh -NoProfile -File scripts/help/check-help-captures.ps1 -Require -ExpectVersion <versionName>` and
   `pwsh -NoProfile -File scripts/help/check-help-map.ps1` exit 0, and a person looks at the rendered pages: every pin on the
   part it names, in en, ru and uk, in both themes, demo content only. The pictures, the records and the pages are committed
   with the release commit. When no visible part of a slice (`<page>/<locale>`) changed since its capture, the slice may
   be carried to this version instead of recaptured (DEVINF-0123, `CONTEXT-HELP` 0.8 item S): add an attestation to
   `scripts/help/captures/carry-forward.json` (format in `scripts/help/_carry-forward.ps1`) naming the record's version
   and hash, this version, the current input hash, the changed input paths and the reason; the gate honours it only while
   that hash is current, so recapture only the slices whose screens changed.
3b. **Play listing screenshots (DEVINF-0065, PRODUCT-IDENTITY rule 7).** Using the pinned `store` phone build
   (`phone-store-debug.apk` or `phone-store-release-universal.apk`) and `wear` build on an API 33+ phone emulator
   (`Pixel_9`) and Wear OS round emulator (`Wear_OS_Large_Round`), run:
   `pwsh -NoProfile -File scripts/store/capture-play-screenshots.ps1 -PhoneSerial <serial> -WearSerial <serial> -ProductVersion <versionName>`
   and verify with `pwsh -NoProfile -File scripts/store/check-play-screenshots.ps1 -Require -ExpectVersion <versionName>`
   (exit 0). A listing locale whose screens did not change may be carried forward the same way, through
   `scripts/store/captures/carry-forward.json` with the slice `<listingLocale>` (`PRODUCT-IDENTITY` 0.10 section 11).
   Review every PNG visually for clipping or exposed identifiers before uploading manually as owner step 5;
   never trigger a Play upload automatically.
4. **Notices and telemetry claim.** Run `.\gradlew.bat :phone:dependencies --configuration storeReleaseRuntimeClasspath`
   (the phone module has the flavors `store` and `restricted`, S0009; only `store` has a release variant and ships) and
   `.\gradlew.bat :wear:dependencies --configuration releaseRuntimeClasspath`; every group id they list is named in `phone/src/main/assets/THIRD-PARTY-NOTICES.txt` and none is an
   analytics, advertising or tracking library.
5. **Build both bundles with the pin:**
   `.\gradlew.bat :phone:bundleRelease :wear:bundleRelease -Pdeviceinfo.pin.versionName=.. -Pdeviceinfo.pin.versionCode.phone=..
   -Pdeviceinfo.pin.versionCode.wear=..`. The release variant minifies and shrinks resources; lint-vital runs inside it. `:phone:bundleRelease` covers the `store`
   flavor alone: the `restricted` flavor (S0009) has no release variant, so it cannot be packaged, signed or uploaded by this
   command. When invoked through `scripts/build/run-gradle.ps1` with `-Pdeviceinfo.pin.versionName=..`, the ledger build hook records both release artifacts in `dev/releases/builds.json`; when invoked directly via `.\gradlew.bat`, record them with `pwsh -NoProfile -File scripts/harness.ps1 releases/release-ledger build -Package phone -Flavor store -Kind release -Version <versionName> -Artifact phone/build/outputs/bundle/storeRelease/phone-store-release.aab` and the same for `-Package wear -Flavor default -Kind release -Version <versionName> -Artifact wear/build/outputs/bundle/release/wear-release.aab`.
6. **Read the packages back and run the `GOOGLE-PLAY` pre-upload checks** (P5 and `GOOGLE-PLAY` section 4 rung 2): `pwsh -NoProfile -File scripts/release/read-package-info.ps1 <bundle or apk>
   -ExpectedName <versionName> -ExpectedCode <that family's code> -AllowedPermissions ..` for each of the two artifacts
   (an `.aab` needs `-BundletoolJar`). The allowed lists are `ACCESS_NETWORK_STATE,POST_NOTIFICATIONS` for the phone and
   `ACCESS_WIFI_STATE` for the watch; the check refuses `INTERNET`. Then re-read Play's target-API floors into
   `publishing/play/listing/PLAY_RELEASE_RECORD.md` (rule 8) and run `pwsh -NoProfile -File scripts/release/check-play-upload.ps1 -Bundle <aab> -Family phone|wear -BundletoolJar <jar> -VerdictOut temp/release/<versionName>/play-upload-<family>.json`
   for both bundles (checks `versionCode` above all prior codes, target-API floor, universal-APK reach via `bundletool` + `aapt2`, and no new `FOREGROUND_SERVICE` type unless its App content declaration is saved and named with `-DeclaredForegroundService`); the verdict file is the publisher's written pre-upload PASS. Before the watch bundle is uploaded, run `pwsh -NoProfile -File <canon>/tools/check-wear-scrollbar.ps1 -RepoRoot .` (every scrolling watch screen draws a scroll indicator, `GOOGLE-PLAY` rule 34) and require exit 0; it does not replace the walk of rule 24. Managed publishing is off (`GOOGLE-PLAY` section 16 item B), so an approval publishes by itself and Send for review is the last control point. Before sending the submission for review, after the updated store listing is saved in Play Console, run `pwsh -NoProfile -File <canon>/tools/check-wear-listing-surfaces.ps1 -RepoRoot . -Live` (reads every live Play listing language back from the Play Developer API `edits.listings.list` under the per-application Play lock, never judging from the repository files alone; run only while no publishing edit or Console write is open) and require exit 0. Under `GOOGLE-PLAY` 0.8 section 12 item A (beside rule 22), a Console release-page flag for a `BOOT_COMPLETED` foreground-service start does not block Save or Send changes for review: resolve any named symbol against the shipped AAB's embedded `BUNDLE-METADATA/com.android.tools.build.obfuscation/proguard.map` (rule 5), record whether a real path or only R8 horizontal/class merging exists, and call it cleared only after a fresh upload shows it gone (DeviceInfo currently declares no `BOOT_COMPLETED` receiver and no `FOREGROUND_SERVICE*` permission or `foregroundServiceType`).
7. **Run the release variant on a device.** R8 and Gson are proven only on the release build: install the signed release
   packages on a phone and a watch (a universal APK from `:phone:assembleRelease` and `:wear:assembleRelease` with the same pin) and run
   **Send to phone** end to end. Inspect the phone notification icon, open every report section and check the help title and control glyphs in the shipped locales. A crash or an empty report stops the release. Before offering those release APKs outside Google Play (GitHub Release or SourceForge), run `pwsh -NoProfile -File <canon>/tools/check-android-registration.ps1 -Apk <release-apks> -Record publishing/play/listing/PLAY_RELEASE_RECORD.md` (`GOOGLE-PLAY` 0.11 rule 33, section 15) and keep its command, exit code and output with the release.
8. **Update over a prior install.** The first package has no prior install; the proof is recorded as not applicable for the
   first version and becomes mandatory from the second one (canon invariant 6). Install the previous GitHub Release APKs
   (upload-key signed) on the phone and watch, open a section, then `adb install -r` the new release APKs and check that
   the install succeeds, the section stays open and nothing crashes.
9. **The ship step, on the owner's order for the exact release only.** One command runs the channel steps
   (DEVINF-0128): `pwsh -NoProfile -File scripts/release/ship.ps1 -Version <versionName>` lists them offline (`Plan`), and
   `-Mode Ship -Execute -AuthorizationSha256 <SHA-256 of play-authorization.json>` runs them. See "The ship command"
   below; the rest of this step is what it does, and the path by hand for a step the order skips. The bundles reach Google Play by the canon's Play Developer API procedure (the `store-publish` Google Play reference, section 7, with `GOOGLE-PLAY` 0.4), carried out by `scripts/release/publish-play-release.ps1` as the section "Publishing through the Play Developer API" below describes. When that section stops the API path (a first-use stop, a missing capability), the owner uploads the bundles in the Play Console instead, with no API edit open for the app, each upload, save and Send for review separately authorized (internal testing first for a first publication of a form factor; phone and watch on their respective form-factor tracks),
   At the artwork release use the manifest's Play icon and feature graphic and the GitHub social preview from the [artwork inventory](../assets/identity/README.md).
   Compare the listing and site with the generated renditions after publication (PRODUCT-IDENTITY section 6 rung 5).
   Write the release notes from `publishing/play/listing/PLAY_LISTING.md` (`<en-US>`, `<ru-RU>`, `<uk>`, each <= 500 characters) and `CHANGELOG.md`, move `[Unreleased]` of the changelog under
   the new version, tag `v<versionName>` and push. Keep a copy of each shipped `.aab` under a `versionCode`-tagged name and never delete Play's mapping row (`GOOGLE-PLAY` rule 5); record the track state, review batch and any verdict in `publishing/play/listing/PLAY_RELEASE_RECORD.md` (rules 16, 21) and add one section 5 row per published bundle there (version name, family, `versionCode`, tracks, SHA-256, `minSdk`, `targetSdk`, required features, ABIs and foreground-service items, taken from `play-upload-<family>.json`; the next release's gates read it as the baseline), and record each channel step in the release ledger with `pwsh -NoProfile -File scripts/harness.ps1 releases/release-ledger publish -Key <play-phone-internal|play-wear-internal|play-phone-production|play-wear-production> -Version <versionName> -State <live|submitted> -Ref <ref> -Url <url>`.

## Publishing through the Play Developer API (DEVINF-0062, DEVINF-0063)

The publisher is `scripts/release/publish-play-release.ps1` (DEVINF-0063), DeviceInfo's own: PowerShell 7, no module, the library `scripts/release/PlayPublisher.ps1`. State on 2026-12-23: it is proven offline against a simulated Play Developer API by `scripts/release/test-play-publisher.ps1`, and its first live run published `2.61.2171.858` on 2026-12-17 (upload, automatic commit and ReadBack; `PLAY_RELEASE_RECORD.md` section 8.1). `SZA_PLAY_SERVICE_ACCOUNT_JSON` is set on the developer machine and names a file outside every repository (contents never read here); a track read proves read access only. The FastMediaSorter Python publisher is ineligible and is not run against this app: it commits every invocation, omits the review guard and reads a fixed key path. Every item below is recorded in `publishing/play/listing/PLAY_RELEASE_RECORD.md` section 8 before the Play write it gates.

**The release folder** (`temp/release/<versionName>`, or `-ReleaseDir`), written by the release flow after steps 1 to 8:

| File | Written by | Content |
| --- | --- | --- |
| `play-authorization.json` | the release session from the owner's order | `applicationId`, `version`, `ownerOrder` (the owner's words ordering this exact release), `orderedOn`, `authorizedWrites` (`upload`, `commit`), `expectedPendingChanges` (the unsent Console changes the order includes), `notes`, `notesSha256`, and `artifacts[]` with `family` (`phone`, `wear`), `file`, `sha256`, `versionCode`, `track`, `status` (`completed` or `draft`) |
| `preflight.json` | the release session after steps 1 to 8 | the written pre-flight verdict: `version`, `verdict` (`PASS`), `writtenAt`, `sweep` (what ran) |
| `play-upload-phone.json`, `play-upload-wear.json` | `scripts/release/check-play-upload.ps1 -Bundle <aab> -Family <family> -VerdictOut <file>` (step 6) | the bundle gate's verdict: the bundle's SHA-256, package, versionName, versionCode, reach facts, the foreground-service delta and the declared types |
| `release-notes.json` | the release session from `publishing/play/listing/PLAY_LISTING.md` and `CHANGELOG.md` | `en-US`, `ru-RU`, `uk` (never `uk-UA`), each within 500 characters |
| the `.aab` files | copied from the build outputs under the names the authorization gives | the signed bundles, kept by `versionCode` (`GOOGLE-PLAY` rule 5) |
| `console-observation.json` | the owner, from Publishing overview, at most 15 minutes before Publish | `applicationId`, `observedAt` (with its offset), `inReview`, `pendingChanges`, `consoleWritesQuiet`, `observedBy` |

**The three modes.** `-Mode Plan` (the default) is the dry-run: it judges every input offline and sends no request. `-Mode Publish -Execute -AuthorizationSha256 <SHA-256 of play-authorization.json>` publishes and writes `play-publish.json`; `-Mode ReadBack -Execute -AuthorizationSha256 <..>` reads back and writes `play-readback.json`. A live mode refuses to start without `-Execute`, with another hash, or in an agent shell without `DEVICEINFO_TIER=Release`. Exit codes: 0 done, 1 a stop, a refusal or a read-back mismatch, 2 not started, 3 an indeterminate commit (reconcile with ReadBack; Publish never runs again for that release). Both live modes print the section 8.2 row of the release record.

1. **Bind the release.** The owner ordered this exact release; steps 1 to 8 above passed for both bundles (frozen application id and upload signer, monotonic version codes, reach, target-API floors, `check-play-upload.ps1`); the signed `.aab` files and the localized release notes are identified. The publisher stops (`STOP <code>`, exit 1) without the owner's order, without `preflight.json` naming the version with `PASS`, without a `PASS` of the bundle gate for the same bytes, code and version, on a version code outside its family's band or not above every code the record holds, on a watch bundle on a phone track or the reverse, on notes outside the three languages or over 500 characters, and on a staged rollout.
2. **Bind access.** A service account allowed to upload and commit for the app, a client that sends `changesInReviewBehavior=ERROR_IF_IN_REVIEW` on the automatic commit and on the held fallback (the publisher does, on both), and one edit that holds every artifact and track of the release. The key file sits outside every repository; the publisher refuses a key inside one and reads its content only in a live mode, never printing or writing it.
3. **One work stream for the application id.** No other publisher, Console write or edit-opening probe (`releases/release-ledger probe`, which takes no lock) runs meanwhile; the publisher serializes its own runs by an operating-system lock in `temp/play-lock`, and the Console observation attests that Console writes have stopped. An edit-deleted answer is an invalidation to reconcile, not a payload fault: the publisher stops with `edit-invalidated` and sends nothing more.
4. **One release, one edit, one commit - Shape 1 (One salvo)** (`GOOGLE-PLAY` rule 28 and 0.6 section 10 rule 31; 0.8 section 12 item D): this product takes Shape 1 ("One salvo"): phone and watch of one release travel together in one edit, committed once (`internal` and `wear:internal` first for a first publication of a form factor). A phone-only release is one authorization with one artifact when the watch has no material change; nothing is committed while a submission of the app is in review (rule 29). With managed publishing off, a Play Console release reaches the same Shape 1: each Save queues under "Changes not yet submitted for review" and one "Send changes for review" submits them together, recording the Publishing overview change count (rule 16).
5. **Stop before unsupported first use** (rule 22). The publisher requires an accepted prior artifact of each family it uploads in the record's section 5 (today `261115134` and `261115138`, uploaded through the Console on 2026-11-15) and stops with `first-aab` otherwise; the API accepted an AAB of each form factor for this app on 2026-12-17. `check-play-upload.ps1` compares the merged release manifest with the previous baseline for new foreground-service types (none today); a new type is declared and saved in App content before any upload, outside any API edit, and passed to the gate as `-DeclaredForegroundService`; an unavailable form stops the API path.
6. **Before the commit.** The Console observation says the whole app is clear of review, other tracks and Console-only changes included, and that the unsent changes equal the order's count; the publisher judges it before the first request and again immediately before the commit, and reads the release lifecycle of every track of both families, which can add a stop and never clears one. An active or unknown review, a missing guard or `CHANGES_ALREADY_IN_REVIEW` stops the commit path. The fallback `changesNotSentForReview=true` is sent only after the refusal that names that parameter (rule 18). A lost commit response is never retried (exit 3); ReadBack comes first.
7. **After the commit.** ReadBack reads the package, exact track, version code, rollout status and notes languages through a transient read edit, deleted at once, then `applications.tracks.releases.list` per track, as a track reading and never as `live`; Publishing overview, Policy status and App content are separate evidence from the Console; public serving by `scripts/release/read-play-public.ps1`; the ledger steps of "After the site and the listing are live".

The Play Console remains the path for app setup, App content declarations, the Wear OS opt-in and Send for review. No live step of this section is run between releases; the Plan mode and the self-test are.

### The ship command (DEVINF-0128)

`scripts/release/ship.ps1` (library `ShipRelease.ps1`, self-test `test-ship.ps1`, also `.\a.ps1 ship`) is a thin step over the publisher, `gh` and the release ledger. State on 2026-12-23: proven offline against a simulated GitHub and the simulated Play API; its first authorized run shipped `2.61.2171.858` on 2026-12-17 and ReadBack confirmed both tracks.

**Before it runs:** the release commit is made and the tag `v<versionName>` is pushed, both on the owner's order (`ship` never commits, tags or pushes, and `gh release create --verify-tag` refuses a missing tag). The release folder holds the publisher's files of the table above, `DeviceInfo_phone_<versionName>.apk` and `DeviceInfo_wear_<versionName>.apk` (upload key) with their `.sha256` files, `github-notes.md`, and in `play-authorization.json` one more object, so one hash covers the whole order:

```json
"ship": {
  "apks": [ { "family": "phone", "file": "DeviceInfo_phone_<versionName>.apk", "sha256": ".." },
            { "family": "wear",  "file": "DeviceInfo_wear_<versionName>.apk",  "sha256": ".." } ],
  "skip": []
}
```

`skip` takes any of `changelog`, `github`, `play`, `ledger`, `sourceforge`.

**What runs, in order:** the GitHub Release with the four files and the note that they are not signature-compatible with the Google Play install (an existing release is accepted only when it holds exactly these files); the changelog heading, moved from `[Unreleased]` once the first channel succeeded; `publish-play-release.ps1` Publish and ReadBack; the ledger rows of what succeeded and, after a read-back Play publication, the release record's rows: one section 5 bundle row per artifact, with the facts of `play-upload-<family>.json` (a missing or differing verdict fails the run until the row can be written), and the section 8.2 row. The results are in `ship.json`: a re-run skips what is recorded, and a committed, lost or interrupted Play commit is only read back, never published again.

**Play key:** for the live run `ship` sets `SZA_PLAY_SERVICE_ACCOUNT_JSON` to the publisher account's key, `$HOME/.sza/secrets/play-publisher.json`, in its own process only (owner, 2026-12-17); the user environment keeps the read-only ledger reader. The Console observation must be fresh when Ship starts: a stale one stops the run before the first write of any channel.

**SourceForge** stays the owner's step: import the release, hash each APK against its `.sha256`, then run Ship again with `-SourceForgeConfirmed`, which records the two mirror rows.

`Plan` needs no `-Execute`; `Ship` in an agent shell needs `DEVICEINFO_TIER=Release`. Exit codes: 0 done, 1 a stop, a refusal or a failed step, 2 not started, 3 an indeterminate Play commit.

## After the site and the listing are live (S0012)

Owner or release flow, in this order; none of it runs between releases, and none of it blocks the build side.

1. **Live checks.** `curl -s -o /dev/null -w "%{http_code} %{url_effective}\n" -L <url>` answers 200 for the landing
   (`https://serzhyale.github.io/DeviceInfo_Android/`, `.../ru/`, `.../uk/`), the three privacy pages, `sitemap.xml`, and `pwsh -NoProfile -File scripts/release/read-play-public.ps1` answers 200 for the
   Google Play listing `https://play.google.com/store/apps/details?id=com.sza.deviceinfo` (`GOOGLE-PLAY` rule 20). Then run `pwsh -NoProfile -File scripts/harness.ps1 releases/release-ledger probe` (or `confirm -Key <play-phone-production|play-wear-production> -Version <versionName> -State live -Url https://play.google.com/store/apps/details?id=com.sza.deviceinfo` when `SZA_PLAY_SERVICE_ACCOUNT_JSON` is unset) to mark production live in the ledger, and run `/site-audit` for this
   repository (the live lenses: robot, ux, structured data, i18n, docs); its `prepublish` form judges the source tree.
2. **The `SITE-FAMILY-MAP` row.** Only after the three landing URLs answer (rule 5 of that map: a URL enters the table once
   it answers), file the row to the hub with `spec-draft.ps1 -Project hub`: Tool `DeviceInfo`, Type `Android and Wear OS
   device information`, URL `https://serzhyale.github.io/DeviceInfo_Android/`, Help index `-`. Adding a tool is additive
   (MINOR, section 4 of the map) and adds one entry to the footer grid of every other product page. The nine entries that this
   landing carries are held in `scripts/site/render-landing.ps1`; a row added to the map is added there and in the three
   dictionaries' `types` list in one edit.
3. **What's new.** At the first release the release flow renders a dated "What's new" page from `CHANGELOG.md`
   (`DOCUMENTATION_CONCEPT` section 4); until then the landing links the changelog source on GitHub. The landing shows no
   version: the product ships on Google Play only, so the store page is its durable link (`PAGE-STYLE` 3.10 item 3).
4. **Screenshots.** The real-device screenshots of the phone and the watch (owner step 5) may be added to the landing as one
   more block of the template; the page does not claim them until they exist.
5. **The Play price.** The landing's structured data says price 0 (`offers`); if the console price is not zero, change it in
   `scripts/site/render-landing.ps1` and render again.
