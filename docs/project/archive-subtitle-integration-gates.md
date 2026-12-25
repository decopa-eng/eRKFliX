# Archive subtitle integration gates — 2026-12-25

Status: source feasibility and bounded research evidence, not production admission. Exact application candidate: [2c8d66c5](https://github.com/decopa-eng/eRKVision/commit/2c8d66c5d79035501aed015f0c848be55963d837), preview 51714952825. Do not modify it while its remaining acceptance jobs run. Keep application acceptance and archive research independent.

## Source boundary audit

All paths below refer to the exact candidate, not a moving upstream branch. Base: upstream/ephyra/.

| Location | Verified behavior | Integration decision |
|---|---|---|
| core/src/main/java/dev/jdtech/jellyfin/core/presentation/household/HouseholdStartGate.kt:52,70–108,115–129,155,182 | OpenDocument for video and optional subtitle; content URI, explicit legacy choice; injected suspend import callback | Introduce an explicit archive-selection result before player creation. Keep the existing plain subtitle route intact. Do not silently choose first entry. |
| core/src/main/java/dev/jdtech/jellyfin/core/presentation/household/LocalDocumentPlayback.kt:279–305,330–331,386–399 | Imports sidecar before setMediaItem/prepare, catches ordinary import failure, propagates cancellation, unique session cache root, cleanup, existing timing/translation controls | Initial manual ZIP attachment can use existing ExternalSubtitle at pre-prepare boundary, avoiding reprepare of active video/audio. Do not put blocking archive decode directly in playback LaunchedEffect. |
| player/local/src/main/java/dev/jdtech/jellyfin/player/local/DeviceSubtitleFiles.kt:43–54,57–78 | Separate content resolver importer on IO dispatcher for device/player sidecar; display-name query and cache cleanup | Do not widen this generic importer to arbitrary archives or change its existing formats. Reuse a dedicated archive service later only with explicit selection. Do not log URI/filename/provider exception payloads in new path. |
| player/local/src/main/java/dev/jdtech/jellyfin/player/local/domain/DeviceSubtitles.kt:17,89–143,145–169,174–188 | 5MiB plain input limit, whole-file byte buffer, content detection and cue parser, 64-bit truncated content hash, temp/rename, recursive cache cleanup | This is not an archive staging owner or strict archive validator. Do not use shortHash as archive integrity or identity; do not share its broad deleteAll root with live stage leases. Keep plain subtitle acceptance separate. |

## Ordered bounded implementation/admission

1. **Manual ZIP/SRT only**: research evidence available (442 tests each API; exact owner composition and process recovery). Next implementation candidate must use dedicated private session staging and bounded reader; user-selected exact index/name from immutable inventory, explicit encoding selection, validate before publishing. Use full SHA256 content identity; never use archive paths for output names. Do not add provider network or RAR in this increment. Scope local playback before prepare; no active-player reprepare/automatic timing changes. Physical TV picker capability remains unknown; offer ordinary file path only when supported.
2. **Actual app-context worker**: verify Android internal cache ownership and ContentResolver open/read/close with synthetic document provider and cancellation; design bounded descriptor transfer to non-exported isolated service for untrusted decoding; no network or profile secrets in worker. Parent watchdog and verified worker stop, preserve source on failure. Shell app_process lock tests are not this gate. No blocking-read deadline or worker kill claim yet.
3. **Publication and session validity**: capture profile/media/selection generation; immediately before attach require same accessible profile and session, discard late result; transactionally write normalized validated SRT to unique private sidecar, keep original bytes distinct during lease; cleanup after playback release; no overwrite of existing/original tracks; explicit cancel or continue without sidecar. Test URI revoked, selection switched, profile locked, canceled, disk full, failed validation, process recreation, and stale result after release.
4. **RAR admission separately**: exact Junrar 8.1.2 and license/advisory review; strict preflight and ordered inventory/selected extraction research verified with STORE SRT and independent compressed binary payloads. Still need legitimately sourced true compressed SRT fixtures matching strict metadata subset, cancellation of blocked decoder, app-context memory/CPU measurement, ABI/API and isolation gates. No automatic enablement based on research counts.
5. **Provider admission separately**: TurkceAltyazi.org permission/API/terms and rights unresolved. Network off; no scraping or circumventing challenges. Manual local import not dependent on external provider. No independent online catalog or phone-as-TV-remote work (deferred).

## Acceptance scope

Exact app build, unit/instrumented tests, actual phone and TV UI with synthetic local archives, source/selection mismatch rejection, no secret logging, bounded process/resources, cleanup and playback/track selection/AVR route regression. Physical hardware validation remains separate. Current research tools are standalone, not a production source set: do not copy their synthetic main methods or generic callbacks into the app. No claim of universal correctness. Prior passed matrices need not repeat unless affected code or exact candidate changes.

## Current evidence and next action

- 51719448099: 24/24 each API28/35 multi-entry strict RAR selection.
- 51718982439: 22/22 each API28/35 owned ZIP/RAR.
- 51720551402: actual independent Android process contention, holder termination, orphan recovery and owner-root/namespace cleanup, both API28/35 successful; API28 external harness residual oat, API35 none.
- 51720219121: current candidate translation accepted.
- 51720219133: current candidate alignment accepted, actual proposal 1500ms and reversible preview.
- 51717931491 pairing and 51719128163 Jellyfin TV current candidate accepted.
- Remaining exact candidate UI runs 51720219153 TV profile, 51720219150 phone profile/playback, 51720219108 Jellyfin phone active at checkpoint.
- Next: inspect remaining candidate acceptance, then implement manual ZIP/SRT increment against these source boundaries with app-context evidence. Do not indefinitely expand already accepted synthetic RAR matrices. Keep compressed SRT and actual worker admission explicit; not claimed complete.


## Revision 37 — implementation checkpoint

New isolated branch [development/manual-zip-srt-integration](https://github.com/decopa-eng/eRKVision/tree/development/manual-zip-srt-integration), [32cd1049](https://github.com/decopa-eng/eRKVision/commit/32cd1049b34f46d80a3ca6a7510a848e696b8bb6), parent exact 2c8d66c5. Added seven Java classes under player/local/src/main/java/dev/jdtech/jellyfin/player/local/archive, adapting project-owned research at c23c1809 (ZIP32, DEFLATE, strict SRT, selected SRT, private stage, owner; no embedded research main methods or test helpers). Public facade only exposes session-bound immutable choices and verified selected text/cue count/archive SHA256; internal path not exposed. Existing player and plain importer unchanged; no extra library. Five JUnit tests, focused Gradle actual module and plain importer regression [51721514983](https://github.com/decopa-eng/eRKVision/actions/runs/51721514983), standalone Java8 compile passed, Gradle pending. Root must already be dedicated trusted 0700; blocking ContentResolver/isolated worker and publication/session binding are not implemented. Full application integration and new APK remain gated. Exact current APK Jellyfin phone [51720219108](https://github.com/decopa-eng/eRKVision/actions/runs/51720219108) now passed, total 5/7 at checkpoint; remaining local phone/TV profiles active. Do not modify old branch or infer new APK acceptance.


## Revision 38 — Android content URI bridge checkpoint

On separate branch development/manual-zip-srt-integration, [813f9151](https://github.com/decopa-eng/eRKVision/commit/813f91515ac19927fa07a74ddb5674d84d25737c) adds internal AndroidZipSubtitleImport: caller authorized content URI only, dedicated private app cache root, IO coroutine, synchronous bounded session with explicit suspend choice callback, null dismissal, cooperative cancellation and cleanup. Three actual API35 instrumented scenarios on synthetic MediaStore Downloads URI, not SAF grant or actual picker. [51722040768](https://github.com/decopa-eng/eRKVision/actions/runs/51722040768) pending. Prior [51721514983](https://github.com/decopa-eng/eRKVision/actions/runs/51721514983) Java8 compilation passed but Gradle pending. No application wiring, publication or player changes. Android API28 app-context and blocked-provider I/O/isolated worker still open. Existing 2c8d66c5 APK TV profiles [51720219153](https://github.com/decopa-eng/eRKVision/actions/runs/51720219153) accepted, 6/7 exact UI suites at inspection, remaining phone local active. Preserve exact historical evidence.


## Revision 39 — component accepted, private sidecar preparation pending

[51721514983](https://github.com/decopa-eng/eRKVision/actions/runs/51721514983) SUCCESS 5/5 new tests plus focused existing plain subtitle regression in actual Gradle player module. Content URI bridge 51722040768 still running. [0939f6e1](https://github.com/decopa-eng/eRKVision/commit/0939f6e1804bbc3c7f218081eb3ea1d8174dcec6) adds separate VerifiedSrtSidecar writer and stale-session rollback tests; exact 4MiB normalized UTF8 cap, 0600 unique opaque output in existing dedicated 0700 root, sync and guard before/after write, cleanup on failure, original preserved. No integration into factory/player, no cancellation-safe result handoff or actual attach yet. Added suspended selection cancellation/retry instrumentation. [51722529687](https://github.com/decopa-eng/eRKVision/actions/runs/51722529687) queued, exact 8 unit + 4 instrumentation tests required. Preserve accepted APK and earlier evidence. Final phone acceptance still active. Actual worker/SAF permission gates unchanged.


## Revision 40 — accepted reference and factory boundary

All seven exact 2c8d66c5 debug UI suites succeeded (see hosted-runner-results); phone local 51720219150 final SUCCESS. Manual ZIP branch 813f9151 run 51722040768 SUCCESS 5+3, 0939f6e1 run 51722529687 SUCCESS 8+4 (actual API35). Successor 70199478 introduces explicit factory prepareZipSubtitle and converts validated text to existing ExternalSubtitle contract (application/x-subrip, file URI), guarded before/after selection and output, records own path before dispatcher handoff and cleans it on unsuccessful return in NonCancellable IO. Caller owns dedicated existing private playback root and thread-safe session guard, must recheck before attach and clean after release. No automatic first entry, no existing plain import or player logic change. New 8+6 qualification 51734764895 pending. Tests exercise output contract and stale/dismissed selection, not yet the precise dispatcher cancellation race, actual UI/player attach, SAF grant/revocation or worker deadline. Next after CI: explicit manual archive selection UI/pre-prepare connection on new branch, cancellation/late-result/profile guard and real playback acceptance. Preserve accepted APK as reference; no RAR/provider activation.


## Revision 41 — experimental UI wiring, pending verification

70199478 run 51734764895 focused Gradle component and plain regression step SUCCESS, six instrumentation tests not yet run at inspection. New [2d2eeb69](https://github.com/decopa-eng/eRKVision/commit/2d2eeb6901ba4772261b36168fcca61c543c0176) adds a debug-only explicit ZIP button and content picker route, exact selection dialog, core callback to phone/TV factory, pre-prepare validated SRT attachment, coroutine/session/profile/lifecycle guard and release-ordered ZIP session cleanup. Turkish/English strings; strict AUTO, no pre-prepare duration oracle, no automatic selection or RAR/provider. Existing plain importer unchanged. Exact [51735270617](https://github.com/decopa-eng/eRKVision/actions/runs/51735270617) active; both debug app Kotlin compile and existing 8+6 gates required. No accepted APK or UI runtime evidence for this branch yet. User-facing release remains disabled by debuggable flag. Actual device SAF/D-pad selection, track, cleanup, background/recreation, blocked read/isolated worker and API28 app-context gates remain open. Next verify CI then separate branded preview and targeted actual UI scenarios. Preserve 7/7 reference APK.


## Revision 42 — factory qualification and release/focus audit

70199478 [51734764895](https://github.com/decopa-eng/eRKVision/actions/runs/51734764895) SUCCESS 8 unit + 6 actual API35 instrumentation. Source correction [8b6bef81](https://github.com/decopa-eng/eRKVision/commit/8b6bef8108718c4fcfd4f169856106c09a2e6ac2) separates successful release from release exception; attached ZIP root retained on exception instead of deleting possibly live sidecar, captures wait condition on Main, close initiation invalidates only pending ZIP, explicit first-entry TV focus does not select entry. Actual release-exception behavior and D-pad focus need targeted evidence; retained root recovery not implemented. Exact UI compile run 51735270617 in progress and corrected 51735744203 queued at inspection. No new APK or runtime acceptance; await latest compile before separate branded preview. Reference 7/7 preserved.


Revision 43: 51735270617 passed 8 unit gates but failed ambiguous TV Gradle task before source compile. Corrected exact Libre debug task in 31dbc616; 51736182351 active. Added trusted synthetic phone ZIP runtime harness and separate three-helper selftest; runtime still gated on successful candidate build. No new APK or product source changes. Actual D-pad/TV picker, background, release failure, worker isolation and physical acceptance remain open.


Revision 44: phone harness helper 3/3 passed; exact corrected source qualification 51736182351 still running. Added TV D-pad-only targeted acceptance harness, mandatory DocumentsUI availability and owned focus, initial first-entry focus without publication, explicit second entry and native selected track/cleanup. Two synthetic helper cases pending. Runtime still requires exact successful new APK; no physical, TV picker availability, blocked I/O or actual rendering acceptance inferred.


Revision 45: exact source 31dbc616 qualification 51736182351 SUCCESS, phone/TV LibreDebug Kotlin and 8+6 gates. Harness helper 3+2 passed. Separate main trusted preview and actual phone/TV replay workflows added; same exact qualified source and manifest, no application source change, no previous APK replacement. Build pending, actual UI acceptance still open. If workflow_run event is absent, replay with exact successful run ID. No RAR/provider/release activation.


Revision 46: runtime harness audited; now requires empty playback session root rather than only no files, exact system picker ownership, visible selected native track with bounded phone scroll and TV D-pad traversal, and phone HOME cancellation of unresolved chooser with cleanup and unchanged persisted household state. Runtime tied to 51737907762 / main 7e924f12 and exact 31dbc616 qualification manifest; trusted harness revision is default-branch event SHA. Helper/runtime pending. Preview still assembling at inspection, no application source change or new APK accepted.


Revision 47: improved helper tests 4 phone + 2 TV passed in 51738490510. Separate test-only API28 branch 6a90d552 from exact 31dbc616 adds non-exported fixture provider and two actual app-context scenarios for content URI selection/private output and unavailable-source retry. 51739038562 pending; no new production code, no change to original APK source. This does not prove external URI grants/revocation or interruption of blocked reads. Branded preview 51737907762 still assembling at inspection; actual ZIP playback gates remain open.


Revision 48: exact preview assembled phone/TV APKs and reached general regressions; overall CI pending, API28 test APK still assembling. Strengthened actual runtime precondition to require one live stage and matching original ZIP SHA256 before choice/HOME, not merely absence of clean state; require valid persisted baseline. Save synthetic playback/selected-track PNGs for visual review, not automated cue-pixel proof. Five phone plus two TV helper checks after update pending. Existing candidate unchanged; no additional application build.