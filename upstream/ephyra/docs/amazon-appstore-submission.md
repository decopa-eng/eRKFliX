# Amazon Appstore submission kit

Draft listing copy and fields for Ephyra's first submission. The background and decisions are in
`docs/amazon-appstore.md`.
This is a manual submission checklist, not evidence that the account, submission or listing is
ready. Console labels can change; follow Amazon's
[current submission guide](https://developer.amazon.com/docs/app-submission/submitting-apps-to-amazon-appstore).

Start with *Add a New App* in the Developer Console. The current workflow separates *App Setup*
(general information, listing, pricing, policies) from *Release Tracks* (binaries, device
targeting and submission). The sections below group the material to prepare; follow the current
console order.

## Before you start

- **Company profile** (*Settings → Company Profile*): the developer name shown on the listing and
  the support contact. Suggested website: `https://github.com/midasvo/ephyra/issues`.
- **Release and device scope:** choose a tested stable release and record the tag, version codes
  and supported devices. The example below uses v2.10.0 (published 2026-12-03); it is not an
  instruction to submit it without testing. These two APKs exclude 64-bit-only devices; settle
  the ABI strategy in `docs/amazon-appstore.md` before promising broader coverage.
- **APKs:** download only the two `libre` APKs for that scope:

  ```bash
  gh release download v2.10.0 --repo midasvo/ephyra \
    --pattern "ephyra-v2.10.0-libre-armeabi-v7a.apk" \
    --pattern "ephyra-v2.10.0-libre-tv-armeabi-v7a.apk" --dir amazon-upload
  ```

  | File | For | versionCode |
  |---|---|---|
  | `ephyra-v2.10.0-libre-tv-armeabi-v7a.apk` | Fire TV | 2100001 |
  | `ephyra-v2.10.0-libre-armeabi-v7a.apk` | Fire tablets | 2100000 |

- **Images** in `images/branding/ephyra/` (from `make-ephyra.sh`), and the screenshots in
  `images/amazon/`.

## Step 1: Upload your app file

| Field | Value |
|---|---|
| App files | Drop both APKs, one at a time |
| Apply Amazon DRM? | No |
| App title | Ephyra |
| App SKU | `ephyra` |
| App category | Movies & TV (closest video category) |
| Language support | English (add more once the listing is translated) |
| Public key / IAP | Not needed: no Appstore SDK or in-app purchases |

## Step 2: Target your app

**Supported devices.** Amazon doesn't split devices between APKs on its own, and two APKs can't
both claim a device. Set:

- `ephyra-v2.10.0-libre-tv-armeabi-v7a.apk`: tested, compatible Fire OS TV devices, no tablets or Vega OS devices.
- `ephyra-v2.10.0-libre-armeabi-v7a.apk`: tested, compatible Fire tablets, no Fire TV.
- Amazon Automotive: off for both.

Fire OS 7 devices are only offered from the first release with minSdk 28 (#675). Leave any device
the manifest greys out.

| Section | Answer |
|---|---|
| Availability | Maintainer selects countries for the intended release |
| Target audience | Not directed at children; review Amazon's current questionnaire |
| Content rating | Complete the current questionnaire for the app and accessible content; do not default every category to None. Ephyra is a media client requiring a Jellyfin server login, with no ads or in-app purchases |
| Collects or transfers user data? | Review `site/privacy.html` on the selected release: credentials and playback data go to Jellyfin; optional ratings send media IDs and the user's key to MDBList. Review Amazon's wrapper too, then answer the form's actual definitions |
| Privacy policy URL (if asked) | https://midasvo.nl/ephyra/privacy.html |

## Step 3: Appstore details

**Pricing:** Free.

**Display title:**

```
Ephyra for Jellyfin
```

**Short description** (Fire TV shows the first 200 characters):

```
Watch movies and series from your own Jellyfin server, with subtitle styling, intro skipping and controls built for your remote or touch screen. Downloads are available on Fire tablets.
```

**Long description** (max 4,000 characters):

```
Ephyra is a native Jellyfin client for TVs, tablets and phones, and a community-driven fork of Findroid. Browse and play the movies and series on your Jellyfin server with an interface built for the remote and for touch.

To use this app you need a Jellyfin server. Jellyfin is free, open-source media server software that you run yourself.

What Ephyra offers:
- On Fire tablets: resumable downloads with quality selection, bulk downloads and Smart Downloads
- Dolby Vision direct play on compatible hardware, with broad audio codec support
- Video quality and version picker during playback
- Subtitle styling (colours, size, fonts) and wide format support (PGS, VobSub, SSA/ASS)
- Audio and subtitle choices remembered per series
- Chapter list and intro and outro skipping
- On Fire tablets: background audio playback
- Hide-watched filter; on Fire tablets, downloaded items play when the server is unreachable

Ephyra has no ads or developer analytics. It connects to your Jellyfin server. Optional external ratings connect to MDBList using your own key; this is off by default. See the privacy policy for details.

Based on Findroid by Jarne Demeulemeester. Ephyra is open source: github.com/midasvo/ephyra
```

**Product feature bullets** (one per line):

```
Native app for your own Jellyfin server
Download movies and episodes on Fire tablets to watch without the server
Dolby Vision on compatible hardware, with broad audio and subtitle support
Skip intros and outros, with chapters and per-series track memory
No ads or developer analytics; optional external ratings are off by default
```

**Keywords:**

```
jellyfin, media server, home media, movies, tv shows, video player, offline, self-hosted
```

**Images and videos:**

| Asset | File | Status |
|---|---|---|
| Tablet small icon, 114×114 | `images/branding/ephyra/ephyra-icon-114.png` | Ready |
| Tablet large icon, 512×512 | `images/branding/ephyra/ephyra-icon.png` | Ready |
| Tablet promotional image, 1024×500 (optional) | `images/branding/ephyra/ephyra-feature-graphic.png` | Ready |
| Tablet screenshots, 3–10 | `images/amazon/tablet/*.jpg` (4) | Ready |
| Fire TV app icon, 1280×720 | `images/branding/ephyra/ephyra-firetv-icon.png` | Ready |
| Fire TV background, 1920×1080 | `images/branding/ephyra/ephyra-firetv-background.png` | Ready |
| Fire TV screenshots, 3–10 at 1920×1080 | `images/amazon/firetv/*.jpg` (5) | Ready |

Keep the Fire TV background free of logos and titles, as required by
[Amazon's image guidelines](https://developer.amazon.com/docs/app-submission/add-store-listing-information).
The separate Fire TV app icon carries the mark and wordmark.

## Step 4: Review and submit

| Field | Value |
|---|---|
| When to publish | Maintainer chooses the publication timing |
| Testing instructions | See below |
| Export compliance | Maintainer reviews the current declaration for the app and bundled libraries before certifying |

**Testing instructions:**

```
Ephyra is a client for Jellyfin, a self-hosted media server, so it needs a server to sign in to. Please use the public Jellyfin demo server:

Server address: https://demo.jellyfin.org/stable
Username: demo
Password: (leave empty)

On the first screen, enter the server address, then pick the "demo" user and sign in with an empty password. The demo server only contains public-domain films.
```

Before submitting, recheck the reviewer login, supported devices, listing claims and screenshots
against the selected release, and record the Fire TV/Fire tablet test results. The screenshots
below are from v2.1.0, so their presence alone does not establish that they match the chosen
release. Submit after the maintainer has completed the account and compliance fields.
Record the submission ID and later review/live status separately; this kit establishes none
of those statuses.

## Screenshots

`images/amazon/` holds the screenshots, taken with v2.1.0 on the Jellyfin demo server
(`demo.jellyfin.org/stable`, user `demo`, no password), which only has public-domain and
free-culture films. Other artwork risks an IP rejection (`docs/play-store.md`).

- **Fire TV** (`firetv/`, 1920×1080): home, a film's page, the movie library, a season, the player.
  Taken on an Android TV emulator at 1080p.
- **Tablets** (`tablet/`): home, the movie library and a film's page at 1920×1080, the player at
  1920×1200. Taken on a Pixel Tablet emulator (2560×1600, dark theme). The first three are cropped
  to 16:9 to drop the status bar and taskbar, then scaled down.

To retake them, sign in on throwaway emulators, capture with `adb shell screencap`, and convert to
JPG without transparency. In the v2.1.0 capture flow, the D-pad did not leave the username field: use
Tab (`adb shell input keyevent TAB`) to reach Login.
