# APP MAP — Radd Stream Android App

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

**Updated: 2 Jan 2027 (~14:25 PKT)** · Source: shallow clone at `c93370f` (672 tracked files, 451 Kotlin); main/panel head since `49a4d719`. Panel v102/code5472 `0.1.0.1477+49a4d719`, CI #1477 green published. Points **120/300**.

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
`49a4d719` v102 panel build · `700b1125` v101 panel build · `c93370f` duration-total fix (in v101; Detail settles 2:51:00) · `72d8767b` duplicate chips + toast pairing (v100, chips PASS parent-attributed) · `1706811` CI signing main-only · `47bd8c44` v99 · older: `64efc60` signed home packet · `302a878` server download counting claim · `cfeaca0/efe3db2/dbdbe23` Premium crown/trial/expired fixes · `a6ec7bc` hidden/premium flip truth · `f54dbe7` security gates · `49b12bf` premium leak closure · `2eff72c` Premium/Hero build.

## Owed (app)
Device/Limrun browser-visible proof: Premium locks/trial, packet paint + kill/rollback, download claim shadow→enforce, ARM32 device, fold posture + tablet portrait. No tests in repo — CI + device are the proof.
