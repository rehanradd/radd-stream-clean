# BACKEND MAP — radd-stream-backend (Frankfurt)

> **START HERE first:** `START_HERE.md` (60-second truth, bug→file, feature→file, proof matrix) + `index.json` (machine-readable). This map = exhaustive detail.

## INDEX (one instant look)
Services API :18082 / Admin :18080 / code-radd.ccwu.cc · Folders · API routes · Admin modules · DB tables/migrations · Hosts/recipes/ranking/scraper · Guards · FULL RULES · EVERY FILE inventory (1100 tracked files) at bottom · 17 proven ON + 5 conditional (vixsrc demoted 31 Dec, links can_play=0/unproven, template kept), backend answer != phone proof (strict honest 17/18 = 170/200 solid at app 4a493834, panel v52/code5366 `0.1.0.1370+4a49383`), /host-testing 404, dirty held.

Checked read-only 29 Dec 2026 ~06:55 PKT, SSH `ubuntu@130.61.40.202`, `~/radd-stream-backend`, host `animepeak0-a1`.
Git main local only (no remote), HEAD `0aa8ab1`, 41 dirty lines at check. Size ~46G (mostly backups/db/shots).
App repo: `~/radd-stream-clean` on same VM + GitHub `rehanradd/radd-stream-clean` main only.
Rule: check this map before building anything. Do not duplicate existing feature under new name. New ideas: tell user, do not create until user says.

## Services / entry points
## CURRENT STATE — 31 Dec 2026 ~14:14 PKT (supersedes older owed lines below)
- Head main `4a493834` (vidbolt header-removal identity fix; includes 7fbe726 Detail Downloaded-pill completion fix + 258c417 32-bit RAM-tier cap), CI run 52935381404 (#1370) green 5/5, panel v52/code5366 `0.1.0.1370+4a49383` flipped live ~14:10 PKT, real-signed arm64 (23,536,743 B, sha256 42f0f1bf02635fb41821e720d192a4261f2ec2038e2343afac7d504bb63515c2) + armeabi-v7a (22,290,081 B, sha256 b63585b19366f8ef9eb23492711257b111f903f8c7c6a60e938ed932227b974d) published versioned+latest+generic+32bit, public download-back sha matched. App tracked files 1641, backend tracked 1100 (backend dirty held, see BACKEND_MAP). Maps-sync commit after flip moves head; its CI owed, panel stays v52 until next publish.
- Strict honest in-app host proof **17/18 = 170/200 solid** (17 solid; 0 points claimed in publish/maps sync). vidrift Morbius + vidraft Avengers device PASS (1248 lane). Remaining: **vixsrc DEMOTED** 31 Dec ~12:28 PKT (Cloudflare 403 datacenter egress, IP-bound, can_play=0/unproven; do not re-enable on proxy-only proof); replacement-18th candidate **vidbolt** conditional, checker-proven only, isolated device retest running ~14:14 PKT (isolation host=vidbolt until 14:25 PKT at flip, untouched by publish), no points yet.
- **Cells at Work CODE BLACK E2:** vidbolt link111, template v11 Origin-only (Referer/Sec-Fetch-Dest empty = removal, now honoured end-to-end by 4a493834); isolated device play+download still owed, honestly unavailable until device PASS.
- **Crash E2E PASS** device+backend 31 Dec ~12:07 PKT (consent on, one grouped report 26->27, dedupe, no install/account/title keys); default OFF intentional. Decline-path separate install still owed.
- **Volume/brightness PASS** device visual 31 Dec: volume left-swipe HUD RIGHT edge, brightness right-swipe HUD LEFT edge (opposite hand).
- Still owed: vidbolt/Cells E2 isolated device proof on 4a493834 build, Detail download-button device retest on code5366, offline airplane-mode local play, tablet/foldable fullscreen device, 32-bit armeabi-v7a real-device (published, x86_64 emulators cannot prove v7a), crash decline-path, backend dirty held.
- New app files since 2a559a7c: `DetailDownloadButtonCompletion20261231Test.kt`, `HeaderRemoval20261231Test.kt` (1639 -> 1641).



| Service | Port | Source | Job |
|---|---|---|---|
| `radd-sample-api` | 127.0.0.1:18082 | `api/catalog_api.py` (13,418 lines; `api/server.py`, `api/app_adapter.py` are symlinks to it — never edit copies) | Catalog API app talks to. Never sends video, only metadata/links/recipes. |
| `radd-admin-panel` | 127.0.0.1:18080 | `admin/panel/admin_v2/panel_http_server.py` (10,440; `server.py` symlink) + `panel_business_logic.py` (15,219; `services.py` symlink) | Admin panel, strict-host gated, HTTPS panel domain only. |
| code-server | code-radd.ccwu.cc | folder `~/radd-stream-backend` | Browser VS Code, terminal. |
| Caddy | config copy `config/caddy/` | routing/TLS | Live config may differ from repo copy — verify live. |
| systemd copies | `config/systemd/`, `deploy/systemd/` | unit copies | Reference only. |

Health: `curl -s http://127.0.0.1:18082/health`. Smoke: `python3 tools/test_api_smoke.py` (23 checks). Compile before restart: `python3 -m py_compile api/catalog_api.py`. Python 3.12, stdlib only API/admin/tools; playwright only scraper capture (`requirements.txt`).

## Top folders

| Folder | Purpose | Writers? |
|---|---|---|
| `api/` | Catalog API, 9 py files | live service |
| `admin/` | Panel `admin/panel/admin_v2/` 55 py, `admin/status/` site status json | live service |
| `db/` | SQLite DBs, schema, migrations 0001-0012 | gated migrations only |
| `hosts/` | Docs + recipe.json only, 13 host folders (cinera, cineverse, earnvids, filemoon, gd_mirror, gofile, hubcloud, nexus, vidbolt, vidlinko, vidout, vidrift, vsembed) | NO code/writers |
| `recipes/` | Recipe templates/checker/resolvers, 13 py | dry-run default, `--apply` after SQLite backup |
| `ranking/` | Primary rank/serving/prove/promote, 20 py | dry-run/`--apply` gated; one-time writers RETIRED exit 64 |
| `scraper/` | Catalog capture/ingest/field maps, 25 py | gated; real scrape deploy off `RADD_SCRAPER_ALLOW_REAL=0` |
| `tools/` | Audit/sync/smoke/repair, 51 py | active writers `--apply`/`--dry-run`; retired exit 64 |
| `scripts/` | backup/deploy/load-slot/lane tools, 20 py | `scripts/deploy.sh` stale/dangerous — never use |
| `tests/` | 617 py test files | proof pins, many plain-words/visual |
| `config/` | registries json (host/domain/live-tv), env.example, caddy/systemd copies | no writers, no secrets tracked; `config/panel.env` live secrets gitignored |
| `contracts/` | `golden_shapes.json` shape-only type map 22 shapes | no writers |
| `staging/` | gitignored checker work area | `.bak` RETIRED exit 64 never run |
| `backups/` | timestamped backups | back up before DB/code changes |
| `sites/ subhosts/ servers/ shared/` | docs-only namespaces | no writers |
| `docs/ reports/ shots/ debug_reports/` | audits/reports/screenshots | evidence, not live code |
| root | README, OWNER_QUEUE, VM_RULES, logs/png/json | no tracked root Python/CLI runs |

## API — `api/`

| File | Lines | Logic |
|---|---:|---|
| `catalog_api.py` | 13418 | All routes v1+v2, truth gates, mint, play/download prepare, account, probes, prewarm, telemetry ingest, rate limit 600/min/IP health exempt, security headers/CORS, bad JSON 400, DELETE/PUT/PATCH 405, slim payloads `?slim=1`, facets cache 300s |
| `home_section_reader.py` | 818 | One Home section reader shared API + admin preview (rows/pins/hides/tuning/caps) — do not build second Home reader |
| `report_quarantine.py` | 678 | App reports stage pending; admin approve or operator-token mobile proof applies; reject = no mutation |
| `language_cards.py` | 609 | Language card logic |
| `playback_telemetry.py` | 528 | Beacon quorum/purge |
| `premium_locks.py` | 394 | Premium lock checks |
| `catalog_index.py` | 133 | Catalog index |
| `debug_report_store.py` | 97 | Debug report store, containment guard |
| `ads_policy.py` | 80 | Ads decision policy |

Key functions in `catalog_api.py`: `host_truth()`, `serving_truth()`, `serving_link_allowed()`, `recipe_pool_allowed()`, `_ready_title_sql/_proven_title_sql()`, audio/subtitle truth `_apply_audio_truth/_apply_subtitle_truth()`, wire slimming `_frame_wire/_slim_wire/_slim_option/_slim_tier/_slim_dl()`, header policy `_app_headers/_identity_headers/_output_headers()`, quality `quality_category/_real_band/_band_label/dedupe_category_bands()`, `resolve_request()`, `mint_link()/_mint_via_registry()`, `episode_guide()`, write queue `write_submit()` single writer, identity `_device_token/_account_identity/_client_ip()`.

Routes (v1+v2 aliases): `/health`, home/rails/sections, works/posts detail, seasons/episodes, cast/people/person, similar/related, search/suggest/autocomplete/browse, trending, genres/languages/years/filters/facets, trailers, live/live-tv channels, stats, version/update, remote-config/config, download/prepare + download/state, play, prewarm/batch, probes assign/report/result, recipes/next, resolve/, catalog-index/, subtitles/external, playback/beacon, recipe/report, mobile queue/report/script/setup/stats, helper reward/script-result, account anonymous/entitlement/favorites/progress/vip-pass/preferences, ads/decision, debug/report, openapi/docs, enrich, episodes/availability, auth-mode/summary.

App connection: app Detail→ladder→play/download prepare→recipe mint on phone; backend sends tiers/candidates/recipes/proof fields, never video. Contract shapes in `contracts/golden_shapes.json` (play, play_tier, download_prepare, download_quality, recipe, prewarm, remote_config_admin, detail, home_posts, browse_search...). Known contract gaps already fixed app-side 29 Dec: proof fields, can_download, envelope reason/premium/retry_after — check app `V2Wire/RecipeWire` before adding backend fields.

## Admin — `admin/panel/admin_v2/`

Big files: `panel_business_logic.py` 15219 (services symlink), `panel_http_server.py` 10440 (server symlink), `live_database_adapter.py` 6621 (live_stores symlink), `auto_numbers.py` 3015, `proof_stats.py` 1886, `titles_editor.py` 1635, `live_preview.py` 1573, `catalog_links_page.py` 1369, `taxonomy_admin.py` 1334, `scraper_control.py` 1241, `branding_config.py` 1197, `user_enforcement.py` 1175, `templates.py/html_templates.py` 1171, `catalog_links_admin.py` 1162, `titles_editor_page.py` 1153, `db_console.py` 1100, `app_design.py` 934, `helper_scripts.py` 868, `safe_rules.py` 844, `release_center.py` 825, `helper_security.py` 771, `host_control.py` 760, `scraper_worker.py` 759, `waiting_hosts.py` 754, `dashboard_charts.py` 670.

Modules by job: host_control/waiting_hosts/proof_stats/prover_admin (host enable/prove), catalog_links_*/titles_editor*/taxonomy_admin (catalog edit), scraper_control/worker (capture), branding_config/app_design (identity/design — no UI change rule), ads_premium/premium_locks (ads/VIP), helper_scripts/helper_security/helper_pack/capture_play (phone helper — whitelist removal held risky, do not apply blindly), live_preview/live_tv_warroom, db_console/database_stores/live_database_adapter, security/security_helpers/door_validation/safe_rules/safety_doctor, backup_guard/backup_before_write_guard, seed_controls/orphan_controls/feature_knobs_controls/operator_defaults_controls (control_settings), dashboard_charts/auto_numbers (counts — never publish stale counts), user_enforcement, release_center, domain_check/domain_health_check, cache_and_jobs/hide_cache, pairing/control_pairing_matrix, recovery/owner_recovery_cli/create_owner_account/setup_owner, user_words (plain words), app_contract_checker, fixture_app.

Existing guards (do not rebuild): PBKDF2-600k/lockout/CSRF, panel body cap 1MB + timeout 30s + client-IP loopback trust pin + allowlist fail-closed (commit `0aa8ab1`, needs restart to go live), strict-host gate, report quarantine, backup-before-write.

## DB — `db/`

Live SQLite WAL, never plain-copy, SQLite backup API only:
- `db/data/radd_new_sample.db` catalog (titles/episodes/units/links/renditions/recipes/proof/serving/control)
- `db/data/admin_v2.db` panel
- `db/data/user_state.db` accounts/payment ledger
- `db/cache/` recipe-check caches, rebuildable
- Shortcut symlinks `db/catalog/ admin/ users/` gitignored.

Schema source `db/catalog_schema.sql` (`schema.sql` symlink). Tables: titles, title_external_ids, episodes, title_aliases, units, hosts, sites, site_domains, site_snapshots, source_titles, links, link_renditions, print_assessments, print_upgrade_events, notification_ledger, proof_checks, title_regions/overrides, region_config_versions, title_serving, unit_serving, scrape_runs, automation_jobs/runs, job_queue, control_state, takedown_denylist, audit_log, moderation_cases, unit_segments, genres/title_genres, people/title_people + control/audit tables. Indexes: titles status/trending/popularity/search, links unit/title/host/hash/proven, proof link, people/genre.

Migrations `db/migrations/0001-0012`: panel control plane, panel-app bridge, host registry, site registry, download host registry, inner fallback hosts, trending index, search indexes, search FTS, track known, source_path, rendition speed cost. Dry-run default, `--apply` after backup, heavy slot. No applied-migration tracking table yet — check before re-running.

Truth: `hosts` table is host status truth; `host_registry` synced mirror. `config/registries/host_registry.json` copy only.

## Hosts / recipes / ranking / scraper

Host inventory 29 Dec: 87 hosts, 18 proven enabled, 5 conditional, 64 disabled unproven; links 1,591,647, proven 110,531, can_play 1,065,208, can_download 230,268; recipes 1,175 (HLS 559, progressive 598, null 18) across 20 recipe hosts; titles playable 10,756, downloadable 6,426. Backend proven ≠ device proof (device was 4/18). Download-zero enabled: vidrift, vidraft, vixsrc, videst, insertunit, mxdrop. Conditional near-zero proof: hubcloud, vidbolt. Checker since 27 Dec: 36 ok vs ~13,100 unproven, 403/timeout top.

- `recipes/check_recipes.py` fast checker, main DB read-only, browser alive check, 2-3 samples/host.
- `recipes/host_resolvers.py` old proven resolvers library.
- `recipes/*_templates.py` generic/legacy/packer/alias seeders, off until proven, dry-run/`--apply` backup.
- `recipes/browser_capture.py` capture proof library, no DB writes.
- `recipes/hubcloud_recipe.py` + `termux-import-20261226/` conditional-host material — held, do not improve/commit blindly.
- `ranking/primary_rank.py, serving_recompute.py, recompute_serving_status.py` primary play/download rank + serving truth.
- `ranking/prove_*.py, promote_*.py, apply_proven_recipe_links.py, download_prove.py, host_method_prove.py` proof/promotion lanes.
- `ranking/track_list_writer.py, rendition_size_guard.py, merge_slice_floor.py` track/size/merge guards.
- `scraper/capture.py, fast.py, fast_catalog_scraper.py, ingest_catalog.py, field_map.py, audit.py` capture→ingest; site parsers `scraper/sites/`.
- `tools/host_*.py, truth_gate_repair.py, quality_truth_sync.py, title_downloadable_repair.py, download_primary_repair.py, primary_ranking_repair.py` audits/repairs — check existing before new repair script.

## Guards / rules every AI must follow

1. Only main branch app; backend git local main, commit proven only, leave risky dirty.
2. Dry-run default writers; `--apply` only after SQLite backup; RETIRED/.bak exit 64 never run.
3. Exact-argv no-echo CLI: `--help` one line exit 0, other argv exit 64 nothing echoed, failures generic exit 1. New CLI must match + tests.
4. Never plain-copy WAL DB; never commit secrets (`config/panel.env`, `.secrets/`); token/keys never printed.
5. Host truth from DB live, never stale docs counts. Quality exact height only proven; claimed labelled claimed. Download size copy-level not per-band.
6. Load safe: Frankfurt ~2, Mumbai ~1. Keep-busy timers both VMs nice/quota, existing checker/API/admin untouched.
7. Restart only after py_compile + proof; committed safety/catalog code needs restart to go live, dirty code partly live in old processes — check process age first.
8. No UI changes. Improvement ideas: tell user only, create only on user order.
9. Before new feature: search this map + `grep -R` backend/app for existing name/logic. Duplicate under new name = wrong decision.
10. Verify: smoke 23 checks, relevant tests, health 200, then Limrun device proof per host play+download. Backend table alone never proves app play.

## Dirty / held at map time (41 lines)

Risky held: helper_scripts whitelist removal, panel public /host-testing route, catalog debug ingest hunks, ads_premium half-removal, hubcloud/termux material, mobile_home_prover proof-floor removal, live_validate ungated DB write, language_cards/home_section_reader/heavy_load_slot test breaks, README inventory junk, debug_reports/shots/lock. Proven applied commits: `4f67abe` capture/beacon, `cd887a6,01ddf5a,5860354,dc2af07,34d82f9` catalog/admin/ranking, `0aa8ab1` safety. Restart owed for committed code.

## Update 29 Dec 2026 ~13:14 PKT (backend main c6478c4, api restarted, health posts 9832)
- mint_winner + episode neighbours now pool-gated (serving_allowed + host_proven); conditional/unproven/disabled-alias copies cannot win legacy mint or promise next episode. Tests 20/20 targeted.
- Earlier: copy pin keeps runner-up recipes 7d9c7cb; mxdrop download re-proof candidates 78bd252; prepare empty ok=False; legacy 502 envelope.
- Held dirty 34 lines unchanged (helper sandbox, /host-testing, debug ingest, ads, conditional material, sample token). Legacy stream gate conditional-filler question + envelope success:false normalisation = parent judgement owed.

## Update 29 Dec 2026 ~16:30 PKT (backend main a0fd6e5, health 9832, dirty held 34)
- Conditional proof fields: copy_truth+recipe builder can_download_proven; recipe frame keys/drop list carry link/host status, registry/hosts enabled, serving_conflict, can_download_proven, downloadable, sole_conditional; tier/dl slim keep proof; prepare per-quality+top proof kept, sole_conditional per quality; legacy mint proof fields.
- Gzip Accept-Encoding q=0 refused (_accepts_gzip, explicit token wins over wildcard); related limit+1 has_more.
- Code landed in concurrent 90bb644 (open-sample lane committed whole catalog_api.py incl. this lane edits) + fixture test a0fd6e5; API restarted by that lane 10:50 UTC, health posts 9832 verified after.

---

## Latest state — 29 Dec 2026 evening PKT

- `/admin/hosts-simple` LIVE (commit 04aa694): Hosts ON/OFF switches, counts 18 proven ON / 5 conditional testing ON, Play-only-this-host + Play-all-hosts-again, sidebar nav. Fixture tests 4/4.
- **Open-sample logic REMOVED** (commit f0ef439): recipe gate, search/detail/v2-search special cases, protocol special case, sample test deleted; DB title 10793/unit 63553/14 links deleted; Caddy sample handle removed, sample file 404. Backup `~/radd-stream-backend/backups/remove-open-sample-20261229-134440UTC/`.
- Verify after removal: health 200, posts/proven 9832, browse 9832, sample search 0, detail 10793 404, isolation off, 18 proven hosts ON.
- Real catalog only. Do not re-add sample titles/logic. Backend 18/18 = Play+Prepare answer proof, not phone playing proof.
- Crash reports LIVE 29 Dec evening: always-on sanitized breadcrumbs every screen/action/player/download/search (release too), automatic queued upload next launch (JVM + native exit, consent-gated, offline retry) to POST /api/v2/crash-report, admin /admin/crash-reports list/detail/fix-status workflow. App 7483b3ef CI 5/5, backend b90c3e2 restarted health 9832.

---

## Update 30 Dec 2026 (app main 2e4e59d, CI 5/5)
- Backend state carried: 18 proven hosts ON + 5 conditional ON. Backend rotation proof 18/18 API play + download-prepare, one-host isolation — backend answer proof ONLY, never host/phone proof. In-app host-by-host device proof still old 4/18 (vixsrc, cineverse, vstream, vidara).
- Public unauthenticated /host-testing = 404 (verified repeatedly 30 Dec), admin gated (303). Keep it that way.
- NO SAMPLE: open-sample logic/title removed 29 Dec, compiled-in app sample harness deleted 30 Dec. Real catalog only, never re-add, never present sample/backend proof as host proof.
- Catalog ~9,841 proven / 10,755 visible (30 Dec ~01:00 PKT check; live DB is truth, counts go stale).
- Crash reports live: POST /api/v2/crash-report, admin /admin/crash-reports. End-to-end device proof (consent->crash->relaunch->one grouped report->no duplicate) STILL owed.
- Risky backend dirty changes held unapplied (~34 lines): do not apply/delete without explicit user scope + backup proof. Disk/cleanup decision owed. Never plain-copy live WAL DB (SQLite .backup only). No Android SDK/Gradle on VMs; CI is compile proof. Neither VM idle (Oracle reclaim risk, keep-busy timers).
- APK publish path: code-radd.ccwu.cc/download/ (canonical radd-stream.apk), interim debug-signed at 30 Dec; real release keystore DONE 31 Dec (see 31 Dec update), real-signed publish in progress.
- Inferway Qwen4 credit 20M tokens expires 27 Jan 2027 but no API access path from Muse yet — did not run, do not claim.
- Maps now saved: local ~/workspace/project-map/, GitHub docs/project-map/, Frankfurt ~/project-map/, Mumbai ~/project-map/ (30 Dec).

## Update 31 Dec 2026 ~02:56 PKT (app main 0673453; backend catalog_api 9df8cf9)
- Backend catalog_api commit `9df8cf9` on Frankfurt: recipe mint-first live (app side: filesunny mint-before-stream/recipe-door fixes `bbf387a`/`ac52df8`/`e42b0fb` — recipe copies never load legacy stream door, 403/409 same-recipe remint). Isolated filesunny in-app play+download device proof still owed.
- Crash backend `b90c3e2` live since 29 Dec (POST /api/v2/crash-report, admin /admin/crash-reports); crash end-to-end device proof still owed, no trigger yet.
- App side since 2e4e59d: always-wide seekbar time seat 108dp decided+done `17c1853` (goldens `4461da0`); real release signing done `892bae3` (keystore on Frankfurt, alias raddstream; KEY_PASSWORD = PKCS12 store password; debug-signed installs need one uninstall); 32-bit armeabi-v7a real-signed CI artifact `0673453` (device proof owed); tablet sw>=600 `32f12c6`; Sectigo root R46 bundled `4dfd85f`; remint-loop guard `be824f5`; Home scrim/badges `50ee04a`; diag `ae945d5`.
- Device services: Revyl rehanrad@gmail.com 1,200 free min; Limrun asaanworks@gmail.com 2,000 free trial credits, no plan, overage off (old account no credits).
- Strict in-app host proof still old 4/18 (device lane running on 4461da0); backend rotation 18/18 is NOT host proof. Public /host-testing stays 404.
- Still owed: host matrix 18/18 strict in-app proof (still old 4/18; device lane running on 4461da0), Cells at Work CODE BLACK E2, offline download airplane-mode proof on new APK, crash end-to-end (no trigger yet), volume/brightness visual proof, tablet/foldable device proof, 32-bit armeabi-v7a device proof, backend risky dirty files held (safe parts only, with backup).

## FULL RULES (every rule, one place — 31 Dec 2026)
1. Only GitHub `main` branch. Push automatically (Frankfurt token/gh), never ask, never print token/secrets.
2. NO SAMPLE mode/logic/title ever. Real catalog only. Never present sample/backend proof as host proof. Label every count with proof level (backend answer / device play / download offline).
3. No UI/design changes except flaws user names. Current player look stays; MX redesign rejected (only speed feedback + all-episodes playlist kept). Responsive landscape/tablet/foldable authorized.
4. Player: portrait controls stay after Play (only big centre play hides); controls hide only fullscreen landscape; tap shows instantly. Landscape seats locked, buffering never moves buttons. Duplicate arrow: keep portrait, hide landscape only. Seekbar always-wide time seat 108dp every duration, never shrinks (owner decision, done 17c1853). One action=one feedback, one function=one button. Aspect one centre word. Double-tap side semicircle +10/+20/+40 honest boundary. Long-press speed feedback MX-like. Loader until first picture. Checked audio/subtitle row = actual track, instant pending, revert on failure. Hindi audio + English subtitles default where exist. Playlist = ALL episodes of season. Volume/brightness feedback opposite gesture hand (gesture volume LEFT, brightness RIGHT). Detail download one minimal pill, no circle/ring.
5. Lightness: stop Detail redraw under player; instant feedback first, revert on failure; cached/compressed/preloaded images exact size (hero w780, cards w342, detail w500, still w342), no reload/skeleton on return; cached played data, silent refresh expired link only if needed; remembered quality nearest fallback + RAM default (2GB 480/720 cap, 4GB 720, 6GB+ 720/1080, user choice wins); Detail preload behind poster (movie link + first ≤2min; series Ep1); episode-card tap plays directly; next-episode intro preload ≤2min; no auto-scroll default (toggle); feels like real app not website. Min Android 7 (minSdk 24).
6. Never duplicate existing app/backend feature under another name. Search map + grep first. New improvement ideas: tell user only, build only when user says. Approved plan only for big logic change (debate, examples, finalise, then implement).
7. Work automatically, fast, parallel fix+test loops, decide routine yourself. Ask only owner-only: money/cards, 2SV, physical taps, new Gmail/account, delete scope. (Keystore + seekbar decision done 31 Dec, no longer owner-owed.) Short PKT status, flaws first, English always. Detail/root-cause ask = full simple detail, never short trick.
8. Proof: exact real screenshots only, never fake/generated. Fix known/hidden bugs before spending Revyl minutes. Revyl rehanrad@gmail.com + Limrun asaanworks@gmail.com (2,000 credits) use automatically, close sessions without asking. Cloud browser only, never user mobile browser. Saved Gmail login use without asking (except new Revyl/Limrun accounts). Skip provider whose login fails, close browser.
9. Backend: dry-run default writers, --apply only after SQLite backup; never plain-copy WAL DB; RETIRED/.bak exit 64 never run; secrets never committed/printed; host truth from live DB, counts stale; exact height only proven, claimed labelled; /host-testing public = 404 keep; risky dirty ~34 lines held, no apply/delete without user scope+backup; restart only after py_compile+proof; no Gradle/Android SDK on VMs, CI is compile proof; neither VM idle (keep-busy, Oracle reclaim).
10. Cast removed 28 Dec, never silently restore. Missing CC/one language alone is not a bug. Kotlin comment trap: never slash-star sequence in comments.
11. AI models: use connected APIs (DeepSeek/Qwen/MiniMax etc) for coding lanes, split work, show which model did what. Inferway Qwen4 20M tokens exp 27 Jan 2027 approved but NO access path yet — never claim a model ran without concrete proof.
12. Before destructive/irreversible delete: confirm exact scope + backup proof first. Rating target 90+, ~85 reported 29 Dec, not reached.
13. Update these maps when file/feature/guard changes; save local + GitHub docs/project-map/ + Frankfurt + Mumbai.

## EVERY BACKEND FILE — exhaustive inventory (1100 files, regenerated 31 Dec 2026 ~14:14 PKT, no file omitted)
Purpose per folder below; feature-owning files also explained in map body above. Regenerate: app `git ls-tree -r --name-only origin/main`, backend `git ls-files` on Frankfurt.

### `.github/workflows/` (1)
`quarantine-test.yml`

### `(root)/` (19)
`.gitignore`, `OWNER_QUEUE.md`, `README.md`, `RECIPE_CHECK_FAST_20261218.md`, `VM_RULES.md`, `batch_prove_all_20261218.json`, `error3986.png`, `error3987.png`, `first3987-1.png`, `first3987-2.png`, `item1-play.png`, `lim3980-launch.png`, `play-card.png`, `play-card2.png`, `playing3984.png`, `playing3986.png`, `playing3986once.png`, `playing3987.png`, `requirements.txt`

### `admin/` (1)
`README.md`

### `admin/panel/` (3)
`README.md`, `run.py`, `start_admin_panel.py`

### `admin/panel/admin_v2/` (64)
`README.md`, `__init__.py`, `ads_premium.py`, `api_errors.py`, `app_contract_checker.py`, `app_design.py`, `auto_numbers.py`, `backup_before_write_guard.py`, `backup_guard.py`, `branding_config.py`, `cache_and_jobs.py`, `capture_play.py`, `catalog_links_admin.py`, `catalog_links_page.py`, `control_pairing_matrix.py`, `dashboard_charts.py`, `database_stores.py`, `db_console.py`, `domain_check.py`, `domain_health_check.py`, `door_validation.py`, `errors.py`, `feature_knobs_controls.py`, `fixture_app.py`, `helper_pack.py`, `helper_scripts.py`, `helper_security.py`, `hide_cache.py`, `host_control.py`, `html_templates.py`, `live_database_adapter.py`, `live_preview.py`, `live_stores.py`, `live_tv_warroom.py`, `operator_defaults_controls.py`, `orphan_controls.py`, `owner_recovery_cli.py`, `pairing.py`, `panel_business_logic.py`, `panel_http_server.py`, `premium_locks.py`, `proof_stats.py`, `prover_admin.py`, `ready_gate.py`, `recovery.py`, `release_center.py`, `safe_rules.py`, `safety_doctor.py`, `scraper_control.py`, `scraper_worker.py`, `security.py`, `security_helpers.py`, `seed_controls.py`, `server.py`, `services.py`, `smart.py`, `store.py`, `taxonomy_admin.py`, `templates.py`, `titles_editor.py`, `titles_editor_page.py`, `user_enforcement.py`, `user_words.py`, `waiting_hosts.py`

### `admin/panel/tools/` (3)
`README.md`, `backup_job.py`, `record_backup_verification.py`

### `admin/status/` (13)
`10xflix_status.json`, `7starhd_status.json`, `README.md`, `hdhub4u_status.json`, `hdtvb_status.json`, `katmoviehd_status.json`, `movienestbd_status.json`, `moviesdrive_status.json`, `multimovies_status.json`, `rareanimes_status.json`, `rogmovies_status.json`, `ssrmovies_status.json`, `vegamovies_status.json`

### `api/` (15)
`README.md`, `ads_policy.py`, `app_adapter.py`, `app_adapter.py.pre-prof-20261219`, `catalog_api.py`, `catalog_index.py`, `crash_report_store.py`, `debug_report_store.py`, `home_section_reader.py`, `host_debug_store.py`, `language_cards.py`, `playback_telemetry.py`, `premium_locks.py`, `report_quarantine.py`, `server.py`

### `config/` (2)
`README.md`, `env.example`

### `config/caddy/` (2)
`Caddyfile`, `README.md`

### `config/registries/` (4)
`README.md`, `domain_registry.json`, `host_registry.json`, `live_tv_registry.json`

### `config/systemd/` (3)
`README.md`, `radd-admin-panel.service`, `radd-sample-api.service`

### `contracts/` (3)
`ContractGoldenTest.kt`, `README.md`, `golden_shapes.json`

### `db/` (3)
`README.md`, `catalog_schema.sql`, `schema.sql`

### `db/migrations/` (23)
`0001_control_plane`, `0001_panel_control_plane.py`, `0002_frankfurt_bridge`, `0002_panel_app_bridge.py`, `0003_host_registry`, `0003_host_registry.py`, `0004_site_registry`, `0004_site_registry.py`, `0005_download_host_registry.py`, `0006_inner_fallback_hosts.py`, `0007_titles_trending_covering_index.py`, `0008_search_browse_sort_indexes.py`, `0009_search_q_candidates_popularity_fts.py`, `0010_track_known_per_kind.py`, `0011_source_path.py`, `0012_rendition_speed_cost.py`, `0099_download_hosts_migrate_20261218.py`, `0099_inner_hosts_migrate_20261218.py`, `README.md`, `control_plane_migrate.py`, `frankfurt_bridge_migrate.py`, `host_registry_migrate.py`, `site_registry_migrate.py`

### `db/users/` (1)
`README.md`

### `deploy/` (1)
`README.md`

### `deploy/systemd/` (3)
`README.md`, `radd-scraper-worker.service`, `radd-scraper-worker.timer`

### `docs/` (88)
`ADMIN_APP_DECODE_PROMPT_20261222.md`, `ADMIN_CATALOG_LINKS_20261223.md`, `ADMIN_CONTROL_20261222.md`, `ADMIN_FULL_CONTROL_20261221.md`, `ADMIN_PANEL_FULL_CONTROL_20261221.md`, `ADMIN_PANEL_STRUCTURE_FIX_20261221.md`, `ADMIN_SECURITY_20261223.md`, `ADMIN_SHELL_CONTROL_20261222.md`, `ADMIN_VISUAL_CHECKLIST_20261223.md`, `ALL_HOSTS.md`, `BACKUP_OFFLOAD_MANIFEST_20261222.tsv`, `BACKUP_RETENTION_20261222.md`, `CHECKPOINT_20261221_1600.md`, `CLOUDFLARE_DISK_LANE3_20261223.md`, `CONDITIONAL_AUDIT100.md`, `CONDITIONAL_CAPTURE.md`, `CONDITIONAL_METADATA.md`, `DB_AUDIT_20261220.md`, `DOMAIN_DOCTOR_CHECKLIST.md`, `DOWNLOADER_DEEP_20261222.md`, `DOWNLOADER_SIMPLIFY_AUDIT_20261220.md`, `DOWNLOADER_TRUTH.md`, `DOWNLOAD_FLAG_FIX_20261222.md`, `DOWNLOAD_HOST_AUDIT.md`, `DOWNLOAD_PREPARE_AUDIT.md`, `EMIT_AUDIT100_ALL.md`, `FALLBACK_POOL.md`, `FEATURE_KNOBS_20261222.md`, `FUTURE_TOGGLES_SMS_20261222.md`, `HOST_CHAIN_CAPTURES_20261222.md`, `HOST_DETAIL.csv`, `HOST_DETAIL.md`, `HOST_PROOF_MATRIX.csv`, `HOST_PROOF_MATRIX.md`, `HOST_PROOF_NEXT_20261221.md`, `HOST_RECIPE_AUDIT20.md`, `HOST_RECIPE_CHECKLIST.md`, `HOST_STATUS_TRUTH.md`, `HOST_TABLE.md`, `HOST_TRUTH_20261220.md`, `HOST_TRUTH_20261222.md`, `ILLOGICAL_APP_THINGS_20261222.md`, `LANE9_ENTITLEMENT_20261223.md`, `LANE_AUDIT.md`, `LAUNCH_AUDIT_20261220.md`, `LIVE_CHANNELS_OLD_DATA_AUDIT.md`, `LIVE_IMPORT_PREPARE.md`, `LIVE_OLD_SOURCE_FORGOTTEN_IDEAS.md`, `LIVE_VALIDATE_LANE4_20261223.md`, `LIVE_VALIDATION_SAMPLE.md`, `LONG_HOST_AUDIT_BATCH.md`, `MAJOR_REMAINING_GAP_AUDIT.md`, `METADATA_SAFE_FILL.md`, `MUMBAI_QUEUE_SLICE.md`, `OLD_FEATURE_CHECKLIST.md`, `OVERNIGHT_PLAN.md`, `OWN_MEDIA_PROOF_PLAN_20261221.md`, `PER_TITLE_EMIT_COUNTS.md`, `PREMIUM_SIMPLE_CONTROL_20261222.md`, `PROBE_GUARDS_PANEL_AUDIT.md`, `PUBLISH_CHECKLIST.md`, `QUALITY_TRUTH.md`, `RADD_20_YEAR_SCALE_20261222.md`, `RANKING_APPLY.md`, `RANKING_DIVERSITY_AUDIT.md`, `RANKING_REBUILD_DRYRUN_DEAD.md`, `RANKING_SCORE_FIELDS_AUDIT.md`, `README.md`, `RECIPE_HARNESS.md`, `REMAINING_HOSTS_AUDIT.md`, `REMAINING_TEMPLATE_AUDIT.md`, `SANITIZED_HOST_RECIPE_AUDIT_FOR_GEMINI.md`, `SCRAPER_CONTROL_20261223.md`, `SCRAPER_WORKER_20261223.md`, `SCRAPE_LANE_A_20261222.md`, `SCRAPE_REQUESTS_20261222.md`, `SCRAPE_RESULTS_20261222.md`, `SECURITY_QUARANTINE_20261223.md`, `SERVING_PRIORITY.md`, `STRUCTURE.md`, `SUMMARY_20261221_2100.md`, `TEAMF_DATA_COMPLETENESS_20261223.md`, `TEAM_E_BACKEND_TRUTH_20261223.md`, `TITLE_LIST_100.md`, `UI_SCREENS_CHECKLIST.md`, `ULTRAMOD_RECIPE_AUDIT.md`, `USER_HATE_FLAWS_20261222.md`, `VIDARA_RECIPE_AUDIT.md`

### `hosts/` (1)
`README.md`

### `hosts/cinera/` (1)
`RECIPE.md`

### `hosts/cineverse/` (1)
`README.md`

### `hosts/earnvids/` (1)
`RECIPE.md`

### `hosts/filemoon/` (1)
`RECIPE.md`

### `hosts/gd_mirror/` (1)
`RECIPE.md`

### `hosts/gofile/` (1)
`RECIPE.md`

### `hosts/hubcloud/` (2)
`RECIPE.md`, `recipe.json`

### `hosts/nexus/` (1)
`RECIPE.md`

### `hosts/vidbolt/` (2)
`RECIPE.md`, `recipe.json`

### `hosts/vidlinko/` (1)
`RECIPE.md`

### `hosts/vidout/` (1)
`README.md`

### `hosts/vidrift/` (1)
`README.md`

### `hosts/vsembed/` (1)
`RECIPE.md`

### `ranking/` (37)
`README.md`, `apply_batch_prove_20261218.py`, `apply_proven_recipe_links.py`, `batch_prove.py`, `batch_prove_all_20261218.py`, `download_prove.py`, `host_method_prove.py`, `merge_slice_floor.py`, `primary_rank.py`, `probe_cineverse.py`, `probe_cineverse_links.py`, `probe_gd.py`, `probe_google_drive_mirror_links.py`, `probe_hidden_cineverse_20261218.py`, `probe_hidden_gd_20261218.py`, `probe_hidden_subsources_20261218.py`, `probe_hidden_title_links.py`, `probe_hidden_title_subsources.py`, `probe_hidden_working_hosts_20261218.py`, `probe_sole_fallback_20261218.py`, `probe_sole_recipe_fallbacks.py`, `probe_subsources.py`, `probe_working_hosts.py`, `promote_hidden_streamhg_20261218.py`, `promote_hidden_working_hosts_20261218.py`, `promote_host_state.py`, `promote_proven_hidden_title_links.py`, `promote_streamhg.py`, `promote_streamhg_links.py`, `promote_working_hosts.py`, `prove_all_recipe_links.py`, `recompute.py`, `recompute_serving_status.py`, `rendition_size_guard.py`, `serving_recompute.py`, `serving_recompute.py.pre-prof-20261219`, `track_list_writer.py`

### `recipes/` (26)
`README.md`, `alias_recipe_templates.py`, `alias_templates_all_20261218.py`, `alias_templates_all_20261218.py.pre-prof-20261219`, `browser_capture.py`, `check_recipes.py`, `checker.py`, `generic_embed_recipe_templates.py`, `generic_templates_all_20261218.py`, `generic_templates_all_20261218.py.pre-prof-20261219`, `host_resolvers.py`, `legacy_host_recipe_templates.py`, `old_recipe_templates_20261218.py`, `old_recipe_templates_20261218.py.pre-prof-20261219`, `old_resolvers.py`, `old_resolvers.py.pre-prof-20261219`, `packer_recipe_templates.py`, `packer_templates_20261218.py`, `packer_templates_20261218.py.pre-prof-20261219`, `recipe_checker_fast.py`, `recipe_checker_fast.py.pre-prof-20261219`, `resolvers.py`, `templates_alias.py`, `templates_generic.py`, `templates_legacy.py`, `templates_packer.py`

### `scraper/` (33)
`README.md`, `audit.py`, `capture.py`, `capture_download_links.py`, `capture_downloads_sample_20261218.py`, `capture_missing_scraper_data.py`, `capture_multimovies_complete.py`, `capture_multimovies_complete.py.pre-prof-20261219`, `capture_one_new_title_20261218.py`, `capture_one_title.py`, `capture_people_biographies.py`, `capture_people_biography_20261218.py`, `capture_rendition_duration_20261218.py`, `capture_scraper_gaps_20261218.py`, `capture_video_duration.py`, `check_scraper_fields.py`, `fast.py`, `fast_catalog_scraper.py`, `field_map.py`, `ingest_catalog.py`, `multimovies_field_map.py`, `recapture40_and_five_new_20261218.py`, `recapture_sample_and_new_titles.py`, `scrape_fast_20261218.py`, `scrape_fast_20261218.py.pre-prof-20261219`, `scrape_fast_checkpoint.json`, `scrape_fast_resume_20261219073231.jsonl`, `scrape_fast_resume_bench-changed-20261218.jsonl`, `scrape_fast_resume_bench-force-20261218.jsonl`, `scraper_audit_20261218.py`, `scraper_audit_20261218.py.pre-prof-20261219`, `scraper_field_map_20261218.py`, `scraper_field_map_20261218.py.pre-prof-20261219`

### `scraper/sites/` (3)
`README.md`, `multimovies.py`, `multimovies_capture.py`

### `scripts/` (20)
`README.md`, `backup_auto.py`, `backup_cap_enforce.py`, `backup_rotation.py`, `batch_template.py`, `cas_land.py`, `cloudflare_trusted_ranges_refresh.py`, `deploy.sh`, `deploy_frankfurt_sample.sh`, `deploy_frankfurt_sample.sh.pre-prof-20261219`, `deploy_sample_api.sh`, `disk_guard_lane10.py`, `lane_run.py`, `load_slot.py`, `new_title_sitemap_check.py`, `port_owner_check.py`, `rename_backend_simple_names.py`, `restart_service.sh`, `stale_pin_fixer.py`, `write_backend_readmes.py`

### `servers/` (1)
`README.md`

### `servers/frankfurt/` (1)
`README.md`

### `sites/` (1)
`README.md`

### `sites/multimovies/` (1)
`README.md`

### `staging/deadline2h/` (5)
`cycle_end_loadcap_restart.py`, `gen_lanes_yield.py`, `gen_unproven12.py`, `merge_batch.py`, `merge_loop_unproven12.py`

### `subhosts/` (1)
`README.md`

### `subhosts/admin/` (1)
`README.md`

### `subhosts/api/` (1)
`README.md`

### `subhosts/code/` (1)
`README.md`

### `tests/` (651)
`README.md`, `__init__.py`, `_tmp_cleanup.py`, `conftest.py`, `test_add_refund_note_strict_shape_door.py`, `test_admin_account_active_picker_form.py`, `test_admin_accounts_sessions_leftover_doors.py`, `test_admin_ads_premium_plain_words_unknown_dash.py`, `test_admin_analytics_capped_totals.py`, `test_admin_analytics_compute_door.py`, `test_admin_analytics_export_capped_totals.py`, `test_admin_analytics_plain_words_unknown_dash.py`, `test_admin_analytics_projection_age_truth.py`, `test_admin_app_design_plain_words_unknown_dash.py`, `test_admin_audit_capped_totals.py`, `test_admin_audit_export_capped_totals.py`, `test_admin_audit_plain_words_unknown_dash.py`, `test_admin_auth_telemetry_card.py`, `test_admin_auto_numbers.py`, `test_admin_backup_job_cli_noecho.py`, `test_admin_branding_plain_page_words.py`, `test_admin_branding_plain_words_unknown_dash.py`, `test_admin_broadcasts_capped_totals.py`, `test_admin_broadcasts_plain_words_unknown_dash.py`, `test_admin_capped_list_registry.py`, `test_admin_capped_showing_definition_shared_pin.py`, `test_admin_cards_restore_picker_form.py`, `test_admin_catalog_link_picker_form.py`, `test_admin_catalog_links.py`, `test_admin_catalog_links_capped_totals.py`, `test_admin_catalog_section_picker_form.py`, `test_admin_category_works_capped_totals.py`, `test_admin_config_history_capped_totals.py`, `test_admin_content_plain_words_unknown_dash.py`, `test_admin_content_safety_block_form.py`, `test_admin_control_lane6.py`, `test_admin_control_plain_words_unknown_dash.py`, `test_admin_control_titles_capped_totals.py`, `test_admin_count_truth_ready_gate.py`, `test_admin_dashboard_capped_totals.py`, `test_admin_data_completeness_teamf.py`, `test_admin_data_health_plain_words_unknown_dash.py`, `test_admin_db_console.py`, `test_admin_db_console_plain_words_unknown_dash.py`, `test_admin_definition_broadcasts_cards.py`, `test_admin_definition_card_help.py`, `test_admin_definition_catalog_audio_pair.py`, `test_admin_definition_catalog_links_nested.py`, `test_admin_definition_catalog_renditions_pair.py`, `test_admin_definition_catalog_subtitle_pair.py`, `test_admin_definition_catalog_units_episodes_pair.py`, `test_admin_definition_dashboard_charts_hosts_pair.py`, `test_admin_definition_dashboard_charts_links_pair.py`, `test_admin_definition_dashboard_charts_live_cat_country_pair.py`, `test_admin_definition_dashboard_charts_live_enabled_pair.py`, `test_admin_definition_dashboard_charts_live_total_single.py`, `test_admin_definition_dashboard_charts_quality_pair.py`, `test_admin_definition_dashboard_charts_titles_proven_pair.py`, `test_admin_definition_dashboard_charts_titles_visible_pair.py`, `test_admin_definition_dashboard_charts_units_pair.py`, `test_admin_definition_dashboard_hosts_nested.py`, `test_admin_definition_dashboard_titles_visible_nested.py`, `test_admin_definition_domains_cards.py`, `test_admin_definition_domains_nested.py`, `test_admin_definition_host_control_hosts_total.py`, `test_admin_definition_host_recipe_nested.py`, `test_admin_definition_host_registry_cards.py`, `test_admin_definition_inbox_cards.py`, `test_admin_definition_inbox_nested.py`, `test_admin_definition_live_languages_all_single.py`, `test_admin_definition_live_missing_logo_epg_pair.py`, `test_admin_definition_live_tv_top_cards.py`, `test_admin_definition_live_tv_warroom_pair.py`, `test_admin_definition_live_unverified_countries_pair.py`, `test_admin_definition_live_warroom_serving_favourites_pair.py`, `test_admin_definition_live_warroom_total_validated_pair.py`, `test_admin_definition_money_cards.py`, `test_admin_definition_reports_cards.py`, `test_admin_definition_titles_editor_pair.py`, `test_admin_definition_top_cards.py`, `test_admin_definition_users_cards.py`, `test_admin_definition_users_new_revoked_nested.py`, `test_admin_definition_users_vip_share_nested.py`, `test_admin_definitions_truth.py`, `test_admin_destination_plain_titles.py`, `test_admin_destructive_door_form_registry.py`, `test_admin_devices_capped_scope_shared_pin.py`, `test_admin_domain_capped_scope_shared_pin.py`, `test_admin_domain_lists_capped_totals.py`, `test_admin_domains_plain_words_unknown_dash.py`, `test_admin_fleet_audit_capped_totals.py`, `test_admin_fleet_capped_scope_shared_pin.py`, `test_admin_fleet_plain_words_unknown_dash.py`, `test_admin_helper_host_capped_totals.py`, `test_admin_helper_scripts_capped_scope_shared_pin.py`, `test_admin_helper_scripts_plain_words_unknown_dash.py`, `test_admin_helper_security_plain_words_unknown_dash.py`, `test_admin_hidden_capped_totals.py`, `test_admin_home_plain_words_unknown_dash.py`, `test_admin_host_control.py`, `test_admin_host_control_ready_wording.py`, `test_admin_host_feedback_capped_scope_shared_pin.py`, `test_admin_host_feedback_capped_totals.py`, `test_admin_host_feedback_plain_words_unknown_dash.py`, `test_admin_host_registry_capped_totals.py`, `test_admin_host_testing_page.py`, `test_admin_hosts_plain_words_unknown_dash.py`, `test_admin_hosts_simple_page.py`, `test_admin_inbox_plain_words_unknown_dash.py`, `test_admin_inbox_reports_count_truth.py`, `test_admin_lane12d.py`, `test_admin_ledger_accounts_capped_summary.py`, `test_admin_links_evidence_picker_form.py`, `test_admin_list_payments_capped_totals.py`, `test_admin_live_adapter_capped_totals.py`, `test_admin_live_plain_words_unknown_dash.py`, `test_admin_live_preview_capped_totals.py`, `test_admin_live_preview_plain_words_unknown_dash.py`, `test_admin_live_preview_sections_lane6.py`, `test_admin_live_tv_plain_words_unknown_dash.py`, `test_admin_livetv_users_team4.py`, `test_admin_monetization_plain_words_unknown_dash.py`, `test_admin_money_plain_words_unknown_dash.py`, `test_admin_more_destination_plain_names.py`, `test_admin_more_plain_labels.py`, `test_admin_more_site_registry_plain_label.py`, `test_admin_movie_requests_capped_totals.py`, `test_admin_new_db_capped_totals.py`, `test_admin_new_db_plain_words_unknown_dash.py`, `test_admin_page_render_lane5.py`, `test_admin_payment_history_showing_shared_pin.py`, `test_admin_payments_account_capped_totals.py`, `test_admin_proof_stats_capped_totals.py`, `test_admin_proof_stats_truth.py`, `test_admin_prover_plain_words_unknown_dash.py`, `test_admin_prover_recent_capped_totals.py`, `test_admin_prune_rendered_form.py`, `test_admin_ready_wording_duplicates.py`, `test_admin_refund_note_form.py`, `test_admin_release_plain_words_unknown_dash.py`, `test_admin_reports_plain_words_unknown_dash.py`, `test_admin_requests_plain_words_unknown_dash.py`, `test_admin_review_queue_capped_scope_shared_pin.py`, `test_admin_review_queue_capped_totals.py`, `test_admin_safe_rules_plain_words_unknown_dash.py`, `test_admin_scheduled_capped_totals.py`, `test_admin_scraper_capped_totals.py`, `test_admin_scraper_control.py`, `test_admin_scraper_worker.py`, `test_admin_scraper_worker_cli_noecho.py`, `test_admin_scrapers_plain_file_env_exact.py`, `test_admin_scrapers_plain_inventory.py`, `test_admin_scrapers_plain_inventory_site_values.py`, `test_admin_scrapers_plain_queue_logs_timer.py`, `test_admin_scrapers_plain_title_finding_main.py`, `test_admin_scrapers_plain_title_finding_site_cards.py`, `test_admin_scrapers_plain_top_stats.py`, `test_admin_search_plain_words_unknown_dash.py`, `test_admin_search_works_capped_totals.py`, `test_admin_search_works_fallback_capped_totals.py`, `test_admin_sections_plain_words_unknown_dash.py`, `test_admin_sessions_login_capped_totals.py`, `test_admin_settings_plain_words_unknown_dash.py`, `test_admin_shared_nav_labels_clean_pin.py`, `test_admin_shared_nav_plain_db_prover_fleet_domains.py`, `test_admin_shared_nav_plain_registry_feedback.py`, `test_admin_shared_nav_plain_scrapers_hosts.py`, `test_admin_shown_label_surfaces.py`, `test_admin_shown_quality_unknown.py`, `test_admin_site_registry_capped_totals.py`, `test_admin_site_registry_plain_words_unknown_version.py`, `test_admin_site_registry_simple_mobile.py`, `test_admin_site_settings_one_name_pin.py`, `test_admin_source_settings_plain_bottom.py`, `test_admin_source_settings_plain_top.py`, `test_admin_start_panel_cli_noecho.py`, `test_admin_taxonomy.py`, `test_admin_taxonomy_capped_totals.py`, `test_admin_taxonomy_plain_words_unknown_dash.py`, `test_admin_title_get_capped_totals.py`, `test_admin_title_links_plain_words_unknown_dash.py`, `test_admin_titles_duplicates_capped_totals.py`, `test_admin_titles_editor.py`, `test_admin_titles_health_capped_totals.py`, `test_admin_titles_plain_words_unknown_dash.py`, `test_admin_tuning_plain_words_unknown_dash.py`, `test_admin_usage_plain_words_unknown_dash.py`, `test_admin_usage_unknown_dash.py`, `test_admin_user_enforcement.py`, `test_admin_user_payment_history_fallback_capped_totals.py`, `test_admin_user_sessions_devices_capped.py`, `test_admin_users_plain_words_unknown_dash.py`, `test_admin_visible_unproven_truth.py`, `test_admin_visual_ads_premium_adslot_dense.py`, `test_admin_visual_ads_premium_ap_line_sticky_dense.py`, `test_admin_visual_ads_premium_caps_label_dense.py`, `test_admin_visual_ads_premium_card_h3_dense.py`, `test_admin_visual_ads_premium_card_p_dense.py`, `test_admin_visual_ads_premium_every_label_dense.py`, `test_admin_visual_ads_premium_intro_section_premium_dense.py`, `test_admin_visual_ads_premium_switch_label_dense.py`, `test_admin_visual_analytics_h3_label_dense.py`, `test_admin_visual_app_design_dense.py`, `test_admin_visual_app_design_h3_p_dense.py`, `test_admin_visual_app_design_label_dense.py`, `test_admin_visual_audit_h3_p_label_dense.py`, `test_admin_visual_branding_dense.py`, `test_admin_visual_branding_h3_p_dense.py`, `test_admin_visual_branding_label_dense.py`, `test_admin_visual_broadcasts_h3_p_label_dense.py`, `test_admin_visual_catalog_links_h3_p_label_dense.py`, `test_admin_visual_control_h3_p_label_dense.py`, `test_admin_visual_dashboard_h3_p_li_label_dense.py`, `test_admin_visual_data_health_h3_p_label_dense.py`, `test_admin_visual_db_console_h3_p_label_dense.py`, `test_admin_visual_dense_coverage_index.py`, `test_admin_visual_domains_h3_p_label_dense.py`, `test_admin_visual_fleet_h3_p_label_dense.py`, `test_admin_visual_helper_pack_actions_dense.py`, `test_admin_visual_helper_pack_dense.py`, `test_admin_visual_helper_scripts_h3_p_label_dense.py`, `test_admin_visual_helper_security_dense.py`, `test_admin_visual_helper_security_h3_p_dense.py`, `test_admin_visual_helper_security_sec_line_dense.py`, `test_admin_visual_host_dense.py`, `test_admin_visual_host_feedback_h3_p_label_dense.py`, `test_admin_visual_host_h3_p_dense.py`, `test_admin_visual_host_label_table_dense.py`, `test_admin_visual_host_registry_button_contrast.py`, `test_admin_visual_hosts_h3_p_label_dense.py`, `test_admin_visual_inbox_h3_p_label_dense.py`, `test_admin_visual_lane11.py`, `test_admin_visual_lane12.py`, `test_admin_visual_lane12b.py`, `test_admin_visual_lane12c.py`, `test_admin_visual_lane5.py`, `test_admin_visual_lane6.py`, `test_admin_visual_lane7.py`, `test_admin_visual_live_h3_p_label_dense.py`, `test_admin_visual_live_preview_h3_p_dense.py`, `test_admin_visual_live_tv_empty_alert_kpi_tree_dense.py`, `test_admin_visual_live_tv_h3_p_label_dense.py`, `test_admin_visual_live_tv_js_card_meta_edit_label_dense.py`, `test_admin_visual_login_p_label_dense.py`, `test_admin_visual_monetization_h3_p_label_dense.py`, `test_admin_visual_money_h3_p_label_dense.py`, `test_admin_visual_more_h3_p_label_dense.py`, `test_admin_visual_new_db_h3_p_label_dense.py`, `test_admin_visual_panel_secondary_button_contrast.py`, `test_admin_visual_proof_h3_p_label_dense.py`, `test_admin_visual_prover_h3_p_label_dense.py`, `test_admin_visual_release_dense.py`, `test_admin_visual_release_form_labels_dense.py`, `test_admin_visual_release_h3_p_flaw_ok_dense.py`, `test_admin_visual_release_table_rows_dense.py`, `test_admin_visual_replacement.py`, `test_admin_visual_reports_h3_p_label_dense.py`, `test_admin_visual_requests_h3_p_label_dense.py`, `test_admin_visual_safe_rules_dense.py`, `test_admin_visual_safe_rules_h3_p_label_dense.py`, `test_admin_visual_scraper_actions_dense.py`, `test_admin_visual_scraper_actions_label_dense.py`, `test_admin_visual_scraper_add_card_dense.py`, `test_admin_visual_scraper_dense.py`, `test_admin_visual_scraper_empty_p_dense.py`, `test_admin_visual_scraper_head_timer_p_dense.py`, `test_admin_visual_scraper_head_timer_section_h3_dense.py`, `test_admin_visual_scraper_sched_label_dense.py`, `test_admin_visual_scraper_search_label_dense.py`, `test_admin_visual_scraper_search_pager_dense.py`, `test_admin_visual_scraper_search_section_p_dense.py`, `test_admin_visual_scraper_site_card_dense.py`, `test_admin_visual_scraper_site_h3_dense.py`, `test_admin_visual_scraper_site_p_dense.py`, `test_admin_visual_scraper_stats_dense.py`, `test_admin_visual_scraper_tables_dense.py`, `test_admin_visual_search_h3_p_label_dense.py`, `test_admin_visual_sections_h3_p_label_dense.py`, `test_admin_visual_settings_h3_p_label_dense.py`, `test_admin_visual_site_registry_h3_p_label_dense.py`, `test_admin_visual_taxonomy_h3_p_label_dense.py`, `test_admin_visual_titles_h3_p_label_dense.py`, `test_admin_visual_titles_h4_history_dense.py`, `test_admin_visual_tuning_h3_p_label_dense.py`, `test_admin_visual_usage_h3_p_label_dense.py`, `test_admin_visual_users_h3_p_label_dense.py`, `test_admin_visual_waiting_hosts_dense.py`, `test_admin_waiting_hosts.py`, `test_admin_waiting_ready_wording.py`, `test_ads_policy_20261224.py`, `test_anonymous_account_token.py`, `test_api_catalog_cli_argv_echo.py`, `test_api_library_script_guards.py`, `test_apk4643_download_estimate_range.py`, `test_apk4776_slim_panel_gate.py`, `test_approve_payment_strict_shape_door.py`, `test_archive_cli_noecho_recount.py`, `test_audio_count_tier_truth.py`, `test_auth_login_door.py`, `test_auth_logout_door.py`, `test_auth_mode_telemetry.py`, `test_auth_owner_fixture_recount_pin.py`, `test_auth_password_change_door.py`, `test_auth_require_role_actor_door.py`, `test_auth_session_actor_door.py`, `test_auth_validate_session_csrf.py`, `test_auto_numbers_ready_wording.py`, `test_autoshow_frame_20261224.py`, `test_backend_live_pagination_config_slim3.py`, `test_backend_safety_20261229.py`, `test_backup_auto_argv_echo.py`, `test_backup_auto_marker_lane12c.py`, `test_backup_rotation_argv_echo.py`, `test_backup_rotation_compress.py`, `test_backup_rotation_folder_cap_20261231.py`, `test_backup_rotation_guard.py`, `test_backup_rotation_retention_20261231.py`, `test_backups_cli_noecho_recount.py`, `test_batch_template_argv_echo.py`, `test_beacon_panel_20261227.py`, `test_beacon_quorum_20261226.py`, `test_branding_config.py`, `test_branding_design_ads_save_doors.py`, `test_branding_stale_label_reconcile.py`, `test_browse_bollywood_bigram_window.py`, `test_browse_bollywood_trending_type_drive.py`, `test_browse_industry_candidate.py`, `test_browse_one_char_non_trending.py`, `test_browse_trending_height_tiebreak.py`, `test_can_download_pool_truth_20261227.py`, `test_capture_people_biographies_cli_argv_echo.py`, `test_capture_play.py`, `test_card_badge_truth_20261224.py`, `test_cas_land.py`, `test_cas_land_argv_echo.py`, `test_cast_fill_keyless.py`, `test_catalog_gate_cache_doors.py`, `test_catalog_gate_cache_remaining.py`, `test_catalog_hidden_cache_key.py`, `test_catalog_hr_cache_key.py`, `test_catalog_index_20261226.py`, `test_catalog_inner_cache_gate_key.py`, `test_catalog_links_ready_wording.py`, `test_catalog_persist_dedupe_lru.py`, `test_catalog_play_single_flight.py`, `test_catalog_probe_pool_cache_key.py`, `test_catalog_ranked_play_cache_cap.py`, `test_catalog_rc_resp_cache_db_identity.py`, `test_catalog_ready_schema_lru.py`, `test_catalog_recipe_media_type_hole.py`, `test_catalog_save_doors.py`, `test_catalog_seed_cache_ttl.py`, `test_catalog_tuning_cache_key.py`, `test_category_card_controls.py`, `test_category_works_unresolved.py`, `test_category_writer_false_control.py`, `test_checker_queue_regen_retry.py`, `test_client_echo_headers_20261228.py`, `test_client_ip_lane11b.py`, `test_cloudflare_argv_echo.py`, `test_composite_action_refs_guard.py`, `test_conditional_proof_gzip_related_20261229.py`, `test_config_cli_noecho_recount.py`, `test_config_slim_lane4.py`, `test_contracts_cli_argv_echo.py`, `test_control_list_fresh_db_seed_integration.py`, `test_control_set_save_door.py`, `test_control_settings_coverage_audit.py`, `test_crash_reports_20261229.py`, `test_dashboard_hide_cache_key.py`, `test_db_migration_0008_cli_argv_echo.py`, `test_db_migration_0009_cli_argv_echo.py`, `test_db_migration_0010_cli_argv_echo.py`, `test_db_migration_0011_source_path.py`, `test_detail_next_units_20261224.py`, `test_detail_prints_slim_20261224.py`, `test_detail_recipe_no_server_mint_20261230.py`, `test_deterministic_miss_serving.py`, `test_dhurandhar_hedge_metadata_20261224.py`, `test_disk_guard_cli_argv_echo.py`, `test_docs_cli_noecho_recount.py`, `test_domain_apply_rollback_door.py`, `test_domain_candidate_failover_door.py`, `test_domain_dns_pinning_door.py`, `test_domain_validate_door.py`, `test_domain_watch.py`, `test_download_primary_repair.py`, `test_download_prove_fail_rows_20261229.py`, `test_download_prove_header_parity_20261231.py`, `test_download_prove_hls_20261231.py`, `test_download_prove_reproof_20261229.py`, `test_download_size_band_guide_20261224.py`, `test_duration_guard_stale.py`, `test_env_gitignore_guard_recount.py`, `test_episode_availability_false_control.py`, `test_episode_runtime_override.py`, `test_external_subtitle_token.py`, `test_feature_knobs_controls_seed.py`, `test_first_frame_identity_20261224.py`, `test_fleet_run_door.py`, `test_fresh_db_seed_doors_control_set.py`, `test_fresh_db_seed_doors_safe_helper_live.py`, `test_generic_fullscreen_grey_series_print_20261227.py`, `test_github_cli_noecho_recount.py`, `test_guide_subtitle_truth_20261224.py`, `test_heavy_load_slot_adoption.py`, `test_helper_pack.py`, `test_helper_pack_save_door.py`, `test_helper_scripts.py`, `test_helper_scripts_save_door.py`, `test_helper_security_save_door.py`, `test_hide_cache_collect_counts.py`, `test_hide_cache_shared_helper.py`, `test_hide_pause_save_doors.py`, `test_hide_work_all_surfaces.py`, `test_hide_work_app_reader.py`, `test_hls_rendition_group_truth_20261224.py`, `test_host_apply_door.py`, `test_host_census_integrator_20261224.py`, `test_host_control_off_proven_links_20261227.py`, `test_host_isolation.py`, `test_host_play_pool_20261224.py`, `test_host_registry_test_door.py`, `test_host_truth_sync_lane5.py`, `test_host_validate_door.py`, `test_inbox_broadcast_requests_save_doors.py`, `test_insertunit_checker_honest_miss.py`, `test_insertunit_recipe_page_20261231.py`, `test_lane11_admin_flip.py`, `test_lane11c_cf_cors.py`, `test_lane11d_security.py`, `test_lane11e_security.py`, `test_lane11f_restart_token.py`, `test_lane11g_deploy_retire_port_owner.py`, `test_lane5_wire_version.py`, `test_lane6_security.py`, `test_lane7_bad_input_no_crash.py`, `test_lane7b_hd_label_admin_root.py`, `test_lane7d_registry_cache.py`, `test_lane7f_registry_fingerprint.py`, `test_lane7g_registry_get_cache.py`, `test_lane8b_dns_rebinding.py`, `test_lane8c_mobile_dns_guard.py`, `test_laneB_band_category_20261224.py`, `test_laneD_episode_identity_20261224.py`, `test_lane_load_slot_cli_argv_echo.py`, `test_lane_run_argv_echo.py`, `test_lane_run_yield.py`, `test_language_cards_20261224.py`, `test_legacy_recipe_templates.py`, `test_legacy_stream_502_20261229.py`, `test_links_evidence_door.py`, `test_live_database_adapter_cli_noecho.py`, `test_live_import_prepare_cli_noecho.py`, `test_live_preview_api_ready_wording.py`, `test_live_preview_cli_noecho.py`, `test_live_preview_primary_host_gate.py`, `test_live_preview_seed_app_rules_shape.py`, `test_live_publish_truth_r0580.py`, `test_live_tv_warroom_cli_noecho.py`, `test_live_wave1_20261224.py`, `test_livetv_add_writer_strict.py`, `test_livetv_domains_fleet_save_doors.py`, `test_livetv_expired_hdnts_guard.py`, `test_livetv_expired_jwt_guard.py`, `test_livetv_serve_time_expiry_judge.py`, `test_livetv_set_import_recheck_rename_strict.py`, `test_livetv_update_delete_writer_strict.py`, `test_load_slot_adoption.py`, `test_load_slot_batch_template.py`, `test_logo_poster_backdrop_surfaces.py`, `test_logo_url_v2_browse.py`, `test_logs_cli_noecho_recount.py`, `test_merge_batch_duration_tier.py`, `test_merge_slice_floor_writer.py`, `test_metadata_api_all_use_20261225.py`, `test_metadata_truth_4625_20261224.py`, `test_mint_neighbors_pool_gate_20261229.py`, `test_mobile_report_token.py`, `test_mobile_setup_token_header.py`, `test_mp4_moov_track_truth_20261224.py`, `test_multimovies_capture_cli_argv_echo.py`, `test_multimovies_field_map.py`, `test_multimovies_parsers.py`, `test_new_title_sitemap_cli_argv_echo.py`, `test_old_recipe_templates_20261218.py`, `test_old_recipe_templates_20261218.py.pre-prof-20261219`, `test_onboarding_panel_paint.py`, `test_operator_defaults_controls_seed.py`, `test_orphan_controls_seed.py`, `test_owner_recovery_argv_echo.py`, `test_panel_business_ready_wording.py`, `test_panel_mirror_detail_live_language.py`, `test_panel_mirror_new_look.py`, `test_parsers.py`, `test_pause_category_home_truth.py`, `test_pause_flag_strict_shape_door.py`, `test_people_list_aggregate.py`, `test_pin_registry_guard.py`, `test_pinned_slider_unresolved.py`, `test_play_speed_20261223.py`, `test_playable0_queue_lane.py`, `test_playback_telemetry_20261224.py`, `test_player_truth_sources_tiers.py`, `test_pool_promise_truth_20261227.py`, `test_port_owner_check_cli_argv_echo.py`, `test_posts_len2_industry_workref_candidate.py`, `test_posts_one_char_candidate.py`, `test_premium_locks_20261224.py`, `test_prepare_empty_ok_truth_20261229.py`, `test_prewarm_batch_20261224.py`, `test_prewarm_region_false_control.py`, `test_primary_ranking_20261224.py`, `test_proof_floor_duration_segments.py`, `test_proof_stats_hide_cache_key.py`, `test_proof_stats_ready_wording.py`, `test_proven_heights_repair.py`, `test_proven_none_writer_guard.py`, `test_proven_predicate_ready_gate.py`, `test_prover_device_token.py`, `test_pushpa_search_relevance_20261224.py`, `test_quarantine_audit_view.py`, `test_quarantine_trusted_policy.py`, `test_ranking_rendition_truth.py`, `test_ready_predicate_drift_guard.py`, `test_recheck_consumer.py`, `test_recheck_queue.py`, `test_recipe_false_control.py`, `test_recipe_identity_dedupe_20261224.py`, `test_recipe_report_diagnostic_20261227.py`, `test_recipe_report_token.py`, `test_recipe_templates.py`, `test_recipes_check_cli_argv_echo.py`, `test_recipes_library_script_guards.py`, `test_recipes_template_seeders_cli_argv_echo.py`, `test_record_health_exact_form.py`, `test_registry_lint_repair_20261224.py`, `test_registry_save_doors.py`, `test_reject_payment_strict_shape_door.py`, `test_related_ready_gate.py`, `test_release_latest_remote_config_guard.py`, `test_remote_config_partial_shape_door.py`, `test_rename_readme_cli_argv_echo.py`, `test_report_quarantine.py`, `test_report_quarantine_review_door.py`, `test_reports_action_save_door.py`, `test_reports_cli_noecho_recount.py`, `test_reports_create_list_door.py`, `test_request_status_strict_shape_door.py`, `test_requirements_exact_pin_guard.py`, `test_restart_guard.py`, `test_restart_service_cli_noecho.py`, `test_rollback_manual_grant_strict_shape_door.py`, `test_root_cli_noecho_recount.py`, `test_safe_live_save_doors.py`, `test_safe_rules_dry_run_live_unit_door.py`, `test_score_short_panel_switch.py`, `test_scraper_add_toggle_save_doors.py`, `test_scraper_field_map.py`, `test_scraper_field_map_20261218.py`, `test_scraper_field_map_20261218.py.pre-prof-20261219`, `test_scraper_load_slot_adoption.py`, `test_scraper_site_save_doors.py`, `test_scripts_cli_recount_cas_land_exact.py`, `test_scripts_live_writers_gate.py`, `test_search_browse_sort_indexes.py`, `test_search_did_you_mean_prefilter.py`, `test_search_lane5_season_date_20261224.py`, `test_search_q_candidates_popularity_fts.py`, `test_season_search_identity_20261224.py`, `test_seasons_missing_episodes_table.py`, `test_section_false_control.py`, `test_section_preview_home_reader.py`, `test_section_update_create_false_control.py`, `test_sections_categories_cards_save_doors.py`, `test_security_truthy_unknown_sweep_doors.py`, `test_seed_category_reconcile.py`, `test_seed_controls_seed.py`, `test_seed_reconcile_remaining.py`, `test_seeded_words_trap.py`, `test_series_guide_metadata_20261227.py`, `test_server_speed_laneC_20261224.py`, `test_serving_validation_lanec.py`, `test_shell_cli_noecho_recount.py`, `test_shell_load_slot_adoption.py`, `test_shown_gate_unknown_height.py`, `test_size_duration_truth.py`, `test_slice_check_loadcap.py`, `test_slider_pin_writer_false_control.py`, `test_speed_rank_20261224.py`, `test_staging_cli_noecho_recount.py`, `test_stale_pin_fixer.py`, `test_stale_pin_fixer_argv_echo.py`, `test_stats_health_hide_aware.py`, `test_still_missed_parsers_20261218.py`, `test_still_missed_parsers_20261218.py.pre-prof-20261219`, `test_subtitle_count_tier_truth.py`, `test_subtitle_detail_primary_4647.py`, `test_suggest_cache_key.py`, `test_suggest_home_logo.py`, `test_suggest_people_speed.py`, `test_suggest_titles_speed.py`, `test_sweep_backup_prune_save_doors.py`, `test_systemd_units_tracked_guard.py`, `test_title_downloadable_repair.py`, `test_titles_taxonomy_save_doors.py`, `test_titles_trending_covering_index.py`, `test_tmp_cleanup_20261229.py`, `test_track_false_control.py`, `test_tracked_json_registry_guard.py`, `test_truth_gate_repair.py`, `test_tuning_money_live_save_doors.py`, `test_universal_recipe_frame_20261224.py`, `test_unknown_height_queue.py`, `test_user_words_availability.py`, `test_user_words_batch10.py`, `test_user_words_batch11.py`, `test_user_words_batch12.py`, `test_user_words_batch13.py`, `test_user_words_batch3.py`, `test_user_words_batch4.py`, `test_user_words_batch5.py`, `test_user_words_batch6.py`, `test_user_words_batch7.py`, `test_user_words_batch8.py`, `test_user_words_batch9.py`, `test_user_words_duration_size.py`, `test_user_words_genre_trailer_taxonomy_metadata.py`, `test_user_words_industry_maturity_network.py`, `test_user_words_poster_backdrop_logo_overview.py`, `test_user_words_quality.py`, `test_user_words_region_original_dub.py`, `test_user_words_seek_range_resume.py`, `test_user_words_track_language.py`, `test_users_cli_noecho_recount.py`, `test_users_payments_save_doors.py`, `test_vidbolt_atlas_referer_removal_20261231.py`, `test_vidbolt_tv_token_provider_lint_20261231.py`, `test_videst_envelope_parity_20261224.py`, `test_vidout_distinct_alias_gate.py`, `test_vidout_print_selection_gate.py`, `test_vidraft_mobile_ua_insertunit_seed_20261231.py`, `test_vidrift_full_mobile_ua_20261231.py`, `test_vidrift_mobile_ua_identity_20261224.py`, `test_vidrift_recipe_page_20261231.py`, `test_vip_grant_manual_strict_shape_door.py`, `test_vip_revoke_manual_strict_shape_door.py`, `test_vixsrc_full_mobile_ua_20261231.py`, `test_workflow_action_refs_guard.py`, `test_write_registry_domain_strict_shape_door.py`, `test_writer_contract_proven_none.py`

### `tools/` (49)
`README.md`, `cast_fill_keyless.py`, `deterministic_miss_serving_repair.py`, `domain_doctor_checklist.py`, `domain_watch.py`, `download_primary_repair.py`, `hidden_duplicate_merged_mark.py`, `host_detail_report.py`, `host_proof_matrix.py`, `host_recipe_audit20.py`, `host_recipe_checklist.py`, `host_table.py`, `host_truth_sync.py`, `lane_audit.py`, `live_import_prepare.py`, `metadata_safe_fill.py`, `metadata_tail_fill.py`, `mobile_home_prover.py`, `mumbai_queue_slice.py`, `old_feature_checklist.py`, `per_title_emit_counts.py`, `primary_ranking_repair.py`, `probe_guards_audit.py`, `probe_settings_seed.py`, `proven_heights_repair.py`, `proven_recipe_rows.py`, `publish_guard.py`, `quality_truth_sync.py`, `ranking_apply.py`, `ranking_diversity_audit.py`, `ranking_rebuild_dryrun_dead.py`, `ranking_score_fields_audit.py`, `recheck_consumer.py`, `recheck_queue.py`, `recipe_harness.py`, `registry_lint_repair_20261224.py`, `registry_template_lint.py`, `remaining_hosts_audit.py`, `sanitized_audit_summary.py`, `series_first_air_year_repair.py`, `slice_check.py`, `smeared_size_repair.py`, `test_api_smoke.py`, `test_downloader_truth.py`, `title_downloadable_repair.py`, `title_list_100.py`, `truth_gate_repair.py`, `ui_screens_checklist.py`, `unknown_height_queue.py`
