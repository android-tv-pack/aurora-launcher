# Aurora for Android TV

<img src="app/src/main/res/drawable-xhdpi/banner.png" alt="Aurora" width="320">

> **Beta.** This is the first version of Aurora, tested on two TVs. Expect rough edges; faults are welcome under Issues.

A calm, ad-free home screen for Android TV and Google TV: a view that follows your day and your weather, a clock you can read from across the room, and your own apps. No adverts, no recommendations, no account and no tracking.

It is part of [Android TV Pack](https://github.com/android-tv-pack), next to [Aurus IPTV](https://github.com/android-tv-pack/aurus-iptv) and [Web Apps](https://github.com/android-tv-pack/pwa-weblink). Each works on its own.

![Glance at dusk: a lake, a large clock and one row of apps](docs/screenshots/glance-dusk.jpg)

## Two home styles

**Glance** shows a lake that changes from dawn to day, dusk and night with the sun where you live. The water moves, mist drifts by, and rain, snow and fog come with the real weather. One row holds up to seven of your apps.

| A winter day | Night |
|---|---|
| ![Glance on a winter day](docs/screenshots/glance-day.jpg) | ![Glance at night](docs/screenshots/glance-night.jpg) |

**Index** lists your apps by name, in groups, on one page without scrolling. It is light by day and dark at night.

| Day | Night |
|---|---|
| ![Index by day](docs/screenshots/index-day.jpg) | ![Index at night](docs/screenshots/index-night.jpg) |

**All apps** is one press away from both, with the HDMI and AV inputs your TV has, and what is playing now.

![All apps](docs/screenshots/all-apps.jpg)

## Install

Aurora needs Android 8 or newer.

1. Download **Aurora.apk** from the [releases page](https://github.com/android-tv-pack/aurora-launcher/releases).
   Direct link, for the *Downloader* app on the TV: `https://github.com/android-tv-pack/aurora-launcher/releases/download/v0.1-beta/Aurora.apk` (the link names the version, so it changes with each beta)
2. Put it on the TV and open it: with a file manager app, with the *Downloader* app, or from a USB stick. Android asks once to allow installs from that app.
3. Open **Aurora** from your apps.

After that Aurora finds its own updates: they appear at the top of its settings, and nothing is downloaded until you say so.

## The Home button

TVs keep the Home button for their own home screen, so you have to allow Aurora to use it. In Aurora, open **Settings > Home button**: it shows the steps and opens the right page. Then a press on Home opens Aurora, and **holding Home** opens the TV's own home screen.

On some TVs this needs a computer with [adb](https://developer.android.com/tools/adb), once:

- **The switch turns itself off again.** Android 13 and newer do this to apps installed from a downloaded file, without saying so. Run this, then turn the switch on:

  ```sh
  adb shell appops set io.github.android_tv_pack.aurora ACCESS_RESTRICTED_SETTINGS allow
  ```

- **The TV has no Accessibility page**, as on some Sony TVs with Android 9. This turns the switch on directly. It replaces any other accessibility service that is on, such as a screen reader:

  ```sh
  adb shell settings put secure enabled_accessibility_services io.github.android_tv_pack.aurora/io.github.android_tv_pack.aurora.HomeKey
  adb shell settings put secure accessibility_enabled 1
  ```

Everything else in Aurora works without this. To go back, turn the switch off or uninstall Aurora: the TV's own home screen is never removed or changed.

## Using it

| Key | What it does |
|---|---|
| OK | Opens the app |
| Hold OK on an app | Move, add, remove, hide, change its group, app info, uninstall |
| Down, in Glance | All apps |
| MENU or INFO | Aurora settings (also at the top of All apps) |
| Back | One step back |

In the settings: home style, clock large or in the centre, app icons in colour or in black and white, moving or still background, weather, Celsius or Fahrenheit, city, winter pictures, and hidden apps.

## What it asks for, and what leaves your TV

| Permission | Why |
|---|---|
| Accessibility (optional) | The Home button. Aurora sees the Home key and the name of the screen that opens. It cannot read what is on the screen. |
| Notification access (optional) | Shows what is playing, with its buttons. Android offers this only together with notifications; Aurora does not read them. |
| Install apps | Its own updates, when you start one. |
| See all apps | To list them. |

Aurora connects to two services, and to nothing else:

- **[Open-Meteo](https://open-meteo.com)**, for the weather: it gets the coordinates of your city, rounded to about a kilometre, and the name you type when you search for a city. Until you choose one, Aurora uses the main city of your time zone. Weather can be turned off.
- **GitHub**, once a day, to look for a new version.

As with any connection, both see your network address. Your apps and settings are not sent to anyone.

## Limits

- Tested on a Xiaomi TV Box S (3rd gen, Android 14) and a Sony Bravia (Android 9). Other TVs may behave differently, above all with the Home button. Android 15 and newer are untested.
- English only for now.
- One scene so far, the lake. More are planned.
- There is no "continue watching" row.

## Build

JDK 17 and the Android SDK (platform 36). The app uses no libraries beyond Kotlin's own.

```sh
echo "sdk.dir=$HOME/Library/Android/sdk" > local.properties
./gradlew testReleaseUnitTest assembleRelease     # app/build/outputs/apk/release/app-release.apk
```

Without the release key the build gets the id `io.github.android_tv_pack.aurora.dev` and your own debug key, so it installs beside a released one and does not look for updates.

## Credits

- The lake pictures were made with an AI image model for this project. They are not photographs of a real place.
- Weather data by [Open-Meteo.com](https://open-meteo.com) (CC BY 4.0).
- Typeface: [Onest](https://github.com/google/fonts/tree/main/ofl/onest), SIL Open Font License.
- The apps in the screenshots are examples. Their names and logos belong to their owners.

Aurora's code is under the [MIT License](LICENSE).
