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

Candidate [a2c986f3](https://github.com/decopa-eng/eRKVision/commit/a2c986f3a51d1dc764e76d0bb6d8b92562b1c7c3) on development/direct-tmdb-metadata is based on product candidate 0310c221, not merged to current release. Separate domain contract and metadata:tmdb adapter implement Turkish movie/TV search, conservative normalized title/year suggestion, details, credits, genres, TMDB rating, recommendations, season and episode data, configuration-derived poster/backdrop/still URLs, bounded memory cache and fixed HTTPS host with no redirect. No secret provision or actual TMDB request. Eleven synthetic tests exercise exact requests, matching, credential boundary, image validation, bounded response, cache, season and detail parsing. Qualification workflow targets this exact source; no result assumed.

Remaining: verify JVM tests and architecture/generated module docs, harden cancellation/concurrency and response parsing, local secure token provision and revocation, explicit user opt-in, persistent metadata association (profile-aware, never overwrite local identity), bounded disk image caching and offline behavior, shared phone/TV UI with official attribution and real D-pad/touch tests, authorized live TMDB smoke and product integration after current ZIP acceptance. Local playback must remain available without TMDB. No claim that posters are already shown or that a complete user-facing feature has shipped.
