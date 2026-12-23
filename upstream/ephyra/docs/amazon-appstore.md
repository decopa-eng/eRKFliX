# Amazon Appstore

The plan for publishing Ephyra on the Amazon Appstore covers Fire device targeting, signing
and release checks. The [Google Play procedure](play-store.md) covers that store.

Last checked against v2.10.0 on 2026-12-03. Check submission, approval and listing status in
the Developer Console.

## Where it reaches

Amazon ended Appstore support for Android mobile devices on August 20, 2025;
[Fire TV and Fire tablets remain supported](https://developer.amazon.com/apps-and-games/blogs/2025/02/upcoming-changes-to-amazon-appstore-for-android-devices-and-coins-program):

- **Fire TV** on Fire OS: the TV app (`app/tv`). Fire OS 7 is Android 9 (API 28), Fire OS 8 is
  Android 10/11 (API 29/30). Newer Fire OS versions also exist; check the
  [device specifications](https://developer.amazon.com/docs/fire-tv/fire-os-overview) and the
  console's compatibility filters for each model.
- **Fire tablets** meeting the phone app's API 29 minimum: the phone app (`app/phone`).

The Fire TV Stick 4K Select (2025) and Fire TV Stick HD (2026) run Vega OS, which is Linux-based and
doesn't run APKs. Reaching those needs a separate Vega app and is out of scope.

## Decision 1: minSdk

The original shared minSdk of 29 excluded Fire OS 7 (API 28). Fire OS 6 (API 25)
remains below both apps' minimum; do not infer compatibility from a product name alone.

The original options were:

- **Keep 29:** no code change, excludes Fire OS 7.
- **Lower to 28 for TV:** reaches Fire OS 7. Needs a check of what in Media3, libmpv and our own
  code requires API 29, and a lint pass with `NewApi` at 28.

**Decided (2026-11-14): 28 for TV** (#675). The TV app and the library modules have minSdk 28; the
phone app stays on 29, excluding tablets below API 29. This also applies to the GitHub, F-Droid
and Play TV builds. Lint's `NewApi` check is clean at 28, and on an Android TV 9 emulator both
ExoPlayer and mpv play. The first Appstore submission needs a release that includes #675.

## Decision 2: signing

By default Amazon re-signs the APK with a key it generates per developer account. The Appstore
build then can't update over an install from GitHub, F-Droid or Play, and the other way round. This
is the same trap that Play App Signing avoids by uploading our existing key.

**Decided (2026-11-06):** Amazon signs with its own key, and the Appstore build is a separate install
line. People on Fire devices install from the Appstore rather than GitHub or F-Droid, so few will
switch between the two. Anyone who does has to uninstall first and loses their downloads and
settings.

[Amazon documents re-signing](https://developer.amazon.com/docs/app-submission/understanding-submission#amazon-app-signatures);
check *Release Tracks → View → Appstore Certificate Hashes* for the actual certificate.

## Building and uploading

The repository has no Amazon upload workflow. The planned first releases use manual uploads in the
Amazon Developer Console of the APKs that `release.yml` already builds:

| Device | APK | versionCode |
|---|---|---|
| Fire TV | `ephyra-v<version>-libre-tv-armeabi-v7a.apk` | `TV_CODE` |
| Fire tablets | `ephyra-v<version>-libre-armeabi-v7a.apk` | `CODE` |

Amazon allows several APKs per app and targets each to devices in the console, but every APK needs
a different versionCode. Our ABI splits all share one code (`CODE` for phone, `TV_CODE` for TV), so
these two APKs cover only compatible 32-bit-capable devices. Amazon documents
[64-bit-only devices](https://developer.amazon.com/docs/app-submission/target-app#devices-supporting-only-64-bit-apps);
`armeabi-v7a` does not cover every Fire device. Before promising wider coverage, decide on and
validate a packaging strategy (for example a binary containing both ARM ABIs, or separate APKs
with unique version codes and disjoint device targeting). Do not upload existing ABI splits
together: they share a code.

[Amazon requires unique version codes for multiple APKs](https://developer.amazon.com/docs/app-submission/device-filtering-and-compatibility#requirements-for-multiple-apks)
and manual device assignment; inspect the supported-device list before choosing the submission
scope.

The App Submission API can automate this later, the way `fastlane android deploy` does for Play.

## Store listing

`docs/amazon-appstore-submission.md` has draft listing text, images and console fields to complete.
The Amazon images come from `make-ephyra.sh`. The screenshots come from the
Jellyfin demo server, same as for Play (`docs/play-store.md`), to avoid IP rejections.

## App content forms

Review the Amazon forms for the selected release; Play answers are background, not a completed
Amazon declaration:

| Form | Answer |
|---|---|
| Privacy policy | https://midasvo.nl/ephyra/privacy.html |
| Reviewer login | The Jellyfin demo server (`demo.jellyfin.org/stable`), user `demo`, empty password |
| Ads | No ads |
| Content rating | Complete Amazon's questionnaire for the app and accessible content |
| Data collection | Review `site/privacy.html`: credentials and playback data go to the chosen Jellyfin server; optional ratings send media IDs and the user's API key to MDBList. Also review Amazon's binary wrapper before completing the store declaration |

Follow Amazon's [submission requirements](https://developer.amazon.com/docs/app-submission/submitting-apps-to-amazon-appstore),
including testing on a physical device; this is a separate process from Play's closed test.

## Before submitting

- **Test on a Fire TV.** Amazon's review uses real devices and the remote. We've only tested on the
  Xiaomi box in the original plan; record current Fire-device test results for the selected APK.
  Test D-pad focus and playback (ExoPlayer and mpv) on Fire TV, and downloads on Fire tablets.
  TV has no downloads (`docs/features.yaml` on current main).
- **Watch Next.** Fire TV doesn't show the Android TV Watch Next row that `androidx.tvprovider`
  writes to. It won't break anything, but don't advertise it in the Fire TV listing.
- **No Google Play Services.** Use `libre` only; the phone `proprietary` flavour contains
  Google Cast. Validate the selected release APK, including its transitive dependencies, on Fire OS.
