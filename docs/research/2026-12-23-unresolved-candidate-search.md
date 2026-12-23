# Unresolved candidate documentation search — 2026-12-23

Research-only continuation of the fixed 38-entry baseline. VID-POL-001, no WebView, 4K and premium audio requirements, and research-before-application-coding remain in force.

## Method

Targeted public web searches on 18 previously limited, unreachable or moved candidates, using exact domains/names and API/documentation keywords. This is a public-document discovery pass, not a source-code audit or a playback test. Search results may omit existing documentation. No media URLs were retrieved or played, no access-control mechanisms were bypassed, and no APK was downloaded or executed.

## Observations

| Candidate | New finding | Decision |
| --- | --- | --- |
| Atlantic | No publisher-documented direct media contract found in returned results. | LIMITED unchanged |
| fprime | Recent third-party security scan describes browser-side infrastructure; not a media API specification. | LIMITED unchanged |
| ShuttleTV | A public third-party Android extension index contains an entry matching the exact domain. Does not establish playback, resolution, app safety, or publisher authorization. | LIMITED; third-party integration claim flag |
| SweetFox | No publisher-documented direct media contract found. | LIMITED unchanged |
| 111flix | No publisher-documented direct media contract found. | LIMITED unchanged |
| CineLite | Search yielded incidental security-report mentions, not a direct media contract. | LIMITED unchanged |
| Cinejoy | A recent public third-party code change describes a provider integration involving nonstandard request/response handling and relay processing. This is not a publisher API specification; no implementation, endpoints or bypass procedure is adopted. A separate automated scan flags scripts; detection is not independent confirmation of malware. | LIMITED; third-party integration and security-review flags |
| MeowTV | Third-party security report describes browser-side infrastructure; no media API specification. | LIMITED unchanged |
| FlickyStream | No publisher-documented direct media contract found. | LIMITED unchanged |
| PopcornMovies | FMHY inventory corroborates the name and advertised quality; no direct media contract. | UNREACHABLE unchanged (previous homepage retrieval) |
| BingeBox | Same evidence category as PopcornMovies; no backend equivalence inferred. | UNREACHABLE unchanged |
| Way2Movies | Public filter-list mentions are not media API evidence. | UNREACHABLE unchanged |
| MoanaTV | Public filter-list mentions are not media API evidence. | UNREACHABLE unchanged |
| Ghostflix | No publisher-documented direct media contract found. | UNREACHABLE unchanged |
| WolfTV | No publisher-documented direct media contract found. | UNREACHABLE unchanged |
| Spacedom | Retrieved the publisher-branded landing page; it explicitly lists the original spacedom.live domain, describes its own browser player rather than an embed, and attributes metadata to TMDB and availability information to JustWatch. No direct native API documented in the retrieved page. | Original domain retrieval remains UNREACHABLE in prior pass; supplemental publisher-page evidence obtained; native status unresolved |
| Toflix | No publisher-documented direct media contract found. | UNREACHABLE unchanged |
| Dulo | No publisher-documented direct media contract found. | MOVED unchanged |

Five candidates yielded substantive supplemental observations (ShuttleTV, Cinejoy, Spacedom, fprime, MeowTV). Other candidates produced incidental mentions, inventory entries or no relevant direct contract. No claim of absence of an API beyond the search results.

## References and provenance

- https://github.com/fmhy/FMHY/wiki/Streaming — wiki revision displayed as 2026-12-22; describes the aggregator category as using its own player. This is third-party inventory, not measured quality.
- https://github.com/salmanbappi/extensions-repo/blob/main/index.json — third-party extension inventory, not publisher documentation. Do not install unreviewed APKs.
- Third-party public Cinejoy implementation search result: Vyse project, commit 5f12f90cc28d1c4261d05120e333cddefc80dd46 (index described publication two weeks before this pass). Reviewed search excerpt only; no code copied or executed.
- https://quttera.com/detailed_report/cinejoy.pk — automated scan dated 2026-10-17; third-party risk signal only, not a security verdict.
- https://scanner.pcrisk.com/scan-results/fprime.at — third-party scan result, not a publisher API.
- https://scanner.pcrisk.com/scan-results/meowtv.ru — third-party scan result, not a publisher API.
- https://spacedom.fun/ — retrieved landing page naming spacedom.live and describing its browser product; self-reported claims.

## Decision

The original 38-entry matrix remains the baseline. None of the new observations closes the direct-media-contract or native-device gate. Confirmed candidate native 2160p: 0/38; candidate Android device runs: 0; candidate HDR/Atmos verified: 0. No new codec or FFmpeg tests were repeated, and no application code was introduced.

Research gate remains OPEN/BLOCKED. Public documentation search has diminishing returns. To progress to actual feasibility evidence, an eligible direct media interface/test asset and an Android test device are required. Keep undocumented third-party integration claims separate from supported interfaces and measured playback. If these prerequisites cannot be established for the selected list, record a source-list no-go rather than claiming success or starting speculative provider implementation.
