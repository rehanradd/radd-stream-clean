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

## Lane2 update 23 Dec 2026 ~06:15 PKT — pack v1 real, download fixed
- User download was Dec 19 APK (96,208,789B, sha 448bdcd8...). Replaced
  with latest green APK4182 (run 186, commit 0180ecf, 96,495,849B,
  sha256 0b52ec15282b2db0e0f34baa1201b71ea940fea66038c18f82aee7d5509730ee),
  chmod 644, download-back from https://code-radd.ccwu.cc/download
  SHA matches. Versioned /download/radd-stream-4182.apk: origin 200
  SHA match after Caddy rewrite fix; Cloudflare cached the earlier 404
  as immutable — needs CF purge, main /download unaffected.
- Codec pack v1 built from APK4182 NextLib .so set (7 libs/ABI),
  Ed25519-signed over SHA-256 hex, pubkey pinned in CodecPackWorker,
  private key Frankfurt ~/private/codec-pack (700/600, outside git).
  Hosted https://code-radd.ccwu.cc/codec/codec-pack-v1-<abi>.zip
  arm64-v8a 5,922,895B sha 95e61e5999339302232d5735fc4b066ea189ef736f34d814f5fd550b98d7b85a
  armeabi-v7a 5,699,997B sha 343ac4e7d16f9efe425c28dea6338f306c93008d30f998beabcb3555b06a26f6
  x86 6,193,930B sha abfce92de02c3a9b24c6a85646911d19e60ac9e2aee01d7e75a3ef17c0dd3923
  x86_64 6,889,959B sha 75c6fbd80b67069d65ed3642840ca5a0181f910adc76a6396885980196b363e7
  Signatures verified with openssl; arm64 download-back SHA matches.
- Panel: codec_pack_signature field added (backend), arm64 pack
  URL/version/sha/size/signature set in panel, enabled stays OFF:
  pack native loading (unzip + System.load) is not in the app yet and
  panel has one URL (no per-ABI selection), so ON would download a
  .bin nothing loads. Bundled decoder still ships; checker = NONE.
- Size measure: CI dispatch-only `size-measure` job builds release
  minify+shrink per-ABI splits bundled vs -PcodecPackBase=true
  (no NextLib). Debug arithmetic: arm64 split 52,563,069B; minus
  FFmpeg 39,409,893B; release minify must cut ~9.4MB dex/res for 30MB.
- Measured CI Size Measure run 51218071213 (success, unsigned release,
  minify+shrink, per-ABI splits): bundled arm64 23,870,941B,
  v7a 22,624,279B, x86 25,359,375B, x86_64 28,022,682B — every split
  already under 30MB with FFmpeg bundled. Codec-base
  (-PcodecPackBase=true, .so excluded, classes kept): arm64
  10,644,405B, v7a 10,641,713B, x86 10,642,429B, x86_64 10,643,511B.
  So 30MB proof: base 10.6MB + arm64 pack 5.92MB = 16.6MB total,
  or bundled split alone 23.9MB. Signing adds only KBs.
  Compile-time truth: RaddRenderersFactory extends
  NextRenderersFactory, so removing the AAR breaks compile; base
  must keep NextLib classes, pack delivers only .so.
- Download updated again to newer green APK4192 (CI run 196,
  commit 2ad91d5, 96,545,001B, sha256
  318ceefb9f8792812ab067f4d9696356e4ebad0e75448f2b096933d7dd05cb5c),
  /download + /download/radd-stream-4192.apk download-back SHA match.
  Panel apk_update still points at 4182 GitHub release (release lane).

## Lane1 update 23 Dec 2026 ~06:55 PKT — unzip + System.load + per-ABI
- Flaws fixed: worker downloaded a .bin nothing loaded; one arm64
  URL for every ABI; FfmpegSupport lazy probe could cache NextLib
  isAvailable=false before a pack load; java.security Ed25519 is
  API 33+ so signed packs could never install on older phones.
- App: codec.packs{abi:{url,size,sha,signature}} wire, selection by
  Build.SUPPORTED_ABIS (legacy single pack fallback only when no
  per-ABI packs and its URL does not name a different ABI), worker
  Range-resume download, exact size + SHA-256 + Ed25519 verify
  (platform, else pure-Kotlin RFC 8032 verify), safe unzip (only
  the 7 known libs, pack.json abi match, traversal/extra/missing/
  oversize refused), atomic staging swap, manifest + markers,
  System.load in DT_NEEDED order from Application.onCreate (before
  any NextLib probe) and again before PlaybackService renderers.
  Settings Delete/Repair unchanged (delete + enqueue); loaded libs
  stay loaded until restart, stated in code.
- Panel/backend: per-ABI URL/sha/size/signature fields for all 4
  ABIs, half pack refused per ABI, ON refused unless version + all
  4 ABI packs complete, codec.packs served in remote-config.
- Pack v1 proof rechecked: 4/4 zip SHA-256 match packs-v1.json,
  4/4 Ed25519 signatures verify, public download-back SHA match.
- Panel stays OFF honest: shipped APK still bundles FFmpeg, and
  pack-only AC-3/E-AC-3/DTS playback has no device proof yet
  (Limrun lane owns that). ON only after codec-base APK + device
  proof; checker returns NONE while bundled decoder is present.
