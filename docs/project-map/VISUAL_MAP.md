# VISUAL MAP — Radd Stream Whole System


> **UPDATE 2 Jan 2027 ~07:15 PKT (Team 8): LIVE v89/code5455, app main `cd64310` (`0.1.0.1459+cd64310`, CI #1459 green), backend Frankfurt HEAD `8df1ad9`, packet rollout 10%, payments blank/disabled until owner enters real numbers in Admin (TEST numbers removed, live config TEST count 0), repo PRIVATE, points 120/300 unchanged. v89 device/Revyl + Limrun-visible proof OWED — no v89 screenshots exist yet; older shots are labelled by their own version and are NOT v89 proof. Older v79/v83 text below is history where it conflicts.**
**Updated: 2 Jan 2027 (~02:00 PKT)** · Points **120/300** (12 distinct strict hosts) · App `64efc60` panel v79/code5436 · Backend `ebe13fd` Frankfurt. HTML twin: `visual-map.html`.

## System picture
```
[Admin panel :18080] --draft/check/test/publish--> [Backend API :18082 Frankfurt]
        |  premium knobs, packet, servers, catalog        |  config v79 (signed)
        v                                                  v
[SQLite catalog] [Redis cache] [Postgres]        [Android app minSdk24]
        ^                                                  |  home packet (signed, 1%)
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
| 8,574 | health `proven_serving_titles` (proven_only subset) |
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
Device/Limrun proof (Premium, packet, counting), ARM32 device, 898 titles, enforce flip, payment/support/uptime choices. See START_HERE.
