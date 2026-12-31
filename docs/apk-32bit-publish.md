# 32-bit (armeabi-v7a) APK — publish truth

## What exists

- Release builds split per ABI (`-PabiSplits=true`, `App/app/build.gradle.kts`):
  `arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`, no universal release APK.
  Same versionCode on every split (direct download, not Play multi-APK).
- Android CI job `release-arm64` uploads both
  `app-release-arm64-apk` and `app-release-armeabi-v7a-apk` artifacts and
  gates both: ABI-pure native libs, ELF class/machine, one signer cert
  for both, < 30 MiB each, SHA-256 in the step summary.
- Signing: real release key when the four `KEYSTORE_*`/`KEY_*` secrets
  are set; otherwise interim debug signing, which the CI summary now
  labels NOT PUBLISHABLE. Never publish an interim artifact.
- `minSdk = 24`: a 32-bit phone needs **Android 7.0+**. 32-bit phones on
  Android 5/6 cannot install any split — say this wherever the 32-bit
  link is shared; it is not an APK defect.

## Download links (Frankfurt, `/var/www/download`)

| Link | File served | Who it installs on |
|---|---|---|
| `/download`, `/download/`, `/download/radd-stream.apk` | `radd-stream.apk` = **arm64-v8a only** | 64-bit phones only |
| `/download/radd-stream-latest-armeabi-v7a.apk` | latest armeabi-v7a split | 32-bit Android 7+ phones |
| `/download/radd-stream-<sha>-armeabi-v7a.apk` | that build's v7a split | 32-bit Android 7+ phones |
| `/download/radd-stream-<sha>-arm64.apk` | that build's arm64 split | 64-bit phones |

There is no download *page* with an ABI choice: `/download` is the
arm64 file itself, so a 32-bit user tapping the shared link gets
`INSTALL_FAILED_NO_MATCHING_ABIS`. Share the v7a link explicitly for
32-bit phones. In-app update notices now rewrite the panel's single
arm64 URL to the v7a split on 32-bit-only phones
(`AppUpdate.abiMatchedUrl`), provided the publisher keeps the
`-latest-armeabi-v7a.apk` / `-<sha>-armeabi-v7a.apk` files beside the
arm64 ones — that pairing is part of publishing, not optional.

## Known server-side flaw (integrator, Frankfurt Caddy)

`handle_path /download/*` forces
`Content-Disposition: attachment; filename=radd-stream.apk` on every
file, so the v7a APK also downloads as `radd-stream.apk` and can
overwrite/confuse the arm64 file in a user's Downloads folder. Fix in
that block only (generic `/download` handlers keep their name):

```
header Content-Disposition "attachment; filename={path.file}"
```

## Publish checklist (single publisher, `scripts/publish_lock.sh`)

1. CI green on the exact tip; both split artifacts from that run.
2. Place arm64 **and** armeabi-v7a versioned files, then flip
   `radd-stream.apk`, `radd-stream-latest-arm64.apk` and
   `radd-stream-latest-armeabi-v7a.apk` to the same build.
3. Verify both: size + SHA-256 download-back, `lib/<abi>/` purity,
   same signer cert on both, versionCode above the previous publish.
4. Panel `apk_update_*` names the arm64 file/size; the app derives
   the v7a URL itself. Keep the previous build's files as rollback.
5. Device proof on a real 32-bit Android 7+ phone is still owed —
   x86_64 emulators cannot install/run the v7a split as proof.
