# Google Play release record - DeviceInfo Android

Rung-1 record for `GOOGLE-PLAY` 0.8 (`docs/contracts/GOOGLE-PLAY.md`). This file holds the console identity, signing
fingerprints, country decision, internal-testing join link, target-API floors, released bundle baselines, review
batches and Play review verdicts for `com.sza.deviceinfo`.

No secret, password or keystore file path content is recorded here; only public certificate fingerprints and console
observations.

## 1. Console applications

| Application id | Form factors | Notes |
| --- | --- | --- |
| `com.sza.deviceinfo` | Phone and Wear OS app | Created 2026-11-13 in personal developer account (App, Free). No watch face exists (`GOOGLE-PLAY` rule 25 not applicable). |

## 2. Signing choice and fingerprints (rules 2 and 3)

- **Choice:** Product's own app signing key imported into Play App Signing before the first upload (replacing the
  Google-generated key `E2:34:A4:D1..` at install base 0 on 2026-11-15, S0014), with a separate upload key registered
  in the same save.

| Key role | Alias | SHA-256 fingerprint | SHA-1 fingerprint | Recorded |
| --- | --- | --- | --- | --- |
| App signing key | `appsigning` | `25:2C:D1:B6:87:60:AF:BA:A9:F1:2C:FA:69:F4:78:74:52:80:56:F0:1E:9A:9A:2E:1A:52:98:52:9F:04:D8:78` | `6C:2C:EC:C6:DD:6D:FF:C3:A8:8B:88:BD:52:DA:8B:20:8F:7E:FA:66` | 2026-11-16 (verified against `app-signing-keystore.p12` and console `25:2C:D1..`, S0014) |
| Upload key | `upload` | `8D:CE:52:E0:8B:15:62:CB:20:41:3A:10:B1:1F:BE:D0:B2:52:87:3F:31:21:A6:EB:50:3A:F0:81:DD:A1:36:C5` | `27:94:A4:9B:6C:DD:78:E7:1A:B7:14:B5:92:2B:5C:A0:5C:47:66:61` | 2026-11-16 (verified against `upload_certificate.pem` and `apksigner` `8dce52e0..136c5`, S0014) |

## 3. Distribution, testing and countries (rules 13 and 14)

| Item | Value | Notes |
| --- | --- | --- |
| Internal-testing join link | `https://play.google.com/apps/internaltest/4701021673790733948` | First publication of phone and Wear OS on 2026-11-15 (S0014); testers: License testers list. |
| Production countries | All 177 countries and regions + "rest of world" | Set 2026-11-15 (S0014); free offline tool with no data collected; Wear OS production inherits phone countries. (`GOOGLE-PLAY` 0.8 sec 12 item C dated reading of 2026-12-02: 178 + "rest of world", not a new duty.) |
| Closed-test requirement | Not required on this account | Personal account predates 2023-11-13; production opened directly. |
| Managed publishing | On (observed 2026-12-02) | Approved changes wait under "Changes ready to publish" until "Publish changes" is pressed (rule 20). It read Off at the first release. Under `GOOGLE-PLAY` 0.8 sec 12 item D, Console Save + one "Send changes for review" reaches Shape 1 (One salvo). |

## 4. Target-API floors (rule 8)

Re-read before every release from Play's target-API requirements page. `tools/release/check-play-upload.ps1` fails if
the reading date is older than 30 days or if a bundle's `targetSdkVersion` is below its form factor's floor.

| Form factor | Minimum target API | Date read | Source |
| --- | --- | --- | --- |
| Phone and tablet | 36 | 2026-12-03 | developer.android.com/google/play/requirements/target-sdk (starting 2026-08-31); `gradle/libs.versions.toml` `target-sdk = "36"` |
| Wear OS | 35 | 2026-12-03 | developer.android.com/google/play/requirements/target-sdk (starting 2026-08-31); `wear` targets 36 (above floor 35; 64-bit ABIs `arm64-v8a` and `x86_64` present) |

## 5. Released bundles and reach baselines (rules 5, 6, 9 and 22)

Every bundle that reached any track is recorded here. `versionCode` must never be reused or lowered across phone and
watch together, and each new release bundle is checked against the previous baseline of its form factor for reach
(`minSdkVersion`, required `uses-feature` set, `native-code` ABIs) and `FOREGROUND_SERVICE` declarations.

| Version name | Family | versionCode | Track(s) | Bundle SHA-256 | minSdk | targetSdk | Required features (`uses-feature:`) | ABIs (`native-code`) | FGS permissions / types |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| `2.61.1151.340` | phone | `261115134` | `internal`, `production` | `578B3318..20BFD` | 26 | 36 | `android.hardware.faketouch` | (none) | (none) |
| `2.61.1151.340` | wear | `261115138` | `wear:internal`, `wear:production` | `3A9C68B7..17DE3` | 28 | 36 | `android.hardware.type.watch`, `android.hardware.faketouch`, `android.hardware.wifi` | `arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64` | (none) |
| `2.61.2022.246` | phone | `261202224` | `production` | `250D1CE1..09B57` | 26 | 36 | `android.hardware.faketouch` | (none) | (none) |
| `2.61.2022.246` | wear | `261202229` | `wear:production` | `7E4E2561..36B7B` | 28 | 36 | `android.hardware.type.watch`, `android.hardware.faketouch`, `android.hardware.wifi` | `arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64` | (none) |
| `2.61.2030.023` | phone | `261203002` | `production` | `60A524C5..D72C3` | 26 | 36 | `android.hardware.faketouch` | (none) | (none) |
| `2.61.2030.023` | wear | `261203007` | `wear:production` | `A1A58B89..FBF4C` | 28 | 36 | `android.hardware.type.watch`, `android.hardware.faketouch`, `android.hardware.wifi` | `arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64` | (none) |

## 6. Review batches (rule 16)

| Batch | Date sent | Changes | Artifacts included | Managed publishing | State |
| --- | --- | --- | --- | --- | --- |
| 1 | 2026-11-15 | 15 | phone `261115134`, watch `261115138`, countries, en-US/ru-RU/uk listings, App content, Wear OS opt-in, category | Off | Approved and live (observed 2026-11-30, confirmed 2026-12-01, `DEVINF-0014`) |
| 2 | 2026-12-02 | 17 | phone `261202224` (`production`, 100%), watch `261202229` (`wear:production`, 100%), en-US/ru-RU/uk full description, icon, feature graphic, phone and Wear OS screenshots; AI asset declaration "Don't label" (owner, 2026-12-02) | On (observed 2026-12-02; was Off at batch 1) | Sent for review through Play Console 2026-12-02; rejected the same day (section 7); the 17 changes returned to "not yet submitted" (observed 2026-12-03, `DEVINF-0054`) |
| 3 | 2026-12-03 | 17 | phone `261203002` (`production`, 100%), watch `261203007` (`wear:production`, 100%), release name `2.61.2030.023`, the listing changes of batch 2 unchanged | On | Sent for review through Play Console 2026-12-03; the Console's quick checks were running (`DEVINF-0054`) |

## 7. Review verdicts (rule 21)

Every Play review verdict is recorded here with its date, routing id, named `versionCode`s, each claim and one carrier
ticket per claim.

| Batch | Date | Outcome | Routing id | Named versionCodes | Claim | Carrier ticket |
| --- | --- | --- | --- | --- | --- | --- |
| 1 | 2026-12-01 | Approved (live) | - | `261115134`, `261115138` | Public Play listing HTTP 200 across `en-US`, `ru-RU`, `uk` (`read-play-public.ps1` PASS 3/3; version `2.61.1151.340`, Wear OS, price 0); Play API tracks `production` and `wear:production` lifecycle `PUBLISHED`, status `completed` | `DEVINF-0014` |
| 2 | 2026-12-02 | Rejected (automated decision); `2.61.1151.340` stays available | `ZLFS` | `261202224` (the watch bundle is not named, the whole submission was not published) | "Invalid Data safety form": Personal info, Phone number, transmitted off device and not declared. Checked 2026-12-03 on the shipped packages: no `INTERNET`, `READ_PHONE_STATE`, `READ_PHONE_NUMBERS` or `READ_SMS` in either; no `TelephonyManager` or `SubscriptionManager` reference in either dex; no analytics or advertising library found in the phone dex. Appeal "I believe this is incorrect" submitted 2026-12-03 on the owner's order; answer pending | `DEVINF-0054` |

## 8. API publication record (GOOGLE-PLAY 0.4, DEVINF-0062, DEVINF-0063)

No release has been published through the API. Section 8.1 is the standing state, each Unverified row stays so until a
dated observation replaces it, and section 8.2 is filled before each Play write (`docs/RELEASE.md`, "Publishing through
the Play Developer API") from the publisher's own records in the release folder.

### 8.1 Standing state (2026-11-24)

| Item | State | Evidence |
| --- | --- | --- |
| API publisher for this app | `tools/release/publish-play-release.ps1` with the library `tools/release/PlayPublisher.ps1` (DEVINF-0063); never run against Play | `tools/release/test-play-publisher.ps1` against a simulated API, 79 expectations, exit 0, 2026-11-24 |
| Key file | `SZA_PLAY_SERVICE_ACCOUNT_JSON` set on the developer machine, file present outside every repository, contents not read | the publisher's key-location check, 2026-11-24 |
| Service account may upload and commit for `com.sza.deviceinfo` | Unverified | no API call was made for this app |
| Review guard `changesInReviewBehavior=ERROR_IF_IN_REVIEW` | sent by the publisher on the automatic and the held commit against the simulated API; Play's answer to it for this app Unverified | self-test, 2026-11-24; no commit was sent to Play |
| First-AAB acceptance through the API | Unverified | accepted prior artifacts exist through the Console (section 5); batch 1 approved and live (sections 6 and 7, 2026-12-01) |
| Declaration form for a new foreground-service type | Unverified | no such type in any released bundle (section 5) |
| Work-stream owner for the application id | the owner's session; one publisher, serialized by its machine-wide lock `%LOCALAPPDATA%\sza\play-publishing\com.sza.deviceinfo.lock` (`GOOGLE-PLAY` 0.5 section 9, DEVINF-0068) | `test-play-publisher.ps1` 79/79 PASS |
| Release cadence (`GOOGLE-PLAY` 0.6 section 10 rule 31; 0.8 section 12 items B, D) | Shape 1 ("One salvo"): phone and watch travel together in one edit or one Console Save + "Send changes for review" batch with managed publishing off (`docs/RELEASE.md`); rule 7 "significantly higher version code" warning confirmed per track | recorded 2026-11-30 (DEVINF-0079) and 2026-12-02 (DEVINF-0087); watch omitted when unchanged |
| Release-page `BOOT_COMPLETED` FGS flag (`GOOGLE-PLAY` 0.8 section 12 item A) | 0 `BOOT_COMPLETED`, `FOREGROUND_SERVICE*`, or `foregroundServiceType` entries in `phone/src` or `wear/src`; does not block Save/Send, resolves against shipped AAB `proguard.map` (rule 5), clears only on fresh upload without flag | static scan of `phone/src` and `wear/src` 2026-12-02 (`DEVINF-0087`); section 5 baselines record `(none)` |

### 8.2 Per-release record (rules 18, 19, 20, 22, 28 and 29)

Each Publish and ReadBack prints this row; a column comes from the release-folder file named here.

| Column | Source in the release folder |
| --- | --- |
| Release, Order | `play-authorization.json`: `version`, `orderedOn`, `ownerOrder` (its SHA-256 is the live modes' `-AuthorizationSha256`) |
| Pre-flight PASS | `preflight.json` (`verdict` `PASS` for the version) and `play-upload-<family>.json` (`check-play-upload.ps1 -VerdictOut`, `PASS` for the same bytes) |
| Edit owner and serialization | `play-publish.json`: `editId`, `serialization` (the publisher's lock), with the release flow's note that no Console write or probe ran |
| Authorized batch | `play-authorization.json` `artifacts[]`: family, code, track, status |
| Publishing overview before commit | `console-observation.json` as judged in `play-publish.json` `observationBeforeCommit`, with `lifecycleBeforeCommit` |
| Guard, mode, result | `play-publish.json` `commit.requests[]` (`mode`, `guard`, `httpStatus`, `kind`) and `outcome` |
| Read-back | `play-readback.json` `tracks[]` (track, code, status, notes) and `lifecycle[]`; never read as `live` |
| Public serving | `tools/release/read-play-public.ps1`, a separate observation after approval |

| Release | Order (owner, date) | Pre-flight PASS | Edit owner and serialization | Authorized batch | Publishing overview before commit | Guard, mode, result | Read-back (track, code, rollout, notes) | Public serving |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| - | - | - | - | - | - | - | - | - |