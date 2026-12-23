# eRKVISION — pinned baseline import handoff

Date: 2026-12-23. Owner requested continuation following proposal to separate source admission from foundation work. Preparation is limited to a preserved upstream reference branch and original branding; not an application implementation, release or waiver of source acceptance. Source admission remains 0/67. The existing source-first gate still applies to media integration; no independent source is admitted.

## Package

Conversation artifact: eRKVISION-bootstrap.zip. SHA-256: 35fecc28d5b6067666870ef67832fcc7f513a3fbf91dd237b84d626cf3fb60e7. Contains import_erkvision.py (SHA-256 991b5844b98bffd8c36c40dabc4e271bad5418c1602866173a670ad5480785c9) and the two approved, byte-identical PNG masters. This document records the package, not a claim that its binaries reside in GitHub.

Prerequisites: Python 3, Git with configured author identity, authenticated GitHub push permission and working network. Extract all three files together and run `python import_erkvision.py` in that directory. No token embedded or requested by script; use normal Git credentials.

The script clones the current main into a temporary folder, checks no pre-existing development/ephyra-base branch, fetches Ephyra revision ac1cf95ec391a6ebad946643bb712ac12f896b89, validates tree 46f634ac57814830e3aca82051ae2c19cf842586 and presence of LICENSE. Validates both original PNG hashes and dimensions, updates branding README and root image links. Builds an exact upstream/ephyra subtree with both project and upstream commit parents, keeping upstream workflows nested and inactive. Pushes the branding commit to main and imported commit to development/ephyra-base via one non-force atomic push; verifies both remote refs. Refuses unexpected branding state, differing existing assets, wrong pinned tree and an existing development branch. Temporary clone is removed on exit. No builds, code execution from the imported tree, CI workflow activation or source integration. Existing GitHub branch restrictions may reject push; stop and inspect, do not force. Historical documentation remains intact.

## Actual validation

Local Git 2.47.3, synthetic upstream/origin repositories, real approved PNG files. Passed: SHA-256 and dimensions checks; wrong upstream tree rejection with main unchanged; successful atomic two-ref local push; exact imported subtree and upstream parent; branding files and README links verified; no active root workflow introduced; repeated branch import refused. These tests are local fixture evidence only, not Windows, live GitHub or Android runtime validation.

Current blocker: direct git ls-remote to github.com failed DNS resolution; connected GitHub API exposes text and blob operations but does not bridge original local binary bytes or perform a full upstream clone. No live import, logo upload, APK or upstream code adaptation completed. Owner-side one-command package is the minimal remaining network-dependent action if this restriction persists. After execution, inspect actual refs and validate both PNGs and upstream tree before considering import complete.
