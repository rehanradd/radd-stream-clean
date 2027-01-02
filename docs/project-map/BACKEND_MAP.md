# BACKEND MAP — Radd Stream Backend (Frankfurt)


> **UPDATE 2 Jan 2027 ~07:15 PKT (Team 8): LIVE v89/code5455, app main `cd64310` (`0.1.0.1459+cd64310`, CI #1459 green), backend Frankfurt HEAD `8df1ad9`, packet rollout 10%, payments blank/disabled until owner enters real numbers in Admin (TEST numbers removed, live config TEST count 0), repo PRIVATE, points 120/300 unchanged. v89 device/Revyl + Limrun-visible proof OWED — no v89 screenshots exist yet; older shots are labelled by their own version and are NOT v89 proof. Older v79/v83 text below is history where it conflicts.**
**Updated: 2 Jan 2027 (~02:00 PKT)** · Source: read-only listing/grep of Frankfurt `~/radd-stream-backend` HEAD `ebe13fd` (lanes A/B own backend code; maps lane edited nothing). Points **120/300**.

## Live state (verified 2 Jan)
- Services `active`: `radd-sample-api`, `radd-admin-panel`, `caddy`, `redis-server`, `postgresql`. Disk 42% (80G/193G).
- `/health` ok: `proven_serving_titles=8574`, `serving_mode=proven_only`. `/host-testing` public = **404**. Maintenance OFF. Config version **79**, APK code 5436.
- Catalog: 10,759 visible (7,920 movies + 2,839 series); API serving 9,861 (898 gap owed); proven-serving subset 8,574. Do not merge these numbers.
- Premium live: trial7 (admin 7/30), free-ep3 (admin 3/5), Free720p/3dl/MyList20/Live20, PKR200/mo·1500/yr, counting `shadow`, locks on, chromecast `false` (retired).
- Home packet live: enabled, rollout 1%, TTL 6h, epoch 1, signed manifest `/api/v2/packet/home/manifest`.
- Mumbai `ubuntu@92.4.95.252`: disk 54%, nginx active — proving/extra work node.

## Tree (1,149 tracked files, reconciled)
| Area | Files | Notes |
|---|---:|---|
| `tests/` | 678 | backend test suites (packet, premium, ledger, payload-trim, redis…) |
| `docs/` | 89 | backend docs |
| `admin/` | 86 | panel: `admin/panel/admin_v2/` 65 Python modules |
| `tools/` | 51 | proving/ops tools |
| `ranking/` | 37 | title/host ranking |
| `scraper/` | 36 | catalog scrapers (existing-database hosts only) |
| `recipes/` | 27 | host recipes/templates (backend-driven, never app-hardcoded) |
| `db/` | 27 | SQLite catalog DB + migrations (backup before any write; never plain-copy WAL) |
| `scripts/` | 22 | ops scripts |
| `api/` | 19 | see below |
| `hosts/` | 16 | host definitions |
| `deploy/` | 13 | systemd + `multi-server/` kit |
| `config/` | 11 | env examples, caddy, registries, systemd (secrets never in maps) |
| `staging/` `subhosts/` `contracts/` `sites/` `servers/` | 5/4/3/2/2 | staging, sub-hosts, contracts, sites, per-server notes (`servers/frankfurt/`) |
| root | ~15 | README, AGENTS, VM_RULES, OWNER_QUEUE, requirements.txt, proof screenshots |

Python: 933 tracked `.py` files.

## API (`api/`, 19 files)
`server.py` (entry, bounded threads + SQLite pool), `catalog_api.py`, `catalog_index.py`, `app_adapter.py`, `home_section_reader.py`, `packet_home.py` (signed home packet), `config_signing.py` (Ed25519 config/gateway signing — Blogger signed gateway v1.0.1 live per lane brief), `premium_locks.py`, `download_ledger.py` (server download counting, shadow), `redis_cache.py` (shared cache + rate-limit, in-memory fallback), `ads_policy.py`, `language_cards.py`, `playback_telemetry.py`, `crash_report_store.py`, `debug_report_store.py`, `host_debug_store.py`, `report_quarantine.py`, README. (`app_adapter.py.pre-prof-20261219` is a held pre-profile copy — do not run.)

## Admin panel (`admin/panel/admin_v2/`, 65 modules)
Premium/ads (`ads_premium.py`), packet cache + servers draft→check→preview→test→publish→rollback (`packet_cache.py`), catalog/links admin, branding/app design, feature knobs, cache/jobs, DB console, domain health, helper pack/scripts + security, backup guards, capture/play proving, dashboard charts. Everything user-facing (trial days, free episodes, caps, prices, packet rollout/kill, server URLs) is admin-controllable — no APK needed for changes.

## Deploy / multi-server
`deploy/multi-server/`: README, `Caddyfile.lb.example`, `add-server-checklist.sh`, `health_check.py`, `make_snapshot.py`, `sync_catalog.py`, `node.env.example`. Primary/replica roles, user writes primary-only, catalog snapshot sync atomic+checksum, LB reads balanced. Production = one server (Frankfurt) today; Redis/Postgres installed for scale-out. Backend sends metadata/tiers/recipes/proof, **never video** — phone mints from host CDN.

## Recent backend commits
`ebe13fd` packet force/test/health/signature/rollout locks + chromecast retired · `a56da4a` signed home packet + admin Packet Cache · `05f16b2/1a0ce52` payload trims · `696f84a` bounded threads + DB pool · `94e8674` Redis shared cache · `4a5bc61` multi-server kit.

## Dirty / held (not edited by maps lane)
8 untracked files on Frankfurt: `.last-proof-head`, `HANDOFF_AGY2_REVYL_18HOSTS.md`, `fix_vixsrc_pattern.py`, `recipes/termux-import-20261226/`, `retest_failures.sh`, `run_revyl_hosts.sh`, `tools/live_validate_batch.py`, `ui_tree.sh`. No tracked modifications. Map = committed HEAD `ebe13fd` + this note.

## Rules
Backup before writes, dry-run default, `--apply` only after SQLite backup. `/host-testing` stays 404. Host domains/Referers/templates backend-driven. No secrets in maps/commits/reports. Neither VM idle. No Gradle on VMs — CI is compile proof.

## Owed (backend)
898-title serving gap, download-counting enforce flip (from shadow), payment/support/uptime choices, packet rollout beyond 1% after device proof, multi-server second node when user approves.
