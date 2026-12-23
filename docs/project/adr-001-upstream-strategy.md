# VID-ADR-001 — Controlled upstream-based development

Owner approval: 2026-12-23. Product eRKVISION — BEYOND THE SCREEN. Canonical repository decopa-eng/eRKVision. The owner accepted the previously recommended five-part selection. This is a development strategy decision, not completed implementation or evidence that all requirements are met.

| Role | Approved selection |
| --- | --- |
| Primary application base | Ephyra — https://github.com/midasvo/ephyra, inspected revision ac1cf95ec391a6ebad946643bb712ac12f896b89 (GPL-3.0 repository metadata) |
| Premium playback reference | CinemaOS TV — https://github.com/cinema-os/CinemaOS-TV-App, inspected revision 8aadcf6f1d1c17c4391d569e0458a56d6dd62776 |
| Jellyfin compatibility reference | Official Jellyfin Android TV client — https://github.com/jellyfin/jellyfin-androidtv; Jellyfin only in current server scope |
| User interface | eRKVISION-specific phone and TV design, owner-approved brand assets |
| Missing functionality | Targeted new modules for household sync, remote, AI, translation, synchronization and other remaining approved features |

Use a single primary codebase and carefully reviewed compatible components rather than combining whole repositories. Verify provenance, dependency and license obligations before incorporating code. Preserve notices and upstream attribution. No unrelated Plex/Emby integration. Scope v1.1 and all 91 feature IDs remain unchanged, including mandatory original encoded audio passthrough to a compatible AVR. CinemaOS-level film/series catalog coverage is a target, not verified equivalence, and does not establish access to third-party streams. Use supported and authorized media interfaces only; no private resolver cloning or bypass. The source-first restriction and 0/67 original-source admission remain; upstream selection alone does not authorize application implementation before the applicable gates are resolved.

Next engineering tasks: pinned Ephyra gap matrix against 91 requirements, dependency provenance and native audio-output assessment, supported catalog/stream interface feasibility, then controlled baseline import when authorized and evidence permits. No upstream code imported, dependency adopted, APK built, source admitted or physical-device test completed in this decision.
