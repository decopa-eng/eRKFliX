# Expanded publisher recheck — 2026-12-23

Source-first research only. Nine candidate names (eight groups) were rechecked using targeted public search for publisher API/developer documentation. No application coding, APK download, media request or extraction, access-control circumvention, or Android execution.

| Candidate | New observation | Evidence limitation |
| --- | --- | --- |
| watched (group 40) | Publisher downloads page https://watched.cx/downloads retrieved and explicitly lists Android TV / Fire TV / Google TV and separate Android phone package, plus iOS. | Distribution claim only; no APK bytes, player engine, supported independent media API or playback verified. Update group 40 CATALOG to APP_DISTRIBUTION_CONFIRMED / ENGINE_UNKNOWN. |
| Movi47 (group 61) | Publisher Android phone page https://movi47.site/app advertises v1.2.0, Android 7+, 14.8 MB and published checksum. | Distinct from previously supplied TV v1.0.0 APK; new binary not inspected. Do not transfer prior static findings to another build. |
| HiveX (group 57) | Publisher changelog https://hivex.stream/collection describes source-dependent player engine loading and browser preference changes. | Browser implementation claim, not an independent supported media API. |
| Cno (group 62) | Indexed publisher catalog pages distinguish HD and 4K in titles. | Advertised labels, not measured resolution. |
| Flicx (group 62 member) | Third-party security/reputation scan https://gridinsoft.com/online-virus-scanner/url/fli-cx describes React/PWA behavior. | Secondary observation; no binary or source audit; does not prove absence of other interfaces. |
| Koddo (group 47) | Indexed catalog pages and third-party scan https://gridinsoft.com/online-virus-scanner/url/koddo-to. | No supported independent direct media contract established. |
| LE MOVIE (group 66) | Indexed catalog pages. | No supported independent direct media contract established. |
| Kaizoku (group 56) | Targeted search produced no relevant publisher media API documentation. | Search limitation, not proof of impossibility. |
| ZXCSTREAM (group 52) | Third-party reputation reports describe domain/site characteristics; https://tools.malwaretips.com/url-scan/zxcstream.com and https://reports.adguard.com/en/zxcstream.com/report.html have different risk assessments. | Not a security verdict, media API specification or playback proof. |

Nine names represent eight row groups because Cno and Flicx are grouped together. No group count change.

No relevant documented independent media contract was found in the returned results. Unrelated similarly named Hive advertising and enterprise streaming products are excluded. No new source admission. Native code evidence for CinemaOS and the previously supplied Movi47 TV APK remains separate. Combined 0/67 actual native UHD admissions. The new watched distribution observation is a concrete candidate for static compatibility review if its APK is supplied; even that would not prove a supported media contract or live playback. Do not equate app availability with authorization or source feasibility.