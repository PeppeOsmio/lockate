# CLAUDE.md (mobile_app)

Build/test rules specific to this module. See the repo-root `CLAUDE.md` for the security invariants, the coding standards and which `docs/` page to read for each area.

## Commands

```bash
# Format, check formatting, lint and test the app and map_style/, which needs uv (CI runs `make ci`: the
# same without formatting)
make all

# Debug build
./gradlew assembleProdDebug

# Run unit tests
./gradlew test

# Run a single test class
./gradlew testProdDebugUnitTest --tests "com.peppeosmio.lockate.ExampleUnitTest"

# Install on connected device (installStagingDebug is the staging flavor, installed beside it)
./gradlew installProdDebug

# Signed release APKs (one per ABI + universal); needs LOCKATE_KEYSTORE_PATH,
# LOCKATE_KEYSTORE_PASSWORD, LOCKATE_KEY_ALIAS and LOCKATE_KEY_PASSWORD in the environment
./gradlew assembleProdRelease -PversionName=1.2.3 -PversionCode=42
```

Releases are published by the `release` job of `.github/workflows/release-mobile.yml` when a `mobile-v*` tag is pushed (e.g. `mobile-v1.4.3`).

`map_style/` holds the Python script that makes the light and dark map styles. Never edit its results by hand: change it and run `make map-style`.

Always run these from `mobile_app/` (the Gradle wrapper lives here).

Two flavors, `prod` (`com.peppeosmio.lockate`) and `staging` (`.staging`, named "Lockate Staging"), install side by side with separate data, Keystore keys and FCM tokens. Releases build `prod` only. Without the `lockate.firebase.*` properties (`lockate.firebase.staging.*` for staging) the app has no FCM token and gets no pushes; see `docs/architecture/environments.md`.

Emulators don't report real activity changes, so debug builds take them from adb and handle them as Activity Recognition's (`STILL`, `ON_FOOT`, `ON_BICYCLE`, `IN_VEHICLE`; add `--es transition EXIT` to end one, as a real change does before the next starts):

```bash
adb shell am broadcast -a com.peppeosmio.lockate.DEBUG_ACTIVITY --es activity IN_VEHICLE -p com.peppeosmio.lockate.staging
```

They can't show the CPU sleeping either, so wake-lock bugs need a real phone. The send loop writes `send-loop.log` in the app's external files directory (`Android/data/<package>/files/`): activity transitions, the mode of each send loop, and when the GPS goes on (with its interval) and off.

Every post that got through is a line of that log too: `post locations <group id> 200 fix=<the fix's time> activity=… fresh=… placeEvents=… accuracy=12 speed=3.0 speedAcc=2.8`, so it shows when each group got our position, how long after the fix, how accurate it was (in metres), and how fast the fix said we went and how far off that speed may be (`-` when the fix has none). A fix too poor to count is not posted and has its own line, `gps fix dropped accuracy=80 …`, one for each group. The log keeps 2 MB, then one older file.
