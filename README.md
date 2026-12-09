# DeviceInfo for Android & Wear OS

DeviceInfo shows everything Android tells an app about the device it runs on: the system, the hardware and the
processor, the display, the memory and storage, the battery with its charge speed and estimated runtime, the sensors, the
cameras, the network state and diagnostics. It comes as an app for phones and an app for Wear OS watches, in 13
languages: English, Arabic, Bengali, Chinese (Simplified), French, German, Hindi, Italian, Portuguese, Russian,
Spanish, Ukrainian and Urdu (the built-in help is in English, Russian and Ukrainian).

![Phone app demo: the grid of groups, the Battery and Display sections, and a search for camera](site/assets/phone-demo.gif)

The phone app in a silent half-minute recording, made on an Android emulator.

- **Phone:** grouped, collapsible report sections in an equal-column grid (two columns in portrait, four in landscape) that remember how you left them; copy, save, expand/collapse all or share from the overflow menu (with `Ctrl+F`, `Ctrl+S` and `F1` shortcuts), and choose a color theme (default indigo or optional tinted light and dark themes including Dark Green). Copy, save and share export the plain-text report as shown on screen (or one section at a time), including the device name and DNS settings when exposed.
- **Watch:** glanceable sections of the watch itself, a choice of color theme, and **Send to phone**, which hands the
  watch report to the paired phone.
- **Private by construction:** no server, no account, no telemetry, and no internet permission in either package. The
  [privacy policy](site/privacy.html) is also available in [Russian](site/privacy-ru.html) and
  [Ukrainian](site/privacy-uk.html).

It is distributed on Google Play, phone and watch in one listing, under the application id `com.sza.deviceinfo`.
The GitHub release APKs are also mirrored on [SourceForge](https://sourceforge.net/projects/deviceinfo-android/); they
are signed with a different key and are not signature-compatible with the Google Play install.
The code is released under the [MIT License](LICENSE); third-party components are listed in
[THIRD-PARTY-NOTICES.txt](phone/src/main/assets/THIRD-PARTY-NOTICES.txt). What changed is in [CHANGELOG.md](CHANGELOG.md).

## Building

`.\gradlew.bat :phone:assembleStoreDebug :wear:assembleDebug` builds the debug packages (JDK 17 or newer, Android SDK
in `local.properties`). Release signing credentials and publishing instructions are maintained privately.

## Origin and project records

The phone and watch implementations originated as a port of FastMediaSorter's System Info features. This repository
maintains them as a separate product.
