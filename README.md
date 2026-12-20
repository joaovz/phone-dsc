# Phone DSC

[![Build](https://github.com/joaovz/phone-dsc/actions/workflows/build.yml/badge.svg)](https://github.com/joaovz/phone-dsc/actions/workflows/build.yml) [![Latest release](https://img.shields.io/github/v/release/joaovz/phone-dsc)](https://github.com/joaovz/phone-dsc/releases/latest) [![License: MIT](https://img.shields.io/github/license/joaovz/phone-dsc)](LICENSE)

Turns an Android phone fixed to a telescope tube into digital setting circles for
SkySafari. The phone's gyroscope and accelerometer measure where the telescope points,
and the app reports it to SkySafari as a "Basic Encoder System" over a local TCP
connection, so SkySafari can run on the same phone.

<p>
  <img src="screenshots/main.jpg" width="270" alt="Phone DSC running: server status, altitude and azimuth, and calibration">
  <img src="screenshots/night.jpg" width="270" alt="The same screen in red night mode">
</p>

## Requirements

- An Android phone with a gyroscope, running Android 8.0 or later.
- A planetarium app with a Basic Encoder System over Wi-Fi, such as SkySafari Plus
  or Pro. Tested with SkySafari 7 Pro on a Samsung Galaxy S20 FE.

Pointing accuracy depends on the phone used. Reports from other phones are welcome:
[open a field report](https://github.com/joaovz/phone-dsc/issues/new?template=field-report.yml).

## Install

On the phone, download
[phone-dsc-release.apk](https://github.com/joaovz/phone-dsc/releases/latest/download/phone-dsc-release.apk)
from the latest release and open it. Android asks you to allow installing apps
from your browser, and Google Play Protect may warn about an app from outside the
Play Store or scan it first; both are normal for apps installed this way. New
versions install over the old one.

Install Phone DSC only from this repository's releases: its signing key is public
(see [Build](#build)), so an APK from anywhere else may not be genuine.

## Use with SkySafari (Plus or Pro)

1. Open Phone DSC and tap **Start**. A notification shows while it runs.
2. Calibrate, if the phone was just mounted (see [Mounting and calibration](#mounting-and-calibration)).
3. In SkySafari's telescope setup, choose **Basic Encoder System** with an
   **Alt-Az Push-To** mount, connect over Wi-Fi to **127.0.0.1**, port **4030**.
   Turn off getting the encoder steps automatically and enter **18000** for both
   axes. If SkySafari runs on another device, use the phone's Wi-Fi address shown
   in the app. Save this as a SkySafari preset to reuse it next time.
4. Connect, point the telescope at a known star and align on it; one star is
   enough. Before each new target, restart the alignment on a star near it,
   which cancels the azimuth drift.
5. If the sky moves the wrong way along one axis, reverse that axis in SkySafari's
   encoder settings.

## Mounting and calibration

Fix the phone rigidly on the telescope tube, screen up, with its **top edge toward
the sky end**. Small tilts of the phone affect pointing in three ways:

- rolled around the telescope tube's axis: no effect;
- top edge raised or lowered relative to the telescope tube: a constant altitude offset,
  which star alignment absorbs like an encoder's arbitrary zero. On an
  equatorial platform away from its centre it leaves a small error, mostly near
  the zenith (about 0.3° per degree of raise at 7.5° platform tilt, up to
  altitude 60°). A phone lying directly on a round telescope tube has almost no raise;
- top edge turned sideways: a pointing error that changes with altitude. The
  calibration removes it.

To calibrate (once per mounting; it is stored): tap **Calibrate**, swing the
telescope from near horizontal up to 45° or more and back while keeping azimuth
still, then tap **Done**, which unlocks after 90° of swing in total. The app
finds the altitude axis from the gyroscope and shows how far the top edge is
turned from the telescope tube. Calibrating twice should give
nearly the same angle. On an equatorial platform, calibrate with the platform
centred (level).

## How it works

| File | Role |
|---|---|
| `Pointing.kt` | Computes the telescope's altitude and azimuth from the phone's orientation, and runs the mounting calibration. Plain Kotlin, so the unit tests run it on a computer. |
| `OrientationTracker.kt` | Feeds `Pointing` the game rotation vector (gyroscope + accelerometer, no magnetometer) and stores the calibration. |
| `BBoxServer.kt` | Answers SkySafari's `Q` queries with encoder counts (BBox protocol, port 4030, 18000 steps per turn). |
| `DscService.kt` | Runs both as a foreground service, so they keep working while SkySafari is in front. |
| `MainActivity.kt` | The screen: start/stop, live values, calibration, night mode, help and about. |
| `Ui.kt` | The three color themes and the styled views the screen is built from (plain Android views, no UI library). |

The screen follows the phone's light or dark theme; the moon button switches to
red-on-black night colors instead.

Altitude is referenced to gravity and does not drift. Azimuth has an arbitrary
zero and drifts slowly. SkySafari's star alignment absorbs both; re-align on a
star near each target to cancel the drift.

## Build

Each push to `main` builds the APK on GitHub Actions and publishes it as a new
release, tagged `v0.N`. It is a release build shrunk by R8, so it stays tiny.
To build locally, run `./gradlew assembleRelease` with the Android SDK installed.

The unit tests in `src/test` check the pointing math, the calibration and the
replies to SkySafari. They run before each build (`./gradlew test` locally); if
one fails, no release is published.

The version is 0.N, where N is the number of commits, so every published build
has a new, higher version. The about panel and the release title show it.

The repository includes a debug signing key (`debug.keystore`), so every build
is signed with the same key and installs over the previous one. Since the key is
public, anyone could sign an APK with it: install only from this repository's
releases.

## Similar projects

Thanks to [SkEye](https://play.google.com/store/apps/details?id=com.lavadip.skeye)
and [AstroHopper](https://artyom-beilis.github.io/astrohopper.html) (formerly
SkyHopper), which gave the idea for Phone DSC: SkEye is an Android planetarium
with a push-to mode for a phone strapped to the telescope, and AstroHopper is a
free, open-source web app that follows the telescope with the phone's gyroscope
and gravity sensors.

Other phone apps that use the phone's motion sensors:

- [PushToCam for Telescope](https://apps.apple.com/app/id1639616441) (iOS): phone attached along the telescope tube, aligned on a bright star.
- [Ten Push](https://github.com/TenTelescopes/ten-push): free, MIT-licensed push-to web app (beta) for a phone riding on the telescope.
- [EZ PUSH-TO](https://apps.apple.com/app/id1500340494) (iOS): sky map for Bluetooth encoders that falls back to the phone's compass and gravity sensor.

Phone apps that plate-solve with the camera:

- [StarSense Explorer](https://www.celestron.com/pages/starsense-explorer-technology) (Celestron): app and phone dock with a mirror, sold with StarSense Explorer telescopes.
- [AstroHelm](https://astrohelm.app/): on-device plate solving with a phone mounted on the telescope.
- [AstroFinder](https://www.santangeli.net/astrofinder/) (iOS, Android in testing): gyroscope pointing combined with plate solving.

Sensor boxes for the telescope:

- [vlaDSC](https://github.com/vlaate/vladsc): accelerometer and compass (LSM303) sending to SkySafari over Wi-Fi.
- [IMU DSC](https://github.com/xray-realstarry/imudsc): ESP32 with a BNO086 IMU, emulating the BBox protocol for SkySafari over Wi-Fi.
- [avarakin/DSC](https://github.com/avarakin/DSC): encoderless DSC with a BNO055 smart sensor stuck to the tube.
- [Push-To Air](https://pushtoair.com/): commercial wireless DSC for SkySafari, using a gyroscope and a geomagnetic sensor.

The BBox protocol details come from [Project Pluto](https://projectpluto.com/encoders.htm)
and the [TeensyDSC wiki](https://github.com/synfinatic/teensy-dsc/wiki).

## How this was made

Phone DSC is vibe coded: an AI assistant (Claude, by Anthropic) wrote the code.
I'm not a fan of vibe coding, but a small, self-contained tool whose results are
easy to check at the telescope is a good use case for it. I designed the features
and the interface, steered every change, and tested the app by using it on a
Samsung Galaxy S20 FE with SkySafari 7 Pro, on a table and at the telescope. I
haven't reviewed the code line by line. Automatic tests check the pointing math
and the SkySafari protocol on every build.

## Safety

Never point the telescope at the Sun without a proper solar filter.

## License

MIT; see [LICENSE](LICENSE). SkySafari is a trademark of Simulation Curriculum
Corp.; Phone DSC is not affiliated with it.
