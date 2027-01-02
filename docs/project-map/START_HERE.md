# START HERE — Radd Stream Project Maps


> **UPDATE 2 Jan 2027 ~14:25 PKT (lane E docs/maps): LIVE panel v102/code5472 `0.1.0.1477+49a4d719` (main `49a4d719`, CI #1477 green published per brief; version endpoint re-verified this lane: config 102, code 5472, maintenance OFF, premium_for_all false, free cap 720p; `/health` proven_serving_titles=8571, `/host-testing` 404). Repo **PUBLIC** for Actions, main only. Payments **live, masked in docs** (owner handles in admin only — never print in docs/chat/GitHub). Ads OFF. Home packet v5 rollout **10%**. Catalog **10,755 visible / 9,858 served / 8,571 ready-proven / 897 held unproven** (supersedes 10,755/9,858/898). Points **120/300**, ~96% same scope, NOT 100%. Revyl v102 (sess-2028231202, session-attributed, no version text in-frame): Premium PASS incl. account-name/number block paint (number visible in-frame only, never copied) + History empty state PASS. v101: Premium PASS, 3 Idiots settled 2:51:00. v100: download chips PASS (parent-attributed). Saved-local offline, Chor manual-720 sustained, landscape seats still owed. Drive backup folder `Radd Stream Code Backup 2027-01-02` holds v99 snapshot; full bundle at current head pending. Older text below is history where it conflicts.**

## ⛔ Removal orders — do NOT revert (owner orders, 2 Jan 2027)
- **No TEST/dev text** anywhere user-visible. Removed; never re-add, no placeholders.
- **No paste-link download input.** Removed; never re-add without owner personally ordering it.
- **No landscape extra icon row.** Landscape player seats locked as-is; no added icons, positions never move.
- **Diagnostics/Host Debug hidden from normal users** (internal only, Settings→About→Diagnostics). Never surface it in normal UI.
- **Cast removed** — do not restore. **No sample titles/logic** — real catalog only, never re-add.
- Payment handles live only in admin; never copy them into docs, chat, or GitHub.

**Updated: 2 Jan 2027 (~14:25 PKT)** · Regenerated from actual trees (app clone + Frankfurt backend HEAD + live config). Supersedes 31 Dec maps.

## Current truth (verified 2 Jan 2027 unless labelled)
- **Points: 120/300** — 12 distinct hosts strict-proved in-app (play + download + Saved-local), 10 pts each. Aliases never double-counted. Backend/checker/extractor proof = 0 points.
- **App:** GitHub `rehanradd/radd-stream-clean` main only, HEAD `49a4d719`, panel **v102 / code 5472** (`0.1.0.1477+49a4d719`, CI #1477 green published), APK `radd-stream-49a4d719-arm64.apk` served from code-radd.ccwu.cc. minSdk 24 (Android 7+), targetSdk 35, compileSdk 37.
- **Backend:** Frankfurt `ubuntu@130.61.40.202:~/radd-stream-backend`, HEAD `aae03ad`, API :18082 + admin panel + Caddy + Redis + PostgreSQL all `active`. Disk 49%. Mumbai `ubuntu@92.4.95.252` disk 55%, nginx active (proving/extra work; neither VM should sit idle).
- **Health (live, 2 Jan):** `/health` ok, `proven_serving_titles=8571` (live re-verified 2 Jan ~14:25 PKT), serving_mode `proven_only`; public `/host-testing` = **404** (must stay); maintenance OFF.
- **Catalog:** 10,755 visible / 9,858 served in app / 8,571 ready-proven (health proven_serving_titles) / 897 held unproven (deliberately not served) — four different numbers, do not merge them. Supersedes 10,755/9,858/898; movie/series split not re-verified at new total.
- **Premium (live config v79, verified):** trial 7 days (admin 7/30), free episodes 3 (admin 3/5), Free cap 720p, 3 free downloads, MyList 20, LiveTV 20, price **PKR 200/month · PKR 1,500/year**, locks enabled, model `code_only`, download counting mode **`shadow`** (server claim live, enforce flip owed). Hero auto-slide ON (interval 5s, max 6). Chromecast retired (`false` on wire — never restore).
- **Home packet:** signed (Ed25519), enabled, rollout **10%**, TTL 6h, epoch 1, manifest `/api/v2/packet/home/manifest`, slim config when packet fresh. Kill switch exists; packet = public cards only, no links/recipes/tokens.
- **Multi-server kit** in backend `deploy/multi-server/` (primary/replica, snapshot sync, LB examples); production still one server (Frankfurt). Redis shared cache live with in-memory fallback. Blogger signed gateway v1.0.1 live (lane brief; gateway signing in `api/config_signing.py` + admin packet/server doors).
- **No sample** titles/logic ever. Real catalog only, movies+series only, clean.
- **No new/outside hosts** until user personally says add. Hosts only from existing database unless user reopens. See `HOST_RULES.md`.

## Read order
1. `START_HERE.md` (this file) — truth, rules, owed list.
2. `APP_MAP.md` — app tree (672 tracked files at `c93370f`; panel head since `49a4d719`), packages, screens, premium/packet/download doors.
3. `BACKEND_MAP.md` — backend tree (1,173 tracked files), API/admin/deploy, dirty note.
4. `VISUAL_MAP.md` + `visual-map.html` — system picture, identity chain, symptom finder.
5. `HOST_RULES.md` — host onboarding checklist (also `docs/HOST_RULES.md` in repo).
6. `index.json` — machine-readable index.

Copies synced hash-identical to: workspace `~/workspace/project-map/`, GitHub `docs/project-map/` (+ `docs/HOST_RULES.md`), Frankfurt `~/project-map/`, Mumbai `~/project-map/`. Hashes in `~/workspace/host-matrix/docs-maps-1425/SUMMARY.md`.

## Proof levels (never merge)
Backend answer ≠ checker ≠ extractor ≠ device play ≠ download ≠ Saved-local offline. A host counts only after isolated in-app play + download + local play on real titles. Exact real screenshots only, never generated. Limrun proof must be visible in cloud browser, not CLI only.

## Owed / open
- Device proof still owed: Saved-local offline play, Chor manual-720 sustained, landscape locked seats, locks doors, hero/Settings/Profile; Limrun browser-visible (credits out); packet v5 (10%) soak; then enforce flip from `shadow`. Done: v100 chips PASS, v101 Premium + 3 Idiots 2:51:00, v102 Premium (incl. account block paint, number in-frame only) + History empty (all session-attributed builds, no version text in-frame).
- ARM32 (armeabi-v7a) real-device proof — cannot be proved on x86_64 emulators.
- 897 held unproven titles: visible 10,755 vs served 9,858 (held until checker re-proof).
- Payments live, masked in docs (owner handles in admin only); support channel + privacy/terms/refund still owner-owed before taking money.
- Braflix/EmbedHeaven family: play passes, download/local leg not strict-passed (+0 until proved; family max +10).
- IP-blocked hosts (vidbolt/vixsrc/hubcloud_ist media OK on home IP, fail datacenter): Limrun first, then user device/PC script.
- Backend tree: 8 untracked files held (see BACKEND_MAP) — not edited by maps lane.
- Ads: adapter built, default OFF, no third-party SDK (direct APK, no documented rights); network choice only after rights documented.

## Top rules
1. GitHub main only; push via Frankfurt saved token, never print secrets. No branches, no force-push.
2. No UI/design changes except flaws user names; player look + landscape seats locked.
3. Host domains/Referers/providers/decoders backend-driven, never hardcoded in app.
4. Unknown audio = Original, unknown quality = Auto; never fake quality/size/Hindi.
5. Backend writes: backup first, dry-run default; never plain-copy WAL DB; `/host-testing` stays 404.
6. Never duplicate an existing feature under a new name — grep maps + code first. New ideas: tell user only.
7. English always, short PKT status; detail only when asked. Fix bugs before spending device minutes.
8. Cast removed — do not restore. Missing CC/one language alone is not a bug.
