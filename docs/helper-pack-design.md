# Optional signed helper pack (Lane 2, 23 Dec 2026)

## Decision (safest feasible)
Pack = **signed script bundle only, never native/engine code**.
Base app stays light: 0 engine bytes added. Pack (max 256 KB,
usually <4 KB) downloads only after user Helper ON + admin master
ON (test mode: owner device first), Wi-Fi and mobile data, no
battery/Wi-Fi/charging gates, weekly/monthly schedule, kill switch.
Panel pins `{version,url(https),sha256,size,kind,mode,schedule}`;
app verifies size + SHA-256 before install, refuses native/dex/apk
entries, path traversal, oversize and non-whitelist scripts
(panel validator + app runner both), stores read-only, keeps
previous pack for rollback, delete removes everything.
Reward unchanged: premium hours only for quorum-accepted work;
premium-for-all is the separate switch. Default OFF = config sends
`pack:null`, zero device access, nothing downloads.

Signing note, honest: trust anchor is the SHA-256 pin delivered in
panel config (same channel that already delivers scripts) plus
server-side HMAC (`RADD_SCRIPT_SIGNING_KEY`) at build time. That is
integrity against a swapped/corrupt download, not a new PKI.
Ed25519 manifest signing is the upgrade if pack hosting ever moves
to an untrusted mirror; do not claim it until implemented+tested.

## JS engine evaluation
| Engine | Size | Maintained | Interrupt | Memory | Verdict |
|---|---|---|---|---|---|
| Whitelist subset (current) | 0 B | yes (ours) | 200-step cap + deadline | 64 KB script / 16 KB output caps | ship |
| AndroidX JavaScriptEngine | ~20 KB lib; engine = system WebView sandbox | yes (Google) | close sandbox/isolate terminates | `IsolateStartupParameters` max heap (feature-gated) | **best future full-JS**: isolated process, no host APIs — script returns a plan, host runs whitelist calls. Needs `isSupported()` fallback + device proof |
| QuickJS (Zipline / quickjs-kt) | ~0.6–1.2 MB/ABI native | yes | `JS_SetInterruptHandler` deadline, if wrapper exposes it | `JS_SetMemoryLimit` + stack cap | viable only with interrupt+memory exposed and device tests; in-process native = weaker isolation |
| CashApp quickjs-android 0.9.2 | 1,505,720 B AAR | no, since 2021 | none documented | none documented | refused |
| Mozilla Rhino 1.7.15+ | 1,407,735 B jar, pure Java | yes | instruction observer, interpreted only | no hard heap cap; ClassShutter vs Java access | refused for now: size + sandbox risk |

## Python optional pack feasibility
- Chaquopy embeds CPython at **build time** (+15–30 MB per ABI set
  before packages); it cannot be a true after-opt-in download.
- A downloaded CPython `.so`+stdlib would run with full app
  permissions, needs read-only dynamic-code loading (Android 14+,
  targetSdk 34) and W^X care, has no safe in-process kill/memory
  cap, and its `os`/`socket` surface must be stripped anyway —
  after stripping, it buys nothing over the whitelist subset.
- Separate signed pack APK via PackageInstaller is possible but
  needs a user install tap + IPC, breaking simple on/off.
- Verdict: Python scripts run as the whitelist subset today.
  Revisit only if a script truly needs computation the subset and
  the AndroidX JS sandbox cannot do.

## Flow
Panel build (`build_pack`, harmful refused) → pin version/url/sha/
size → test (owner) → publish → config `pack` block (master OFF =
null) → app `HelperPack.fromConfig` → gates (master/user/test/
schedule) → download https, size-capped → verify SHA + entries →
install (previous kept) → run via `WhitelistScriptRunner` →
quorum-accepted result → premium reward. Kill/rollback/delete at
panel and app. Sample pack: harmless `sample.py` + `sample.js`
(check assigned link, report result).

## Proof level, honest
Unit proof only (panel + app tests): build/verify, harmful/native/
traversal/sha/size refusal, default-OFF zero access, test-owner,
schedule, install/rollback/delete, sample Python+JS run.
**Not device proof**: no Limrun/device run and no live download
proof yet; that stays owed. Wiring completed 23 Dec (Lane 4):
panel route `/admin/api/v2/helper-pack` (save/test/publish/
rollback/kill, audited) + pack card on Helper Scripts page +
`helper.pack` in remote config (master OFF/kill/draft/killed =
null); app decodes `helper.pack`, config poll syncs the pack
(user OFF/admin OFF deletes it, ON installs only a newer verified
pin, test pack owner-device only), Settings toggle ON re-reads
config at once, OFF deletes the pack, pack version + Delete show
in Link checks. Script running stays through
`WhitelistScriptRunner` gates; reward only for accepted work.

## Lane 5 proof hardening (23 Dec 2026)
Flaws found and fixed: test pack could download/run with user
Helper OFF (now user ON always, owner gate is extra); zip entries
were read uncapped (now 64 KB streaming cap, strict UTF-8,
duplicate entries refused); manifest was only string-checked
(now kind + version + exact per-entry SHA-256 binding in panel
and app, unlisted/swapped script refused); signature was dropped
by the app (now carried + format-checked, panel card shows it;
honest limit: HMAC cannot be verified in-app without shipping
the secret, so the SHA-256 pin in panel config is the trust
anchor and Ed25519 remains the named upgrade); min_app_version
was never passed (watcher now passes BuildConfig.VERSION_CODE);
panel rollback needed the old URL alive (now local previous-pack
rollback when download fails); stored scripts are re-validated
on load. Sample pack measured <4 KB (see commit proof), base
app adds 0 engine bytes; full CPython +15-30 MB and unmaintained
QuickJS stay refused, AndroidX JavaScriptEngine stays the future
full-JS path. Still unit/logic proof only, not device proof:
pack scripts have no production host caller yet, so no live
download/run/reward claim is made.
