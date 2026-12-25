# Local Turkish voice search — revision 102

Date: 2026-12-25. F-033 remains high priority, active scope. Existing integrated preview dcc5af3d remains unchanged and accepted within its bounded recorded scenarios. New development candidate `e7dfe8460313826e1aa214f1104e2e4e62a716ca` (two commits ahead, exactly three changed files). No new product packaging, no live recognition result.

## Findings and implemented correction

Existing code used phone-only API31+ on-device SpeechRecognizer, explicit permission then second user action, tr-TR, max three results, 20-second timeout, no partial transcript, no transcript persistence. TV has no new microphone permission. Found gaps: STARTED allowed result publication while paused, stop only at ON_STOP, permission not checked again at result, service availability remembered until context recreation, no explicit unavailable feedback, result list normalization unbounded before validation.

[94989f53](https://github.com/decopa-eng/eRKVision/commit/94989f536fdaaaab7d717aa8ff3247edddee5b6f) requires RESUMED, cancels before callbacks on ON_PAUSE/STOP/DESTROY/disposal, disables capture when screen unavailable, uses per-profile/context/lifecycle session identity invalidated before cancel/destroy, checks actual current profile and permission before publishing, limits to first three alternatives and 720 raw UTF-16 code units per alternative, strips control/format characters, normalizes NFC, preserves Turkish characters and 180-unit final bound. Refreshes on-device availability on resume and explicit start, displays Turkish text fallback if unavailable. No automatic recording after permission approval, no network/default recognition fallback, no new permissions, no audio or transcript persisted by app. [e7dfe846](https://github.com/decopa-eng/eRKVision/commit/e7dfe8460313826e1aa214f1104e2e4e62a716ca) also fails closed if permission-state query throws before capture. Permission changes during a running session are checked before publication, not claimed to be continuously monitored. Android OS/provider behavior is outside app's proof.

Reference: Android public SpeechRecognizer API (API31 on-device factory, main thread, destroy requirement) https://developer.android.com/reference/android/speech/SpeechRecognizer and RecognitionListener main-thread callbacks https://developer.android.com/reference/android/speech/RecognitionListener.

## Qualification

Exact [51784136909](https://github.com/decopa-eng/eRKVision/actions/runs/51784136909) in_progress: exact source delta and phone/TV permission declarations, five named voice JVM cases (one existing, four new), one existing viewing-list test, both Kotlin app compile tasks. Tests cover bounded alternatives/NFC/Turkish letters, stale/canceled/superseded token, concurrent rejection/profile independence, and all eight publication-condition combinations. Pure session and query tests are not actual Android microphone or lifecycle callback integration tests. No pass inferred until successful execution. Actual device with installed Turkish on-device model, explicit denial/grant/retry, cancellation/background/profile switch and real spoken query remain acceptance work. No live TMDB admission, no changes to TV picker or physical gates.

## Revision 103 — variant-specific test correction

Exact [51784136909](https://github.com/decopa-eng/eRKVision/actions/runs/51784136909), job 160090217568, passed source scope and permission declaration checks, failed before executing tests because the aggregate :core:testDebugUnitTest task does not accept --tests. App compile skipped; no code/test outcome inferred. Prior integrated build 51778275738 confirms actual core variant :core:testLibreDebugUnitTest. [bc528e16](https://github.com/decopa-eng/eRKVision/commit/bc528e16e2f2dcc362b1f30fb5cf9af1f1c58f7d) changes only CI task and corresponding XML/artifact path. Exact same source e7dfe846 replay [51784757530](https://github.com/decopa-eng/eRKVision/actions/runs/51784757530), in_progress at inspection, active Execute exact voice session and normalization regression. Six mandatory named tests and both app compile gates unchanged. Actual Turkish recognition, microphone privacy lifecycle and provider behavior still require runtime evidence. No new product APK.

## Revision 104 — exact six JVM cases passed

Corrected [51784757530](https://github.com/decopa-eng/eRKVision/actions/runs/51784757530), job 160092215199, passed exact five voice tests and existing viewing-list regression, including four newly distinct voice cases. Both app compile gate success. Actual provider/microphone and physical Turkish recognition remain open. No new package.

## Revision 106 — combined packaging gate

The exact 5/5 voice cases, 1/1 viewing-list regression and both app compile tasks remain accepted from 51784757530. Combined source 49d3c38e includes the voice changes unchanged, with ten changed paths beyond prior packaged dcc5af3d. Integrated preview 51787450718 active and requires the five voice cases again on combined source, alongside recommendation, Home and existing regression gates. No new product APK or physical microphone/Turkish provider acceptance yet.
