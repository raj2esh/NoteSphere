# NoteSphere — Spatial Notes & Mind Map

An offline-first Android app for thinking visually: notes on an infinite pan-and-zoom canvas, connected into a knowledge graph, with mind maps, search, templates and export. No account, no ads, no analytics, **no INTERNET permission**.

* Package `app.notesphere` · Kotlin · Jetpack Compose (custom `Canvas` rendering, no WebView) · minSdk 26 / targetSdk 36
* Storage: versioned JSON files with atomic writes (one per workspace) + DataStore preferences. No database, no backend.
* Look: dark **Spatial Galaxy** and light **Paper Universe** themes (chosen & combined from three HTML prototypes in `design/prototypes/`, see `design/DESIGN_COMPARISON.md`).

## Build
```
./gw.sh :app:assembleDebug            # builds on the build host (env.sh: JDK 21, Gradle 9.8, Android SDK); sync first: ./sync.sh
# APK: app/build/outputs/apk/debug/app-debug.apk
./gw.sh :app:testDebugUnitTest        # JVM unit tests
./dev.sh build && ./dev.sh install    # debug + androidTest APKs → phone
adb shell am instrument -w app.notesphere.debug.test/androidx.test.runner.AndroidJUnitRunner
./scripts/perf.sh 100 500 1000 2000   # on-device frame statistics (debug builds)
```
Release: `./gw.sh :app:assembleRelease` (R8 + resource shrinking, unsigned unless a git-ignored `keystore.properties` with `storeFile/storePassword/keyAlias/keyPassword` exists). No signing keys are part of this repo.

## Using it
* **Pan** one finger on empty canvas · **zoom** pinch (or − / + / fit buttons) · **minimap** top-right.
* **New note**: double-tap empty canvas, or the round ＋ button (choose a type).
* **Select / edit**: tap a note (tap again to edit). Drag to move, drag the corner square to resize.
* **Connect**: drag from the ＋ handle on a selected note to another note (or to empty space for a new connected note). Tap a line to set relationship, label and style.
* **Long-press** a note for the radial menu; the same actions are always in the bar above the controls.
* **⋮ menu**: selection mode, select all, paste, fit, mind-map tools, graph explorer, templates, export, settings, help.
* **Workspaces**: tap the name at the top-left (switch, create, template, import, archive, duplicate, rename, delete → trash).

## Documentation
`docs/ARCHITECTURE.md` · `docs/DATA_FORMAT.md` · `docs/TEST_REPORT.md` · `docs/FEATURES.md` (what is implemented / tested / device-verified / missing) · `docs/PERFORMANCE.md` · `design/DESIGN_COMPARISON.md`
