# Parallel research III — UHD reference assets and cinema dimensions

Date: 2026-12-23. Research only. Preserve VID-POL-001, zero WebView, premium audio and research-before-application-implementation. Original 38-source feasibility remains a separate gate.

## New verified repository evidence

Repository https://github.com/renesas-rz/media, immutable commit fd3241d805004ed4ed1bb1a882adcf34989207de. GitHub REST recursive tree retrieved; Big_Buck_Bunny/README.md blob 1977fbbefe6ca28fdbeaab2e6aebb79bd8e07d06 inspected. It describes CC BY 3.0 attribution and commands used to generate 30-second clips from Blender's original release.

| Path relative to Big_Buck_Bunny/ | Bytes from Git tree | Blob SHA | Documented format |
| --- | ---: | --- | --- |
| bbb_sunflower_h265_2160p_15fps_30s.mp4 | 16627612 | 8352911e2d0d1fc9908ca744a71c3e1783bd7c5e | HEVC UHD 15 fps |
| bbb_sunflower_h265_2160p_30fps_30s.mp4 | 18099711 | 03c7189509c0f604defe694dee7297febbd61f6f | HEVC UHD 30 fps |
| big_buck_bunny_1080p_30fps_30s.mp4 | 19068285 | 7ca4b39db66987bebe1f8c98aafe5d924c6564c3 | AVC FHD 30 fps |

Tree metadata establishes stored blob presence and recorded size, not successful retrieval, independent codec measurements, decoder support, or playback. A local curl HEAD request to the pinned 30 fps HEVC raw GitHub file failed with exit 6 (Could not resolve host: raw.githubusercontent.com). ffprobe is present; adb was not found on PATH. No media bytes decoded. The 30-second fixtures cannot satisfy a continuous 120-second gate. No audio or HDR properties inferred from filenames.

## Additional open-film evidence

- https://peach.blender.org/download/ — producer identifies newer 4K/HFR release directory. AMD EDF recipe https://layers.edf.amd.com/layerindex/recipe/12409/ indexed description names a 3840x2160 60 fps sample; full recipe retrieval failed. Blender release directory https://download.blender.org/demo/movies/BBB/ also inaccessible through web retrieval. No media download.
- https://commons.wikimedia.org/wiki/File:Big_Buck_Bunny_4K.webm — indexed original file metadata: 4000x2250, VP8/Vorbis, 10m35s, CC BY 3.0. Not a measured native playback result.
- https://commons.wikimedia.org/wiki/File:Tears_of_Steel_in_4k_-_Official_Blender_Foundation_release.webm — indexed original file metadata: 3840x1714, VP8/Vorbis, 12m14s; opened file page with license information. Blender project https://mango.blender.org/about/ describes open-film attribution and cinema format. The producer's Dolby 5.1 production statement does not prove this WebM has surround audio.
- Prior Singularity 4K HDR fixture candidate remains untested; no Atmos assumption.

## API validation attempt

MediaWiki TimedMediaHandler documentation https://www.mediawiki.org/wiki/Extension:TimedMediaHandler/API confirms videoinfo provides derivative formats, dimensions and timed text metadata. The documented timedtext operation is marked internal/unstable, so do not make a long-term API dependency on it without validation. An attempted public Commons videoinfo query for File:Big_Buck_Bunny_4K.webm could not be retrieved by the web tool. No live JSON payload obtained. This is a retrieval limitation, not an API outage or proof of a failed contract.

## Proposed correction to future quality classification

The current research-only Media3 log summarizer checks exact 3840x2160. Keep this as a strict full-UHD reference fixture gate. For cinema content, separately record exact coded and rendered dimensions, sample/pixel aspect ratio, rotation, crop and original master provenance if known. Distinguish full UHD 3840x2160, DCI 4096x2160, 4K-width cropped cinema (e.g. 3840x1714), above-UHD formats and lower resolutions. Width alone is insufficient for validating native source quality or excluding upscaled images. Do not silently broaden the already-agreed full UHD verification metric. Classify cropped variants independently and require user/device evidence before admission. No application or diagnostic code changed in this pass.

## Decision

New tangible open-media reference files identified via Git tree metadata; no binary retrieval or live API response demonstrated. Open-platform and original FMHY Android playback remain unverified; confirmed original native 2160p remains 0/38, candidate Atmos/HDR remains 0. Open media examples are reference assets, not replacements for the original commercial catalog goal. Next useful evidence requires accessible media and Android hardware; further repeated documentation searches do not close the source gate. No app coding, dependencies, APK, CI, or extraction implementation.
