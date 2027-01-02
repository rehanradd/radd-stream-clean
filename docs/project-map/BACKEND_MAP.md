# BACKEND MAP — Radd Stream Backend (Frankfurt)


> **UPDATE 2 Jan 2027 ~14:25 PKT (lane E docs/maps): LIVE panel v102/code5472 `0.1.0.1477+49a4d719` (main `49a4d719`, CI #1477 green published per brief; version endpoint re-verified this lane: config 102, code 5472, maintenance OFF, premium_for_all false, free cap 720p; `/health` proven_serving_titles=8571, `/host-testing` 404). Repo **PUBLIC** for Actions, main only. Payments **live, masked in docs** (owner handles in admin only — never print in docs/chat/GitHub). Ads OFF. Home packet v5 rollout **10%**. Catalog **10,755 visible / 9,858 served / 8,571 ready-proven / 897 held unproven** (supersedes 10,755/9,858/898). Points **120/300**, ~96% same scope, NOT 100%. Revyl v102 (sess-2028231202, session-attributed, no version text in-frame): Premium PASS incl. account-name/number block paint (number visible in-frame only, never copied) + History empty state PASS. v101: Premium PASS, 3 Idiots settled 2:51:00. v100: download chips PASS (parent-attributed). Saved-local offline, Chor manual-720 sustained, landscape seats still owed. Drive backup folder `Radd Stream Code Backup 2027-01-02` holds v99 snapshot; full bundle at current head pending. Older text below is history where it conflicts.**

## ⛔ Removal orders — do NOT revert (owner orders, 2 Jan 2027)
- **No TEST/dev text** anywhere user-visible. Removed; never re-add, no placeholders.
- **No paste-link download input.** Removed; never re-add without owner personally ordering it.
- **No landscape extra icon row.** Landscape player seats locked as-is; no added icons, positions never move.
- **Diagnostics/Host Debug hidden from normal users** (internal only, Settings→About→Diagnostics). Never surface it in normal UI.
- **Cast removed** — do not restore. **No sample titles/logic** — real catalog only, never re-add.
- Payment handles live only in admin; never copy them into docs, chat, or GitHub.

**Updated: 2 Jan 2027 (~14:00 PKT)** · Source: read-only listing/grep of Frankfurt `~/radd-stream-backend` HEAD `aae03ad` (lanes A/B own backend code; maps lane edited nothing). Points **120/300**.

## Live state (verified 2 Jan)
- Services `active`: `radd-sample-api`, `radd-admin-panel`, `caddy`, `redis-server`, `postgresql`. Disk 49% (93G/193G).
- `/health` ok: `proven_serving_titles=8571`, `serving_mode=proven_only`. `/host-testing` public = **404**. Maintenance OFF. Config version **102**, APK code 5472 (re-verified ~14:25 PKT).
- Catalog: 10,755 visible; API serving 9,858; proven-serving subset 8,571; 897 held unproven. Do not merge these numbers.
- Premium live: trial7 (admin 7/30), free-ep3 (admin 3/5), Free720p/3dl/MyList20/Live20, PKR200/mo·1500/yr, counting `shadow`, locks on, chromecast `false` (retired).
- Home packet live: enabled, rollout 10%, TTL 6h, epoch 1, signed manifest `/api/v2/packet/home/manifest`.
- Mumbai `ubuntu@92.4.95.252`: disk 55%, nginx active — proving/extra work node.

## Tree (1,173 tracked files at `aae03ad`; area split below from 2 Jan ~02:00 count, totals re-verified)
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

Python: 955 tracked `.py` files.

## API (`api/`, 19 files)
`server.py` (entry, bounded threads + SQLite pool), `catalog_api.py`, `catalog_index.py`, `app_adapter.py`, `home_section_reader.py`, `packet_home.py` (signed home packet), `config_signing.py` (Ed25519 config/gateway signing — Blogger signed gateway v1.0.1 live per lane brief), `premium_locks.py`, `download_ledger.py` (server download counting, shadow), `redis_cache.py` (shared cache + rate-limit, in-memory fallback), `ads_policy.py`, `language_cards.py`, `playback_telemetry.py`, `crash_report_store.py`, `debug_report_store.py`, `host_debug_store.py`, `report_quarantine.py`, README. (`app_adapter.py.pre-prof-20261219` is a held pre-profile copy — do not run.)

## Admin panel (`admin/panel/admin_v2/`, 65 modules)
Premium/ads (`ads_premium.py`), packet cache + servers draft→check→preview→test→publish→rollback (`packet_cache.py`), catalog/links admin, branding/app design, feature knobs, cache/jobs, DB console, domain health, helper pack/scripts + security, backup guards, capture/play proving, dashboard charts. Everything user-facing (trial days, free episodes, caps, prices, packet rollout/kill, server URLs) is admin-controllable — no APK needed for changes.

## Deploy / multi-server
`deploy/multi-server/`: README, `Caddyfile.lb.example`, `add-server-checklist.sh`, `health_check.py`, `make_snapshot.py`, `sync_catalog.py`, `node.env.example`. Primary/replica roles, user writes primary-only, catalog snapshot sync atomic+checksum, LB reads balanced. Production = one server (Frankfurt) today; Redis/Postgres installed for scale-out. Backend sends metadata/tiers/recipes/proof, **never video** — phone mints from host CDN.

## Recent backend commits
`ebe13fd` packet force/test/health/signature/rollout locks + chromecast retired · `a56da4a` signed home packet + admin Packet Cache · `05f16b2/1a0ce52` payload trims · `696f84a` bounded threads + DB pool · `94e8674` Redis shared cache · `4a5bc61` multi-server kit.

## Dirty / held (not edited by maps lane)
8 untracked files on Frankfurt: `.last-proof-head`, `HANDOFF_AGY2_REVYL_18HOSTS.md`, `fix_vixsrc_pattern.py`, `recipes/termux-import-20261226/`, `retest_failures.sh`, `run_revyl_hosts.sh`, `tools/live_validate_batch.py`, `ui_tree.sh`. No tracked modifications. Map = committed HEAD `aae03ad` + this note (same 8 untracked held files, re-verified 13:16 PKT).

## Rules
Backup before writes, dry-run default, `--apply` only after SQLite backup. `/host-testing` stays 404. Host domains/Referers/templates backend-driven. No secrets in maps/commits/reports. Neither VM idle. No Gradle on VMs — CI is compile proof.

## Owed (backend)
897 held unproven titles, download-counting enforce flip (from shadow), support/privacy/terms (payments live, owner number in admin), packet rollout beyond 10% after device proof, multi-server second node when user approves.
