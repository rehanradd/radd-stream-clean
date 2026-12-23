# Script + helper safety (23 Dec 2026, Lane 4)

## Simple on/off only
- Default OFF = admin has zero device access: remote config sends
  `enabled:false, script:null` (no script source at all).
- User turns Helper ON in Settings (visible, off anytime). Then only
  owner-written, non-harmful catalog/title scripts run.
- Admin: master on/off, schedule manual/weekly/monthly/rare (30d),
  kill switch, publish/rollback, test mode owner device first.
- Works on Wi-Fi and mobile data. No battery, Wi-Fi, charging or
  playback checks anywhere in panel policy, config, or app runner.
- No personal data: whitelist APIs only (`check_assigned_link`,
  `fetch_metadata`, `fetch_subtitle`, `refresh_cache`,
  `report_result`); results carry device hash + result hash only.
- Small scripts never slow the phone: 64 KB cap (panel may lower),
  200-step cap, 5 s default timeout (10 s max), one task at a time.
  Loops/imports/eval/network/files/unknown APIs are refused in the
  panel validator AND again in the app before any host call.
- Reward: premium hours only for quorum-accepted work at the panel
  task threshold (`POST /api/v2/helper/script-result`).
  Premium-for-all is a separate switch, default OFF.

## Python + JavaScript: what actually runs
Both languages run today through `WhitelistScriptRunner`, a
zero-dependency Kotlin interpreter for the safe subset both share:
sequential statements, assignment, literals, variables, map access,
if/else, return, `await`, and `helper.*` whitelist calls. That is
the whole surface a catalog/title script needs; anything outside it
is refused honestly instead of half-running.

Full engines were measured and not bundled:
- Python/Chaquopy: each ABI adds several MB; realistic added size
  roughly 15-30 MB per ABI set before packages (docs/knowledge
  estimate, labelled). Optional pack after opt-in is feasible only
  as a signed download (Ed25519 manifest {version, sha256, min_app,
  caps}, private dir, same whitelist/caps, test mode first,
  rollback + kill switch) — but it buys nothing while scripts are
  whitelist-only, so no pack is shipped.
- JavaScript/QuickJS: CashApp `quickjs-android:0.9.2` AAR is
  1,505,720 bytes (Maven Central HEAD, 23 Dec 2026) but last
  published 2021-08-04, unmaintained, with no documented
  interrupt/memory-limit API to enforce timeout/step caps.
  HarlonWang wrapper AAR is about 2.1-2.2 MB. JS-ready honest
  verdict: subset interpreter now; swap in a maintained,
  interruptible engine behind the same `ScriptPackage` gate later
  if full JS is ever needed.

## Proof flow (tests)
Panel save/validate -> publish -> config block (master OFF sends
nothing; test script only to owner device) -> app
`scriptPackageFromConfig` -> runner gates (master/user/test-owner/
schedule/kill/hash/size/harmful) -> host whitelist calls -> result
-> quorum acceptance -> reward hours. Rollback: killed version
refused in app, previous version runs; panel rollback republishes
the previous version. Harmful scripts refused at panel and app.
