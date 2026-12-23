# Script + helper safety (23 Dec 2026)

## Helper: simple on/off
- Default OFF. Two switches only: admin master (`helper_mode_enabled=1`)
  and user consent in Settings (visible, off anytime).
- Schedule from admin probe frequency: daily / weekly / monthly.
- Works on Wi-Fi and mobile data. No Wi-Fi, battery, charging or
  pause gates. No personal data probed or reported; counters are
  size/time/result only.
- Harmful scripts refused: 11-API whitelist, unknown API rejected.

## Script caps (enforced in ScriptSafety + tests)
64 KB script cap, 50 ms timeout, 8 MB memory cap declared to a future
engine (today bounded by script + 16 KB output + 32 action caps),
one task at a time, daily task/time/data budget, crash/timeout auto
kill + rollback to last-good tokens by config version, test mode
never applies, kill switch wins.

## QuickJS evaluation: not bundled
- No JS engine in current deps.
- CashApp `app.cash.quickjs:quickjs-android:0.9.2`: AAR 1,505,720
  bytes (Maven Central HEAD, 23 Dec 2026) — under 2 MB as a fat AAR,
  but last published 2021-08-04, unmaintained, old QuickJS, and no
  documented interrupt/memory-limit API to enforce 50 ms / 8 MB.
- HarlonWang wrapper-android: AAR about 2.1-2.2 MB, over the cap.
- Verdict: blocker = no maintained + small + interruptible lib.
  JS-ready interface shipped instead (ScriptEngine/ScriptRequest).

## Python: not bundled
- Chaquopy estimate (labelled estimate, docs/knowledge): Chaquopy
  docs say each ABI adds several MB; demo APKs reported about
  46-52 MB total. Realistic added size for this app: roughly
  15-30 MB per ABI set before packages. Too heavy; do not bundle.
- Optional signed helper pack design: server publishes a signed
  (Ed25519) zip with manifest {version, sha256, min_app, schedule,
  caps}; app verifies signature + hash, stores in private dir,
  runs only through the same whitelist/caps, test mode first,
  rollback to previous version on crash/slow, kill switch in config.
  No personal data, no arbitrary network/file access.
