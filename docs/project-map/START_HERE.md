# START HERE — Radd Stream Project Maps


> **UPDATE 2 Jan 2027 ~14:00 PKT (lane D docs/maps): LIVE panel v101/code5471 `0.1.0.1475+700b1125` (main `700b1125`, CI #1475 green per brief; version endpoint re-verified). Repo **PUBLIC**, main only. Payments **live** (owner number set in admin — never print it in docs/chat/GitHub). Ads OFF. Home packet rollout **10%**. Points **120/300**, ~96% same scope. Revyl v101: Premium paint PASS + Search + Detail 3 Idiots settled 2:51:00 (brief 2:44 flash noted, not in saved frames); build is session-attributed, no version text in-frame. Chips/toast re-shoot, Saved-local offline, landscape seats still owed. Older text below is history where it conflicts.**

## ⛔ Removal orders — do NOT revert (owner orders, 2 Jan 2027)
- **No TEST/dev text** anywhere user-visible. Removed; never re-add, no placeholders.
- **No paste-link download input.** Removed; never re-add without owner personally ordering it.
- **No landscape extra icon row.** Landscape player seats locked as-is; no added icons, positions never move.
- **Diagnostics/Host Debug hidden from normal users** (internal only, Settings→About→Diagnostics). Never surface it in normal UI.
- **Cast removed** — do not restore. **No sample titles/logic** — real catalog only, never re-add.
- Payment handles live only in admin; never copy them into docs, chat, or GitHub.

**Updated: 2 Jan 2027 (~14:00 PKT)** · Regenerated from actual trees (app clone + Frankfurt backend HEAD + live config). Supersedes 31 Dec maps.

## Current truth (verified 2 Jan 2027 unless labelled)
- **Points: 120/300** — 12 distinct hosts strict-proved in-app (play + download + Saved-local), 10 pts each. Aliases never double-counted. Backend/checker/extractor proof = 0 points.
- **App:** GitHub `rehanradd/radd-stream-clean` main only, HEAD `700b1125`, panel **v101 / code 5471** (`0.1.0.1475+700b1125`, CI #1475 green), APK `radd-stream-700b1125-arm64.apk` served from code-radd.ccwu.cc. minSdk 24 (Android 7+), targetSdk 35, compileSdk 37.
- **Backend:** Frankfurt `ubuntu@130.61.40.202:~/radd-stream-backend`, HEAD `aae03ad`, API :18082 + admin panel + Caddy + Redis + PostgreSQL all `active`. Disk 49%. Mumbai `ubuntu@92.4.95.252` disk 55%, nginx active (proving/extra work; neither VM should sit idle).
- **Health (live, 2 Jan):** `/health` ok, `proven_serving_titles=8571` (live 2 Jan ~13:16 PKT; older docs say 8574), serving_mode `proven_only`; public `/host-testing` = **404** (must stay); maintenance OFF.
- **Catalog:** 10,759 visible (7,920 movies + 2,839 series, lane brief / 31 Dec count). API serving 9,861 per lane brief (898-title gap owed); health proven-serving subset is 8,574 — three different numbers, do not merge them.
- **Premium (live config v79, verified):** trial 7 days (admin 7/30), free episodes 3 (admin 3/5), Free cap 720p, 3 free downloads, MyList 20, LiveTV 20, price **PKR 200/month · PKR 1,500/year**, locks enabled, model `code_only`, download counting mode **`shadow`** (server claim live, enforce flip owed). Hero auto-slide ON (interval 5s, max 6). Chromecast retired (`false` on wire — never restore).
- **Home packet:** signed (Ed25519), enabled, rollout **10%**, TTL 6h, epoch 1, manifest `/api/v2/packet/home/manifest`, slim config when packet fresh. Kill switch exists; packet = public cards only, no links/recipes/tokens.
- **Multi-server kit** in backend `deploy/multi-server/` (primary/replica, snapshot sync, LB examples); production still one server (Frankfurt). Redis shared cache live with in-memory fallback. Blogger signed gateway v1.0.1 live (lane brief; gateway signing in `api/config_signing.py` + admin packet/server doors).
- **No sample** titles/logic ever. Real catalog only, movies+series only, clean.
- **No new/outside hosts** until user personally says add. Hosts only from existing database unless user reopens. See `HOST_RULES.md`.

## Read order
1. `START_HERE.md` (this file) — truth, rules, owed list.
2. `APP_MAP.md` — app tree (672 tracked files at `c93370f`; head since `700b1125` docs-only), packages, screens, premium/packet/download doors.
3. `BACKEND_MAP.md` — backend tree (1,173 tracked files), API/admin/deploy, dirty note.
4. `VISUAL_MAP.md` + `visual-map.html` — system picture, identity chain, symptom finder.
5. `HOST_RULES.md` — host onboarding checklist (also `docs/HOST_RULES.md` in repo).
6. `index.json` — machine-readable index.

Copies synced hash-identical to: workspace `~/workspace/project-map/`, GitHub `docs/project-map/` (+ `docs/HOST_RULES.md`), Frankfurt `~/project-map/`, Mumbai `~/project-map/`. Hashes in `~/workspace/host-matrix/docs-maps-1400/SUMMARY.md`.

## Proof levels (never merge)
Backend answer ≠ checker ≠ extractor ≠ device play ≠ download ≠ Saved-local offline. A host counts only after isolated in-app play + download + local play on real titles. Exact real screenshots only, never generated. Limrun proof must be visible in cloud browser, not CLI only.

## Owed / open
- Device proof still owed: download-sheet chips/toast re-shoot on v101, Saved-local offline play, landscape locked seats, locks doors, hero/Settings/Profile; Limrun browser-visible (credits out); packet (10%) soak; then enforce flip from `shadow`. Premium paint PASS on v101 Revyl (session-attributed build).
- ARM32 (armeabi-v7a) real-device proof — cannot be proved on x86_64 emulators.
- 898-title gap: visible 10,759 vs API serving 9,861.
- Payments live (owner number set in admin); support channel + privacy/terms/refund still owner-owed before taking money.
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
