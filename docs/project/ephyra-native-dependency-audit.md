# eRKVISION — Ephyra native output and dependency pre-import review

Date 2026-12-23. Upstream pinned ac1cf95ec391a6ebad946643bb712ac12f896b89, tree 46f634ac57814830e3aca82051ae2c19cf842586. Targeted reads of 17 distinct source/build/test/workflow files including files revisited from the gap review. No full security audit, binary review, build or application import. Existing 91-ID feature scope and source gate remain unchanged.

## Findings and proposed import gates

| ID | Finding | Proposed acceptance before relying on component |
| --- | --- | --- |
| EP-01 | MPVPlayer.kt 359–360 sets tls-verify=no; comment attributes this to missing CA bundle in the native build. | Do not ship disabled certificate validation. Provide trusted CA support and test valid/invalid/untrusted certificates and hostname mismatch on the actual native networking path. |
| EP-02 | JellyfinDeviceProfiles.kt 265–270 and 453–455 includes DTS, TrueHD, E-AC-3 and other codecs regardless of platform probe due to software-decoder support. Direct Play is not encoded audio passthrough. | Separate decode capabilities from routed encoded-output capabilities; strict AVR mode preserves original track and labels incompatible output without silent PCM downgrade. |
| EP-03 | DeviceCodecProbe caches decoder snapshot on first use and refreshes Dolby Vision display check. ProbedCodecs stores profiles, levels, audio codec names and DV limits; does not model live HDMI receiver capability. | Add route-aware output probing, refresh on output changes and distinguish advertised versus verified receiver input; no assumption of full 4K/HDR/audio from profile names. |
| EP-04 | Catalog declares Media3 1.11.1 but FFmpeg extension 1.9.0+1; libmpv separate Maven artifact. | Resolve exact artifacts, inspect native ABIs and license/provenance, test API/ABI compatibility; version difference alone does not prove a defect. |
| EP-05 | Phone and TV both use upstream applicationId nl.midasvo.findroid.ce, and root project is findroid. | Choose independent eRKVISION package IDs/signing identity and preserve upstream notices; do not overwrite upstream installation or inherit release credentials. |
| EP-06 | Gradle wrapper declares 9.9.4 with URL validation but no distributionSha256Sum in inspected output; no lockfile/verification-metadata match found in pinned tree inventory. | Verify upstream distribution and artifact digests; add appropriate dependency verification/locking before release. No claim dependencies are malicious. |

## Native audio

CodecHelpers maps platform audio MIME types to a reduced codec set. DeviceCodecs and ProbedCodecs are decoding capability contracts, not AVR route contracts. Jellyfin profile forced-codec list allows PCM, ALAC, AAC, AC3, EAC3, DTS, MLP, TrueHD. The inspected Ephyra ExoEngine from prior pass prioritizes platform decoders and states FFmpeg fallback outputs PCM. MPVPlayer sets ao, hwdec, hardware video codec list, cache targets 64 MiB forward and 32 MiB backward, network timeout 30 seconds; uses native FFmpeg network backend in inspected configuration. No explicit audio-spdif setting found in reviewed MPVPlayer path; configuration loading and library internals mean absence in this file is not a universal negative. No runtime bitstream result. Preserve F-017 strict receiver-verified output, F-022 accurate output labels and F-088 Jellyfin only. TrueHD Atmos and DTS:X cannot be accepted from server negotiation or a selected track label.

## Dependencies and baseline

Declared coordinates: androidx.media3 1.11.1, org.jellyfin.media3:media3-ffmpeg-decoder 1.9.0+1, io.github.midasvo:libmpv 1.5.1, org.jellyfin.sdk:jellyfin-core 1.9.4, OkHttp 5.5.1, Kotlin 2.5.0. JDK21 upstream build. Both apps directly depend on FFmpeg extension; player/local depends on libmpv and Media3 ExoPlayer/HLS. Phone has libre/proprietary variants, TV libre. No Cast/Play distribution required by our scope; favor libre path. Do not merge CinemaOS's custom Media3 1.8.0 AARs directly. GPL-3.0 upstream metadata and LICENSE path observed previously; actual third-party notices, source correspondence and binary licensing must be assessed before importing/distributing. No resolved graph or CVE verdict.

## Upstream CI evidence

GitHub API queried exact upstream SHA. Build run 51412308764 completed success; job API independently reports Assemble phone (libre), Assemble phone (proprietary), Assemble TV, Unit tests and Verify CE translations success; Cancel superseded runs skipped. Build and unit-test steps report success. https://github.com/midasvo/ephyra/actions/runs/51412308764 . Exact test-result XML and APK bytes not inspected. Other runs: Format, Docs and Pages success; Beta cancelled, not a successful beta release. No local or eRKVISION CI triggered. Three selected source test files have 53 @Test annotations (10 decoder fallback, 36 device profiles, 7 codec helpers). Counts are source inventory, not a local pass or proof those specific methods executed. No receiver, network security or device tests.

## Disposition

Ephyra remains approved primary base; do not treat as production-ready for eRKVISION. Prior gap matrix remains planning classification; 0 runtime accepted. No code imported, dependency adopted, APK built, source admitted or media request performed. Source-first restriction unchanged at 0/67. Binary logo upload separately pending. Proposed gates above must not be mistaken for owner-approved new feature IDs. Next material work: authorized source-interface feasibility, precise native output and trust evidence and controlled baseline import only when applicable existing gate permits; avoid repeating static counts without decision-relevant evidence.

## Evidence index

| Pinned file | Blob SHA (when returned) |
| --- | --- |
| [player/local/build.gradle.kts](https://github.com/midasvo/ephyra/blob/ac1cf95ec391a6ebad946643bb712ac12f896b89/player/local/build.gradle.kts) | `4f22084f1c40a5e8206da6876f2ca012044adf9d` |
| [domain/src/main/kotlin/dev/jdtech/jellyfin/domain/playback/port/DeviceCodecs.kt](https://github.com/midasvo/ephyra/blob/ac1cf95ec391a6ebad946643bb712ac12f896b89/domain/src/main/kotlin/dev/jdtech/jellyfin/domain/playback/port/DeviceCodecs.kt) | `5dfc6cbfff6f48772326ccbfa992af9bb684acc6` |
| [.github/workflows/build.yaml](https://github.com/midasvo/ephyra/blob/ac1cf95ec391a6ebad946643bb712ac12f896b89/.github/workflows/build.yaml) | `fcba5460a52628736e334e2990dd0eea30330895` |
| [gradle/libs.versions.toml](https://github.com/midasvo/ephyra/blob/ac1cf95ec391a6ebad946643bb712ac12f896b89/gradle/libs.versions.toml) | `601cdf43d3202ed56bda47f8aec6f8d9827711a5` |
| [device/src/main/java/dev/jdtech/jellyfin/player/DeviceCodecProbe.kt](https://github.com/midasvo/ephyra/blob/ac1cf95ec391a6ebad946643bb712ac12f896b89/device/src/main/java/dev/jdtech/jellyfin/player/DeviceCodecProbe.kt) | `4742a061a53b566150adc75a27de4cff40d2abcf` |
| [device/src/main/java/dev/jdtech/jellyfin/player/CodecHelpers.kt](https://github.com/midasvo/ephyra/blob/ac1cf95ec391a6ebad946643bb712ac12f896b89/device/src/main/java/dev/jdtech/jellyfin/player/CodecHelpers.kt) | `b4741b59c32cc4717a2f0c0df7d14ffb47d6da08` |
| [domain/src/main/kotlin/dev/jdtech/jellyfin/domain/playback/model/ProbedCodecs.kt](https://github.com/midasvo/ephyra/blob/ac1cf95ec391a6ebad946643bb712ac12f896b89/domain/src/main/kotlin/dev/jdtech/jellyfin/domain/playback/model/ProbedCodecs.kt) | `cdf5fde4b0a5ca099aaf3f5578890b95a67b8030` |
| [player/local/src/test/java/dev/jdtech/jellyfin/player/local/engine/exo/AudioDecoderFallbackTest.kt](https://github.com/midasvo/ephyra/blob/ac1cf95ec391a6ebad946643bb712ac12f896b89/player/local/src/test/java/dev/jdtech/jellyfin/player/local/engine/exo/AudioDecoderFallbackTest.kt) | `3b15dcfa58fdf9acfe1cbba0482aeaa1c6a96e4d` |
| [server/jellyfin/src/test/java/dev/jdtech/jellyfin/server/jellyfin/JellyfinDeviceProfilesTest.kt](https://github.com/midasvo/ephyra/blob/ac1cf95ec391a6ebad946643bb712ac12f896b89/server/jellyfin/src/test/java/dev/jdtech/jellyfin/server/jellyfin/JellyfinDeviceProfilesTest.kt) | `b00aa1fd2f2ccf2631b8fa7c954a48a6bd8faf1b` |
| [device/src/test/java/dev/jdtech/jellyfin/player/CodecHelpersTest.kt](https://github.com/midasvo/ephyra/blob/ac1cf95ec391a6ebad946643bb712ac12f896b89/device/src/test/java/dev/jdtech/jellyfin/player/CodecHelpersTest.kt) | `ad0f297ede37d459874454b76fb98512308dd59e` |
| [server/jellyfin/src/main/java/dev/jdtech/jellyfin/server/jellyfin/JellyfinDeviceProfiles.kt](https://github.com/midasvo/ephyra/blob/ac1cf95ec391a6ebad946643bb712ac12f896b89/server/jellyfin/src/main/java/dev/jdtech/jellyfin/server/jellyfin/JellyfinDeviceProfiles.kt) | `915b6bbf2325c3baa2b65461f01451b916d06edf` |
| [player/local/src/main/java/dev/jdtech/jellyfin/player/local/engine/mpv/MPVPlayer.kt](https://github.com/midasvo/ephyra/blob/ac1cf95ec391a6ebad946643bb712ac12f896b89/player/local/src/main/java/dev/jdtech/jellyfin/player/local/engine/mpv/MPVPlayer.kt) | `ae9af14ab5ec56f3599d5e8fd449e81ca18be1f2` |
| [settings.gradle.kts](https://github.com/midasvo/ephyra/blob/ac1cf95ec391a6ebad946643bb712ac12f896b89/settings.gradle.kts) | Pinned path; not recorded |
| [app/phone/build.gradle.kts](https://github.com/midasvo/ephyra/blob/ac1cf95ec391a6ebad946643bb712ac12f896b89/app/phone/build.gradle.kts) | `99cb3d30c63c6e83132b73fadbb6f817abcbc045` |
| [app/tv/build.gradle.kts](https://github.com/midasvo/ephyra/blob/ac1cf95ec391a6ebad946643bb712ac12f896b89/app/tv/build.gradle.kts) | `4391ec0707d976c3ef487c1a7f3ea00f96a7eed3` |
| [build.gradle.kts](https://github.com/midasvo/ephyra/blob/ac1cf95ec391a6ebad946643bb712ac12f896b89/build.gradle.kts) | `981bad0bec4e129f259cbf504c25b13a8b529a76` |
| [gradle/wrapper/gradle-wrapper.properties](https://github.com/midasvo/ephyra/blob/ac1cf95ec391a6ebad946643bb712ac12f896b89/gradle/wrapper/gradle-wrapper.properties) | `88babecb1b7e9598c5d26249a7dbbc5611a98039` |
