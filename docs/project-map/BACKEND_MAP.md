# BACKEND MAP — radd-stream-backend (Frankfurt)

Checked read-only 29 Dec 2026 ~06:55 PKT, SSH `ubuntu@130.61.40.202`, `~/radd-stream-backend`, host `animepeak0-a1`.
Git main local only (no remote), HEAD `0aa8ab1`, 41 dirty lines at check. Size ~46G (mostly backups/db/shots).
App repo: `~/radd-stream-clean` on same VM + GitHub `rehanradd/radd-stream-clean` main only.
Rule: check this map before building anything. Do not duplicate existing feature under new name. New ideas: tell user, do not create until user says.

## Services / entry points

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
- APK publish path: code-radd.ccwu.cc/download/ (canonical radd-stream.apk), interim debug-signed, real release keystore owed.
- Inferway Qwen4 credit 20M tokens expires 27 Jan 2027 but no API access path from Muse yet — did not run, do not claim.
- Maps now saved: local ~/workspace/project-map/, GitHub docs/project-map/, Frankfurt ~/project-map/, Mumbai ~/project-map/ (30 Dec).
