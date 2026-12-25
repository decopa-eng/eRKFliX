# Manual ZIP/SRT — current acceptance checkpoint

Revision 53, 2026-12-25. This is a scope-specific current status, not a release or overall project completion percentage. Historical evidence remains in hosted-runner-results.md and archive-subtitle-integration-gates.md.

## Candidate identities

- Accepted reference debug APK: source 2c8d66c5d79035501aed015f0c848be55963d837, preview [51714952825](https://github.com/decopa-eng/eRKVision/actions/runs/51714952825), seven emulator UI suites accepted. Not the ZIP candidate; not physical acceptance.
- Experimental ZIP source: [e80df03e](https://github.com/decopa-eng/eRKVision/commit/e80df03e76079a82d63bd161cb128fe3336bd99b), development/manual-zip-srt-integration. Release feature remains disabled; no provider network or RAR enabled.
- Trusted preview [51741701656](https://github.com/decopa-eng/eRKVision/actions/runs/51741701656), main 28c18686, job 159953870022. At checkpoint, both branded debug APK assembly steps succeeded, overall run in_progress; general player/profile/audio regression in progress at job inspection. No artifact publication or actual ZIP app UI acceptance claimed.
- Previous preview 51737907762 failed architecture; runtime skipped. Never substitute that artifact or reinterpret failed history.

## Accepted evidence

| Gate | Result | Exact evidence and scope |
|---|---|---|
| Source compilation and architecture | PASS | [51740140830](https://github.com/decopa-eng/eRKVision/actions/runs/51740140830), e80df03e, JDK-only archive island, complete architecture, phone/TV LibreDebug Kotlin |
| Actual library component and plain subtitle regression | PASS, 8 new tests | Same run, Gradle focused tests |
| Actual API35 application context | PASS 6/6 | Same run, actual ContentResolver and private output; stale/dismissed selection and cleanup |
| Actual API28 application context | PASS 2/2 | [51739038562](https://github.com/decopa-eng/eRKVision/actions/runs/51739038562), test-only 6a90d552 child of 31dbc616, unchanged archive production code; same-UID private provider, missing-source retry |
| Post-write return handoff | PASS 2/2 | [51741087041](https://github.com/decopa-eng/eRKVision/actions/runs/51741087041), fbdf92b1 test-only child of e80df03e, actual API35 canceled caller/stale generation after verified private file, removal/no delivery/retry |
| Native Media3 cue delivery | PASS 1/1 | [51741959282](https://github.com/decopa-eng/eRKVision/actions/runs/51741959282), job 159954700814, test-only 1f7af8bf descendant of e80df03e. Actual six-second AVC/AAC playback ends; selected native text track, second archive entry delivers two exact Turkish cue strings in order, no unexpected distinct cue text. Not full app UI or pixel rendering. First 51741820228 failed missing FFmpeg before assembly; corrected replay passed. |
| Trusted runtime helper tests | PASS 9/9 | [51742497225](https://github.com/decopa-eng/eRKVision/actions/runs/51742497225), job 159956450019, db9a9987; six phone and three TV helper tests including exact English/Turkish labels. Not actual app UI. |

## Remaining gates and exact next action

1. Inspect existing 51741701656 to completion. Require full general regression, actual reusable engine instrumentation, screen smoke, package identity and hashes, artifact upload. Do not start another build while this one is active. If a step fails, inspect that step's evidence and correct the narrow cause.
2. On successful preview, inspect the event-chained Manual ZIP SRT actual phone and TV playback acceptance. If absent, use one exact-run fallback. Runtime must verify source qualification manifest, hashes and byte-identical trusted preview workflow; use current trusted harness. Phone: selected entry, skip, unsafe archive fallback, pending HOME cancellation, actual private roots and native selected track. TV: actual system picker and D-pad only; initial focus is not selection. Missing picker is a blocker, not a pass.
3. Review synthetic playback/track screenshots and actual runtime gates. No automated cue pixel or subtitle appearance acceptance inferred from native cue callbacks. Any app source change requires affected regressions and exact new candidate.
4. Before release enablement: external SAF grants/revocation, blocked provider reads and verified worker isolation/deadlines, session recreation/background/failed-release recovery, actual hardware and AVR/display behavior. App-context tests are not substitutes for these gates.
5. RAR production admission and provider permission remain independent: genuine compressed SRT corpus, resource and cancellation evidence, legally permitted provider access. No automatic download or unverified permission. Deferred phone remote and independent catalog remain out of current scope.

No new research matrix, application change, or duplicate APK build was initiated in revision 53. This file replaces the need to reconstruct current acceptance state from successive historical notes. Update after material evidence or source changes; keep histories intact.
