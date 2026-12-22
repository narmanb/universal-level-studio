# Android debug build and device checks

## Build

Use JDK 17, ANDROID_HOME pointing to an SDK with platform 36, build tools
35.0.0 and platform tools. The repo wrapper is Gradle 8.13. The Studio
target uses Android Gradle Plugin 8.13.2 and requires Android 8.0 or newer.
A new build environment needs connectivity to resolve build dependencies.
The standalone APK requests no network or storage permissions.

```sh
./gradlew -p studio clean testDebugUnitTest lintDebug assembleDebug
apksigner verify --verbose studio/build/outputs/apk/debug/studio-debug.apk
adb install -r studio/build/outputs/apk/debug/studio-debug.apk
```

The debug package is dev.narmanb.universallevelstudio. GitHub Actions runs
[Studio debug APK](../.github/workflows/studio-debug.yml) on branch pushes.
Choose the successful run and download Universal-Level-Studio-debug-RUN
under Artifacts. Extract studio-debug.apk. Artifacts expire in 14 days.
Manual dispatch is declared, but GitHub normally requires the workflow
to be present on the default branch before offering its Run workflow button.

**Back up levels before changing builds.** A different machine or GitHub
runner may use a different debug signing key. Android will refuse an in-place
update with a different signature. Uninstalling clears private data. Export
each level ZIP and keep the original pack before uninstalling.

## Optional local classic integration

For the inherited NotTiled editor in the same installation run
`./gradlew -PstudioWithClassic :android:assembleStandaloneDebug` from the
repository root. Output is under the sibling
`<checkout-name>_build/android/outputs/apk/standalone/debug/` directory.
Open File → Open classic NotTiled for native TMX and JSON workflows. That
variant has its own ID and includes upstream permissions, dependencies and
assets. Review third-party terms before redistribution. The ordinary
Studio build and CI exclude these legacy assets. The original Gradle targets
and their upstream instructions still work independently of this option.

## Automated coverage and limits

Studio's JUnit and Robolectric API 35 tests exercise the ZIP and schema
guards, staged update/cancel, isolation, autosave and activity recreation,
Direct and Classic strokes, pinch cancellation, shape preview, layer edits,
reference constraints, sprite movement and properties, shoreline variants,
raw placement, undo, JSON reimport and parsing exported TMX. The tests
capture 360 × 780 and 800 × 360 layouts under studio/build/screens.
Regenerate the example export using
`WRITE_SAMPLE=1 ./gradlew -p studio testDebugUnitTest --rerun-tasks --tests studio.RuntimeTest.roundTrip`.
The additional enemy gets a fresh UUID.

On the development host, a 256 × 256 fill, 400 sprites on four layers and
a JSON round trip took 250–436 ms across two clean test runs. This is a host timing
for the model. No device frame rate has been measured. Android lint reports
warnings including accessibility, hardcoded labels, RTL and dependency
updates. Verify the following on a phone before trusting production data.

## Galaxy S25 Plus checklist

1. Install alongside NotTiled. Start offline, open the sample and turn
   the phone. Check the status bar, camera cutout, keyboard and gesture area.
   Toggle immersive mode twice. Open both panels in landscape and try
   drawing on the exposed canvas. Collapse each panel and the lower strip.
2. Choose Water and paint into grass. Undo the entire bank, redo, disable
   Auto and compare a raw stamp. Test brush size, rectangle, line, ellipse,
   fill, pick and erase. Switch to Classic and compare a quick drag to a
   held drag. Start pinching mid-stroke and check for phantom paint.
3. Place a slime, open the layers panel, inspect its health and drag it
   with Select. Toggle snap, grid and markers. Lock the layer and check
   that painting is blocked. Reorder and hide layers. Try Clean preview.
4. Duplicate the level. Set notes and an exit target. Wait for Saved,
   background and force-stop the app, then reopen. Check both levels.
5. Use Android's document picker to export a ZIP with TMX. Import it
   again, verify the copy ID and inspect it with the game readers. Import
   an unrelated pack and check isolation. Try a broken ZIP.
6. With a backup, test a classic sample TMX in the optional integrated
   build. Save As a copy and compare native layers, properties and visual
   tiles after reopening. This path has been compiled but still needs
   device verification.
