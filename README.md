# PoolAimOverlay

Touch-transparent floating overlay (`SYSTEM_ALERT_WINDOW`) that draws predicted 8-ball shot lines
from shot state you broadcast to it. It does not read the screen; it only draws what it is told.

## Broadcast API

Action: `com.example.poolaimoverlay.UPDATE_STATE`, string extra `json` (`state` also accepted).

```json
{
  "table":   {"left": 100, "top": 300, "right": 1000, "bottom": 750},
  "radius":  14,
  "cueBall": {"x": 300, "y": 520},
  "angleRad": 0.0,
  "balls":   [{"x": 600, "y": 530}, {"x": 800, "y": 640}]
}
```

- Coordinates are screen pixels. `table` is the playing surface (inner cushion edges); ball centres are kept `radius` inside it.
- `angleRad`: 0 = right, PI/2 = down. `balls` are object balls only (not the cue ball).
- `{"clear": true}` removes the drawing.

Test from a computer (adb):

```
adb shell am broadcast -a com.example.poolaimoverlay.UPDATE_STATE -p com.example.poolaimoverlay \
  --es json '{"table":{"left":100,"top":300,"right":1000,"bottom":750},"radius":14,"cueBall":{"x":300,"y":520},"angleRad":0.05,"balls":[{"x":600,"y":530}]}'
```

## Line colours

White = cue ball aim line, yellow circle = Ghost Ball, orange = object ball path with rebounds,
cyan dashed = cue ball deflection (90-degree rule, no spin) with rebounds.

## Verification checklist

1. Push to GitHub (branch `main`/`master`) and open the **Actions** tab: **Build APK** should be green.
2. Open the run, scroll to **Artifacts**, download `app-debug` and unzip it to get `app-debug.apk`
   (local build: `./gradlew assembleDebug` -> `app/build/outputs/apk/debug/app-debug.apk`).
3. Install: `adb install -r app-debug.apk` (or copy to the phone and open it, allowing unknown sources).
4. Open the app, tap **Grant overlay permission**, enable "Allow display over other apps", go back.
5. Tap **Start overlay** (allow notifications if asked); a persistent notification appears.
6. Tap **Send Demo Shot**: a table outline, balls, white aim line, yellow Ghost Ball, orange and cyan-dashed lines appear. Each tap cycles the cut angle (the last one is a miss with cushion bounces).
7. Switch to another app: the lines stay on top and touches pass through to the app underneath.
8. Optional: `./gradlew testDebugUnitTest` runs the physics unit tests.
