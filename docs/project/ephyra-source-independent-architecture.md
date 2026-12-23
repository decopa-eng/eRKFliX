# eRKVISION — Server-independent architecture assessment

Date: 2026-12-23. Ephyra pinned ac1cf95ec391a6ebad946643bb712ac12f896b89; tree 46f634ac57814830e3aca82051ae2c19cf842586. Targeted reads of 18 distinct files; proposed adaptation only, not implemented. Owner-approved feature scope v1.1 and VID-ADR-001 unchanged.

## Concrete constraints

- Both phone and TV NavigationRoot require hasServers && hasCurrentServer && hasCurrentUser to enter main mode. MainViewModel derives these flags from current-server and stored-user flows. Simply registering another adapter does not remove onboarding dependency.
- MediaServer provides catalog, playback, user-data, info, session and capabilities ports. CurrentMediaServer selects a single active adapter per access and passes a captured ActiveServer to preserve server/address/token/user consistency during switches. This is valuable for Jellyfin, but does not federate independent sources.
- ServerConnectors resolves an address by installed server types and first recognized connector, not an aggregated catalog. ServerType includes JELLYFIN and EMBY enum values; an enum is not an implemented adapter. Only Jellyfin is in current eRKVISION personal-server scope. No Emby/Plex work.
- UnsupportedMediaServer deliberately throws for requests and exposes no session/features. It is not a functional server-free mode. Existing test expects Jellyfin adapter selection when no server is selected.
- UserEntity primary key is UserId and serverId foreign key cascades on server deletion. Local household profiles must have their own identity and lifecycle, not use this table as the sole profile authority. accessToken is a nullable String field; the reviewed entity is not proof of encrypted or unencrypted physical storage. Assess credential storage separately.
- ItemSource has MediaSourceId, path, type, mediaStreams, bitrate, transcode flag, runtime and selected stream hints. A single transcode boolean cannot express independent video/audio handling, output format, entitlement, or receiver evidence. Path and credentials must not leak in diagnostics.
- PlaybackPort reports start/progress/stop to a server. Local playback state must remain authoritative independently of server report completion. No claim of sync implementation.

## Proposed minimal adaptation

1. Separate local household ProfileId and active-profile state from optional server/account links. Support at least four profiles, with existing PIN design as applicable, local preferences/history/watchlist; never cascade-delete a household profile because a server is disconnected or removed.
2. Reuse domain/application ports, native engines and phone/TV composition roots. Introduce local-ready startup condition independent of server availability; do not fabricate a Jellyfin session or token. Keep optional server onboarding explicit.
3. Keep Jellyfin adapter and captured request context for personal library operations. Add a narrowly scoped catalog/source abstraction for documented, authorized interfaces; separate metadata IDs from provider-specific item/source IDs, and do not merge different editions or episodes by title alone.
4. Keep metadata browseability, source availability and playback admission separate. Empty/no-admitted-source state must be honest. No hidden browser, private resolver cloning, or circumvention. CinemaOS-level catalog parity remains a goal, not a verified dataset or right to use streams.
5. Extend source selection contracts to distinguish selected track, actual video/audio format, remux versus separate audio/video transcode, and runtime output evidence. Mandatory F-017 AVR passthrough unaffected. Keep explicit manual fallback; do not count PCM downgrade as success.
6. Preserve existing server session consistency, add per-profile local history and synchronization only over authenticated household links. No public backend, unnecessary dynamic plugins, or proprietary Cast dependency.

## Proposed regression cases

| Case | Expected result |
| --- | --- |
| Fresh install without server | Local profile creation and main UI; no fake server credentials |
| Four profiles | Isolated history, favorites, language and resume position |
| Remove or disconnect Jellyfin | Household profiles and independent local state preserved |
| Switch profile or server during request | Request bound to original authorized context; response not attributed to new profile |
| Same title from two sources | Distinct source identity and edition metadata; no accidental merge |
| Catalog item without admitted stream | Clearly unavailable to play; no false 4K status |
| Server offline | Local state accessible; no endless forced login or network fallback |
| Original AVR bitstream requested | No silent incompatible PCM/transcode success |
| Unauthorized or unsupported source | Fail closed; no alternative access-control bypass |

Two upstream test files contain 12 @Test definitions (CurrentMediaServerTest 4, ServerConnectorsTest 8). Test names/selected assertions inspected; not executed. No new source admitted, 0/67 original candidate groups. Source-first implementation restriction remains; no application import or APK. To avoid endless preliminary audits, next decision-relevant evidence is an eligible supported media interface and actual target playback, or an explicit owner-approved reordering of application scaffolding separate from source admission.

## Brand asset blocker

Original PNG files and ZIP are still present locally; direct GitHub API request failed DNS resolution (curl exit 6). Connector binary input requires bytes in its own runtime; previously available generated-image handles do not supply raw bytes. No binary upload performed, no replacement artwork. Existing branding manifest remains truthful.

## Pinned evidence

| File | Blob SHA |
| --- | --- |
| [domain/src/main/kotlin/dev/jdtech/jellyfin/domain/server/port/MediaServer.kt](https://github.com/midasvo/ephyra/blob/ac1cf95ec391a6ebad946643bb712ac12f896b89/domain/src/main/kotlin/dev/jdtech/jellyfin/domain/server/port/MediaServer.kt) | `1fbcbd862a7094097ea9aecc2dba7adaffe4d264` |
| [domain/src/main/kotlin/dev/jdtech/jellyfin/domain/server/port/ServerConnector.kt](https://github.com/midasvo/ephyra/blob/ac1cf95ec391a6ebad946643bb712ac12f896b89/domain/src/main/kotlin/dev/jdtech/jellyfin/domain/server/port/ServerConnector.kt) | `521bd8c5f624c8395ad20f8b0d83af60f05df768` |
| [domain/src/main/kotlin/dev/jdtech/jellyfin/domain/server/model/ServerCapabilities.kt](https://github.com/midasvo/ephyra/blob/ac1cf95ec391a6ebad946643bb712ac12f896b89/domain/src/main/kotlin/dev/jdtech/jellyfin/domain/server/model/ServerCapabilities.kt) | `82288f84c36de8e8638528f6fa5bd7640f77a8fb` |
| [core/src/main/java/dev/jdtech/jellyfin/core/server/CurrentMediaServer.kt](https://github.com/midasvo/ephyra/blob/ac1cf95ec391a6ebad946643bb712ac12f896b89/core/src/main/java/dev/jdtech/jellyfin/core/server/CurrentMediaServer.kt) | `99bdd50e3c8949af97f0b6a49ec4febf4d37fdbc` |
| [core/src/main/java/dev/jdtech/jellyfin/core/server/UnsupportedMediaServer.kt](https://github.com/midasvo/ephyra/blob/ac1cf95ec391a6ebad946643bb712ac12f896b89/core/src/main/java/dev/jdtech/jellyfin/core/server/UnsupportedMediaServer.kt) | `0719159506e5002197262cf7c949a524a62e87ae` |
| [core/src/main/java/dev/jdtech/jellyfin/core/server/ServerConnectors.kt](https://github.com/midasvo/ephyra/blob/ac1cf95ec391a6ebad946643bb712ac12f896b89/core/src/main/java/dev/jdtech/jellyfin/core/server/ServerConnectors.kt) | `6e70dfc8de8ee7a5de69eecd443781ee1d05f9ea` |
| [core/src/main/java/dev/jdtech/jellyfin/di/ServerModule.kt](https://github.com/midasvo/ephyra/blob/ac1cf95ec391a6ebad946643bb712ac12f896b89/core/src/main/java/dev/jdtech/jellyfin/di/ServerModule.kt) | `bb852ec2a442fe5f0e5c002493b75323eb887112` |
| [domain/src/main/kotlin/dev/jdtech/jellyfin/domain/catalog/model/ItemSource.kt](https://github.com/midasvo/ephyra/blob/ac1cf95ec391a6ebad946643bb712ac12f896b89/domain/src/main/kotlin/dev/jdtech/jellyfin/domain/catalog/model/ItemSource.kt) | `0121735ceb4d147d9e72fd06099d652691fc560d` |
| [domain/src/main/kotlin/dev/jdtech/jellyfin/domain/server/model/ServerType.kt](https://github.com/midasvo/ephyra/blob/ac1cf95ec391a6ebad946643bb712ac12f896b89/domain/src/main/kotlin/dev/jdtech/jellyfin/domain/server/model/ServerType.kt) | `770165c4074ca8a636e5b3d4f36a086ceee675a1` |
| [domain/src/main/kotlin/dev/jdtech/jellyfin/domain/common/model/Ids.kt](https://github.com/midasvo/ephyra/blob/ac1cf95ec391a6ebad946643bb712ac12f896b89/domain/src/main/kotlin/dev/jdtech/jellyfin/domain/common/model/Ids.kt) | `be0ae6982473a8b96bd03f50503adbd2e0a6106d` |
| [data/src/main/java/dev/jdtech/jellyfin/models/UserEntity.kt](https://github.com/midasvo/ephyra/blob/ac1cf95ec391a6ebad946643bb712ac12f896b89/data/src/main/java/dev/jdtech/jellyfin/models/UserEntity.kt) | `7ad02ba3b9218f24ead1de038fde2d309b028a4d` |
| [core/src/main/java/dev/jdtech/jellyfin/viewmodels/MainViewModel.kt](https://github.com/midasvo/ephyra/blob/ac1cf95ec391a6ebad946643bb712ac12f896b89/core/src/main/java/dev/jdtech/jellyfin/viewmodels/MainViewModel.kt) | `d27990b17ab52bb0f3b7bb3931c2fe4f00e35d2f` |
| [app/phone/src/main/java/dev/jdtech/jellyfin/NavigationRoot.kt](https://github.com/midasvo/ephyra/blob/ac1cf95ec391a6ebad946643bb712ac12f896b89/app/phone/src/main/java/dev/jdtech/jellyfin/NavigationRoot.kt) | `10e3feb56a57e8d1d0d3e13bdab1c55c78a3a763` |
| [app/tv/src/main/java/dev/jdtech/jellyfin/NavigationRoot.kt](https://github.com/midasvo/ephyra/blob/ac1cf95ec391a6ebad946643bb712ac12f896b89/app/tv/src/main/java/dev/jdtech/jellyfin/NavigationRoot.kt) | `7aab9df217491ca2302eaacf38f75ce8e5a596b8` |
| [server/jellyfin/src/main/java/dev/jdtech/jellyfin/server/jellyfin/di/JellyfinServerModule.kt](https://github.com/midasvo/ephyra/blob/ac1cf95ec391a6ebad946643bb712ac12f896b89/server/jellyfin/src/main/java/dev/jdtech/jellyfin/server/jellyfin/di/JellyfinServerModule.kt) | `bc4aa093eee442cc22cfb73b423af090d7502c9a` |
| [core/src/test/java/dev/jdtech/jellyfin/core/server/CurrentMediaServerTest.kt](https://github.com/midasvo/ephyra/blob/ac1cf95ec391a6ebad946643bb712ac12f896b89/core/src/test/java/dev/jdtech/jellyfin/core/server/CurrentMediaServerTest.kt) | `14f5afe89c42e6e87ed9b299191948173922bed4` |
| [core/src/test/java/dev/jdtech/jellyfin/core/server/ServerConnectorsTest.kt](https://github.com/midasvo/ephyra/blob/ac1cf95ec391a6ebad946643bb712ac12f896b89/core/src/test/java/dev/jdtech/jellyfin/core/server/ServerConnectorsTest.kt) | `da149a9f1460f232b297f7cac69ae220ac7b2bff` |
| [domain/src/main/kotlin/dev/jdtech/jellyfin/domain/playback/port/PlaybackPort.kt](https://github.com/midasvo/ephyra/blob/ac1cf95ec391a6ebad946643bb712ac12f896b89/domain/src/main/kotlin/dev/jdtech/jellyfin/domain/playback/port/PlaybackPort.kt) | `e7074e178b31e4f36cbb663246901b42ef0d7530` |
