# APK size + codec pack (23 Dec 2026, Lane3 exact audit)

## Exact breakdown — live universal debug APK
File measured: `/var/www/download/radd-stream.apk`
**96,208,789 bytes (96.21 MB)**, 1,638 entries. Native `.so` are
stored uncompressed in the APK; dex/res/assets below are compressed
sizes inside the file.

| Part | Compressed bytes | MiB |
|---|---:|---:|
| dex (21 files, debug, no minify) | 34,455,910 | 32.86 |
| lib/x86_64 (9 .so) | 17,346,544 | 16.54 |
| lib/x86 (9 .so) | 14,679,036 | 14.00 |
| lib/arm64-v8a (9 .so) | 13,170,240 | 12.56 |
| lib/armeabi-v7a (9 .so) | 11,907,200 | 11.36 |
| resources.arsc | 1,959,192 | 1.87 |
| res/ (1,376 files) | 1,163,992 | 1.11 |
| assets/ (48 files) | 827,793 | 0.79 |
| META-INF + misc | ~86,800 | 0.08 |

Native total = **57,103,020 bytes (59% of APK)**. FFmpeg set
(libavcodec+libavformat+libavutil+libswscale+libswresample+libass
+libmedia3ext) per ABI, raw in APK / zlib-9 pack estimate:

| ABI | FFmpeg raw | Pack download est. |
|---|---:|---:|
| arm64-v8a | 13,153,176 | 5,911,900 |
| armeabi-v7a | 11,895,560 | 5,688,390 |
| x86 | 14,665,576 | 6,166,321 |
| x86_64 | 17,330,216 | 6,856,531 |

Non-FFmpeg native on arm64 is only 17,064 bytes. Assets/res are
not the problem. Biggest single files: classes.dex 10,690,907
compressed (42,105,992 raw), lib/x86_64/libavcodec.so 8,710,480,
classes18.dex 6,910,260, lib/arm64-v8a/libavcodec.so 5,703,968.

## Exact path to ~30 MB base + pack — honest feasibility
Arithmetic from the measured file (decimal MB):
1. Universal debug today: **96.21 MB**
2. arm64-only (drop x86/x86_64/v7 native, −43.93 MB): **52.28 MB**
   (per-ABI splits already exist: `-PabiSplits=true`, release only)
3. Move arm64 FFmpeg to codec pack (−13.15 MB): **39.12 MB**
   — still debug dex (34.46 MB compressed) + res/assets/arsc ~3.95 MB
4. Release minify+shrink (already configured for release) must cut
   dex+res by ~9.1 MB (~24%) to reach **~30 MB base**.

Verdict: **~30 MB base is plausible, not proven.** It needs all
three steps together; no single step gets there. Exact number only
after a release arm64 split build without the NextLib dependency is
measured on CI. 20–25 MB would additionally need dex cuts
(icons-extended, Cast, Firebase) — not promised.
Codec pack download for a normal arm64 phone: **~5.9 MB**
(13.15 MB installed), not 10–13 MB — `.so` compress well in a zip.

## Implemented (app)
- Panel truth: server serves structured `codec{}` and strips flat
  `codec_*` from `control{}`; app now decodes `codec{}` (enabled,
  rollout %, Wi-Fi only, pack version/url/exact size bytes/sha256/
  signature, setup + waiting text). Flat keys remain fallback.
- Checker every start (MainActivity) + on decoding failure with no
  bundled FFmpeg (PlaybackService): missing→download, old→update,
  corrupt (wrong exact size / stored-sha mismatch)→repair,
  present+verified or bundled→no request. Rollout % gate by stable
  local install bucket. App stays usable; simple setup text.
- Worker: background (WorkManager, unmetered if Wi-Fi-only),
  Range resume, download capped at exact panel size, verify exact
  size + SHA-256 + Ed25519 signature when supplied (fail closed:
  no pinned key yet = signed pack will not install until the key is
  pinned in `CodecPackWorker.PINNED_PUBLIC_KEY_B64`), exponential
  backoff retry, last-attempt stamp feeds the 6 h checker gap.
  No sha256 from panel = never download (unverifiable).
- Light start check: version file + exact size + stored sha
  (written only after full verify at install). Same-size bit-rot
  is caught by worker verify / Settings Repair, not every start.
- Settings: status text, Delete, Repair (honest toast when pack
  is off/unconfigured).

## Panel (backend, already live in code)
`/admin/branding-config`: codec on/off, rollout %, auto-background,
first-setup-only, Wi-Fi only, pack version, https .zip URL, sha256,
exact size bytes, setup/waiting/ready/failed/prompt texts.
Half a pack (URL without sha/size/version) is refused; ON without
a real pack is refused. **Gap: no panel signature field yet** —
app accepts `pack_signature` in `codec{}`; backend field + serve
is the remaining panel step (shared `catalog_api.py` was being
edited by another lane at audit time, so not touched here).

## Exact remaining native step (no size cut claimed until done)
1. Publish per-ABI signed pack zip with the NextLib `.so` files,
   pin Ed25519 public key, set panel version/URL/sha/size/signature.
2. Remove/flavor `nextlib-media3ext` out of base; load pack `.so`
   via `System.load` from private dir before NextRenderersFactory.
3. Prove AC-3/E-AC-3/DTS playback on device with pack-only build.
4. Measure release arm64 split APK on CI; only then claim ~30 MB.
Until then bundled decoder ships and checker returns NONE.
