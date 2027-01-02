# BACKEND MAP — Radd Stream Backend (Frankfurt)

> **UPDATE 2 Jan 2027 ~20:52 PKT (Chor frozen-frame lane): LIVE panel v109/code5486 `0.1.0.1490+452d533` (app main `452d533`, fix `69b6166`, CI #1490 run 53318418580 green, publish_guard backup-first flip from v108/code5483, backup `backups/pre-flip-v109-apk5486-config-1798905020.json`). APK arm64 `radd-stream-452d533-arm64.apk` 22,949,875 B sha256 `d080d22c187cbea52eebd14679fe20c51b08d91ab9560bd0f748053da2949839`; armeabi-v7a 21,703,213 B sha256 `eca49f9aae0c18294fb1410695ddfc539e164ae85de070473dcd5131a5d22f16`; download-back SHA matched both ABIs + latest symlinks. Fix: frame-progress watchdog NOT gated on first frame (READY+playing+clock advancing+no rendered frame 4s, metadata cannot mask pre-first-frame) -> surface rebind once -> software/extension decoder rebuild same copy/position (panel `frame_freeze_decoder_fallback_enabled`, absent=ON, 0 kills only that step) -> copy hop same-band Exact / Smooth next-then-lower via existing fallback + beacon note; poster seed stands down after 4s proven playing advance. Unit tests FrameFreezeWatchdogTest gates/ladder/poster/flag in CI #1490. **Ads OFF live verified v109:** eligible_to_show=false, rollout 0, gates_pass=false, adapter none/off. Update: min_version_code=0, force_update=false. Health 200 proven_serving_titles=8571, /host-testing 404. Publish != device proof: Chor 720 frozen-frame Revyl + owner phone proof owed (parent lane), NO device PASS claimed. Points **120/300** unchanged. Older text below is history where it conflicts.**

> **UPDATE 2 Jan 2027 ~19:45 PKT (integration/publish lane): LIVE panel v108/code5483 `0.1.0.1487+c83a330` (app main `c83a330b`, CI #1487 run 53310631740 green, publish_guard backup-first flip from v107/code5480, backup `backups/pre-flip-v108-apk5483-config-1798900898.json`). APK arm64 `radd-stream-c83a330b-arm64.apk` 22,949,875 B sha256 `d6827e25004e657c9be986b5e70c1f1553f6ae600ec4dc73b481626466dda9bf`; armeabi-v7a 21,703,213 B sha256 `aeab23e54780444a5208cb61c61eeb24d9126368accca2cff265b53850394432`; download-back SHA matched both ABIs via code-radd.ccwu.cc/download; latest/32bit symlinks moved. Monetization: backend `eddb849` (Monetag/Adsterra/InMobi first-class providers, clean-ads suppression, alias alignment) + app `9c0367eb`/`45d8a6a2` (adapter obey, house cards, natural breaks, premium_permission) + update control `c83a330b` (soft dismiss persisted by version, forced blocking only https+known current+latest>=min, bad config never locks out, server message painted). **Ads OFF live verified v108:** ads_enabled=false, eligible_to_show=false, rollout 0, all 9 gates false/gates_pass=false, placements={}, house/provider URLs withheld empty, adapter none/off, caps 0, clean_ads_only=true, test_mode=true (no show while OFF). IDs (panel defaults only, NOT live): Monetag Direct Link zone 12163222, Adsterra Smartlink 33255057 interim house; InMobi IDs pending; NO SDK integrated (Monetag/Adsterra/InMobi sdk_integrated=false, fail-closed stubs). Update live: min_version_code=0 <= latest 5483, force_update=false, no lockout. Health 200 proven_serving_titles=8571, /host-testing 404, payments enabled (handles admin-only, masked), packet rollout 10%. Tests: backend ads/monetization 32 OK; decide() fixture matrix house test-device show / non-test test_mode_only / OFF ads_off / kill kill_switch / premium premium_no_ads / trial trial_no_ads / midroll removed; app MonetizationPolicyTest soft/forced/bad-config in CI #1487. Publish != device proof: v108 device ON/OFF + update-prompt proof owed (parent browser/device lane). Points **120/300** unchanged, ~96% same scope, NOT 100%. Older text below is history where it conflicts.**



> **UPDATE 2 Jan 2027 ~15:18 PKT (lane D docs-final): LIVE panel v103/code5473 `0.1.0.1479+804e1850` (main `804e1850`, CI #1479 green published; config-v4 app enforcement: absent/invalid v4 refuses whole config like v3, binding support/push/maintenance/apk-size + design/ui/features/rules/broadcasts/hidden_work_ids). Points **120/300**, ~96% same scope, NOT 100%. Publish != device proof: Revyl v103 fresh-config/Premium regression still owed; latest device frames are v102 Premium+History PASS (session-attributed, no version in-frame), v101 Premium+3 Idiots 2:51:00, v100 chips PASS. Catalog 10,755 visible / 9,858 served / 8,571 ready-proven / 897 held. Payments live masked (admin only, never print). Ads OFF. Packet v5 rollout 10%. Repo PUBLIC for Actions, main only. TMDB pilot rejected by user — do not pursue. Scraper/host expansion excluded from this lane; no new/outside hosts without owner say. Chor manual-720 app patch prepared on v103 base, NOT published (v104 blocked pending go-ahead); backend Chor waves fix live, device retest owed. Saved-local offline, Chor sustained, landscape seats, ARM32, Limrun-visible still owed. Drive backup `Radd Stream Code Backup 2027-01-02` v99 snapshot; full bundle at head pending. Older text below is history where it conflicts.**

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
