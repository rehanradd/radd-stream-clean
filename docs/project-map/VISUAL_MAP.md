# VISUAL MAP — Radd Stream Whole System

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

**Updated: 2 Jan 2027 (~14:25 PKT)** · Points **120/300** (12 distinct strict hosts) · App main `49a4d719`, panel v102/code5472 · Backend `aae03ad` Frankfurt. Repo PUBLIC, payments live (owner number in admin), ads OFF, packet 10%. HTML twin: `visual-map.html`.

## System picture
```
[Admin panel :18080] --draft/check/test/publish--> [Backend API :18082 Frankfurt]
        |  premium knobs, packet, servers, catalog        |  config v102 (signed)
        v                                                  v
[SQLite catalog] [Redis cache] [Postgres]        [Android app minSdk24]
        ^                                                  |  home packet (signed, 10%)
[Scrapers/recipes/hosts]                                   |  detail -> ladder -> mint
   existing-database hosts only                            v
[Mumbai VM: proving]                              [Host CDNs] --media--> phone
[Blogger signed gateway v1.0.1] --signed server URL--> app   (backend never sends video)
[Limrun/Revyl devices] --proof--> points only after play+download+Saved-local
```

## Identity chain (the heart)
Detail → Ladder → Mint → Play/Download → Local → Resume. One copy identity (scope, band, copy id, protocol/MIME, audio/subtitle, expiry) survives every step. Unknown stays unknown: audio = Original, quality = Auto, never guessed HLS/progressive/size/Hindi. Selected quality = playing = downloaded; cap is height-based; Free cap 720p enforced at every door.

## Numbers that must not merge
| Number | Meaning |
|---:|---|
| 10,755 | visible catalog |
| 9,858 | served in app (897 held unproven) |
| 8,571 | health `proven_serving_titles` live 2 Jan 13:16 PKT (older docs 8,571) |
| 120/300 | strict in-app host points (12 hosts × 10) |

## Symptom finder
| Symptom | Look first |
|---|---|
| Home blank/slow | packet manifest/kill/rollout, slim config, `HomePacket.kt`, `packet_home.py` |
| Play spinner forever | premium/hidden access door, mint identity, recipe template, host IP block |
| Wrong quality playing | ladder band identity, cap height logic, Auto label vs playing height |
| Download uncounted/free leak | `PremiumDownloadGate`, `download_ledger.py`, counting mode shadow/enforce |
| Crown missing/wrong | premium locks config, `PremiumLockUi`, band union |
| Nothing playable | test isolation scope (registered devices only), serving_mode, host enable flags |
| Config not updating | signed config verify, config_version, Redis cache TTL |
| Server URL change | admin Servers draft/test/publish, signed gateway, Blogger gateway |

## Proof ladder (label every claim)
1. Backend answer → 2. Checker/extractor → 3. Device play → 4. Download → 5. Saved-local offline. Only 3+4+5 together, isolated per host on real titles, earn points. Limrun proof visible in cloud browser. Exact real screenshots only.

## Owed
Saved-local offline + Chor manual-720 + landscape seats (v100 chips, v101/v102 Premium PASS), Limrun-visible proof (credits out), ARM32 device, 897 held titles, enforce flip, support/privacy/terms. See START_HERE.
