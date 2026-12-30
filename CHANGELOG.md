# Changelog

All notable changes to DeviceInfo for Android and Wear OS are recorded in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.0.0/), and the product follows
[Package Versioning](docs/contracts/PACKAGE-VERSIONING.md): a release is named by its build instant, never by a
semantic version.

## [Unreleased]

## [2.61.2302.021] - 2026-12-30

### Added
- The phone app runs on Android 7.0 and later; the Wear OS watch app stays on Android 9 and later.
- The phone report shows the chip name, its IP addresses, every sensor, and the video and audio formats it can decode.
- A copy mark on every report row, and one tap to copy a whole section after copying the rows a search shows.

### Changed
- Report values such as yes, no, on, off and battery status appear in the app language.
- Network speeds are shown in Mbps as the system's estimate, with the Wi-Fi band and a signal strength cue.
- Plainer words for hardware rows and for the reason the app last closed; a hidden value says that it is hidden and where to get it.
- A shorter overflow menu; long rows and large sizes stack the value under its label instead of breaking words.
- The watch says "Copied" after copying and marks the rows that open a list.

### Fixed
- A saved snapshot holds the values of the moment it is saved, and a comparison no longer reports values that change by themselves.
- Saving a report works on Android 7 to 9.
- Tapping the app icon again returns to the open screen instead of adding another copy of it.
- The report keeps its place after a rotation and after the app is closed, and opens without the keyboard over it.
- A send declined by the phone because its notifications are off no longer leaves a copy of the report there.
- Watch: Live updates rest while the screen is off, the clock no longer covers the title, words stay whole at large sizes, and the status tile follows the color theme.
- Screen and touch check: the whole screen can be tested, and on the watch a drag to the right no longer closes the test.
- Android TV: the Menu and Page keys work on every list, focus stays visible, and menus and help pictures fit the screen.
- Arabic and Urdu keep version numbers, technical values and colons in order.
- Dialog buttons follow the app's language, and copying no longer shows a second message on Android 13 and later.

## [2.61.2171.858] - 2026-12-17

### Added
- The watch has a status tile for the Wear OS carousel: battery level and temperature, thermal state, free memory and free storage at a glance, a Refresh button, and a tap that opens the full watch screen. It reads the watch only when the tile is shown or refreshed, and follows the watch color scheme.

- The phone can save snapshots of the device report and compare them: Save snapshot and Snapshots in the overflow menu keep up to 20 named, dated snapshots in the app's own storage (local addresses and names stay hidden), and a comparison with the current report or another snapshot lists only the changed, added and removed rows by section, with the clock, uptime, free memory and benchmark speeds hidden by default. The comparison can be copied or shared as text.

- Refresh on the phone and the watch: a Refresh action and pull to refresh reread the report, and Live updates keep the changing values current while the screen is open.
- The phone shows the history of the reports a watch has sent and opens each one.
- A display and touch check on the phone and the watch: full-screen color fields for dead or stuck pixels and a touch trace across the whole screen, all offline.
- Android TV support: the phone app runs on Android TV and is driven with the remote control.
- The watch launch splash screen shows the DeviceInfo icon.

### Changed
- Group headers: a separator line above the phone report headers, row counts no longer bold on the phone and the watch, and the watch report viewer on the phone has the same collapsible headers as the report, remembers what was open and opens its search with Ctrl+F or the remote's Search key.
- The phone report hides local addresses, DNS details, and device and user names in the display and ordinary exports. Copy full report asks before putting those values on the clipboard.

### Fixed
- The System information groups stand in two columns in portrait in the Russian interface too, and on narrow phones; a title word that does not fit its tile is hyphenated.
- Search finds the Wi-Fi rows when typed as `wifi`.
- The About window lays out its lines without overlap.

## [2.61.2030.023] - 2026-12-03

Phone versionCode 261203002, watch versionCode 261203007. It takes the place of 2.61.2022.246 on Google Play, whose review rejected that submission on 2026-12-02; for a Play user the changes of 2.61.2022.246 below arrive with this version.

### Changed
- The build number is written with dots (`26.12.02.22.4` instead of `261202224`) in the phone report, in About on the phone and the watch, on the watch screen and in the report a watch sends to the phone.

## [2.61.2022.246] - 2026-12-02

Second release on GitHub: phone versionCode 261202224, watch versionCode 261202229.

### Added
- Ten more interface languages on the phone and on the watch - Arabic, Bengali, Chinese (Simplified), French, German, Hindi, Italian, Portuguese, Spanish and Urdu - beside English, Russian and Ukrainian; on Android 13 and later the system per-app language setting lists all thirteen. The help stays in English, Russian and Ukrainian.
- Watch color themes: the indigo default and eight dark and light palettes, remembered across launches.
- The watch screen shows the time and the battery level at the top, scrolls with the crown or the bezel, and fits its rows to round screens.
- Phone color theme selector in the overflow menu (`Auto (follow device)` with the default indigo identity, `Light`, `Dark`, and six tinted light and dark palettes including `Dark Green`), applied across the System information and Help windows and remembered across launches.
- About DeviceInfo on the phone and on the watch (`ABOUT-PAGE` 1.1): the phone overflow menu opens an About window and the watch list ends with an About button showing what the app does, the running version and build number, the author (`Serhii Zhyhunenko`, `https://sza.od.ua`), the companion Wear OS or Android phone app with its Google Play or product page link, and the product page, help and privacy policy links in English, Russian and Ukrainian.
- The phone launch splash screen (Android 12+) shows the DeviceInfo mark, wordmark and localized slogan.
- The product page links to Tourist, the Android and Wear OS hiking kit, in its family of tools.
- Help pages show the DeviceInfo mark beside the title and match control names to their icons.
- The site shows the DeviceInfo mark in the browser tab, and the phone uses it for watch report notifications.

### Changed
- A new launcher and Google Play icon: the information mark drawn as a layered hardware and telemetry emblem.
- On the watch, long words in a label and its value stack instead of breaking on small round screens, and an open section title is set apart from the collapsed section chips.
- On the phone, large font sizes wrap the screen title and size the collapsed group tiles to their longest word, row shading follows the color theme, and D-pad focus moves between a group header and its copy button.
- The phone System information screen reproduces FastMediaSorter's layout: localized toolbar title with Copy, Save, Expand/Collapse all and Share moved into the overflow menu (keeping Help in the top bar and `Ctrl+S`/`F1` shortcuts), unfocused initial search (`Ctrl+F` focuses it), and an equal-width collapsed group grid (two columns in portrait, four in landscape, stepping down on narrow widths or enlarged text/interface scale) with 48 dp copy targets and unbounded wrapped captions (`CANONR-0181`).
- The phone app and the watch app wear the indigo of the Device Information program of FastMediaSorter: the accent of
  section markers, glyphs and focus, the launcher icon on the phone and the watch, the Google Play icon and graphic, and
  the product page share one information mark on one indigo.

## [2.61.1151.340] - 2026-11-15

First release on Google Play: phone versionCode 261115134, watch versionCode 261115138, one listing
`com.sza.deviceinfo`.

### Added
- The phone app shows the full information of the device in grouped, collapsible sections - App, Battery, Cameras,
  Device, Display, Hardware, Locale, Media and audio, Memory, Network, OS, Sensors, Storage, System, Time and User - and
  remembers which groups you left open.
- The Battery section reports the charge speed in mA and watts, the power profile, the nominal profile, the estimated
  time to a full charge and the estimated runtime left, and says plainly when the device does not expose a value.
- Copy, save and share the report, or copy one section.
- The phone app and the watch app share one look: the same blue accent, the same section header - a band with an
  accent marker and glyph and a plain title - and the same glyph before the title of the groups they have in common
  (App, Sensors, Memory, Storage, Wi-Fi and the paired phone on the watch). Every header of the watch list carries a
  glyph: a watch for Device, a pulse trace for Health, a leaf for Environment and a question mark for the Help row.
  The phone follows the light and dark themes; the watch uses the dark palette.
- The watch app shows glanceable information of the watch - Device, App, Memory, Storage, Phone connection, Health,
  Sensors, Wi-Fi and Environment - and **Send to phone** hands its report to the paired phone, which stores it and shows a
  notification that opens or shares it.
- On Android 13 and later the phone app asks once, with a short explanation, for permission to show the "Watch report
  received" notification, so **Send to phone** works from the first use; while notifications are off the menu offers
  **Turn on notifications**, which leads to the system prompt or to the app's notification settings.
- Help in the phone app and on the watch. On the phone the **Help** button of the report window, or **F1** on a keyboard,
  opens a page that explains every control of the window and what to do in what order; **F1** on a control opens that
  control's entry. The pages work with no network and are also published on the site. On the watch the **Help** row at the
  end of the list shows a short text, and the phone's help has a page for the watch screen. Each page shows the real screen
  with a number on every part it explains, in the light and the dark theme where the app has both, and says which version
  the pictures were taken from. English, Russian and Ukrainian.
- Interface size on the phone and on the watch: 100, 115, 130 or 150 percent for text, pictures, spacing and touch
  targets together, separate from the Android text size, which still applies on top. On the phone **Interface size** is
  in the overflow menu and the screen reopens at the new size; on the watch one button at the end of the list steps
  through the sizes. The choice is remembered. Touch targets never fall under 48 dp.
- English, Russian and Ukrainian interface on the phone and on the watch.
- A launcher icon for both apps, a privacy policy in English, Russian and Ukrainian, and `THIRD-PARTY-NOTICES.txt` inside
  both packages.
- A product page in English, Russian and Ukrainian, beside the privacy policy: what the app does, five scenarios, the way to
  get it on Google Play, help and support, and the other tools of the family.
- Neither package declares the internet permission; the app holds only the permissions its sections need, and Android
  backup is switched off.

### Changed
- The application id of both apps is `com.sza.deviceinfo`, one id for the phone and the watch.
- Report groups show their expanded state on the phone and watch; the watch remembers which groups you left open.
- Closed groups on the phone sit side by side at their own widths and wrap when a row is full; a group header tapped
  during a search closes and reopens that group; the tapped header keeps its place on the screen; and both apps return to
  the place in the report where you left them. The watch's **Refresh** and **Send to phone** are rectangular buttons that
  take the width their text needs and grow with larger text.
