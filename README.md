# Overlay Ruler

A very thin, translucent ruler that floats above any app (`SYSTEM_ALERT_WINDOW`).

- Tap the ruler: a small menu appears with **-** (shorter), **+** (longer), **Line / Ruler** (switch mode) and **x** (hide). Tap elsewhere to close it.
- **Line mode** shows only a plain thin line (no ticks or numbers). It stays on screen and gets longer or shorter with **+** / **-**; its thickness never changes.
- Drag the ruler to move it. Its length and position are remembered.
- Ticks are millimetres, half-centimetres and centimetres, taken from the density the phone reports (`xdpi`).

## Build

GitHub Actions builds the debug APK on every push: open the **Actions** tab, open the latest
**Build APK** run, and download the `app-debug` artifact (a zip containing `app-debug.apk`).

Local: `./gradlew assembleDebug` -> `app/build/outputs/apk/debug/app-debug.apk`.

## Use

1. Install the APK, open **Overlay Ruler**, tap **Grant overlay permission** and allow it.
2. Tap **Show ruler** (allow notifications if asked).
3. Tap the ruler to resize it, drag to move it.
