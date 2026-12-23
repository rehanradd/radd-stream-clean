# APK size + codec pack (23 Dec 2026)

## Honest breakdown (96 MB debug universal APK)
- CI artifact app-debug-apk: 96,250,245 bytes (run 51138786750);
  latest e8c0f4c artifact 96,414,069 bytes. Debug = no minify,
  all 4 ABIs in one file.
- Native lib/ was 5.7 MB before NextLib FFmpeg, 55 MB after
  (build.gradle.kts note, commit 1a88db0a): about 49 MB is FFmpeg
  across 4 ABIs, about 13 MB native total on arm64 alone.
- Assets in repo 892 KB, res 1.6 MB: not the problem.
- Rest is dex (Compose/Media3/Cast/Firebase/icons) unminified in
  debug; release minify+shrink already configured.

## Path to base ~30 MB + pack (no fake cut yet)
1. Ship per-ABI release APK (splits already in build file,
   -PabiSplits=true): arm64 phone stops carrying 3 other ABIs.
   Estimated saving about 36-42 MB of the 55 MB native total.
2. Move NextLib FFmpeg AAR out of base into signed codec pack
   (arm64 pack roughly 10-13 MB): base drops by that amount.
3. Release minify/shrink (already on for release) vs debug.
   Together these make ~30 MB base plausible; exact number only
   after a release split build is measured. 20-25 MB would need
   dex cuts too (icons-extended, Cast, Firebase) - not promised.

## Implemented now
- Config decode: codec_pack_enabled/version/url/sha256/size_mb/
  signature (https + sha format validated).
- Checker every start: missing->download, old->update,
  corrupt->repair, present/bundled->no request, 6h retry gap.
- Background worker: resume (Range), verify size+SHA-256+
  signature (fail closed when signature supplied, key pin pending),
  app usable, simple setup text, Settings Delete/Repair,
  unsupported-format waiting message text, no crash path.
- Bundled decoder still ships today, so checker returns NONE.

## Exact remaining native step
Publish per-ABI signed pack containing the NextLib .so files,
pin Ed25519 public key in CodecPackWorker, remove nextlib dep
from base (or flavor it), load pack .so via System.load from
private dir before NextRenderersFactory reflection, prove
AC-3/E-AC-3/DTS playback on device, measure release split APK.
Until then no size cut is claimed.
