# VISUAL MAP — Radd Stream Whole System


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
