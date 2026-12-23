# Source evidence decision — 2026-12-23

Research-only continuation. Owner-approved personal-use scope VID-POL-001, zero WebView, real 4K, premium audio, and research-before-application-coding remain unchanged.

## New primary source evidence: FMHY scoring

The current Stream Site Grading page (https://github.com/fmhy/FMHY/wiki/Stream-Site-Grading) displayed an edit date of 2026-12-23 and 2417 revisions when retrieved. The nine criteria concern content including 1080p, adjustable quality and subtitles, source failover, episode progression, UI, watchlists, discovery, redirect ads, mobile usability and a custom player. The aggregator star threshold is 18/18 for consideration. No mandatory direct native API, measured 2160p, Dolby Vision, immersive audio or Android playback criterion appears in those nine criteria.

Correction to prior interpretation: a 1080p grading entry and a 4K inventory label are not inherently contradictory; the grading criterion does not establish a maximum resolution. Neither establishes measured native UHD. Do not use stars as source admission evidence.

## Pinned RiveStream Android TV client inspection

Third-party repository: https://github.com/emejulucodes/RiveStream-androidTV-App
Commit: ca31f2c737ce148f29f9948cd05b02561dc6a8e5

| File | Git blob SHA | Observation |
| --- | --- | --- |
| pubspec.yaml | a5c1bb672690758f4f3fd4bb62ca0902170c2693 | flutter_inappwebview dependency ^6.1.5 |
| lib/widgets/tv_webview.dart | bbd9e30122274a7cf6ff60f1665dbab9e11e8042 | imports flutter_inappwebview and constructs InAppWebView |
| lib/screens/home_shell.dart | 86de7fefaee3096b974c9d88dfecdd204fa7836d | uses TvWebView and InAppWebViewController |

These are directly retrieved source files at the pinned commit, not a device execution or a whole-repository audit. The current third-party client architecture does not satisfy zero WebView. This exclusion applies to that client, not to every possible interface of the RiveStream service.

## Source contract recheck

The search index for https://www.rivestream.app/embed/docs still mentions API and download capabilities; direct retrieval returned an inaccessible-page error. The indexed alternate documentation at https://watch.rivestream.app/embed/docs also mentions embed and stream/download capabilities. No new validated API response was retrieved. A related public Rive web project README describes Next.js and server-side APIs; this does not establish a stable publisher-supported direct media contract. No access-control circumvention or media extraction performed.

The original matrix remains unchanged: 5 documented embed interfaces, 1 metadata-only, 1 explicit integration restriction, 8 unreachable, 10 limited, 3 automated challenges, 6 catalog observations, 1 partial documentation, 1 native architecture claim, 1 native app claim and 1 moved domain. These counts total 38. Classes describe prior observations, not an exhaustive proof of impossibility or a current availability census.

## Evidence-based research disposition

- Original 38 candidates admitted for implementation: 0.
- Original candidates with measured native 2160p: 0/38.
- Candidate Android phone/TV playback, HDR and Atmos confirmation: none.
- Documented independent open-media interfaces (not equivalent commercial catalogs): Internet Archive, Wikimedia Commons, PeerTube and Jellyfin.
- Current decision: **NO-GO for original-source application implementation on available evidence; research remains BLOCKED, not passed.** This is not a declaration that all 38 are technically impossible.
- Keep all candidate observations and earlier codec/reference tests separate. No new Android device tests, media retrieval, application code, dependency adoption or APK in this pass.
- Reopen source admission when a new documented direct media interface and eligible test asset become available. Reference playback on an Android device can independently close player capability gates, but cannot establish original-source feasibility.
- Do not spend further rounds repeating identical searches without a changed input. A verified eligible media source and usable Android test environment are concrete next prerequisites. Prior environment limitations were not retested in this pass.
