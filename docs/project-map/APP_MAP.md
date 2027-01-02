# APP MAP — Radd Stream Android App


> **UPDATE 2 Jan 2027 ~14:00 PKT (lane D docs/maps): LIVE panel v101/code5471 `0.1.0.1475+700b1125` (main `700b1125`, CI #1475 green per brief; version endpoint re-verified). Repo **PUBLIC**, main only. Payments **live** (owner number set in admin — never print it in docs/chat/GitHub). Ads OFF. Home packet rollout **10%**. Points **120/300**, ~96% same scope. Revyl v101: Premium paint PASS + Search + Detail 3 Idiots settled 2:51:00 (brief 2:44 flash noted, not in saved frames); build is session-attributed, no version text in-frame. Chips/toast re-shoot, Saved-local offline, landscape seats still owed. Older text below is history where it conflicts.**

## ⛔ Removal orders — do NOT revert (owner orders, 2 Jan 2027)
- **No TEST/dev text** anywhere user-visible. Removed; never re-add, no placeholders.
- **No paste-link download input.** Removed; never re-add without owner personally ordering it.
- **No landscape extra icon row.** Landscape player seats locked as-is; no added icons, positions never move.
- **Diagnostics/Host Debug hidden from normal users** (internal only, Settings→About→Diagnostics). Never surface it in normal UI.
- **Cast removed** — do not restore. **No sample titles/logic** — real catalog only, never re-add.
- Payment handles live only in admin; never copy them into docs, chat, or GitHub.

**Updated: 2 Jan 2027 (~14:00 PKT)** · Source: shallow clone at `c93370f` (672 tracked files, 451 Kotlin); main head since `700b1125` (docs-only maps commit, now panel build). Panel v101/code5471 `0.1.0.1475+700b1125`, CI #1475 green. Points **120/300**.

## Tree (672 tracked files at `c93370f`; area split below from 2 Jan ~02:00 count, totals re-verified)
| Area | Files | Notes |
|---|---:|---|
| `App/app/src/main` | 621 | 447 Kotlin, 134 res, 39 assets, AndroidManifest |
| `App/app/src/debug` | 2 | debug-only |
| `App/baselineprofile` | 2 | baseline profile module |
| `App/.agents/skills` | 6 | limrun-gradle + limrun-android-emulator |
| `App/` build files | 11 | settings/build/gradle wrapper/libs.versions, proguard |
| `docs/` | 11 | ads-premium, apk-32bit-publish, codec-pack-size, helper-pack-design, publish-single-publisher, script-helper-safety, project-map/ (5) |
| `.github/` | 2 | CI workflows |
| root | 5 | AGENTS.md, brand.properties, settings.gradle.kts, build.gradle.kts, gradle.properties, gradlew, scripts/ (1) |

Total Kotlin: 451 files, ~225k lines. **No unit/androidTest tests in repo** (deleted in 1 Jan cleanup `ab0ad2c`; CI = lint/build/release). Do not claim test coverage that does not exist.

## Kotlin packages (`App/app/src/main/kotlin/com/raddstream/app/`, 447 files)
| Package | Files | Role |
|---|---:|---|
| `data/` | 130 | repositories, downloads (`DeviceDownloadsRepository` 5.7k lines, `DownloadService` 5.4k), `HomePacket.kt`, `PremiumDownloadGate.kt` |
| `player/` | 100 | `PlaybackService` 3.9k, `recipe/RecipeEngine` 3.5k — mint/play identity chain |
| `ui/` | 81 | screens + components (`PremiumLockUi.kt`) |
| `viewmodel/` | 43 | `PlayerViewModel` 12.7k, `DetailViewModel` 11.9k, `HomeViewModel` 3.4k, `TwoButtonDetail` 3.3k |
| `network/` | 31 | API clients, signed config/gateway |
| `repository/` | 11 | catalog/user repositories |
| `diagnostics/` | 9 | Host Debug (Settings→About→Diagnostics, internal only) |
| `di/` | 9 | dependency injection |
| `http/` | 8 | HTTP layer |
| `work/` | 7 | background work |
| `share/` `images/` `sync/` | 5/5/3 | sharing, image loading (hero w780/cards w342/detail w500), sync |
| `update/` `brand/` + root | 1/1/3 | updater, branding, `MainActivity`, `RaddStreamApplication`, `DeferredStartup` |

## Screens (`ui/screens/`, 40 files)
Home, Browse, Search (+SearchFieldState), Detail (11.5k lines), Season, Player (Screen/Chrome/Controls/Dialogs/Gestures/Hud/Notices/Sheet/Sheets/Subtitles/Cards/Utils), Downloads, LocalFiles, MyList, LiveTv, Languages, Actor, Profile, Settings (3.8k), Setup, RegionSelection, VipUpgrade (Premium), WatchHistory, Dashboard, Help, Maintenance, DeadLink, EmbedWebView, HostDebug, FutureSectionScreens, MissingScreens, AnalyticsConsentDialog, DisclaimerDialog. Navigation: `ui/navigation/NavGraph.kt` (3.0k).

## Current feature state (2 Jan 2027)
- **Premium/Free:** trial 7d (admin 7/30), free episodes 3 (admin 3/5), Free 720p/3 downloads/MyList20/LiveTV20, PKR 200/mo · 1,500/yr, crown locks, expired/trial states, fail-closed gates (deep-link, HLS saver, SmartDownloads, next-episode, unknown quality = premium). Server download claim before Free enqueue (`POST /api/v2/account/downloads/claim`, idempotent claim_id); counting mode `shadow` — enforce flip owed. Paste-link input REMOVED by owner order — do not re-add (see Removal orders).
- **Home packet:** `data/HomePacket.kt` — Ed25519 manifest verify (epoch/version/sha/expiry), A/B packet files, anti-replay high-water, rollout bucket, kill clears packet + rebuilds live rails, fresh packet → slim config. Live rollout 10%. Device proof owed.
- **Playback identity chain:** Detail → Ladder → Mint → Play/Download → Local → Resume; one copy identity (scope, band, copy id, protocol/MIME, audio/subtitle, expiry) survives every step. Selected quality = playing = downloaded; never silent step-up; Auto labelled honestly.
- **Detail preload** so Play starts without waiting; video first, real quality/audio after (unknown = Original/Auto).
- **Player look locked:** portrait controls stay after Play, hide only fullscreen landscape, tap shows instantly; landscape seats locked; seekbar always-wide 108dp; playlist = all episodes; Detail download = one minimal pill.
- **Downloads** play locally offline (airplane Saved-local PASS on earlier build; re-proof on current build owed).
- **Signed config/gateway + codec pack** signature required (Ed25519); unsigned = rejected.
- **Cast removed** — do not restore. Helper pack disabled in live config.

## Build / release
- minSdk 24, targetSdk 35, compileSdk 37. Release keystore on Frankfurt (alias `raddstream`, valid to 2054); CI signs arm64 + armeabi-v7a. Debug installs need one uninstall first. ARM32 real-device proof owed.
- APK: `https://code-radd.ccwu.cc/download/radd-stream-72d8767b-arm64.apk` (22,933,159 B, sha256 `ac337fb2…35a0` in live config; v7a 21,686,497 B).

## Recent main commits
`700b1125` docs maps (v101 panel build) · `c93370f` duration-total fix (in v101; Detail settles 2:51:00) · `72d8767b` duplicate chips + toast pairing (v100) · `1706811` CI signing main-only · `47bd8c44` v99 · older: `64efc60` signed home packet · `302a878` server download counting claim · `cfeaca0/efe3db2/dbdbe23` Premium crown/trial/expired fixes · `a6ec7bc` hidden/premium flip truth · `f54dbe7` security gates · `49b12bf` premium leak closure · `2eff72c` Premium/Hero build.

## Owed (app)
Device/Limrun browser-visible proof: Premium locks/trial, packet paint + kill/rollback, download claim shadow→enforce, ARM32 device, fold posture + tablet portrait. No tests in repo — CI + device are the proof.
