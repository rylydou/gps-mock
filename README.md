# Mock GPS

A simple Android app for faking your phone's GPS location. Tap anywhere on the map, press the play
button, and every app on the phone sees you there until you stop. Built with Jetpack Compose and
Material 3 Expressive.

<img src="docs/screenshot.png" alt="Mock GPS mocking a location on St. John, U.S. Virgin Islands" width="320">

## Features

- **Tap to mock:** tap the map to drop a pin, then press the big button to mock it. Press it again
  to stop. With no pin dropped, it reuses the last mocked location.
- **Places:** pull up the sheet at the bottom for your starred places and your 5 most recent ones.
  Star a place to name it, add one by typing coordinates, and swipe a place away to delete it.
- **Your real location** is shown with a person badge, and arrows at the screen edge point to it and
  to the mocked location when they're off-screen.
- **Notification:** shows what's being mocked, with a Stop button. On Android 16 and newer it's a
  Live Update, so it also appears as a chip in the status bar.
- **Quick Settings tile:** tap to toggle the last mocked location. Long-press it to pick one of
  your starred places.
- Tap the coordinates to copy them.

## Setup

1. Download the APK from the [latest release](../../releases/latest) and install it. Android 12
   or newer is required.
2. Turn on **Developer options**: open **Settings → About phone** and tap **Build number** 7 times.
3. In **Settings → System → Developer options**, open **Select mock location app** and choose
   **Mock GPS**.
4. Open the app and allow location access, plus notifications so the Stop button and status chip
   show up.

To add the tile, open Quick Settings, tap the pencil (edit) button, and drag **Mock GPS** into
your tiles.

Some apps check whether a location is mocked and may ignore or block it. Maps come from
[OpenFreeMap](https://openfreemap.org) with data © [OpenStreetMap](https://www.openstreetmap.org/copyright)
contributors.

## Building

You need JDK 21 and the Android SDK with the Android 37.2 platform (`platforms;android-37.2`). Then,
with a phone connected over USB or wireless debugging:

```sh
./gradlew installDebug
```

## Releases

Pushing a tag like `v1.2.3` runs [`.github/workflows/release.yml`](.github/workflows/release.yml),
which builds a signed APK and attaches it to a new GitHub release. The version comes from the tag.
Tags with a suffix, such as `v1.3.0-beta1`, are published as pre-releases.

```sh
git tag v1.0.0 && git push origin v1.0.0
```

The workflow signs the APK using four repository secrets (**Settings → Secrets and variables →
Actions**): `KEYSTORE_BASE64` (the keystore file, base64-encoded), `KEYSTORE_PASSWORD`,
`KEY_ALIAS`, and `KEY_PASSWORD`. Every release must be signed with the same key, or it won't
install over the previous version.

## License

[MIT](LICENSE)
