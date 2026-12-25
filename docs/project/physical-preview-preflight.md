# Physical preview preflight — exact integrated debug artifact

Date: 2026-12-25. Scope: read-only device eligibility and exact installed APK identity. No physical acceptance yet.

## Accepted preview and provenance

- Source: dcc5af3d2b069e1cd3938d39f0c17163d676b927.
- Original [GitHub artifact 17845479710](https://github.com/decopa-eng/eRKVision/actions/runs/51778275738/artifacts/17845479710), 574554239 bytes.
- SHA-256 reported by GitHub artifact metadata: 1479cc08847819e0a5d4db8e1e1a887e24d22f15c386cc28977430f6b2b67186.
- Expires 2026-12-28 11:46:55 UTC (14:46:55 Turkey).
- Debug package: com.decopa.erkvision.debug; actual app build files use EphyraVersion.kt NAME 2.11.1, CODE 2110100 (both debug targets), TV_CODE 2110101 (TV release only); phone minimum API29, TV minimum API28. Upstream Versions.APP_* values are not used for the app version.
- Eight per-ABI APKs; exact artifact audit 51780625875 succeeded. No production release signing.
- Actual phone 16 KiB 5/5 ZIP and closed TMDB inspection: 51780215039. Stock TV guard and closed TMDB inspection: 51780215020. These emulator results do not establish hardware acceptance.

## Read-only workflow

Keep the original downloaded ZIP, not a repacked archive. On a computer with Python 3 and Android platform-tools, use the existing authorized ADB device connection. No automatic device pairing, installation, USB/network setting change or permission grant is performed by this helper.

```powershell
python tools/physical-preflight.py --role phone --preview-zip "D:\Downloads\erkvision-tmdb-closed-gate-debug-preview.zip" --output phone-preflight.json
python tools/physical-preflight.py --role tv --preview-zip "D:\Downloads\erkvision-tmdb-closed-gate-debug-preview.zip" --output tv-preflight.json
```

The ZIP path is an example; use the actual original download. If multiple devices are connected, select the intended one with --serial; the identifier is not saved. Output must not already exist. Without --preview-zip, only legacy eligibility is checked and installed identity remains NOT_CHECKED. A wrong-length/digest archive is rejected before any device query. The original ZIP digest pins the complete manifest; no trust in an editable loose checksum list.

The helper checks SDK, ABI list, TV Leanback, installed package version, exact one-base-APK layout and installed SHA-256 against the selected phone/TV artifact and supported device ABI. It records the actual kernel page size when readable and the resolver classification (candidate system picker, known stub, no resolver or unknown). It does not record private APK install paths, device serial, IP, SSID, pairing code, account or user media. Unreadable hashes are not silently accepted. Model ABI eligibility remains the existing conservative native translation criterion, independent of package identity; it is not proof of actual hardware decoder support. Read-only eligibility is not playback, HDMI/AVR/HDR, NSD, subtitle quality or physical acceptance. No hardware has been contacted.

## Evidence status

- [51782165589](https://github.com/decopa-eng/eRKVision/actions/runs/51782165589): seven synthetic identity, eligibility and privacy tests PASS.
- [51782335066](https://github.com/decopa-eng/eRKVision/actions/runs/51782335066): original archive digest and eight-manifest-entry qualification, completed/success at inspection; no actual device assertion.
- [51781779206](https://github.com/decopa-eng/eRKVision/actions/runs/51781779206): API34 Android TV x86 and API36 Google TV x86_64 both returned the exact DocumentsStub; prior API36 Android TV x86_64 same. No product installed on the two alternative images; no compatible TV playback inferred. Do not retry unchanged stub environments. A genuinely compatible physical TV system picker or independently justified implementation decision is needed.
- Approved TMDB logo and live API consent remain closed. Physical playback, actual AVR bitstream/HDR, two-device synchronization and final product acceptance remain open. Preserve scope A02 deferrals.

## Revision 110 — explicit dual-preview identity, fail-closed eligibility

The preceding section documents the historical prior-only helper. [98a4c803](https://github.com/decopa-eng/eRKVision/commit/98a4c8036056f86e4d520c118eb01df2a7f0c153) supersedes its command syntax and eligibility semantics. Both independently qualified previews are supported; no implicit selection, upgrade authorization or artifact substitution.

| Selector | Source | Original artifact | SHA-256 | Bytes |
| --- | --- | --- | --- | ---: |
| prior | dcc5af3d2b069e1cd3938d39f0c17163d676b927 | [17845479710](https://github.com/decopa-eng/eRKVision/actions/runs/51778275738/artifacts/17845479710) | 1479cc08847819e0a5d4db8e1e1a887e24d22f15c386cc28977430f6b2b67186 | 574554239 |
| successor | 49d3c38e30b25dd83a9a74590f0f065f6a48bdb9 | [17849719604](https://github.com/decopa-eng/eRKVision/actions/runs/51787810999/artifacts/17849719604) | d8810c74cbe189636bef0bbb813000de00f6085d3d2d4ed59dfc6e8aa4676a2f | 574565234 |

Use the original ZIP matching the APK already installed; paths below are examples. Read-only, no installation or data change.

```powershell
python tools/physical-preflight.py --role phone --preview prior --preview-zip "D:\Downloads\erkvision-tmdb-closed-gate-debug-preview.zip" --output phone-prior.json
python tools/physical-preflight.py --role tv --preview successor --preview-zip "D:\Downloads\erkvision-voice-suggestions-debug-preview.zip" --output tv-successor.json
```

Both --preview and --preview-zip must be supplied together. Without them the schema-3 report contains capability inventory, null source/artifact/signer and NOT_CHECKED identity; exact follow-up eligibility is false. The expected signer is the pinned public fingerprint, not an independent on-device certificate query. Installed APK identity is compared to the selected archive's SHA-256 manifest, role and ABI. Wrong archive, unsupported package layout, unavailable hash or mismatch cannot produce exact identity acceptance. Original archives are mutually incompatible debug signing identities; do not uninstall or clear existing data. See [debug-update-continuity.md](debug-update-continuity.md).

Exact [51791761514](https://github.com/decopa-eng/eRKVision/actions/runs/51791761514), job 160114516667, eight synthetic tests passed; actual dual original archive verification and reciprocal wrong-selection rejection completed/success at inspection. No device contacted. No new APK assembly.

## Revision 119 — installed ABI and foreground-user scoped physical preflight

[6f38d2bd](https://github.com/decopa-eng/eRKVision/commit/6f38d2bd48b08a59a9b05377a121b88550862795) strengthens the read-only helper, not product source. A device advertising a model-capable 64-bit ABI was previously sufficient for that eligibility condition even when the installed exact APK matched a 32-bit ABI. Schema 4 requires the actual matched APK ABI to be arm64-v8a or x86_64 for model-capable follow-up eligibility, in addition to the existing device capability. A 32-bit APK may still be an exact preview match; this does not establish its eligibility for the native translation qualification. No new APK restrictions or product feature change.

On multi-user Android, sample the current foreground user using am get-current-user, validate a bounded numeric user ID, and explicitly scope package enumeration, APK path and document resolver queries to that user. Re-sample after inventory; if changed, report FOREGROUND_USER_CHANGED, discard version and picker classification and mark follow-up ineligible. The user ID is used only for queries, not retained in the report. These two observations do not detect a switch-and-return or guarantee an atomic device snapshot. Device connection, actual Android command compatibility across OEMs, model performance and physical acceptance remain untested. Three additional fixture cases cover exact 32-bit APK on 64-bit device, scoped queries with a user switch, and invalid foreground user rejected before inspection. Existing eight tests retained; no change to prior/successor original archive identity pins or command syntax. Exact [51800982577](https://github.com/decopa-eng/eRKVision/actions/runs/51800982577), job 160143907276, completed/success, active none at inspection. Eleven synthetic helper tests passed; original dual archive check passed. No device contacted.

Integrated storage preview [51798870933](https://github.com/decopa-eng/eRKVision/actions/runs/51798870933), job 160137145871, both app assembly, combined JVM regression gate and instrumentation APK assembly passed; state in_progress, active Require actual reusable engine text and SRT parity. Five actual combined Android cases and independent artifact acceptance still require completed evidence. No second build, product-source modification or APK replacement. Prior qualified source 49d3c38e/artifact 17849719604 remains accepted within previous bounded scenarios. New storage artifact is not admitted into physical preflight until exact artifact and independent gates pass. No change to canonical scope, no product key or device/user data operation.

## Revision 121 — exact storage phone runtime and three-preview physical preflight accepted

Exact [51801326105](https://github.com/decopa-eng/eRKVision/actions/runs/51801326105), job 160144993805 SUCCESS, evidence artifact 17853604961: actual compatibility-disabled 16 KiB Android, five real ZIP scenarios (second track, skip, unsafe archive rejection, background cancellation, process-death recovery) and installed-product closed TMDB inspection passed. Together with 51798870933, 51801326070 and 51801325988, exact storage preview 4a0098b54f1ab171533813489abbf57f4eb6e66b / [17854456998](https://github.com/decopa-eng/eRKVision/actions/runs/51798870933/artifacts/17854456998) has bounded packaging and emulator acceptance. TV playback remains blocked on tested stock image lacking a usable system picker. All three ephemeral debug signers differ. Do not uninstall or clear data; no compatible in-place upgrade established. Exact [51801882318](https://github.com/decopa-eng/eRKVision/actions/runs/51801882318), job 160146732843 SUCCESS, seven release-continuity helper tests and actual SDK fixture positive continuity, foreign signer and downgrade rejection.

[50b39d7c](https://github.com/decopa-eng/eRKVision/commit/50b39d7c56b17b5ee07323a0f76d5387e1287b82) adds explicit storage selector to schema-4 read-only physical preflight, preserving prior and successor identities. Beyond outer digest, exact metadata and manifest, the tool now streams every actual APK entry and verifies its SHA-256, uniqueness and bounded uncompressed size (256 MiB per entry). Exact [51802526551](https://github.com/decopa-eng/eRKVision/actions/runs/51802526551), job 160148801756 SUCCESS: eleven synthetic tests, all three original archives (24 actual APK hash checks), six directed wrong-selection rejections. The new limit is a defensive engineering bound, not a device memory measurement. No device contacted; no new APK build, signing key, installation, migration, live service or physical acceptance. Current 91-ID register retains historical per-row provenance rather than automatically relabeling old evidence. README now identifies exact newest emulator-qualified artifact and retained baselines.


The third selector is `storage` (source 4a0098b54f1ab171533813489abbf57f4eb6e66b, artifact 17854456998, ZIP SHA-256 a77fee3abe6b1d459dd4f02106165091196128adc68ba1336437a3e9239007f0, 574590255 bytes, expected signer 69f77e3e683f494b0995838de9b7e34b334d34c819a33e78f495a27ca1dc1e10). Example read-only command, only when this exact APK is already installed:

```powershell
python tools/physical-preflight.py --role phone --preview storage --preview-zip "D:\Downloads\erkvision-storage-debug-preview.zip" --output phone-storage.json
```

Do not use this command as installation authorization or substitute one archive for another. All earlier scope and foreground-user/ABI restrictions remain.

## Revision 132 — WP-01 actual UHD product measurements expose renderer bottleneck; geometry accepted

Exact [51816347798](https://github.com/decopa-eng/eRKVision/actions/runs/51816347798), job 160192837297 SUCCESS: actual compatibility-disabled 16 KiB phone five mandatory ZIP scenarios and closed TMDB healthy inspection passed on video preview artifact 17860631023. Exact [51816346979](https://github.com/decopa-eng/eRKVision/actions/runs/51816346979), job 160192833399 SUCCESS: actual adjacent picker error retains ZIP action focus and healthy closed TMDB inspection; TV_PLAYBACK_BLOCKED no usable system picker remains explicit. Combined with build 51814425847 and audit 51816346967, source 9227e097 is newest bounded package/runtime-qualified debug candidate; not smooth UHD or release admission. [51816754669](https://github.com/decopa-eng/eRKVision/actions/runs/51816754669), job 160194128111 SUCCESS on fourth known debug signer denylist. No in-place update from any prior debug signer. Existing archives retained.

Exact [51816346983](https://github.com/decopa-eng/eRKVision/actions/runs/51816346983), job 160192833546 SUCCESS, [artifact 17860489278](https://github.com/decopa-eng/eRKVision/actions/runs/51816346983/artifacts/17860489278), 2492334 bytes, SHA256 267be00563410aeb4fc1be49e945b70dadd4ee32fbcbd962685328bf19216e3b. Two 120s UHD SDR synthetic sources, actual local product path, independently verified exact installed APK, at least 60s natural saved progress, selected MIME/size, normal close, same app process and renderer/session evidence. Actual final case JSON:
- AVC8 c2.goldfish.h264.decoder: saved position 60867ms; 1813 rendered, 148 dropped, 0 skipped output buffers, max consecutive dropped 5, initialization count 1, renderer dropped fraction 148/1961=7.5471698%, first observed buffer-to-frame 1285ms, post-frame buffer events/time 0/0. Selection-to-observation 29.08s includes picker/UI.
- HEVC8 c2.goldfish.hevc.decoder: saved position 61093ms; 501 rendered, 1539 dropped, 0 skipped output buffers, max consecutive dropped 21, initialization count 1, renderer dropped fraction 1539/2040=75.4411765%, first observed buffer-to-frame 877ms, post-frame buffer events/time 0/0. Selection-to-observation 28.10s includes picker/UI.
Both cases PASS_BOUNDED_UHD_PRODUCT_TELEMETRY, **not smooth playback acceptance**. High HEVC renderer loss is an observed emulator limitation/performance issue, not proof of a single root cause or a hardware decoder limitation. Both had zero observed post-frame buffering; no evidence to justify larger buffer targets from these runs. Do not claim physical frame loss or measured performance improvement, do not force lower source quality, override decoder selection or repeat unsupported Main10 on same image. Different codec fixtures, durations until release and emulator resource conditions do not establish an isolated codec benchmark. Next performance decision: measure on capable physical hardware with identical fixtures and collect actual decoder/CPU/RAM/frame counters; continue independent software tasks without waiting on hardware. UHD smoothness, HDR output and sustained performance remain open.

Exact [51816406711](https://github.com/decopa-eng/eRKVision/actions/runs/51816406711), job 160193028816 SUCCESS on 64fa8b0e: six exact PiP geometry cases, 273 Core and 75 architecture, no skipped. Source review of LocalVideoDiagnostics found first selected representation was falsely treated as the current representation when several video tracks are selected. [8808d896](https://github.com/decopa-eng/eRKVision/commit/8808d896f73806d937aeb790b78c584d05f7beca) adds explicit independent source luma/chroma bit-depth labels using Media3 ColorInfo (official API https://developer.android.com/reference/androidx/media3/common/ColorInfo); unavailable depths stay unknown, not guessed as 8bit; absent transfer normalized to unknown. Require exactly one selected video representation for source diagnostics rather than guessing a current adaptive representation. Three new tests cover independent 10/12-bit SDR metadata, missing metadata, single/multiple selected representation cases. No source quality/decoder behavior changed. [51817575297](https://github.com/decopa-eng/eRKVision/actions/runs/51817575297), job 160196751892, in_progress, active Execute full Core LibreDebug and architecture regressions; requires eight exact diagnostics cases, six geometry cases, >=276 Core and >=75 architecture. Changes after 9227e097 are not packaged yet.

[6469f171](https://github.com/decopa-eng/eRKVision/commit/6469f1711116a42952eb10dd0525ce5abd9bbbfa) adds explicit video selector to read-only physical preflight with exact archive digest, source, prior, qualification manifest and fourth signer. No installation, data clearance, key or device operation. [51817905334](https://github.com/decopa-eng/eRKVision/actions/runs/51817905334), job 160197804278, completed/success, active none; four original archive checks (32 APK hashes/12 directed wrong selections) required, not yet inferred. Previous verified preflight evidence retained. Plan 123 remains controlling; no scope changes, no new APK build, no physical/release acceptance or 91-ID class promotion.
