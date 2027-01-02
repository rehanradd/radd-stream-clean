# START HERE — Radd Stream Project Maps


> **UPDATE 2 Jan 2027 ~07:15 PKT (Team 8): LIVE v89/code5455, app main `cd64310` (`0.1.0.1459+cd64310`, CI #1459 green), backend Frankfurt HEAD `8df1ad9`, packet rollout 10%, payments blank/disabled until owner enters real numbers in Admin (TEST numbers removed, live config TEST count 0), repo PRIVATE, points 120/300 unchanged. v89 device/Revyl + Limrun-visible proof OWED — no v89 screenshots exist yet; older shots are labelled by their own version and are NOT v89 proof. Older v79/v83 text below is history where it conflicts.**
**Updated: 2 Jan 2027 (~02:00 PKT)** · Regenerated from actual trees (app clone + Frankfurt backend HEAD + live config). Supersedes 31 Dec maps.

## Current truth (verified 2 Jan 2027 unless labelled)
- **Points: 120/300** — 12 distinct hosts strict-proved in-app (play + download + Saved-local), 10 pts each. Aliases never double-counted. Backend/checker/extractor proof = 0 points.
- **App:** GitHub `rehanradd/radd-stream-clean` main only, HEAD `64efc60` (signed home packet cache), panel **v79 / code 5436** (`0.1.0.1440+64efc60`, CI #1440 per lane brief), APK `radd-stream-64efc60-arm64.apk` served from code-radd.ccwu.cc. minSdk 24 (Android 7+), targetSdk 35, compileSdk 37.
- **Backend:** Frankfurt `ubuntu@130.61.40.202:~/radd-stream-backend`, HEAD `ebe13fd`, API :18082 + admin panel + Caddy + Redis + PostgreSQL all `active`. Disk 42%. Mumbai `ubuntu@92.4.95.252` disk 54%, nginx active (proving/extra work; neither VM should sit idle).
- **Health (live, 2 Jan):** `/health` ok, `proven_serving_titles=8574`, serving_mode `proven_only`; public `/host-testing` = **404** (must stay); maintenance OFF.
- **Catalog:** 10,759 visible (7,920 movies + 2,839 series, lane brief / 31 Dec count). API serving 9,861 per lane brief (898-title gap owed); health proven-serving subset is 8,574 — three different numbers, do not merge them.
- **Premium (live config v79, verified):** trial 7 days (admin 7/30), free episodes 3 (admin 3/5), Free cap 720p, 3 free downloads, MyList 20, LiveTV 20, price **PKR 200/month · PKR 1,500/year**, locks enabled, model `code_only`, download counting mode **`shadow`** (server claim live, enforce flip owed). Hero auto-slide ON (interval 5s, max 6). Chromecast retired (`false` on wire — never restore).
- **Home packet:** signed (Ed25519), enabled, rollout **1%**, TTL 6h, epoch 1, manifest `/api/v2/packet/home/manifest`, slim config when packet fresh. Kill switch exists; packet = public cards only, no links/recipes/tokens.
- **Multi-server kit** in backend `deploy/multi-server/` (primary/replica, snapshot sync, LB examples); production still one server (Frankfurt). Redis shared cache live with in-memory fallback. Blogger signed gateway v1.0.1 live (lane brief; gateway signing in `api/config_signing.py` + admin packet/server doors).
- **No sample** titles/logic ever. Real catalog only, movies+series only, clean.
- **No new/outside hosts** until user personally says add. Hosts only from existing database unless user reopens. See `HOST_RULES.md`.

## Read order
1. `START_HERE.md` (this file) — truth, rules, owed list.
2. `APP_MAP.md` — app tree (665 tracked files), packages, screens, premium/packet/download doors.
3. `BACKEND_MAP.md` — backend tree (1,149 tracked files), API/admin/deploy, dirty note.
4. `VISUAL_MAP.md` + `visual-map.html` — system picture, identity chain, symptom finder.
5. `HOST_RULES.md` — host onboarding checklist (also `docs/HOST_RULES.md` in repo).
6. `index.json` — machine-readable index.

Copies synced hash-identical to: workspace `~/workspace/project-map/`, GitHub `docs/project-map/` (+ `docs/HOST_RULES.md`), Frankfurt `~/project-map/`, Mumbai `~/project-map/`. Hashes in `~/workspace/host-matrix/maps-regen/SUMMARY.md`.

## Proof levels (never merge)
Backend answer ≠ checker ≠ extractor ≠ device play ≠ download ≠ Saved-local offline. A host counts only after isolated in-app play + download + local play on real titles. Exact real screenshots only, never generated. Limrun proof must be visible in cloud browser, not CLI only.

## Owed / open
- Device + Limrun browser-visible proof for Premium build, home packet (1% rollout), server download counting; then enforce flip from `shadow` (user/lane decision).
- ARM32 (armeabi-v7a) real-device proof — cannot be proved on x86_64 emulators.
- 898-title gap: visible 10,759 vs API serving 9,861.
- Payment method, support channel, uptime/monitoring choices (user decisions).
- Braflix/EmbedHeaven family: play passes, download/local leg not strict-passed (+0 until proved; family max +10).
- IP-blocked hosts (vidbolt/vixsrc/hubcloud_ist media OK on home IP, fail datacenter): Limrun first, then user device/PC script.
- Backend tree: 8 untracked files held (see BACKEND_MAP) — not edited by maps lane.
- Ads: do not integrate (direct APK, no documented rights, 0 users) until rights + store eligibility; then AdMob Mediation first.

## Top rules
1. GitHub main only; push via Frankfurt saved token, never print secrets. No branches, no force-push.
2. No UI/design changes except flaws user names; player look + landscape seats locked.
3. Host domains/Referers/providers/decoders backend-driven, never hardcoded in app.
4. Unknown audio = Original, unknown quality = Auto; never fake quality/size/Hindi.
5. Backend writes: backup first, dry-run default; never plain-copy WAL DB; `/host-testing` stays 404.
6. Never duplicate an existing feature under a new name — grep maps + code first. New ideas: tell user only.
7. English always, short PKT status; detail only when asked. Fix bugs before spending device minutes.
8. Cast removed — do not restore. Missing CC/one language alone is not a bug.
