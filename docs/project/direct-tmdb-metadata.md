# Direct TMDB metadata integration — A03

2026-12-25. Owner-approved local film/TV metadata enrichment, independent of Jellyfin. No streaming providers, new online catalog admission, public service or remote-control scope expansion.

## Official API and constraints

- https://developer.themoviedb.org/docs/faq — noncommercial use subject to attribution and terms, approved logo in About/Credits, mandatory notice.
- https://developer.themoviedb.org/docs/authentication-application — API Read Access Token via Authorization header.
- https://developer.themoviedb.org/docs/search-and-query-for-details — search then explicit stable media-type/ID selection.
- https://developer.themoviedb.org/docs/image-basics — configuration-derived HTTPS image URLs.
- https://developer.themoviedb.org/reference/tv-season-details — season and episode details.

Do not accept the terms or create an account for the owner. User token is required for actual live API access. No token in source, CI, URLs, logs, public artifacts, profile synchronization or backups. Use official approved logo and the exact required notice before UI activation. A metadata suggestion never authorizes media playback or asserts a file is the movie.

## Implementation checkpoint

Candidate [a2c986f3](https://github.com/decopa-eng/eRKVision/commit/a2c986f3a51d1dc764e76d0bb6d8b92562b1c7c3) on development/direct-tmdb-metadata is based on product candidate 0310c221, not merged to current release. Separate domain contract and metadata:tmdb adapter implement Turkish movie/TV search, conservative normalized title/year suggestion, details, credits, genres, TMDB rating, recommendations, season and episode data, configuration-derived poster/backdrop/still URLs, bounded memory cache and fixed HTTPS host with no redirect. No secret provision or actual TMDB request. Eleven synthetic tests exercise exact requests, matching, credential boundary, image validation, bounded response, cache, season and detail parsing. Exact qualification [51763471842](https://github.com/decopa-eng/eRKVision/actions/runs/51763471842), job 160023853448, completed SUCCESS, 11/11 synthetic contract checks; no live API access.

Remaining: verify successor JVM tests and architecture/generated module docs, harden remaining response parsing, local secure token provision and revocation, explicit user opt-in, persistent metadata association (profile-aware, never overwrite local identity), bounded disk image caching and offline behavior, shared phone/TV UI with official attribution and real D-pad/touch tests, authorized live TMDB smoke and product integration after current ZIP acceptance. Local playback must remain available without TMDB. No claim that posters are already shown or that a complete user-facing feature has shipped.

## Credential and cancellation hardening — 2026-12-25

[da2856f3](https://github.com/decopa-eng/eRKVision/commit/da2856f3128f6e919df42413cfc0cc476eab8c57) replaces blocking execute with cancellable OkHttp enqueue, pins one credential generation across multi-request operations, rejects revoked/stale results (409) before cache publication or return, invalidates in-flight operations on clear and token replacement, closes response bodies. Three new synthetic tests cover explicit clear in flight, token replacement mid-operation and actual Call cancellation. Exact [51764796552](https://github.com/decopa-eng/eRKVision/actions/runs/51764796552), job 160028102353, completed SUCCESS, all 14 mandatory cases passed. No live token, Android vault, persistent association, attribution or UI acceptance yet. Do not promote pending candidate.

## Android credential vault — 2026-12-25

[633eca73](https://github.com/decopa-eng/eRKVision/commit/633eca73ec1f927058f9f2bdcbbf99ed5cf6f5b2) adds device-local TmdbAndroidTokenVault in the existing Android device module, separate AES-256-GCM AndroidKeyStore alias, random IV, version-bound AAD, AtomicFile in noBackupFilesDir. Explicit provision only; no silent repair of corrupted or orphaned record; read-back verification; key deletion before file deletion on revoke. Process-local serialization; intended for normal app process and I/O dispatcher. Real test covers absent token, invalid input, non-exportable key, ciphertext, reopen, rotation, tamper and revoked ciphertext rejection, fresh provision and idempotent revoke. [51765216956](https://github.com/decopa-eng/eRKVision/actions/runs/51765216956) active; no live credentials or runtime result yet. Caller/UI must invalidate catalog session on every explicit provision/revoke and must not expose token in logs/backups/sync. No UI wiring or persistent metadata cache added.
