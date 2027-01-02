# VISUAL MAP — Radd Stream Whole System


> **UPDATE 2 Jan 2027 ~14:00 PKT (lane D docs/maps): LIVE panel v101/code5471 `0.1.0.1475+700b1125` (main `700b1125`, CI #1475 green per brief; version endpoint re-verified). Repo **PUBLIC**, main only. Payments **live** (owner number set in admin — never print it in docs/chat/GitHub). Ads OFF. Home packet rollout **10%**. Points **120/300**, ~96% same scope. Revyl v101: Premium paint PASS + Search + Detail 3 Idiots settled 2:51:00 (brief 2:44 flash noted, not in saved frames); build is session-attributed, no version text in-frame. Chips/toast re-shoot, Saved-local offline, landscape seats still owed. Older text below is history where it conflicts.**

## ⛔ Removal orders — do NOT revert (owner orders, 2 Jan 2027)
- **No TEST/dev text** anywhere user-visible. Removed; never re-add, no placeholders.
- **No paste-link download input.** Removed; never re-add without owner personally ordering it.
- **No landscape extra icon row.** Landscape player seats locked as-is; no added icons, positions never move.
- **Diagnostics/Host Debug hidden from normal users** (internal only, Settings→About→Diagnostics). Never surface it in normal UI.
- **Cast removed** — do not restore. **No sample titles/logic** — real catalog only, never re-add.
- Payment handles live only in admin; never copy them into docs, chat, or GitHub.

**Updated: 2 Jan 2027 (~14:00 PKT)** · Points **120/300** (12 distinct strict hosts) · App main `700b1125`, panel v101/code5471 · Backend `aae03ad` Frankfurt. Repo PUBLIC, payments live (owner number in admin), ads OFF, packet 10%. HTML twin: `visual-map.html`.

## System picture
```
[Admin panel :18080] --draft/check/test/publish--> [Backend API :18082 Frankfurt]
        |  premium knobs, packet, servers, catalog        |  config v101 (signed)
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
| 10,759 | visible catalog (7,920 movies + 2,839 series) |
| 9,861 | API serving (898 gap owed) |
| 8,571 | health `proven_serving_titles` live 2 Jan 13:16 PKT (older docs 8,574) |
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
v101 chips/toast re-shoot + Saved-local offline + landscape seats (Premium paint PASS), Limrun-visible proof (credits out), ARM32 device, 898 titles, enforce flip, support/privacy/terms. See START_HERE.
