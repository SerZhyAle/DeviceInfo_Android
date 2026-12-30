# PARITY_MATRIX - which function the phone app and the watch app carry (S0021)

The owner's rule for this product is that a new or fixed function reaches the phone app and the watch
app in parallel (the owner's order of 2026-11-13, quoted in every ticket of the S0016 to S0027 set).
This matrix is the one place where that rule can be checked: every information category and feature of
the Device Info function set is a row, with one cell for the phone and one for the watch, so a
deliberate absence is distinguishable from a forgotten port. It is this product's private map, written
in the row and cell vocabulary of `FUNCTION-PARITY` 0.1 so that it moves into the family register
unchanged when the owner adds DeviceInfo's columns (ticket S0025 carries the registration).

The matrix records what the code of each app carries today. It is not a device-verified claim: a
scenario that has not run on a device or an emulator stays an open manual check in its ticket
(CLAUDE.md section 2, rule 4). The mechanical guard against a forgotten *port* is the port scope check
(`scripts/port-ledger/check-scope.ps1`, S0018); this matrix is the cross-form-factor view on top of it.

## 1. Vocabulary (FUNCTION-PARITY 0.1, rule 1)

A cell is exactly one of:

- `offered` - the function is present in the code of that side. The register grammar allows a
  `since <version or date>` stamp; no release exists yet (the version properties carry the
  non-releasable sentinels, S0008), so the cells carry no stamp; the first release tags it.
- `planned <repo-key>:<ticket>` - an open ticket owns bringing it. This private matrix carries only
  this repository's tickets (`deviceinfo-mob:<DEVINF-NNNN>`, or the pre-migration `deviceinfo-mob:<SNNNN>`
  name of the same ticket, resolved through the store's `formerIds`); a capture into another product's
  queue belongs in the family register, not here.
- `not offered: <reason class>` - a deliberate absence. The reason classes:
  - `os-only` - the platform does not provide it on that form factor: a hardware or OS capability the
    device class lacks (a camera on a watch).
  - `form-factor` - the platform provides it, but the screen or the interaction model cannot carry it
    (a share chooser on a watch).
  - `owner-declined (YYYY-MM-DD)` - a recorded owner decision, with the decision's date.
  - `subset` - outside the form factor's charter: the corresponding FastMediaSorter sub-app does not
    carry it and nothing about the form factor forces the absence. Stated once here per column, as
    rule 2 of the contract prescribes: **each column carries the System Info functions of its form
    factor's FastMediaSorter sub-app** (the owner's order of 2026-11-13 scopes the product to the
    functionality implemented in FastMediaSorter's phone and watch Device Information sub-apps), so a
    cell that reads `not offered: subset` means the upstream sub-app of that form factor never carried
    the function and no counterpart is proposed. A counterpart would be new scope beyond the charter;
    the owner can order one, and the cell then flips to `planned`.

The columns: **Phone** describes the phone app - the `store` distribution flavor, the public build
(the `restricted` build is not a release channel; the rows it alone carries read
`not offered: owner-declined`, with the note). **Watch** describes the wear app.

The check: `pwsh -NoProfile -File scripts/parity/check-matrix.ps1` (fast tier, CLAUDE.md section 6). It
reads this file and `PLAN/spec-catalog.jsonl` and fails when a row has no cell value, a cell is outside
the grammar above, or a `planned` cell names a ticket that is closed or missing. A row where both sides
read `not offered` is legitimate - PM-029 is one: the phone declines by owner decision, the watch by
charter.

## 2. The matrix

| Id | Function | Group | Contract | Phone | Watch |
| --- | --- | --- | --- | --- | --- |
| PM-001 | Device identity (manufacturer, model, device name) | Device | none | offered | offered |
| PM-002 | OS version and API level | OS | none | offered | offered |
| PM-003 | SoC name, CPU core count, ABIs | Hardware | none | offered | offered |
| PM-004 | Kernel, OpenGL ES version, max heap, process bits | Hardware | none | offered | not offered: subset |
| PM-005 | Build facts (security patch, fingerprint, tags, build type) | System | none | offered | not offered: subset |
| PM-006 | Installer and install/update dates | System | none | offered | not offered: subset |
| PM-007 | User account name | User | none | offered | not offered: subset |
| PM-008 | App version and build number | App | none | offered | offered |
| PM-009 | Battery status basics (level, health, power source, status, technology) | Battery | none | offered | offered |
| PM-010 | Advanced battery details (current, power, saver, estimated capacity, time to full charge, estimated time remaining) | Battery | none | offered | not offered: subset |
| PM-011 | Battery wear metrics (cycle count, charging mode, average current) | Battery | none | offered | not offered: subset |
| PM-012 | Battery charge counter | Battery | none | offered | offered |
| PM-013 | RAM total and available | Memory | none | offered | offered |
| PM-014 | Storage (phone: volume total and available; watch: app data and cache) | Storage | none | offered | offered |
| PM-015 | Display facts (resolution, density, refresh rate, HDR, gamut, diagonal) | Display | none | offered | not offered: subset |
| PM-016 | Active network state (transport, metered, VPN, airplane mode, IP) | Network | none | offered | not offered: subset |
| PM-017 | Wi-Fi connection details (SSID, link speed, DNS, bandwidth, captive portal, IPv6) | Network | none | offered | not offered: subset |
| PM-018 | Wi-Fi capability (supported bands and standards) | Network | none | offered | offered |
| PM-019 | Bluetooth and NFC state | Network | none | offered | not offered: subset |
| PM-020 | Camera hardware inventory (level, apertures, flash, stabilization, max video, RAW and 10-bit) | Cameras | none | offered | not offered: os-only |
| PM-021 | Sensors (phone: count, key sensors, light/pressure/magnetic snapshot; watch: the sensor list) | Sensors | none | offered | offered |
| PM-022 | Environment readings (light, pressure, magnetic field, silent mode) | Environment | none | not offered: subset | offered |
| PM-023 | Media and audio (Widevine level, codecs, audio outputs) | Media & audio | none | offered | not offered: subset |
| PM-024 | Uptime and boot count | Health | none | offered | offered |
| PM-025 | Thermal state | Health | none | not offered: owner-declined (2026-11-13) | offered |
| PM-026 | Doze exemption and background limiting | Health | none | not offered: owner-declined (2026-11-13) | offered |
| PM-027 | Locale, time and timezone | Time | none | offered | not offered: subset |
| PM-028 | Benchmarks (memory and storage throughput, CPU single and multi thread) | Benchmarks | none | offered | not offered: subset |
| PM-029 | The seven extended diagnostics sections (OS security, permissions, installer signature, runtimes, mounts, network diagnostics, process resources) | Extended diagnostics | SYSTEM-INFO-REPORT | not offered: owner-declined (2026-11-13) | not offered: subset |
| PM-030 | Watch-to-phone system info report with acknowledgement | Data layer | DATA-LAYER-PAIR | offered | offered |
| PM-031 | Phone link (paired node name and id, this watch) | Phone link | none | not offered: subset | offered |
| PM-032 | Report notification on the phone | Notifications | none | offered | not offered: subset |
| PM-033 | Run-time notification permission request | Notifications | none | offered | not offered: subset |
| PM-034 | Sensitive-value masking (phone: hides local network addresses, DNS details, device and user names, and flagged extended fields until confirmed full copy) | Report | SYSTEM-INFO-REPORT | offered | not offered: subset |
| PM-035 | Copy to clipboard (phone: the whole report, one section, or one field row with a subtle trailing copy cue; watch: one row) | Report | SYSTEM-INFO-REPORT | offered | offered |
| PM-036 | Save report to file | Report | SYSTEM-INFO-REPORT | offered | not offered: subset |
| PM-037 | Share report | Report | SYSTEM-INFO-REPORT | offered | not offered: form-factor |
| PM-038 | Collapsible sections with persisted expansion | UI | UNIFIED-UI | offered | offered |
| PM-039 | In-app help (phone: the Help action and F1 open a help page; watch: a Help row at the end of the list shows a short text, and the phone page names the watch screen. Both help pages show the product mark and control glyphs) | Help | CONTEXT-HELP | offered | offered |
| PM-040 | Product identity: color tokens, section header treatment, launcher icon and launch splash (both; watch carries the 48 dp launcher icon on black per WO-V15, `DEVINF-0093`), small notification icon (phone) | UI | PRODUCT-IDENTITY | offered | offered |
| PM-041 | Group glyphs before section titles (S0022; the watch carries the glyphs of the groups it shares with the phone and, S0035, its own glyph on Device, Health, Environment and the Help row, so every header has one) | UI | ICON-SET | offered | offered |
| PM-042 | Interface size: one app-wide scale of 100, 115, 130 and 150 percent, independent of the system text size (S0023; phone: a choice in the overflow menu that re-creates the screen; watch: a button at the end of the list that steps to the next size) | UI | UI-SIZING | offered | offered |
| PM-043 | Launch splash screen with app mark, wordmark and localized slogan across all 13 phone locales (DEVINF-0061, DEVINF-0089) | UI | none | offered | not offered: form-factor |
| PM-044 | About surface: product description, running version from build metadata, author block (Serhii Zhyhunenko and https://sza.od.ua), product/help/privacy links and reciprocal phone/watch companion mention and link (DEVINF-0077; phone: an About DeviceInfo dialog from the overflow menu; watch: an About DeviceInfo button and inline panel at the end of the list) | UI | ABOUT-PAGE | offered | offered |
| PM-045 | Color theme selector: phone `ColorThemePicker` (Auto indigo default, Light, Dark, and six tinted light/dark themes, `DEVINF-0069`) and watch `ColorSchemeEntry` (`DEVINF-0058` indigo default plus eight `FMS_A` light and dark palettes, `DEVINF-0082`) | UI | PRODUCT-IDENTITY | offered | offered |
| PM-046 | Watch screen chrome and rotary navigation: curved top clock with scroll hiding, live battery charge bar, round-display proportional insets, edge scaling, opening anchor and crown/bezel rotary scroll (`DEVINF-0080`) | UI | UI-SIZING | not offered: form-factor | offered |
| PM-047 | Android TV and remote control support: Leanback launcher entry, optional touchscreen/orientation features, 320x180 TV banner, TV overscan safe padding, initial TV focus, toggle-focus restoration, visible D-pad focus rings, and remote Menu/Help/Info/Search/Channel/Page navigation (`DEVINF-0097`) | UI | INPUT-PARITY | offered | not offered: form-factor |
| PM-048 | Watch reports viewer on the phone: list of the 10 newest stored watch reports, collapsible sections, search, copy, save, share and delete; the report notification opens it (`DEVINF-0109`); readable capture dates, separated rows with a chevron, a search icon and a Material delete confirmation naming the report (`DEVINF-0270`) | Notifications | none | offered | not offered: subset |
| PM-049 | Wear OS status tile: battery level and temperature, thermal state, free memory and free storage on a round-screen tile in the watch carousel, with a Refresh tap and tap-to-open the full watch screen; readings gathered on request only, palette follows the selected watch color scheme (`DEVINF-0110`) | UI | none | not offered: os-only | offered |
| PM-051 | Display & Touch check: Screen colors cycle and touch test (phone multi-touch grid; watch touch grid and rotary crown count), offline, no permission, nothing saved (`DEVINF-0112`) | UI | none | offered | offered |
| PM-050 | Local snapshots on the phone: Save snapshot and Snapshots in the overflow menu, up to 20 masked snapshots kept in app storage, compare with the current report or two snapshots, changed/added/removed rows by section, live-changing values hidden by default, copy and share of the comparison (`DEVINF-0111`) | UI | none | offered | not offered: form-factor |

Where a row's two sides read the same category with different data, the difference is named in the row
(PM-014, PM-021, PM-035); the sections behind each cell are named in the notes below. The contract
column names the shared contract the row is governed by, or `none`; the pointers live in
`dev/contracts/`.

## 3. The scope decisions of the past tickets (the standing rule applied backwards)

CLAUDE.md section 4 carries the standing rule: a ticket that changes user-visible behavior names its
scope - phone, wear or both - and a one-sided change records why the other side does not get it. The
four one-sided tickets this product already had, applied to the matrix:

- **S0006** (battery details and power metrics, 2026-11-11/12) - phone. The advanced battery details
  of FastMediaSorter S4529 touched only the phone upstream (`app_v2`), and the watch app's parity with
  the upstream watch was already complete through `HealthInfoContributor` (thermal state, battery
  temperature, voltage, charge counter, doze exemption) - S0006's disposition 2. The watch cells of
  PM-010 and PM-011 read `not offered: subset` for that reason; the charge counter is the one item the
  watch carries (PM-012). The details, one by one: section 4.
- **S0009** (extended diagnostics sections, decided 2026-11-13) - phone, restricted build only. The
  owner's quiz answer put all seven upstream `noLegal` sections in a restricted build and none in the
  public build, and the restricted build is not a release channel (its release variant is disabled).
  PM-029 records it; the two rows the seven sections also touch are PM-025 (thermal status, in the
  process resources section) and PM-026 (battery optimization, in the permissions section).
- **S0010** (extended device info metrics, Sensors, Media & Audio; 2026-11-12) - phone. The
  FastMediaSorter S4543 port expanded the phone's base sections and added the Sensors and Media & Audio
  sections; the watch got nothing from it, because the upstream watch carries its own sections. The
  one-by-one classification: section 5. The rows: PM-011 (battery wear metrics), PM-017 to PM-019 (the
  network extras), PM-020 (camera hardware inventory), PM-022 (the phone's sensor snapshot is the
  counterpart the phone has for the watch's Environment readings), PM-023, PM-028.
- **S0011** (run-time notification permission request, 2026-11-13) - phone. `POST_NOTIFICATIONS` is
  requested by the phone screen only; the watch app posts no notifications, so there is nothing for it
  to request, and its refusal text ("Phone notifications are off") stays as is (S0011's assumed item
  4). The rows: PM-032, PM-033.
- **S0022** (visual identity, 2026-11-14) - both. The color tokens, the header treatment and the group
  glyphs reach the phone and the watch from one source (`docs/design/tokens.json`). The watch shows the
  phone's glyph where it shares a group with the phone (App, Sensors, Memory, Storage, Wi-Fi as the phone's
  Network, and the paired Phone). S0035 (2026-11-14, the owner's answer: a glyph on every header) gives the
  other headers of the same list a glyph too, because a set of headers draws a glyph on every member or on
  none (ICON-RENDER 0.25 section 25 rule 1): Device, Health and Environment take the watch's own glyphs
  (`device.watch`, `system.health` and `system.environment`, all proposed in the catalog), and the Help row
  takes `app.help`. The phone is unchanged: its 24 groups already carry a glyph. The rows: PM-040, PM-041.
- **S0024** (in-app help, 2026-11-14) - both, in the form each side can carry. The phone: the Help action and F1
  of the report window open a help page in the app (`HelpActivity`), the same pages the site publishes. The watch:
  no button and no key (a watch has no keyboard and no top app bar; CONTEXT-HELP 0.4 item L), but its own entry, a Help
  row at the end of the list that shows a short text, because the watch app can run without a phone; the phone page
  `watch-system-info` names every watch screen. The row: PM-039, which flips from `planned` to `offered` on both
  sides.
- **S0032** (help page screenshots, 2026-11-14) - both. The two help pages (the phone report window and the watch
  screen) carry a picture of the real screen with numbered pins, per locale and per theme (the watch app has one
  theme, so its page has one picture), captured on a device by `scripts/help/capture-help.ps1`. One page set serves
  both sides, so the change is not one-sided. The row: PM-039 stays `offered` on both sides; no cell flips.
- **S0023** (UI conformance, 2026-11-14) - both for the interface size (exception E1): the phone and the watch carry
  the same four steps and the same rule that an unsupported value reads as 100 percent; each side offers the choice in
  the form it can carry (an overflow-menu item with a dialog on the phone, a button that steps to the next size on the
  watch, which has no menu). The row: PM-042. The rest of S0023 is one-sided by what each side draws: the wrapping
  action buttons (E2) are watch only, because the phone's actions are toolbar items drawn by the toolkit app bar; the
  content-sized packing of collapsed headers and the search disclosure (E3) are phone only, because the watch already
  flowed collapsed headings at their own widths and has no search; the viewport memory and the activated-header
  anchor (E3) are on both sides. PM-038 is unchanged: its function, collapsible sections with persisted expansion, is
  unchanged on both.
- **S0050** (launcher inherits the block symbol, 2026-11-16) - both. The launcher glyph of the phone and the watch
  is one drawing, the `ic_info` symbol of FastMediaSorter's Device Information block carried verbatim, and the plate
  is the block's indigo; one identity, two modules, no side left behind. The row: PM-040.
- **DEVINF-0058** (the sub-program identity on every surface, 2026-11-19) - both. The accent token of both apps moves
  to the sub-program's indigo (the watch carries its night member, as for every token), and the launcher drawing of
  both modules takes the decorated proportion of `ICON-RENDER` section 10 item E; no side keeps the old look. The
  row: PM-040.
- **DEVINF-0061** (launch splash slogan under app mark, 2026-11-22) - phone. On Android 12+ the phone splash screen
  displays the product mark, `"DeviceInfo"` wordmark and localized `splash_slogan` inside `ic_splash_animated`. Wear OS
  keeps the platform default splash (`@android:style/Theme.DeviceDefault`) without a custom `windowSplashScreenAnimatedIcon`
  because Play Wear OS requirement WO-V15 requires the platform to draw the launcher icon itself. The row: PM-043.
- **DEVINF-0059** (shared product artwork, 2026-11-23) - both. PM-039 carries the help title mark and control glyphs.
  PM-040 carries the shared launcher artwork. The phone receiver posts the report notification, and Wear OS sends the
  report without a corresponding status-bar notification surface.
- **DEVINF-0075** (debug build launcher icon and side-by-side install, 2026-11-28) - both. Both phone and watch debug
  builds carry the generated corner-badged foreground (`#F3821D` disc at `(36.5, 36.5)` dp, radius `4` dp) and badged
  monochrome layer in `src/debug/res/`, together with symmetric `applicationIdSuffix = ".debug"` and
  `versionNameSuffix = "-DEBUG"` on `buildTypes.debug` so phone-debug and wear-debug stay paired on the Data Layer while
  coexisting beside Google Play builds (`com.sza.deviceinfo`). The row: PM-040 stays `offered` on both sides.
- **DEVINF-0074** (layered launcher and Play Store product mark redesign, 2026-12-01) - both. Both phone and watch
  adaptive launchers, plus Play Store graphics, site icon/favicon/OG card, help marks and phone splash brand carry the
  layered hardware/telemetry `app.info` emblem on `#303F9F`, while `ic_notification.xml` (phone) and the dedicated
  `ic_launcher_monochrome.xml` layers (both modules) keep the pinned flat `app.info` silhouette. The row: PM-040 stays
  `offered` on both sides.
- **DEVINF-0069** (FMS_A System information UI reproduction and phone color theme selector, 2026-12-01) - phone. Restores the phone toolbar localized title (`app:title`), moves Copy, Save, Expand/Collapse all and Share into the overflow menu (keeping Help in the bar and `Ctrl+S`/`F1` shortcuts), opens search unfocused (`Ctrl+F` focuses it), switches collapsed group headers to the `CANONR-0181` equal-width responsive grid (2 columns portrait, 4 landscape, stepping down when narrow or enlarged, keeping 48 dp copy targets and 16 dp accent markers/glyphs), and adds the 9-mode `ColorThemePicker` in the overflow menu (Auto indigo default, Light, Dark, and six tinted presets including Dark Green). Wear OS has no top app bar, search field or overflow menu and keeps its round-watch dark black-glass palette (`IDENTITY.md` section 6, `UI-SIZING` section 6), so PM-045 reads `not offered: form-factor` on the watch and PM-036 through PM-042 remain `offered` where applicable.
- **DEVINF-0077** (About surfaces and companion links, `ABOUT-PAGE` 1.1 rules 1 to 7, 2026-11-28) - both. The phone app
  opens `AboutDialog` from the overflow menu (`About DeviceInfo`), showing the product description, running version,
  author block (`Serhii Zhyhunenko` and `https://sza.od.ua`), the Wear OS companion watch app mention and link (Google
  Play listing for Play installs, localized product page otherwise), and links to the product page, online help, privacy
  policy, MIT license and source code, plus an in-app Help button. The watch app offers an `About DeviceInfo` button at
  the end of `SystemInfoScreen` that expands an inline panel with the watch description, running version, author block,
  the parent phone app mention and store-or-site address as readable text, and the localized product page, help and
  privacy policy addresses as readable text. The row: PM-044 (`offered` on both sides).
- **DEVINF-0080** (Wear OS screen scaffold, curved clock with WO-V16 scroll hiding, live battery bar, round insets, edge scaling, opening anchor, and crown/bezel rotary scroll, 2026-12-01) - watch. Restores `WearScreenScaffold` (`TimeText`, `rememberClockAtRest`, `WearBatteryBar`, `wearScreenInsets`, `LocalContentColor`, `HierarchicalFocusCoordinator`), `WearListColumn` (`WearGridScalingParams` `0.55f..0.65f`, `wearListDefaultContentPadding`, `autoCentering = null`, `WEAR_LIST_ANCHOR` skipped when `WearViewportStore.hasSaved` is true), `WearRotaryFocusStack`, and `WearRotaryScroll` (`rotaryActionScroll`, with `ScalingLazyColumn` `rotaryScrollableBehavior = null`), while keeping `MainActivity`'s `LocalWearRotaryFocusStack` and all existing DeviceInfo additions intact. The phone app uses Android Views (`SystemInfoActivity`, `StandardToolbar`, `RecyclerView`) and the Android system status bar, with no Wear `Scaffold`, `TimeText`, `WearBatteryBar` or rotary crown. The row: PM-046 (`not offered: form-factor` on phone, `offered` on watch).
- **DEVINF-0081** (Wear OS information row S4738 8 dp column gap and word-width auto-stacking, plus open `SectionTitle` vs collapsed `SectionChip` visual hierarchy, 2026-12-01) - watch. Carries `FMS_A` S4738 word-width auto-stacking (`INFORMATION_ROW_COLUMN_GAP = 8.dp`, `BoxWithConstraints`, `pairNeedsFullWidth`, `longestWordWidth`) in `WearInformationRow` and restores the visual separation between clean full-width accent `SectionTitle` headers and compact `surface` `SectionChip`s inside `SectionChipCloud` (`GroupStateMarker`, `title3` bold vs `caption2`), while keeping DeviceInfo's 48 dp touch targets, `stateDescription`, `WearSectionIcons` glyphs, `WearActionButton`, `WearViewportStore`, `InterfaceScaleEntry`, `WearHelpEntry`, and `WearAboutEntry`. The phone app already renders key-value rows via XML `item_system_info_field.xml` and section headers via `CollapsibleSectionHeader` (`DEVINF-0069`). Rows PM-038, PM-040, and PM-041 remain `offered` on both sides.
- **DEVINF-0082** (Wear OS color theme palettes parity and persisted watch theme selector, 2026-12-01) - watch (`wear/`) plus shared identity, parity, and help surfaces. Ports all 8 `FMS_A` Wear color palettes (`DARK`, `LIGHT`, `DARK_GREEN`, `DARK_BLUE`, `DARK_RED`, `LIGHT_GREEN`, `LIGHT_BLUE`, `LIGHT_RED`) with explicit 13-role `Colors(...)` definitions, `LocalContentColor provides palette.onBackground`, and `WearAppTypography` alongside the `DEVINF-0058` indigo dark default (`WearColorScheme.DEFAULT`), adds `WearColorSchemeStore` persistence and the `ColorSchemeEntry` button beside `InterfaceScaleEntry` on `SystemInfoScreen`, and adapts `WearScreenScaffold` `TimeText` shadow and `WearBatteryBar` contrast on light palettes. The phone already gained its 9-mode `ColorThemePicker` in `DEVINF-0069`. Row `PM-045` moves Watch from `not offered: form-factor` to `offered`.
- **DEVINF-0083** (phone sensitive-value masking default and confirmed Copy full report parity, 2026-12-01) - phone (`phone/`). Restores `FMS_A` default masking of sensitive extended-diagnostics fields in `SystemInfoReport.sections` and in normal Copy, Save, and Share outputs (`report.maskedText`), restores the overflow `Copy full report` action (`action_system_info_copy_full`, hidden when `report.hasSensitive` is false, so still hidden in the public `store` build and shown in the `restricted` build) backed by public `SystemInfoDialogManager.confirmAndCopyFullReport` with finishing/destroyed `Activity` and `LifecycleOwner` `ON_DESTROY` guards, and removes the unused `SystemInfoDialogManager.show` dialog and its dead `help-map.json` entry. Watch carries no extended diagnostics (`PM-029` `not offered: subset`) and no sensitive-value masking (`PM-034` `not offered: subset`). Row `PM-034` (Phone `offered`) now matches code behavior; `PM-035` to `PM-037` remain `offered` on Phone.
- **DEVINF-0084** (phone `CollapsibleSectionHeader` spacing/animation/APIs, theme-aware row shade, tablet dimens, `SENSOR_DELAY_GAME`, and port-ledger sync, 2026-12-01) - phone (`phone/`) and port-ledger metadata. Restores `FMS_A` `CollapsibleSectionHeader` icon-gap `setLeadingSpacing` (aligning `SystemInfoWindowManager.minCollapsedTileWidthPx`), 150 ms `ValueAnimator.areAnimatorsEnabled()`-guarded chevron rotation animation, `setTitleUnbounded()` (called from `SystemInfoAdapter`), nullable `setTrailingControl(View?)`, `setExpandCollapseContentDescriptions()`, and D-pad focus forwarding while preserving sibling `csh_toggleRow`/`csh_trailingSlot`, `DEVINF-0069` Q3 accent styling, and `HelpLauncher`; replaces static `system_info_row_shade` hex values with `color/system_info_row_shade.xml` (`alpha=0.06` over `?attr/colorOnSurface`) so row shading follows tinted color themes; adds `values-sw{480,600,720}dp/dimens.xml` (`margin_tiny`, `margin_small`); updates `SensorsDiagnosticsCollector` to `SENSOR_DELAY_GAME` while preserving `TYPE_STEP_COUNTER` (`RP-0001`); and resolves open port-ledger drift, scope, and local-divergence entries. Watch has no `CollapsibleSectionHeader`, XML `system_info_row_shade`, `values-sw*dp` dimens, or `SensorsDiagnosticsCollector`. Rows `PM-021`, `PM-038`, `PM-040`, and `PM-045` remain `offered` on both sides.
- **DEVINF-0088** (upstream `FMS_A` System Info drift carry and port-ledger sync, 2026-12-02) - both (`phone/` and `wear/`). On phone, carries `S5042`/`S5045` `StandardToolbar` `barIconTint` and 2-line wrapping title (`wrapTitle`, backed by `keepLongestWordOnOneLine`, `keepHintOnOneLine`, `dimenIgnoringFontScale`, and `text_size_small`), single-line shrinking search hint and measured `longestCaptionWordPx` collapsed-grid span calculation in `SystemInfoWindowManager`, and explicit D-pad right/left focus wiring between `CollapsibleSectionHeader` (`csh_toggleRow`) and the section copy button in `SystemInfoAdapter`. On watch, carries `S5035` localized environment measurement formatting (`WearSystemInfoValue.Formatted` across `EnvironmentInfoContributor`, `WearSystemInfoReportRenderer`, `SystemInfoScreen`, `EnvironmentInfoContributorTest`, and all 13 `wear/src/main/res/values*/strings_systeminfo.xml` locales), while pinning non-applicable decisions for `WearInformationRow` (upstream removed closed `S4738` probe; DeviceInfo retains active `DEVINF-0081` probe), `WearListColumn` (upstream `S4986` floating edge-button clearance absent in standalone single-screen DeviceInfo Wear), and the three upstream help HTML files (footer date bump only). Rows `PM-022` (Watch `offered`), `PM-038`, and `PM-042` (both `offered`) remain unchanged.
- **DEVINF-0089** (13-locale splash brand shaping, slogans, and manifest sync, 2026-12-02) - phone (`phone/`). Updates `splash_slogan` across the 10 new phone locales (`ar`, `b+zh+Hans`, `bn`, `de`, `es`, `fr`, `hi`, `it`, `pt`, `ur`) to DeviceInfo translations, generates `ic_splash_app_brand.xml` across all 13 phone locales (`fontTools` + `georgiai.ttf` for Latin/Cyrillic and WPF DirectWrite shaping for `ar`/`b+zh+Hans`/`bn`/`hi`/`ur`, failing on missing glyphs), and records all 13 `app.splash` rows in `assets/identity/identity-manifest.json`. Wear OS keeps the platform default splash (`not offered: form-factor`, Play requirement WO-V15). Row `PM-043` stays `offered` on Phone.
- **DEVINF-0090** (help screenshot of the overflow menu, 2026-12-03) - phone. The phone help page of the report window
  gets a second picture, the window with its overflow menu open, with numbered pins on the menu entries (not yet taken:
  the device run failed on 2026-12-03). The watch screen has no overflow menu, so its page keeps its one picture. Row
  `PM-039` stays `offered` on both sides.
- **DEVINF-0091** (build number written with dots, 2026-12-03) - both. The phone report's Build field, the phone and
  watch About surfaces, the watch app line of a received watch report and the watch's Build number row show the
  `versionCode` as `26.12.02.22.4`, not as one run of nine digits; the Data Layer payload still carries the integer.
  Rows `PM-008` and `PM-044` stay `offered` on both sides.
- **DEVINF-0093** (Wear OS splash screen app icon on black, 2026-12-03) - watch (`wear/`). Ports upstream
  FastMediaSorter S4950 (`wear_splash_icon.xml`, `wear_splash_window.xml`, `values/themes.xml`, `values-v31/themes.xml`)
  so the watch launcher activity uses `Theme.DeviceInfoWear.Launch` (48 dp `@mipmap/ic_launcher` on black for API 28-30
  starting windows and `windowSplashScreenBackground`/`windowSplashScreenAnimatedIcon` for API 31+) and switches to
  `Theme.DeviceInfoWear` before `super.onCreate`. Phone already carries its 13-locale branded splash (`DEVINF-0061`,
  `DEVINF-0089`, row `PM-043`); watch keeps `PM-043` as `not offered: form-factor` because WO-V15 requires the launcher
  icon itself on black. Row `PM-040` stays `offered` on both sides.
- **DEVINF-0096** (two columns in every interface language, 2026-12-08) - phone. The collapsed group grid keeps two
  columns in portrait where a long title word lowered it to one (Russian at 411 dp): the caption floor is two thirds
  of the longest word, a word that does not fit is hyphenated, and the tile spacing and horizontal padding are 4 dp.
  The watch has no column grid. Row `PM-038` stays `offered` on both sides.
- **DEVINF-0097** (full Android TV and remote control support, 2026-12-09) - phone (`phone/`). Adds Android TV
  compatibility (`touchscreen`, `faketouch`, `leanback`, `screen.portrait`, `screen.landscape` marked
  `required="false"`), `LEANBACK_LAUNCHER` on `MainActivity`, the 320x180 xhdpi `tv_banner.png` rendered from
  `assets/identity/master/mark.svg`, `TvDevice` TV detection and remote key mapping (`Menu`, `F1`/`Help`/`Info`,
  `Search`, `Channel`/`Page` Up/Down), TV overscan safe padding (48 dp horizontal, 27 dp vertical), first-open watch
  notification suppression on TV, initial TV list focus, toggle-focus restoration across grid reflows, clear focus
  highlights across toolbar buttons, search bar, headers, copy controls, field rows and About links, and remote/D-pad
  scrolling in `HelpActivity`. Wear OS is a wrist-worn watch form factor and never runs on Android TV. Row `PM-047`
  (`offered` on Phone, `not offered: form-factor` on Watch).

- **DEVINF-0103** (phone and watch) - phone base-report masking is part of PM-034 to PM-037. Watch retains its subset and does not have the phone identity-field disclosure flow. Phone and watch isolate collection failures per source. The PM-028 phone benchmark proceeds even when the worker starts after its shared budget.
- **DEVINF-0161** (phone only) - the PM-028 storage read row is labelled as a cached read; the watch has no
  benchmarks section, so it gets no change. Row states are unchanged.
- **DEVINF-0110** (Wear OS status tile, 2026-12-15) - watch (`wear/`) only. Adds `StatusTileService`, a native Wear OS
  tile that shows the battery level with its temperature, the thermal state (highlighted from `SEVERE` up, the same
  line as the Health section), free memory and free storage, with a Refresh button and a tap that opens `MainActivity`.
  Readings are read when the system asks for the tile, never on a timer; a reading the watch will not give shows a dash.
  The palette follows the watch color scheme of PM-045. No permission, network access or stored data is added. The phone
  gets nothing: tiles are a Wear OS form-factor surface and a phone has no tile host, so the phone cell of the row
  reads `not offered: os-only`. The row: PM-049.
- **DEVINF-0112** (Display & Touch check, 2026-12-15) - phone and watch. An offline, zero-permission check that saves
  nothing: Screen colors (solid black, white, red, green, blue and mid-gray panels, with a 2-second entry hint and Back
  to leave) and a touch test (phone: multi-touch finger count, crosshairs and a 6 by 10 cell grid; watch: finger
  count, a 5 by 5 grid and a crown or bezel tick count). The phone offers it from the overflow menu, with a Max
  brightness toggle that is off by default, and hides the touch test on a device with no touchscreen or on Android TV,
  where Screen colors works with the remote. The watch offers it from a button at the end of the list and has no
  brightness toggle, because the watch keeps its own brightness policy. Row `PM-051` (`offered` on both).
- **DEVINF-0264** (phone TV wording for the Screen colors hint and About, 2026-12-30) - phone (`phone/`) only. On Android
  TV the Screen colors entry hint names the remote's OK button instead of a tap, and the About description says "Android
  device" instead of "Android phone" on every phone-package device. The watch gets nothing: the watch app does not run on
  a TV. Row `PM-051` keeps its state.
- **DEVINF-0168** (watch Display & Touch check card scrolling, theme and spacing, 2026-12-23) - watch (`wear/`) only.
  The start card scrolls (touch and crown or bezel), follows the chosen watch color scheme and interface size, and has
  wider title insets and button spacing. The phone screen is built from Android Views and has none of these defects. Row
  `PM-051` stays `offered`/`offered`.
- **DEVINF-0157** (phone Hardware processor and app-bitness labels plus non-breaking CPU frequency unit, 2026-12-23) -
  phone (`phone/`) only. Renames `sysinfo_field_soc` to plain-language "Processor" and `sysinfo_field_process_bits`
  to distinct "App bitness" (or localized equivalent) across all 13 phone locales so novices do not confuse the
  64-bit/32-bit row with the processor row, and keeps each CPU frequency range paired with its `MHz` unit using
  non-breaking hyphen (`U+2011`) and non-breaking space (`U+00A0`). The watch app has no Hardware section, no
  process-bitness row (`PM-004` `not offered: subset`), and no CPU frequencies row, and already labels its Device
  chipset row in plain language across 13 locales. Rows `PM-003` and `PM-004` keep their existing cell statuses.
- **DEVINF-0158** (phone offline SoC marketing-name mapping on top of `SocNameResolver`, 2026-12-23) - phone
  (`phone/`) only. Maps common Android SoC part numbers (Qualcomm `SM*`/`SDM*`/`MSM*`/`QCM*`, Samsung Exynos
  `S5E*`/`Exynos*`, MediaTek `MT*`, Google Tensor `GS*`/`Tensor*`, HiSilicon Kirin `Hi*`/`Kirin*`, and Unisoc
  `UMS*`/`SC*`/`T*`) to human-readable marketing names while keeping the raw chip code visible and avoiding
  repeated vendor names, passing unknown codes through unchanged and keeping `DEVINF-0139` resolution order.
  Watch chipset resolution below API 31 is tracked separately in `DEVINF-0155`. Row `PM-003` stays
  `offered`/`offered`.
- **DEVINF-0159** (phone field-row trailing copy cue and TalkBack click-action label, 2026-12-23) - phone
  (`phone/`) only. Adds a subtle trailing copy icon (`@drawable/ic_copy`, 16 dp, `?attr/colorOnSurfaceVariant`
  tint, `0.4` alpha, `importantForAccessibility="no"`) to portrait and landscape field rows while preserving
  `@dimen/touch_target_min_height` on `rowSystemInfoField`, and labels `ACTION_CLICK` with the localized
  `R.string.copy` action in `SystemInfoAdapter` so TalkBack announces that activating a row copies it. Wear OS
  is not changed: on 192 dp round screens, `WearInformationRow` splits the narrow width between label and value
  and already documents tap/long-press copy with haptic feedback; adding a trailing icon per row would crowd the
  watch screen. Row `PM-035` stays `offered`/`offered`.
- **DEVINF-0160** (phone Hardware and Memory collapsed-card signposting and `ICON-SET` evaluation, 2026-12-23) -
  phone (`phone/`) only. Shows collapsed-only subtitles (`csh_summary`, regular body weight per `COLLAPSIBLE-GROUP`
  1.4 section 9 item E and 1.5 section 10 item J) on Hardware (`R.string.sysinfo_field_soc`: "Processor" /
  "Процессор" / "Процесор" across all 13 phone locales) and Memory (`R.string.sysinfo_section_memory_summary`:
  "RAM" / "ОЗУ" / "ОЗП" / "运行内存" across all 13 phone locales), hiding them when expanded and announcing them
  through `CollapsibleSectionHeader`'s `contentDescription`. Section titles, 2-column portrait packing
  (`DEVINF-0096`), and `scripts/store/` capture recipes stay unchanged. Under `ICON-SET`, `system.hardware`
  (`ic_sysinfo_hardware`) and `system.memory` (`ic_sysinfo_memory`, shared with Wear OS and `feature.raw-probe`)
  are kept unchanged to preserve `vocabulary.jsonl` parity (`scripts/design/check-tokens.ps1`) and avoid
  cross-product icon re-learning; the collapsed subtitles resolve the Hardware vs Memory visual ambiguity without
  a `canon` amendment. Wear OS is not changed: the watch has no Hardware section (its chipset row lives under
  `Device`), and `Memory` renders as a compact chip inside `SectionChipCloud` on a 192 dp round screen where a
  second-line subtitle would crowd the chip cloud. Rows `PM-038` and `PM-041` stay `offered`/`offered`.
- **DEVINF-0146** (compact phone overflow menu via native AppCompat submenus, 2026-12-23) - phone (`phone/`) only.
  Regroups `menu_system_info.xml` from 15-16 flat overflow rows to 7 normally visible top-level items (8 when
  notifications are off): `Refresh`, `Live updates`, `Collapse all / Expand all`, `Copy & share` (`Copy`,
  `Copy full report`, `Save`, `Share`), `Tools` (`Save snapshot`, `Snapshots`, `Watch reports`,
  `Display & Touch check`, `Re-run benchmarks`), `Appearance` (`Interface size`, `Color theme`), conditional
  `Turn on notifications`, and `About DeviceInfo`. All existing action IDs, keyboard shortcuts (`Ctrl+R`, `Ctrl+S`),
  conditional visibility, checkable state, and toolbar `Help` action stay intact, and `snapshot_list_empty` points
  to `Tools - Save snapshot` across all 13 phone locales. Wear OS is not changed: the watch app has no top app bar
  or overflow menu and exposes its controls as inline buttons at the end of `SystemInfoScreen`. Rows `PM-035` to
  `PM-045`, `PM-048`, `PM-050`, and `PM-051` keep their existing cell statuses.
- **DEVINF-0147** (phone Help preview pin placement and `Media & Audio` output device labels, 2026-12-23) -
  phone (`phone/`) and help tooling (`scripts/help/`). Adds `pinRightInset` placement in `capture-recipes.json`,
  `_capture.ps1`, and `capture-help.ps1`, updates `system-info/{en,ru,uk}` pins in `captures.json` and re-renders
  the 6 `system-info.html` targets so callout badges `8` (Search, `x=88%`), `9` (Section titles, `x=70%`), and
  `11` (Rows, `x=80%`) sit in empty row space instead of clipping on the left edge over icons and `"Manufacturer"`.
  In `MediaAudioDiagnosticsCollector`, maps additional Android `AudioDeviceInfo` output types (including
  `TYPE_TELEPHONY` = 18 -> `"Telephony"`, resolving Android 9 `Other(18)`) and formats unrecognized types as
  `"Other ($type)"` with a space. Wear OS is not changed: the watch app has no `Media & Audio` section (`PM-023`
  `not offered: subset`), and its `watch-system-info` help screenshot pins are untouched (`PM-039` stays
  `offered`/`offered`).
- **DEVINF-0150** (phone Save via system document creator below Android 10, 2026-12-23) - phone (`phone/`) only.
  Routes both phone save paths (`SystemInfoWindowManager` and `WatchReportsActivity`) through shared
  `ReportDocumentSaver` using `ActivityResultContracts.CreateDocument("text/plain")` on API 24-28 instead of
  writing directly to the public Downloads directory without `WRITE_EXTERNAL_STORAGE`, keeping zero storage
  permissions in the manifest and keeping `MediaStore.Downloads` unchanged on API 29+. Adds location-agnostic
  `system_info_toast_saved` and `system_info_save_failed_file` across all 13 phone locales. Wear OS is not
  changed: the watch app has no Save-to-file action (`PM-036` `not offered: subset`, `PM-048`
  `not offered: subset`). Rows `PM-036` and `PM-048` keep their existing cell statuses.
- **DEVINF-0155** (watch chipset fallback below API 31, 2026-12-23) - watch (`wear/`) only. Mirrors the
  `DEVINF-0139` fallback chain (`ro.hardware.chipname`, `/proc/cpuinfo` `Hardware`, `ro.board.platform`) in
  `WearSocNameResolver` and `AndroidWearHardwareDataSource` when `Build.VERSION.SDK_INT < 31` or
  `Build.SOC_MODEL` is blank or `Build.UNKNOWN`, keeping API 31+ `Build.SOC_MANUFACTURER` / `Build.SOC_MODEL`
  unchanged when the model is known, suppressing `socManufacturer` when the fallback supplies the model, and
  omitting bare `Build.HARDWARE` so the row stays hidden instead of showing a generic vendor token such as
  `qcom`. Phone already received `DEVINF-0139` (and marketing-name mapping in `DEVINF-0158`, which stays
  phone-only here). Row `PM-003` stays `offered`/`offered`.
- **DEVINF-0167** (Wear OS status tile clipping, square padding, and refresh target, 2026-12-23) - watch (`wear/`)
  only. Adjusts `StatusTileLayout` so round screens use `0.10f` side / `0.08f` top-bottom padding shares
  (matching `WearScreenScaffold` horizontally) while `SCREEN_SHAPE_RECT` screens use `8 dp` side / `6 dp`
  top-bottom padding; gives each reading row a fixed `6 dp` label-to-value gap with the label in an expanding
  start-aligned box so the right-side reading keeps its units intact while long labels ellipsize cleanly at
  `fontScale=1.3`; and wraps the `36 dp` Refresh pill in a `48 dp` clickable touch container (keeping vertical
  fit on `192 dp` round and `180 dp` square profiles). Phone does not get it: the status tile is Wear OS only
  (`PM-049` `not offered: os-only` on phone). Row `PM-049` stays `not offered: os-only` / `offered`.
- **DEVINF-0224** (Wear OS status tile text cut at large font, 2026-12-30) - watch (`wear/`) only. Widens the
  `SCREEN_SHAPE_RECT` side padding to `14 dp` and gives each row label a `2 dp` end padding. Phone does not get
  it: the status tile is Wear OS only. Row `PM-049` stays `not offered: os-only` / `offered`.
- **DEVINF-0169** (watch System information section headers without mid-word breaks and clock clearance above the
  title, 2026-12-23) - watch (`wear/`) only. The phone uses Android Views with `StandardToolbar` and the system
  status bar, with no Wear `TimeText` or Compose section headers. Rows `PM-038` and `PM-046` are unchanged.
- **DEVINF-0171** (phone System information report kept across recreation and a loading spinner on the first read,
  2026-12-23) - phone (`phone/`) only. The watch already holds its report in a Compose `SystemInfoViewModel` and shows
  a `CircularProgressIndicator` while gathering. No matrix row changes.
- **DEVINF-0248** (phone Battery current, power, average current, and duration formatted with `Locale.US`,
  2026-12-29) - phone (`phone/`) only. Watch does not carry Battery current, power, average current, or
  charge/discharge duration (`PM-010` and `PM-011` are `not offered: subset`), and Watch telemetry in
  `HealthInfoContributor`, `SensorsInfoContributor`, `StatusTileReadings`, and `ByteSizeFormat` already uses
  `Locale.US`. No matrix row changes.
- **DEVINF-0235** (phone filtered section copy clarity during active search, 2026-12-29) - phone (`phone/`) only.
  When an active search narrows a section to a strict subset of rows, the section copy button tooltip and
  accessibility label name the matching-row count, tapping it copies only those matching visible rows (keeping
  redaction) and shows a `Snackbar` with the section name, `copied of total` counts and a `Copy all` action for
  the full section (full-section copies during search also show a `Snackbar` on API 33+; legacy `Toast` is
  suppressed when `Snackbar` is shown). Long-press section copy in `WatchReportsActivity` follows the same rule.
  Wear OS has no search filter and no section-level copy (`PM-035` watch copies one row only; `PM-048` watch is
  `not offered: subset`). No matrix row changes.
- **DEVINF-0251** (watch About panel duplicate website URL and readable URL wrapping, 2026-12-29) - watch (`wear/`)
  only. In `WearAboutEntry`, omits the duplicate parent phone companion website address when it equals the localized
  product page URL (non-Google Play installs), keeping the distinct Google Play listing URL on Play installs, places
  each About URL on its own line below its label, and inserts invisible break points (`\u200B` after `://`, `/`,
  `_`, `=`, `&` and before `?`, with `\u2060` word joiners around letter/digit-bounded `.` and `-`) while keeping
  clean ASCII URLs in TalkBack `contentDescription`. The phone About dialog (`AboutDialog.kt`) uses Android Views
  and is tracked separately in `DEVINF-0241`. Row `PM-044` stays `offered`/`offered`.
- **DEVINF-0246** (phone dialog OK/Cancel buttons follow per-app locale, 2026-12-30) - phone (`phone/`) only.
  Replaces all five `android.R.string.ok`/`android.R.string.cancel` dialog buttons (`InterfaceScalePicker`,
  `ColorThemePicker`, `AboutDialog`, `SnapshotsActivity`, `WatchReportsActivity`) with app-owned `R.string.ok` and
  `R.string.cancel` across all 13 phone locales so Android 13+ per-app locales apply consistently. Wear OS (`wear/`)
  uses Compose inline controls and panels with no Android `AlertDialog` and zero `android.R.string` references. Rows
  `PM-042`, `PM-044`, `PM-045`, `PM-048`, and `PM-050` keep their existing cell statuses.
- **DEVINF-0247** (phone RTL/BiDi alignment, colon placement, and About version isolation, 2026-12-30) - phone
  (`phone/`) only. Wraps `BuildConfig.VERSION_NAME` and `dottedBuildNumber(BuildConfig.VERSION_CODE.toLong())`
  in Unicode LTR isolates (`U+2066`..`U+2069`) via `ltrIsolate` in `AboutDialog`, separates Arabic `و` from
  isolated `Wi-Fi` (`و \u2066Wi-Fi\u2069`) in `values-ar/strings_systeminfo.xml` `sysinfo_about_watch_app`, sets
  `android:textAlignment="viewStart"` with `textDirection="locale"` on About prose/labels and `textDirection="ltr"`
  on About URLs in `dialog_about.xml`, adds `android:textAlignment="viewStart"` on `csh_title` and
  `viewStart` + `firstStrongLtr` on `csh_summary` in `view_collapsible_section_header.xml`, and adds
  `viewStart` + `locale` on `tvFieldLabel` and `viewStart` + `firstStrongLtr` on `tvFieldValue` in both portrait
  and landscape `item_system_info_field.xml`. Wear OS (`wear/`) is unchanged in this ticket: `WearInformationRow`
  already aligns via Compose `TextAlign.End`/`TextAlign.Start` without label colons, the watch has no collapsed
  subtitles, and Wear `WearAboutEntry` version BiDi isolation plus `wear/.../values-ar` `Wi-Fi` spacing are
  tracked separately in `DEVINF-0274`. Rows `PM-038` and `PM-044` keep `offered`/`offered`.
- **DEVINF-0250** (watch Touch test keeps inside-grid right drags from triggering swipe-to-dismiss, 2026-12-30) -
  watch (`wear/`) only. `TouchCheck` in `WearDisplayCheckActivity` now consumes pointer events and disallows parent
  swipe-to-dismiss interception for strokes starting outside the physical left-edge strip (`min(30 dp, 15% of viewport
  width)` via `WearDisplayCheckLogic` / `WearTouchGestureState`, read from the Activity view's unscaled physical
  density so `WearInterfaceScaleScope` 115-150% does not widen the exit zone) and for multi-touch gestures, while
  single-finger left-edge swipes and the side button still leave via `BackHandler`. Phone (`phone/`) is unchanged:
  `DisplayTouchCheckActivity.TouchGridView` uses Android Views, leaves by Back and has no Wear
  `windowSwipeToDismiss`. Row `PM-051` stays `offered`/`offered`.
- **DEVINF-0269** (watch clock and battery bar never drawn over the System information title, 2026-12-30) - watch (`wear/`) only. `rememberClockAtRest` now follows the title (item 0) instead of item 1, and `SystemInfoScreen` opens at the top instead of `WEAR_LIST_ANCHOR`; both are deliberate differences from upstream. The phone has no curved clock over its toolbar. Row `PM-046` keeps `not offered: form-factor` / `offered`.
- **DEVINF-0252** (watch System information screen title fits longest word without mid-word breaks at 150% interface size and across all 13 UI locales, 2026-12-30) - watch (`wear/`) only. `ScreenTitle` in `SystemInfoScreen` measures the title's longest word via `longestWordWidth` inside `BoxWithConstraints` (keeping `TITLE_HORIZONTAL_INSET` and `wearClockClearance` intact) and scales `MaterialTheme.typography.title2` (`fontSize` and proportional `lineHeight`, dropping positive `letterSpacing`, with a one-step re-measure guard for font hinting) only when a word exceeds the available width. Phone (`phone/`) renders its localized title in Android Views `StandardToolbar` with `wrapTitle` and `keepLongestWordOnOneLine` (`DEVINF-0088`). Rows `PM-042` and `PM-046` keep their existing cell statuses.
- **DEVINF-0257** (phone Save snapshot re-collects current report state before saving, 2026-12-30) - phone (`phone/`) only. `Tools - Save snapshot` now re-reads `SYSTEM_INFO_REFRESH_GROUPS` (all non-benchmark groups, including Network and Time) via `SystemInfoReportSession.refresh` at save confirmation time, updates the visible report when the Activity is active, and persists the fresh masked sections with the save-time timestamp in `SnapshotSaver`. Wear OS (`wear/`) does not offer local snapshots (`PM-050` is `not offered: form-factor`). Row `PM-050` stays `offered` / `not offered: form-factor`.
- **DEVINF-0261** (phone TV focus rings on the Search bar and About Wear OS companion card, 2026-12-30) - phone (`phone/`) only. Adds `android:state_activated="true"` to `focus_button_background.xml` and mirrors `SearchView` descendant focus (`search_src_text`, `search_close_btn`, etc.) onto `systemInfoSearchView.isActivated` in `SystemInfoWindowManager` so the outer 2 dp focus ring renders under D-pad, `KEYCODE_SEARCH`, and `Ctrl+F` in both portrait and landscape; replaces the overwritten `android:foreground` on `cardAboutWatchApp` in `dialog_about.xml` with `MaterialCardView`'s native rounded `app:strokeWidth="2dp"` and stateful `app:strokeColor="@color/focus_card_stroke"` (`color/focus_card_stroke.xml`). Wear OS (`wear/`) is unchanged: it is a wrist-worn Compose app with no `SearchView`, no Android TV D-pad focus rings (`PM-047` `not offered: form-factor`), and no `MaterialCardView` About dialog (`WearAboutEntry` renders an inline Compose panel). Rows `PM-044` (`offered`/`offered`) and `PM-047` (`offered` / `not offered: form-factor`) keep their existing cell statuses.
- **DEVINF-0262** (phone Android TV nested overflow submenu overscan clipping fix, 2026-12-30) - phone (`phone/`) only. Adds `TvOverflowSubmenuController` so Android TV opens nested `SystemInfoActivity` overflow submenus (`Copy & share`, `Tools`, `Appearance`) via a `GravityCompat.END` `PopupMenu` anchored to the toolbar overflow button with `actionOverflowMenuStyle`, working around AppCompat 1.7.1 `StandardMenuPopup.onSubMenuSelected` dropping `mDropDownGravity` and clipping past the 48 dp horizontal TV overscan safe margin. Underlying `SubMenu` items stay attached with hidden children to preserve parent `>` arrows, top-level menu order, and `Ctrl+S` shortcut lookup while suppressing AppCompat's duplicate clipped submenu. Wear OS (`wear/`) is unchanged: it is a wrist-worn Compose watch form factor that never runs on Android TV (`PM-047` `not offered: form-factor`) and has no top app bar overflow menus or submenus. Row `PM-047` keeps `offered` / `not offered: form-factor`.
- **DEVINF-0274** (watch About version BiDi isolation and Arabic `Wi-Fi` spacing, 2026-12-30) - watch (`wear/`) only. Adds wear-local `BidiText.kt` (`ltrIsolate`), wraps `BuildConfig.VERSION_NAME` and `dottedBuildNumber(BuildConfig.VERSION_CODE.toLong())` in Unicode LTR isolates (`U+2066`..`U+2069`) inside `WearAboutEntry` while leaving raw clipboard and Data Layer values unisolated, and separates Arabic `و` from isolated `Wi-Fi` (`و \u2066Wi-Fi\u2069`) in `wear/src/main/res/values-ar/strings_systeminfo.xml` (`system_info_about_description`). Phone (`phone/`) already received the counterpart RTL/BiDi fix in `DEVINF-0247`. Row `PM-044` stays `offered`/`offered`.
- **DEVINF-0206** (watch send outcome clipped on round bezel, 2026-12-30) - watch (`wear/`) only. Extracts the send outcome message from `ActionButtons` into its own `ScalingLazyColumn` item (`SendOutcomeNotice`, `SEND_OUTCOME_ITEM_INDEX = 2`) with `8.dp` extra horizontal inset and `LiveRegionMode.Polite`, adds monotonic `sendOutcomeSeq` in `SystemInfoUiState` (updated via `withSendOutcome` in `SystemInfoViewModel`) so each newly completed send (including repeats) auto-scrolls into view without re-scrolling on recomposition or recreation, and switches `SystemInfoScreen` index math from fixed `LEADING_ITEMS` to `leadingItemCount(hasSendOutcome)` (`2` or `3`). Phone (`phone/`) has no watch-to-phone send button or round curved bezel. Rows `PM-030` (`offered`/`offered`) and `PM-046` (`not offered: form-factor` / `offered`) keep their existing cell statuses.
- **DEVINF-0213** (phone field rows stack vertically when narrow or high scale squeezes values, 2026-12-30) - phone (`phone/`) only. Adds `SystemInfoFieldLayout` and `AdaptiveFieldPairLayout` and wraps `tvFieldLabel` and `tvFieldValue` inside it in both portrait and landscape `item_system_info_field.xml`, keeping `ivFieldCopyHint` anchored on the trailing edge and preserving `DEVINF-0247` `viewStart`/`locale`/`firstStrongLtr` alignment. Short single-line values stay inline; values whose unbreakable run exceeds remaining width, labels filling the row, or multi-line values left with less than 40% of row width stack label above value at full width. Wear OS (`wear/`) already implements word-width auto-stacking in `WearInformationRow` (`DEVINF-0081`, carried from `FMS_A` S4738). Rows `PM-035` and `PM-042` keep `offered`/`offered`.
- **DEVINF-0214** (phone TV remote Menu and Page/Channel scrolling in Snapshots, Snapshot Compare, and Watch Reports, 2026-12-30) - phone (`phone/`) only. Routes `RemoteAction.OPEN_MENU` (`KEYCODE_MENU`, initial press) to `TvDevice.showOverflowMenu` (guarded against an expanded toolbar action view) and `RemoteAction.PAGE_UP` / `RemoteAction.PAGE_DOWN` (`PAGE_UP`/`CHANNEL_UP`/`PAGE_DOWN`/`CHANNEL_DOWN`) to `TvDevice.scrollPage` (75% viewport height) in `SnapshotsActivity`, `WatchReportsActivity` (preserving `RemoteAction.FOCUS_SEARCH`), and `SnapshotCompareActivity`. Wear OS (`wear/`) is unchanged: it is a wrist-worn Compose form factor that never runs on Android TV (`PM-047` `not offered: form-factor`) and carries neither local snapshots (`PM-050` `not offered: form-factor`) nor the phone watch-reports viewer (`PM-048` `not offered: subset`). Rows `PM-047`, `PM-048`, and `PM-050` keep their existing cell statuses.
- **DEVINF-0215** (phone TV page scrolling keeps focus on a visible report list item, 2026-12-30) - phone (`phone/`) only. Adds `SystemInfoPageScrollFocus` and wires `SystemInfoWindowManager.scrollPage` with pre-scroll anchoring, pre-detach rescue in `OnChildAttachStateChangeListener`, mid-scroll and settle checks in `OnScrollListener`, and scroll-boundary focus clamping while leaving touch, `SearchView`, and toolbar focus untouched and reusing `TvDevice.pageScrollStepPx`. Wear OS (`wear/`) is unchanged: it is a wrist-worn Compose form factor that never runs on Android TV (`PM-047` `not offered: form-factor`) and has no `RecyclerView` page-scroll handler. Row `PM-047` keeps `offered` / `not offered: form-factor`.
- **DEVINF-0217** (phone Live updates includes the Time section, 2026-12-30) - phone (`phone/`) only. Promotes `LIVE_GROUPS` to `SYSTEM_INFO_LIVE_GROUPS` in `SystemInfoWindowManager` and adds `SystemInfoGroup.TIME` so `Current`, `Timezone`, `System uptime`, `Awake / Deep sleep`, and `Auto time / zone` refresh on every 2 s foreground live tick alongside Battery, Memory, Network, and Sensors while Benchmarks stay excluded. Wear OS (`wear/`) is unchanged: the watch has no Time section (`PM-027` `not offered: subset`), and its Uptime row (`PM-024`) lives in `HealthInfoContributor` (`WearSystemInfoOrder.HEALTH`), which is already in `SystemInfoViewModel.LIVE_ORDERS`. Rows `PM-024` and `PM-027` keep their existing cell statuses.
- **DEVINF-0254** (phone Display & Touch check starter card polish, 2026-12-30) - phone (`phone/`) only. The starter card is now `view_display_check_card.xml`: the `StandardToolbar` top bar with Back that Help uses, themed Material buttons (the Touch test Exit button too) and a max-brightness checkbox at least 48 dp tall; the full-screen panels keep no top bar. Wear OS (`wear/`) is unchanged: `WearDisplayCheckActivity` is Compose with its own themed chips and leaves by swipe or the side button, with no top-bar pattern. Row `PM-051` keeps `offered`/`offered`.
- **DEVINF-0255** (phone Touch test grid has no on-screen exit control, 2026-12-30) - phone (`phone/`) only. The Exit
  button over the two bottom-center cells is removed; Back leaves at once, and a touch pass-through badge above the grid
  holds the finger count and, while no finger is down, the Back hint. Wear OS (`wear/`) is unchanged:
  `WearDisplayCheckActivity` has no on-screen exit control over its grid. Row `PM-051` keeps `offered`/`offered`.
- **DEVINF-0219** (phone Display & Touch check screen-only starter intro copy when touch test is not offered, 2026-12-30) - phone (`phone/`) only. Adds `display_check_intro_screen_only` across all 13 phone locales and selects it via `DisplayCheckLogic.introTextRes` in `DisplayTouchCheckActivity.showCard` whenever `touchOffered()` is false (Android TV and non-touchscreen devices), omitting the touch-layer clause while keeping the full intro when touch test is offered. Wear OS (`wear/`) is unchanged: it is a wrist-worn touch form factor that never runs on Android TV (`PM-047` `not offered: form-factor`) and always offers its touch check in `WearDisplayCheckActivity`. Rows `PM-047` (`offered` / `not offered: form-factor`) and `PM-051` (`offered`/`offered`) keep their existing cell statuses.
- **DEVINF-0223** (watch System information viewport memory covers leading and trailing rows, 2026-12-30) - watch (`wear/`) only. `SystemInfoScreen` now maps leading items (`ScreenTitle`, `ActionButtons`, `SendOutcomeNotice` with relaunch alias fallback to `ActionButtons`) and trailing utility entries (`InterfaceScaleEntry`, `ColorSchemeEntry`, `DisplayCheckEntry`, `WearHelpEntry`, `WearAboutEntry`) alongside report rows for `WearViewportStore`, gates saves on post-restore scroll changes so opening or restoring writes nothing, and flushes a changed position on pause so returning to the top and restarting restores the top position. Phone (`phone/`) is unchanged: `SystemInfoActivity` renders title and actions in a fixed toolbar outside its `RecyclerView`, and `SystemInfoWindowManager.saveViewport` already saves the first visible section header or field row including the top of the list. Rows `PM-038` (`offered`/`offered`) and `PM-046` (`not offered: form-factor` / `offered`) keep their existing cell statuses.
- **DEVINF-0225** (watch whole words and non-breaking percent at max scale, 2026-12-30) - watch (`wear/`) only. Adds shared `WearTextFit` (`scaleStyleToFitWord`, `resolveLeadingTextFit`, `fitTextStyleToWidth`, `fitLeadingTextStyle`) and applies it in `WearActionButton` (stacking optional icons above the label before shrinking, with container width passed from `BoxWithConstraints` outside `FlowRow`), `SystemInfoScreen` (`ScreenTitle`, `headerFit` with proportional `lineHeight` and re-measure guard, `SendOutcomeNotice`, loading label), `WearDisplayCheckActivity` (`CheckCard` title and exit hint), and `WearInformationRow` (stacked `caption2` label only; values stay unshrunk). Binds `%1$d` and `%%` with `&#160;` in `system_info_interface_scale` across all 13 watch locales (`scripts/help/_capture.ps1` `textRefFormat` matches both ASCII space and NBSP), while `WearScreenScaffold`'s `rememberClockAtRest` (`DEVINF-0269`) hides the clock and battery bar before scrolled text enters the clock zone on both `SystemInfoScreen` and `WearDisplayCheckActivity`. Phone (`phone/`) uses Android Views (`StandardToolbar` `keepLongestWordOnOneLine`, `AdaptiveFieldPairLayout`, `AlertDialog`) and has no Wear `TimeText` or `WearActionButton`. Rows `PM-038`, `PM-042`, `PM-044`, `PM-046`, and `PM-051` keep their existing cell statuses.
- **DEVINF-0238** (phone report value words in the app language, 2026-12-30) - phone (`phone/`) only. Value
  words of the base report (yes/no, on/off, form factor, battery status/plug/health and the like) come from
  `R.string.sysinfo_value_*` in all 13 locales, carried from the upstream resources. Watch is not changed: the
  report was filed against the phone, and a search of `wear/src/main` for the same literal words found none
  (its yes/no helper already takes resources). The Cameras section keeps raw technical values. No matrix row
  changes.

- **DEVINF-0237** (phone Cameras values, camera number row prefix, and non-mounted storage volume states localized across all 13 phone locales, 2026-12-30) - phone (`phone/`) only. Localizes `GatherCameraDiagnosticsUseCase` row prefixes (`Camera <id> - <field>`, `Number` on the ID row) and human-readable value words (`unknown`, `yes`/`no`, `none`, facing, hardware levels, `RAW`/`10-bit` flags, `fixed focus`) while keeping technical abbreviations/units intact, and maps all standard `Environment.MEDIA_*` storage volume states in `PlatformDetailsCollector.storageVolumeState` (reusing `DEVINF-0238` base-report value strings for Display, Storage, Device, OS, and System). Wear OS (`wear/`) has no Cameras section (`PM-020` `not offered: os-only`) and no Storage volumes section (`PM-014` watch shows app data/cache only). Rows `PM-014` and `PM-020` keep their existing cell statuses.
- **DEVINF-0241** (phone About dialog scroll cues, boundary-wrapped untruncated URLs, and distinct Wear OS companion card wording, 2026-12-30) - phone (`phone/`) only. Adds persistent vertical scrollbar, fading edge, and top/bottom scroll indicators on `aboutScrollView` in `dialog_about.xml`; reuses `DEVINF-0251` URL boundary wrapping (`\u200B` and `\u2060`) in `AboutLinks.wrappableUrl` with clean ASCII TalkBack `contentDescription` and removes `maxLines="1"`/`ellipsize="end"` from About labels and URLs (adding `hyphenationFrequency="none"` on all 7 URL views); and adds `sysinfo_about_watch_app_open_page` / `sysinfo_about_watch_app_open_play` across all 13 phone locales so non-Play installs show a distinct product-page action and hide the duplicate website URL directly above Product page while Play installs show the Play Store prompt above the wrapped Play Store URL. Wear OS (`wear/`) already received duplicate-URL omission and readable URL wrapping in `DEVINF-0251` and renders inline inside Compose `ScalingLazyColumn` without an `AlertDialog` or `ScrollView`. Row `PM-044` stays `offered`/`offered`.
- **DEVINF-0245** (phone novice-friendly Network link speeds, Wi-Fi band/signal cues, and plain-language internet access states, 2026-12-30) - phone (`phone/`) only. Adds `NetworkFormatters.kt` and wires `PlatformDetailsCollector` so link bandwidth formats values `>= 1000 kbps` in `Mbps` (trimming `.0`, `Locale.US` digits, non-breaking space `\u00A0` before unit) with a localized `(OS estimate)` suffix and `Link speed (down / up)` label, Wi-Fi link shows familiar band labels (`2.4`/`5`/`6`/`60 GHz` with MHz fallback) and plain RSSI signal-quality cues alongside exact `(<rssi> dBm)`, and the internet-check row replaces `Validated / Captive portal` and `sysinfo_value_validated_portal` with plain `Internet access` wording covering all four `(validated, captivePortal)` states across all 13 phone locales. Wear OS (`wear/`) is unchanged: all three rows belong to `PM-017` (`Wi-Fi connection details`, `not offered: subset` on Watch); Watch only exposes `PM-018` (`Wi-Fi capability`, supported bands and standards in `RadioCapabilityContributor`). Rows `PM-017` and `PM-018` keep their existing cell statuses.
- **DEVINF-0259** (phone snapshot delete confirmation names target and labels button Delete, 2026-12-30) - phone (`phone/`) only. `SnapshotsActivity` now formats `R.string.snapshot_delete_confirm` with `SnapshotTexts.deleteConfirmMessage` (trimmed custom label or dated `snapshot_default_name`) across all 13 phone locales and labels the positive confirmation button with `R.string.snapshot_action_delete` instead of `R.string.ok`. Wear OS (`wear/`) does not offer local snapshots (`PM-050` is `not offered: form-factor`). Row `PM-050` keeps `offered` / `not offered: form-factor`.
- **DEVINF-0267** (watch full-width dotted versions, equal-height paired cards, unknown-token filtering, degree symbol on battery temperature, and empty collapsed chip caption, 2026-12-30) - watch (`wear/`) only. Gives App Version, Build, and long whitespace-free dotted values full-width rows with single-line shrinking in `SystemInfoScreen` and `WearInformationRow` so strings do not break mid-segment; stretches bounded 2-column paired cards to equal height via `IntrinsicSize.Max` and `LocalWearCellWidthPx` in `WearSettingsRows` without nesting `BoxWithConstraints`; omits literal case-insensitive `"unknown"` tokens in `DeviceInfoContributor` Model and Chipset; formats battery temperature with `°C` in both `HealthInfoContributor` and `StatusTileReadings` (`DEVINF-0198`); and omits `(0)` on empty collapsed section chips (`collapsedSectionCount`). Phone (`phone/`) is unchanged: Phone uses full-width View rows (`AdaptiveFieldPairLayout`, `DEVINF-0213`), already formats battery temperature with `%.1f °C`, has no paired-phone chip (`PM-031` `not offered: subset`), and has no Wear OS Status tile (`PM-049` `not offered: os-only`). Rows `PM-001`, `PM-008`, `PM-009`, `PM-031`, `PM-038`, and `PM-049` keep their existing cell statuses.

- **DEVINF-0271** (phone Copy full report confirmation names only the values the build collects, 2026-12-30) - phone
  (`phone/`) only. The `store` message in `src/main` lists device and user names and local addresses in all 13
  locales; `src/restricted` overrides it in all 13 locales with the message that also names signature hash and mount
  paths. Wear OS (`wear/`) is unchanged: it has no Copy full report confirmation. No matrix row changes.
- **DEVINF-0242** (phone Help overflow-menu screenshot pin placement, 2026-12-30) - phone (`scripts/help/` for
  `system-info`) only. Adds per-shot `pinRightInset` and `pinBeforeOffset` support to the help capture tooling and
  configures the `menu` shot so short rows sit in open right-side space (`pinRightInset: 8`) while wide labels such as
  `Turn on notifications` stay clear to the left (`pinBeforeOffset: 8`) for the next release recapture. Wear OS
  (`wear/`) does not get it: the watch has no overflow menu and no `menu` help shot. Row `PM-039` stays
  `offered`/`offered`.

- **DEVINF-0266** (watch copy confirmation, card-shaped press highlight and disclosure cue on list rows, 2026-12-30) -
  watch (`wear/`) only. A tap or long press that copies a row shows the existing `system_info_copied` message as a
  toast; `WearInformationRow` draws its own card so the press highlight follows the rounded corners; rows that open a
  list carry the section headers' triangle marker. Phone (`phone/`) is unchanged: it already has a trailing copy cue
  (`DEVINF-0159`), its own copy confirmation and chevrons on collapsible sections. Row `PM-035` stays
  `offered`/`offered`.

## 4. The S0006 battery details, one by one

| S0006 item | Phone | Watch | Class | Why |
| --- | --- | --- | --- | --- |
| Battery current | offered | not offered: subset | subset | Upstream S4529 is phone-only; the watch's parity with the upstream watch is complete without it (S0006 disposition 2). |
| Battery power | offered | not offered: subset | subset | Same as the row above. |
| Battery saver | offered | not offered: subset | subset | Same as the row above. |
| Estimated capacity | offered | not offered: subset | subset | Same as the row above. |
| Time to full charge | offered | not offered: subset | subset | Same as the row above; the charge counter the watch does carry is PM-012. |
| Estimated time remaining | offered | not offered: subset | subset | Same as the row above. |

No watch counterpart is proposed: the charter scopes the watch app to the upstream watch sub-app, and
none of these was ever in it. The owner can order one, and the cells flip to `planned`.

## 5. The S0010 metrics, one by one

| S0010 item | Phone | Watch | Class | Why |
| --- | --- | --- | --- | --- |
| Sensors section (count, key sensors, light/pressure/magnetic snapshot) | offered | offered | - | The watch's Sensors section lists the sensors (PM-021); the live readings are the watch's Environment section (PM-022), which the phone deliberately has no counterpart for. DEVINF-0243 (phone only): every sensor on its own line with a cleaned name, none cut off; the three environment sensors sampled together. The watch is unchanged: it has its own list layout (DEVINF-0265) and shows no environment values in this section. |
| Media & Audio section (Widevine, codecs, audio outputs) | offered | not offered: subset | subset | The upstream watch sub-app has no such section (PM-023). |
| Camera hardware inventory (8 fields) | offered | not offered: os-only | os-only | Watches carry no camera hardware (PM-020). |
| Battery wear metrics (cycle count, charging mode, charge counter, average current) | offered | offered for the charge counter, not offered: subset for the rest | subset | The charge counter is PM-012 (also in the watch Health section, S0006); the other three follow the S4529 scope decision above (PM-011). |
| CPU benchmark rows (single, multi thread) | offered | not offered: subset | subset | The Benchmarks section is a phone sub-app function (PM-028). |
| Base-section expansions (the extra fields of the 12 base sections: Wi-Fi details and capabilities, BT/NFC, IPv6, bandwidth, DNS, display diagonal and refresh range, locales list, hour format, boot count, security patch, fingerprint, tags, build type, installer, install dates, device name, input method) | offered | offered for the categories the watch carries (PM-001 to PM-003, PM-008, PM-012, PM-018, PM-021, PM-024), not offered: subset for the rest | subset | The upstream watch sub-app carries its own field set per section. |
| Manual refresh and Live updates (DEVINF-0108, DEVINF-0217: Refresh action, pull-to-refresh and Ctrl+R/F5 on the phone; Live updates every 2 s while visible for Battery, Memory, Network, Sensors and Time (the watch also pauses in ambient mode and with the screen off, DEVINF-0222), benchmarks re-run only on request) | offered | offered: the Refresh button existed, Live updates toggle added for Health, Environment and Memory | both | Same function on both sides; the watch has no pull-to-refresh, benchmarks or Time section (`PM-027`) and keeps uptime in Health (`PM-024`). |

## 6. First-pass result and maintenance

The first pass (2026-11-14) filled the matrix from the code of both modules and found **no unowned
gap**: every absence is classified by design with its reason, and the only planned cells were the two
in-app-help cells of PM-039, which ticket S0024 flipped to `offered` on 2026-11-14 (no planned cell remains). The `system_info_section_extended` string of the
wear module is unused in the code of this repository and unused in the upstream wear module - a
faithful port of a dead upstream string, kept so the port scope check stays green; it is not a row.

Maintenance, per the standing rule (CLAUDE.md section 4):

- A ticket that changes user-visible behavior names its scope (phone, watch or both) and a one-sided
  change records why the other side does not get it; the ticket updates the rows it concerns in the
  same step, and its audit checks both.
- A function newly `offered` on a side flips that cell from `planned` or `not offered`; the `since`
  stamp is left for the release that first ships it.
- A new function gets its row in the same step it is specified (`FUNCTION-PARITY` rule 3), with both
  cells filled: `planned` with the ticket, or `not offered` with its reason.
- `pwsh -NoProfile -File scripts/parity/check-matrix.ps1` runs after any matrix edit and at every
  release start; it fails on an unfilled cell, a cell outside the grammar, and a `planned` cell whose
  ticket is closed or missing.
