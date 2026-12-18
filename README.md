# Overlay Ruler

A very thin, translucent line or ruler that floats above any app (`SYSTEM_ALERT_WINDOW`).
The line itself never blocks touches; only its two small round handles are touchable.

- **Centre handle:** drag to move the line. Tap it for a menu: **-** shorter, **+** longer,
  **Fit** (stretch edge to edge across the whole screen at the current angle),
  **Line / Ruler** (plain line or ticks and numbers), **x** (hide). Tap elsewhere to close the menu.
- **End handle:** drag to rotate and stretch the line freely. Snaps to horizontal, vertical and 45 degrees.
- The line can be as long as the screen diagonal. Its thickness never changes.
- Length, angle, position and mode are remembered.
- Ticks are millimetres, half-centimetres and centimetres, from the density the phone reports (`xdpi`).

## Build

GitHub Actions builds the debug APK on every push: open the **Actions** tab, open the latest
**Build APK** run, and download the `app-debug` artifact (a zip containing `app-debug.apk`).

Local: `./gradlew assembleDebug` -> `app/build/outputs/apk/debug/app-debug.apk`.

## Use

1. Install the APK, open **Overlay Ruler**, tap **Grant overlay permission** and allow it.
2. Tap **Show ruler** (allow notifications if asked).
