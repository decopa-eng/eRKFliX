# Source contract follow-up — 2026-12-23

Research-only continuation of the 38-entry source evidence matrix. No application or provider adapter code is introduced. VID-POL-001, no WebView, premium audio, and research-before-implementation remain unchanged.

## New direct GitHub API observations

| Repository | Result |
| --- | --- |
| p-stream/p-stream | archived=true; default branch production |
| p-stream/providers | HTTP 451, repository access blocked; GitHub response identifies DMCA, created_at 2026-03-17T22:11:34Z |
| p-stream/providers-api | archived=false; default branch dev |
| thingfoil/providers | archived=false; default branch production |
| xp-technologies-dev/p-stream | archived=true; default branch production |

The 451 restriction was not bypassed. A non-archived repository does not establish maintenance activity, authorized media access or actual playback. The public native-target documentation establishes a general player architecture, not a verified candidate integration. The original provider library's unavailability and frontend archival are maintenance risks, not measured playback failures.

## Focused public documentation searches

- RiveStream: search indexes for both www.rivestream.app/embed/docs and watch.rivestream.app/embed/docs (crawled today) mention stream/download API documentation. Direct retrieval of both pages failed. Therefore keep DOC_PARTIAL; no contract or response payload verified. Do not mistake the similarly named Riva Stream (rivastream.com) for this provider.
- Nexa: recent public developer/user discussion describes Android TV app usage. This is community evidence only; no verified player engine, third-party contract or measured UHD output. Keep APP_CLAIM. The similarly named Nexa IPTV player is unrelated and was not counted as corroboration.
- Reelix: a publisher page states that it links to third-party hosted media and uses TMDB. This confirms metadata usage and a third-party media model, not a native media API. Keep CATALOG with supplemental metadata observation.
- CorsFlix: indexed publisher page states that its domain changed and describes browser-stored watch history and multiple servers. This is domain-churn evidence, not proof of a stable interface. Keep CATALOG with a domain-churn flag; no alternative domain was tested for playback.
- Cuebox, Sleepy, Vuflix: targeted public API/open-source documentation searches did not establish a publisher-documented direct media contract. No categorical impossibility finding. Some results were third-party reputation or domain records; these cannot establish native compatibility or safety.

References (public documentation or discussion, not playback evidence):
- https://thingfoil.github.io/providers/essentials/targets/
- https://github.com/p-stream/p-stream
- https://github.com/xp-technologies-dev/p-stream
- https://www.rivestream.app/embed/docs
- https://watch.rivestream.app/embed/docs
- https://github.com/fmhy/FMHY/wiki/Streaming
- https://github.com/fmhy/FMHY/wiki/Stream-Site-Grading

## Decision and limits

No direct media contract suitable for a third-party native player was established for the focused candidates. No stream retrieval, protected endpoint inspection, APK inspection, Android run or actual 2160p/HDR/Atmos verification took place in this pass. The 38-entry baseline and all original evidence classes remain intact; the notes above refine risks rather than assign a new pass/fail classification.

Current metrics: 0/38 confirmed native 2160p, 0 verified candidate HDR/Atmos output, 0 candidate Android playback tests. Research gate remains OPEN/BLOCKED, not passed. A working direct media contract and eligible test asset plus an Android device remain prerequisites. Repeated public-document searches without newly available documentation should not be reported as advancing playback verification. If no eligible source can be established, the project must record a no-go for the original source list rather than start an unsupported implementation. No application coding.
