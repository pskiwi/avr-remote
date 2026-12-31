# <img src="app/src/main/assets/icon.svg" width="64" height="64" alt="" align="absmiddle"> AVR-Remote 

Android remote control for Denon and Marantz receivers.
[Google Play Store Link](https://play.google.com/store/apps/details?id=de.pskiwi.avrremote)


This application is not affiliated with Denon or Marantz. 
Denon and Marantz are trademarks of their respective owners. 

![Check build](https://github.com/pskiwi/avr-remote/workflows/Check%20build/badge.svg)

Runs on Android 7.0 (API 24) and newer.

## Features

* Power, volume and mute for the main zone and up to three additional zones
* Inputs, surround modes and quick-select presets
* Channel levels and tone control, plus audio and video options such as Dynamic EQ, Audio Restorer
  and HDMI output
* The receiver's network, USB and tuner display on the phone, with text search
* Macros, your own names for inputs and zones, and volume control from a notification
* Home screen widgets for power, volume and mute of a zone, with keys for macros or inputs
* Up to three receivers
* Three button styles (flat, 3D and classic) and a choice of backgrounds, or your own picture

What is offered depends on the model. The app talks to the receiver directly over your own Wi-Fi;
there is no account and no server.

<img src="docs/screenshots/main.png" width="240" alt="Main screen with zones, input, mode and volume"> <img src="docs/screenshots/display.png" width="240" alt="Network display showing the current title"> <img src="docs/screenshots/levels.png" width="240" alt="Tone, effect and channel levels"> <img src="docs/screenshots/look.png" width="240" alt="Choice of button style and background">

## Supported models

Picked in the app under *Settings → Model*. The choice decides which features are
offered (number of zones, quick-select, level controls, DAB, …), so it is worth setting even when a
similar model appears to work.

**Denon (83)**

AVC-A1HDA, AVP-A1HDCI, AVR-100, AVR-991, AVR-1613, AVR-1713, AVR-1912, AVR-1913, AVR-2112, AVR-2113,
AVR-2312, AVR-2313, AVR-3311, AVR-3312, AVR-3313, AVR-3805, AVR-3806, AVR-3808, AVR-4306, AVR-4308,
AVR-4310, AVR-4311, AVR-4806, AVR-4810, AVR-5308, AVR-5805, AVR-E300, AVR-E400, AVR-X1000, AVR-X2000,
AVR-X3000, AVR-X4000, DN-500AV

Generated from Denon's protocol documents, most of them not yet checked on a receiver:
AVC-3310, AVR-990, AVR-3310, AVR-4520, AVR-A1H, AVR-A110, AVR-S640H, AVR-S650H, AVR-S730H, AVR-S740H,
AVR-S750H, AVR-S930H, AVR-S940H, AVR-S950H, AVR-S960H, AVR-S970H, AVR-X1100W, AVR-X1200W, AVR-X1400H,
AVR-X1500H, AVR-X1600H, AVR-X2100W, AVR-X2200W, AVR-X2400H, AVR-X2500H, AVR-X2600H, AVR-X2700H,
AVR-X2800H, AVR-X3100W, AVR-X3200W, AVR-X3400H, AVR-X3500H, AVR-X3600H, AVR-X3700H, AVR-X3800H,
AVR-X4100W, AVR-X4200W, AVR-X4400H, AVR-X4700H, AVR-X4800H, AVR-X5200W, AVR-X6400H, AVR-X6700H,
AVR-X7200W, DRA-800H, S700W, S900W.
DAB is not supported on these yet.

Network and media players: ASD-51, DNP-720AE, RCD-N7

**Marantz (54)**

Generated from Marantz's protocol documents, most of them not yet checked on a receiver:
AV7005, AV7701, AV7702, AV7702mkII, AV7703, AV7704, AV8801, AV8802, AV8805, NR1200, NR1504, NR1506,
NR1508, NR1509, NR1510, NR1602, NR1603, NR1604, NR1605, NR1606, NR1607, NR1608, NR1609, NR1710,
SR5006, SR5007, SR5008, SR5009, SR5010, SR5011, SR5012, SR5013, SR5014, SR6005, SR6006, SR6007,
SR6008, SR6009, SR6010, SR6011, SR6012, SR6013, SR6014, SR7005, SR7007, SR7008, SR7009, SR7010,
SR7011, SR7012, SR8012.
DAB is not supported on these yet.

Network and media players: M-CR603, M-ER803, NA-7004

Something not working with your model? Please send a report from the app: *⋮ → Feedback*.

Not listed? **AVR-Generic** is the fallback and speaks the common subset of the protocol — usually
enough for power, volume, mute and input selection.

## Required Tools

* JDK 17
* Android SDK Platform 37.2 (`platforms;android-37.2`)
* Android Studio (optional, the Gradle wrapper is enough)

## Build

```sh
export JAVA_HOME=/path/to/jdk-17
export ANDROID_HOME=/path/to/android-sdk

./gradlew build
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

`local.properties` is not checked in; the SDK location is taken from `ANDROID_HOME`.

Release builds are signed only if `~/keystore.properties` exists or the `KEY_ALIAS`,
`KEY_PASSWORD`, `STORE_FILE` and `STORE_PASSWORD` environment variables are set.
Without those, `./gradlew build` produces an unsigned release APK.

## Release

Tagging `v<version>` builds a signed APK and publishes it as a GitHub Release; the Play Store upload
is manual. The whole procedure, including the Play Console checklist, is in
[RELEASE.md](RELEASE.md).

## Receiver specs

Denon and Marantz publish the control protocol as PDF or Excel files. Search for the brand, your
model and "control protocol", for example

_Denon AVR-X2700H control protocol_

_Marantz SR6014 control protocol_

## Licenses

### App
GPL V3
