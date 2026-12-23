# :baselineprofile

Macrobenchmark module for `app/phone` (#249): records the baseline profile and measures startup
and scrolling. It is a `com.android.test` module with the `androidx.baselineprofile` plugin and
targets the `libre` flavour. `app/tv` has its own module with a D-pad journey:
`baselineprofile-tv/README.md` (#286).

Generation never runs as part of a normal build (`automaticGenerationDuringBuild = false`).

## The journey

`Journey.kt` starts the app and drives it by structure (the scrollable list, its clickable cards),
because text is translated and changes with the server. It reads two test tags, both exposed as
resource ids: the show screen's seasons row, `ce_show_seasons` (`ShowScreen.kt`, #1159), and the
movie screen, `ce_movie_screen` (`MovieScreen.kt`, #1164). Only the narrow layouts have them, so
record on a phone in portrait, not on a tablet.

- **Logged in:** Home rows, scroll down and up, then open the first card of each Home row (the
  hero, then each row's leftmost card) until it has seen a movie and a show. When the rows on
  screen are done it scrolls down once and goes on with the rows below the last one it opened. On
  the first movie it waits for the movie to load, then scrolls the page once. On the first show (its screen has the seasons row) it opens the
  first season. It goes back to Home after each card, and stops if a Back ever leaves the app.
  Every other screen opened on the way is profiled too. With no movie or no show among the first
  8 cards, the run still ends on Home. The user the app is signed in as needs a movie library and
  a show library, so that Home has a "Latest" row of each.
- **Not logged in:** only the welcome / setup screens are profiled (app start plus a scroll).

A Gradle managed device starts with an empty app, so it only records the second case. **For a
full profile the device must already be logged in:** use your phone.

## Generate the profile

```
# Phone, already logged in to a server (USB or wireless adb, rooting not needed on Android 13+):
./gradlew :app:phone:generateLibreReleaseBaselineProfile -Pbaselineprofile.useConnectedDevices=true

# Managed device (pixel6Api34, AOSP image; downloads the system image, setup screens only):
./gradlew :app:phone:generateLibreReleaseBaselineProfile
```

With more than one device attached (an emulator next to the phone), set `ANDROID_SERIAL=<phone
serial>` first: connected tasks otherwise run on every device. The release app the journey needs
logged in is `nl.midasvo.findroid.ce` signed with your local debug key, so it can't be installed
over a GitHub or Play install of the same package. Add
`-Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true` to keep that install (and its
login) when the run ends.

On Windows, from a deep checkout such as a `.claude/worktrees/…` folder, the pull of the
recorded profile fails on the 260-character path limit: see "Windows: path too long" in
`baselineprofile-tv/README.md`.

The profile is written to `app/phone/src/libreRelease/generated/baselineProfiles/`; commit it.
`profileinstaller` then installs it on first run (the phone manifest keeps its initializer).

## Benchmark

`StartupBenchmark` runs the journey cold, 10 iterations, with `CompilationMode.None()` and with
the baseline profile (`Partial`, which needs a committed profile). On a logged-in phone:

```
./gradlew :baselineprofile:connectedLibreBenchmarkReleaseAndroidTest
```

Results are in `baselineprofile/build/outputs/connected_android_test_additional_output/`.
See `docs/performance.md` for what to record.
