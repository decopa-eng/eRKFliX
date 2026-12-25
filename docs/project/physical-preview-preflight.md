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
