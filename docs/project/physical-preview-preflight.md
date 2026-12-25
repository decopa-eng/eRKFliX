# Physical preview preflight — exact integrated debug artifact

Date: 2026-12-25. Scope: read-only device eligibility and exact installed APK identity. No physical acceptance yet.

## Accepted preview and provenance

- Source: dcc5af3d2b069e1cd3938d39f0c17163d676b927.
- Original [GitHub artifact 17845479710](https://github.com/decopa-eng/eRKVision/actions/runs/51778275738/artifacts/17845479710), 574554239 bytes.
- SHA-256 reported by GitHub artifact metadata: 1479cc08847819e0a5d4db8e1e1a887e24d22f15c386cc28977430f6b2b67186.
- Expires 2026-12-28 11:46:55 UTC (14:46:55 Turkey).
- Debug package: com.decopa.erkvision.debug; source Versions.kt APP_CODE 34, APP_NAME 1.2.0, phone minimum API29, TV minimum API28.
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
