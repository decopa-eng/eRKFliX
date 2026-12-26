# Isolated FFmpeg candidate license evidence

Status: engineering evidence only. License, security, distribution and product admission OPEN.

| Location | Original scope |
|---|---|
| publisher/LICENSE | Pinned Jellyfin publisher source |
| media/LICENSE | Pinned AndroidX Media3 source |
| ffmpeg/ | Five original FFmpeg license documents, including alternative license texts |
| ndk-r26b-publisher-notices.tar.gz | Three exact NDK notice files and original Maven POM |

The archive is an exact-byte preservation mechanism, not a recipient-facing notice bundle. POM is metadata; inclusion of GPL/LGPL variants does not select a final combined-work license. The original Maven POM declares GPLv3 while the isolated FFmpeg configure scope reports LGPL 2.1 or later. Android NDK runtime notices and LLVM exceptions require scope reconciliation against the actual distributed work.

To verify without contacting Maven or the NDK service after acquiring the repository, run from the repository root:

```sh
python3 ci/retain-truehd-ffmpeg617-runtime-notices.py
tar -tzf docs/project/evidence/ffmpeg617-licenses/ndk-r26b-publisher-notices.tar.gz
```

The verifier checks four exact member names and SHA256 digests against the pinned expanded runtime receipt. The CI additionally isolates networking during verification. See [retention receipt](../truehd-ffmpeg617-runtime-notice-retention-receipt.json), [runtime inventory](../truehd-ffmpeg617-runtime-notice-expanded-receipt.json) and [native license scope](../truehd-ffmpeg617-license-scope-receipt.json).

Outstanding: final combined-work license and version election, actual product dependency/notice coverage, exact corresponding source and recipient relink rights, durable access to actual source/object materials, applicable legal and patent questions, and product acceptance. Do not distribute a native candidate or APK based only on this evidence.
