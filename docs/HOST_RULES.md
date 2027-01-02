# HOST RULES — Future Host Onboarding Checklist (Radd Stream)

Written 1 Jan 2027, current as of 2 Jan 2027 ~15:18 PKT (panel v103/code5473, main `804e1850`, repo PUBLIC for Actions, payments live masked — owner handles in admin only, ads OFF, packet v5 10%). Applies to **every** host: existing database hosts, re-proved hosts, and any future host the user personally approves adding. A host is NOT done, NOT counted, and NOT enabled for users until every applicable box below is checked with evidence. No exceptions, no "almost".

Standing user rules that govern this file:
- **No new/outside host until the user personally says add.** Discussion/audit is not permission.
- Catalog = movies + series only, clean. No short-clip, non-movie, or useless content hosts.
- Everything shown must be real. Unknown audio = **Original**, unknown quality = **Auto**, real values replace them when known. Never fake Hindi, exact quality, size, rating, year, runtime.
- Backend-driven: host domains, Referers, providers, decoders, steps live in backend/template — **never hardcoded in the app**. A domain change must not need an APK.
- Real catalog only. No sample titles/logic ever. Exact real screenshots only as proof.
- Rating: **10 points per distinct host strict-proved in-app**, target 300. Current honest count **120/300**.


## ⛔ Removal orders — do NOT revert (owner orders, 2 Jan 2027)
- **No TEST/dev text** anywhere user-visible. Removed; never re-add, no placeholders.
- **No paste-link download input.** Removed; never re-add without owner personally ordering it.
- **No landscape extra icon row.** Landscape player seats locked as-is; no added icons, positions never move.
- **Diagnostics/Host Debug hidden from normal users** (internal only, Settings→About→Diagnostics). Never surface it in normal UI.
- **Cast removed** — do not restore. **No sample titles/logic** — real catalog only, never re-add.
- Payment handles live only in admin; never copy them into docs, chat, or GitHub.

---

## 0. Gate zero — permission and scope

- [ ] User personally said add/keep this host (date/time recorded).
- [ ] Host carries real movies/series that fit the clean catalog.
- [ ] Host is not on the removed list (17 non-movie hosts + dareful/dareful_dl/freenaturestock) unless user explicitly reverses removal.
- [ ] Alias check done first (Section 9) — if it is an alias of a counted family, it earns **0 new points** and is filed under that family.

## 1. Extractor first, app second

- [ ] Verify test title/link is alive first (cloud browser / checker) — never test on dead titles. Exact title + year.
- [ ] Prove the host with a small extractor before any app/backend-template work.
- [ ] Extractor captures the full chain: page → embed → API → token/cookie → manifest/file → media bytes (Range 206).
- [ ] One engine, host-specific backend template: GET/POST → extract → decode → headers/cookies → probe → play/download. No one-off app code per host.
- [ ] Template expresses every step the host needs (POST body, decode, token mint, cookie jar, redirect chain). If the generic template cannot express the flow, park the host — do not hardcode around it.
- [ ] Captcha/Cloudflare/bot-wall hosts: only legitimate routes (official embed/WebView with human completing official captcha, user-device IP proof). Never bypass, never fake proof. Park if no legitimate route.
- [ ] IP-rejected hosts (datacenter blocked, home IP works): PC-script probe on user home IP → fix headers → Limrun → user device last. PC/checker/extractor proof = **0 points**.

## 2. Headers, cookies, identity chain

- [ ] Exact header set proven per leg (page, API, manifest, segments, file): Referer, Origin, User-Agent, Cookie — no more, no less. Origin-only vs Referer+Origin tested separately.
- [ ] Headers/cookies come from backend template, refreshable without APK. Signed URLs/tokens never printed, logged, committed, or shown in reports.
- [ ] One copy identity survives every step: Detail → Ladder → Mint → Play/Download → Local → Resume (scope, band, copy id, protocol/MIME, audio/subtitle, expiry). Identity mismatch = bug, stop and fix.
- [ ] Redirects, cleartext http inner URLs, IP-literal hosts, disguised HLS (protocol truth from backend) all handled or explicitly parked.
- [ ] Expiry/refresh: expired mint re-mints cleanly; stale recipe never plays wrong copy.

## 3. Quality exact — selected = playing = downloaded

- [ ] User-selected quality plays **that same quality**. Never silently step up or down. If exact band is unavailable: nearest **below** with clear message, or stop with message — never higher silently.
- [ ] Auto means Auto: label says "Auto · up to Xp" / "Auto · now Xp"; chip = header = footer = saved-file identity, always.
- [ ] Cap is **height-based**, not word-list: 1440p/900p/800p/600p variants count by real height. Unknown band = not free, not playable as a guessed label.
- [ ] Free cap (default 720p, admin-controllable) enforced on play, download, HLS saver, expansion/other-prints, failover, next-episode, SmartDownloads. HLS saver must refuse over-cap master, never save 1080p from a 720p pick.
- [ ] Remembered quality: nearest available fallback, label updated to real playing band, never stale 1080p label over 720p play. After Premium lapse, remembered 1080p must not play free.
- [ ] Size labels are estimates: always "≈", monotonic ranges (480p range never exceeds 720p point), same logic in download sheet and quality sheet.
- [ ] Audio label real per row: proven Hindi only offered as Hindi; unproven = Original / "not confirmed in this copy". Hindi preference applied only when Hindi is proven in that copy.
- [ ] Subtitles: real tracks only, instant checkmark feedback, revert + message on failure. Missing CC/one language alone is not a bug.

## 4. Play proof

- [ ] Isolated: this host ON, all others OFF, on a **registered test device only** (isolation never hits real users).
- [ ] Multiple real titles the host actually carries.
- [ ] Visible advancing play with changing frames + advancing clock (screenshots/video). Audio-only, poster-stuck, frozen 0:00 = FAIL.
- [ ] Detail preload: Play starts with no waiting, first tap plays, no second tap. Video first, real metadata after.
- [ ] Portrait controls stay visible after Play (only centre play hides); hide only fullscreen landscape; tap shows instantly; landscape seats locked; seekbar always-wide 108dp time seat; playlist = all episodes; volume/brightness feedback opposite gesture hand.
- [ ] Split video/audio/subtitle parts caught automatically for play. Every format/codec the host serves handled, or gap recorded honestly (e.g. WMV/ASF, software HEVC/VP9/AV1).

## 5. Download counting and offline

- [ ] Download completes in-app at the selected quality/audio identity (chip = footer = saved row).
- [ ] Saved-on-phone local advancing play, offline (airplane) proof for the build.
- [ ] **One atomic download reservation at the repository choke point** counts every door: Detail, Player download-current, season pack (paste-link input REMOVED 2 Jan — if owner ever re-orders it, it must count here too), episode direct-start, next-episode, SmartDownloads, HLS engine keeps, undo/retry/re-download, batch (+N checked, not +1). No door bypasses the free limit (default 3, admin-controllable).
- [ ] HLS downloads counted same as progressive. Repeat Smart passes counted. FAILED rows: retry re-checks limit.
- [ ] Race-safe: two quick different-title downloads cannot exceed limit (mutex/reservation, not stale count snapshot).
- [ ] Download sheet: quality pick honoured (never reset), Hindi chip never silently saves Original, cancel/notification/ETA/stalled states correct.
- [ ] Offline policy honest: either encrypted/internal storage with expiry check, or declared "download = own forever". Plain permanent copyable files after Premium expiry = leak unless policy says so.

## 6. Premium locks — every door, server truth

Defaults (all admin-panel controllable): trial **7 days** (admin 7/30), series free **first 3 episodes** (admin 3/5, season 1 only — S2+ locked from E1), Free **720p / 3 downloads / MyList 20 / LiveTV 20**, Premium full/unlimited.

- [ ] Locks enforced server-side on fresh play/download mint, download-prepare, prewarm, stream/download handle doors, resolve door, deep-link stream, probe lease (bound to device, rechecks locks). Client-only lock = leak.
- [ ] Every app door gated with the same shared policy: Detail, Player-next, season pack, SmartDownloads, Home/Search LiveTV rails (paste-link removed — see Removal orders), Live tab, MyList add (removal always allowed), sync/restore pull (limit + mutex), undo.
- [ ] One VIP truth resolver: Free / Trial(days left) / Paid(until) / Expired / gate-off — same answer on Detail, Player, Smart, MyList, Profile, crown pill. Unknown viewer ≠ VIP. DataStore/config error fails closed, never locks-open.
- [ ] First session: premium config applied on first fetch / locks default ON. Fresh install or clear-data is never fully free until restart; blocking config endpoint must not keep it free.
- [ ] Expiry checked everywhere (`vipUntil > now`): expired trial/paid reads Free/Expired immediately, offline too. Clock rollback must not freeze expiry. MyList trial seconds countdown-adjusted.
- [ ] Trial farming bounded: server-side identity beyond install token, per-IP/token rate caps live-tested, no re-grant after expiry, no-identity mint refused.
- [ ] Admin content control: any title/season/episode anytime free/premium, hide/visible, public/private from admin panel with a real picker (no raw ID textareas, no silent typos). App honours admin-free title/season even against global plan; admin-free quality bypass defined and consistent.
- [ ] One switch truth: master / plan / premium-for-all cannot contradict. Flipping content to premium/hidden/private revokes cached/staged recipes, deep links, in-progress access within a defined window; badge (crown) shows on title, season, episode, quality locks.
- [ ] Locked content metadata stripped for non-premium: no stream handles, host internals, subtitle URLs, or 1080p options/headers in free recipe seeds (band-filter options).

## 7. Security leaks — check every time

- [ ] No premium bypass through any door in Sections 5–6 (test each door as Free, Trial, Paid, Expired).
- [ ] Remote config signed; no cleartext config fallback. Server discovery/gateway payload signed or allowlisted; sync key host-bound, never sent to an arbitrary persisted host.
- [ ] Codec/helper packs: valid signature always required, blank signature fails.
- [ ] Tokens/keys: Keystore-backed, never plaintext fallback, VIP pass never persisted in download ledger, device token protected, no token logging.
- [ ] External player: never hand raw upstream/VIP bearer URL; strip or block for premium copies.
- [ ] Deep links resolve-then-gate or route to Detail; local-video intent size-capped; test-crash intent absent in release; notification lock-screen content private; MediaSession transport-only for untrusted apps.
- [ ] Diagnostics/crash upload authenticated + rate-limited; Host Debug internal only, off by default, not in public config; public `/host-testing` stays **404**; admin behind login + TOTP.
- [ ] Public config contains no secrets, no host-debug inventory, no stale knobs contradicting live caps (e.g. download cap 1080 vs plan 720).
- [ ] Rate limits live-tested (burst → 429), token/header spoofing tested, admin auth tested.

## 8. Admin panel control

- [ ] Everything controllable from admin panel without APK: trial days/on-off, free episodes, quality cap, download/MyList/LiveTV limits, price text, locks on/off, premium-for-all, hero autoplay/interval, host enable/disable, per-content free/premium/hide/visible/public/private.
- [ ] Save → load → wire roundtrip verified; bogus values refused (14 days, 4 episodes, 999 cap) with fallback to defaults; live config re-checked after deploy/restart.
- [ ] Panel flip proof: change 7→30 and 3→5, verify app + backend both honour, flip back.
- [ ] Backend writers dry-run by default; `--apply` only after SQLite backup (backup API, never plain-copy WAL); retired/.bak scripts never run.

## 9. Alias and distinctness

- [ ] Same upstream/encode under many labels = **one host, one +10**. Known families: cineverse/vstream/vsembed/gd_mirror/filesunny; vidout=ultramod; vidrift=vidraft; braflix=embedheaven; byse=filemoon; vidlast≈vidups. Earnvids ruled distinct from vidout.
- [ ] Distinctness evidence recorded (upstream domain, encode fingerprint, header/token shape) before any new +10.
- [ ] Language buckets, metadata mirrors, download-only mirrors of a counted host = 0 separate points.

## 10. Strict proof and points

Points only when ALL pass in-app, isolated, on real titles:
1. Visible advancing play (changing frames).
2. Download completes.
3. Saved-local advancing play.

- [ ] Evidence saved: screenshots + video, build/commit/panel version, title names, host isolation state, teardown verified (isolation cleared, test device removed, normal play restored, `/host-testing` 404).
- [ ] Limrun testing visible in cloud browser (user rule 1 Jan 2027); CLI-only proof labelled as CLI, browser proof still owed until done visibly.
- [ ] Proof levels never merged in reports: extractor / checker / Diagnostics mint / PC probe / backend answer = **0 points**, labelled exactly.
- [ ] Count updated honestly even when it drops; alias merge or catalog removal removes points immediately.

## 11. Onboarding sign-off (copy per host)

| Field | Value |
|---|---|
| Host / family | |
| User approval date | |
| Alias verdict + evidence | |
| Extractor proof (titles, date) | |
| Template version / headers proven | |
| Quality exact proof | |
| Play proof (build, titles, frames) | |
| Download + offline proof | |
| Premium doors tested (Free/Trial/Paid/Expired) | |
| Security leak check date | |
| Admin controls verified | |
| Points claimed (0 or +10) | |
| Blockers / parked reason | |
| Evidence folder | |

Host enabled for users only when sign-off is complete. If stuck: move to next host, come back later — never sit on one host, never fake the missing leg.
