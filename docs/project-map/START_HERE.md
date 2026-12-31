# START HERE — Radd Stream (read this first, 60 seconds)

Updated 31 Dec 2026 ~21:26 PKT · main `2eadcc3` CI #1404 run 52996704052 completed/success (only branch main) · panel v61/code5399 0.1.0.1403+aff2987 newest code green, health 200 /host-testing 404 maintenance OFF · strict **120/300** after 17 non-movie/series hosts REMOVED ~21:13 PKT (nasa/archive_org/usgs/peertube/peertube_dl/noaa_ocean/nps/openimages/wellcome/csiro/imaggeo_egu/pangaea/libreplanet_fsf/ccc_media/fosdem/wordpress_tv/noirlab; proven usgs/noaa_ocean/csiro/imaggeo_egu -40; visible 10,759 movie 7,920+series 2,839, hosts 89) · user rule: **no new/outside hosts until user personally says add**, database movie/series hosts only · DiagBus aff2987 in v61, Diagnostics rerun owed · Limrun asaanworks CLI approved · Braflix/vidara device proof owed · earnvids DISTINCT, aliases never double-counted · Frankfurt disk 31% Mumbai 54%

## Read order
1. **This file** — truth, rules, bug→file, feature→file, proof matrix.
2. `APP_MAP.md` — app logic + FULL RULES + every app file (1,643).
3. `BACKEND_MAP.md` — backend logic + every backend file (1,100) + held dirty list.
4. `VISUAL_MAP.md` — whole-system picture, identity chain, symptom finder.
5. `index.json` — same index machine-readable for agents/scripts.

Same 6 files in 4 places, hash-identical after ~21:26 PKT sync: local `~/workspace/project-map/` · GitHub `docs/project-map/` · Frankfurt `~/project-map/` · Mumbai `~/project-map/` (APP/BACKEND/VISUAL/START_HERE/index.json/visual-map.html). Exact hashes: host-matrix/2120-maps-ci-health/SUMMARY.md.

## 60-second project truth
- Android app (minSdk 24, Android 7+) + Frankfurt backend. Backend sends metadata/tiers/recipes/proof, **never video**; phone mints link from host CDN.
- Heart = identity chain: **Detail → Ladder → Mint → Play/Download → Local → Resume**. One copy identity (scope, band, copy id, protocol/MIME, audio/subtitle, expiry) must survive every step. Unknown stays unknown — never guess HLS/progressive/audio/size.
- Goal: every title/host plays fast + downloads in-app, no freeze/voice-without-video/hang/bad layout; downloads play offline local; app feels light. Rating target 90+, ~85 reported 29 Dec, **not reached**.
- Proof levels never merge: backend answer ≠ device play ≠ download offline. Host proof in-app **strict 120/300** (earnvids DISTINCT ruled, aliases never double-counted; 17 non-movie/series hosts removed ~21:13 incl. proven usgs/noaa_ocean/csiro/imaggeo_egu -40 from 160; remaining counted = database movie/series distinct hosts only; older 140/160/180 lines superseded); backend rotation/checker is NOT host proof (vidbolt Cells E2 link111 checker-only; Braflix 16/20 + EmbedHeaven 17/20 checker-only +0, shared-upstream risk — count neither without isolated device PASS, both only if distinct upstream proven).
- **NO SAMPLE** mode/logic/title ever. Real catalog only.

## Top rules (full 13 in APP_MAP)
1. GitHub `main` only. Push automatically, never print token/secrets.
2. No UI/design change except flaws user names. Player look locked; landscape seats locked, buffering never moves buttons.
3. Portrait controls stay after Play (only big centre play hides); hide only fullscreen landscape; tap shows instantly. Duplicate arrow: keep portrait, hide landscape. Seekbar always-wide time seat 108dp, never shrinks (owner decision done 17c1853). Playlist = ALL episodes of season. Detail download = one minimal pill, no circle.
4. Never duplicate existing feature under new name — grep map + code first. New ideas: tell user only.
5. Exact real screenshots only as proof, never generated. Fix bugs before spending Revyl minutes; close sessions without asking.
6. Backend: dry-run default, `--apply` only after SQLite backup; never plain-copy WAL DB; RETIRED/.bak never run; `/host-testing` public stays 404; risky dirty held, no apply/delete without user scope+backup. No Gradle on VMs — CI is compile proof. Neither VM idle.
7. Cast removed — never silently restore. Missing CC/one language alone is not a bug.
8. Never claim an AI model ran without concrete proof (Inferway Qwen4: approved, 20M tokens exp 27 Jan 2027, **no access path yet, did not run**).
9. English always, short PKT status, flaws first; detail ask = full simple detail.

## Where things live
| Thing | Place |
|---|---|
| App code | `App/app/src/main/kotlin/com/raddstream/app/` (below: `APP/`) |
| App tests | `App/app/src/test/kotlin/com/raddstream/app/` |
| Backend | Frankfurt `ubuntu@130.61.40.202:~/radd-stream-backend` (API :18082, Admin :18080) |
| Mumbai VM | `ubuntu@92.4.95.252` heavy work, scp not rsync |
| APK | https://code-radd.ccwu.cc/download/radd-stream.apk (+ versioned `radd-stream-<sha>-arm64.apk`; 32-bit armeabi-v7a real-signed CI artifact from 0673453), local `~/workspace/apk/`. Real release keystore done (Frankfurt, alias raddstream); debug-signed installs need one uninstall |
| Device proof | Revyl Pixel 7 rehanrad@gmail.com (1,200 free min); Limrun asaanworks@gmail.com (2,000 credits, no plan, overage off) |
| Crash reports | backend `POST /api/v2/crash-report`, admin `/admin/crash-reports` |

## Current proved / owed (31 Dec 2026 ~16:53 PKT, main a8d2297 CI run1386 green, strict counted 180/300 hubcloud flip done, panel v53/code5372 lags, publish running main lane; Braflix 16/20 + EmbedHeaven 17/20 checker-only +0 shared-upstream risk) — see CURRENT STATE in APP_MAP; older lines below are history
**Device-proved:** fullscreen landscape, seek, portrait controls stay, speed feedback, all-episodes playlist, Hindi kept on episode switch, PiP/Sound-only + exit, stacked Detail one-level back, Live TV fullscreen exit, track pick, next episode playing, episode selector sync, no portrait tiling.
**Done since 30 Dec:** filesunny mint-before-stream/recipe-door fixes (bbf387a/ac52df8/e42b0fb) + backend catalog_api 9df8cf9 recipe mint-first live; always-wide seekbar 108dp (17c1853, owner decision); real release signing (892bae3, keystore done, KEY_PASSWORD=PKCS12 store password); 32-bit armeabi-v7a CI artifact (0673453); tablet sw>=600 (32f12c6); Sectigo root R46 (4dfd85f); remint-loop guard (be824f5); Home scrim/badges (50ee04a); diag (ae945d5); crash backend b90c3e2 live; Limrun asaanworks@gmail.com 2,000 credits.
**Owed:** publish newest green + panel flip past v53/code5372, Braflix/EmbedHeaven isolated device + distinct-upstream proof (+0 checker-only), vidbolt/Cells E2 isolated device proof (strict counted 180/300, vidbolt FAIL/+0, vixsrc demoted), Detail whole_work pill (c625bae) + MintSingleFlight (ac358ee/e48dd9d) device retest on next published build, crash decline-path, tablet/foldable device proof, 32-bit armeabi-v7a device proof, backend untracked held (0 tracked-modified/19 untracked). **Offline airplane-mode local play PASS**, crash E2E PASS, volume/brightness PASS (31 Dec device). Backend safety 15:18 PKT: Frankfurt 37%/123G free, Mumbai 59%/81G, backup-auto success 14:38 PKT, public /host-testing 404.

## Exact commands
```bash
# CI status (5 jobs: build test lint Paparazzi release-arm64)
gh run list --repo rehanradd/radd-stream-clean --branch main --limit 3
gh run watch <run-id> --repo rehanradd/radd-stream-clean --exit-status
# APK check
curl -sI https://code-radd.ccwu.cc/download/radd-stream.apk | head -3
sha256sum ~/workspace/apk/radd-stream-<sha>-arm64.apk
# Backend checks (on Frankfurt)
curl -s http://127.0.0.1:18082/health
python3 -m py_compile api/catalog_api.py   # before any restart
python3 tools/test_api_smoke.py           # 23 checks
curl -s -o /dev/null -w '%{http_code}\n' https://code-radd.ccwu.cc/host-testing  # must be 404
# Find feature fast
grep -ri "<keyword>" ~/workspace/project-map/START_HERE.md   # synonyms table below
git -C <app-clone> ls-files | grep -i <name>
```
Device: upload APK to Revyl (app.revyl.ai), Pixel 7 session, real catalog title, exact screenshots, stop session after. Fix known bugs first — do not burn minutes rediscovering.

## Bug → first file (symptom → owning file → test)
Paths relative `APP/` unless backend noted.
| Symptom (simple words) | First file(s) | Test |
|---|---|---|
| Voice plays, black screen / freeze start | `player/StartDeadline.kt`, `player/PlaybackService.kt`, `player/recipe/RecipeRunner.kt` | `BatchDDownloadLocalWatchdog20261229Test`, Player*Test |
| Fullscreen won't open / seek dead / controls blocked | `ui/screens/PlayerScreen.kt`, `PlayerGestures.kt`, `PlayerControls.kt` (gesture plane must stay below skin) | Paparazzi goldens, device |
| Portrait controls disappear | `ui/screens/PlayerChrome.kt`, `PlayerScreen.kt` | device proof |
| Seekbar shrinks / thumb wrong | `PlayerControls.kt`, `player/SeekTiming.kt` | `B3849SeekTest` |
| Double-tap wrong side / no +10 label | `PlayerGestures.kt`, `ui/screens/PlayerHud.kt` | device |
| Speed long-press wrong | `PlayerGestures.kt`, `PlayerHud.kt` | device |
| Volume/brightness feedback wrong side | `PlayerGestures.kt`, `PlayerHud.kt` (gesture vol LEFT/bright RIGHT, feedback opposite) | device visual PASS 31 Dec |
| Wrong audio/subtitle, check row lies | `player/AudioTrackMatcher.kt`, `player/LanguageDefaults.kt`, `ui/screens/PlayerSheets.kt`, `viewmodel/PlayerViewModel.kt` | `AudioTrackMatcherTest`, `B3849AudioSubtitleTest` |
| Episode switch: wrong position/language/selector | `viewmodel/PlayerViewModel.kt`, `player/EpisodeProgression.kt`, `ui/screens/DetailScreen.kt` | `EpisodeSwitchAutoWaveScope20261230Test` |
| Episode won't load, Retry screen | `player/recipe/RecipeRunner.kt`, `RecipeWave.kt`, `player/RenditionFailover.kt` | Recipe*Test, device |
| Playlist missing episodes | `ui/screens/PlayerSheets.kt`, `player/EpisodeGuideNextPolicy.kt` | device |
| PiP / Sound-only broken, exit dead | `player/PipModeState.kt`, `player/PlaybackService.kt`, `PlayerChrome.kt` | device |
| Detail wrong title / stacked back jumps home | `ui/navigation/NavGraph.kt`, `viewmodel/DetailViewModel.kt`, `viewmodel/PlayerOwnership.kt` | `DetailDeferredPlayerTest` |
| Detail slow / redraw under player | `viewmodel/DetailViewModel.kt`, `DetailPreResolve.kt`, `repository/DetailMemoryCache.kt` | `DetailMemoryCacheTest` |
| Download stuck / restart zero / wrong tracks | `data/downloads/DownloadService.kt`, `SegmentedDownload.kt`, `HlsFileDownloader.kt`, `DeviceDownloadsRepository.kt` | Download*Test, `Apk4634DownloadEstimateTest` |
| Downloaded plays online / wrong episode offline | `data/downloads/DownloadedLocalResolver.kt`, `player/OfflineSidecars.kt` | `DetailLocalPlayTest` |
| Home slow / images reload / skeleton return | `viewmodel/HomeViewModel.kt`, `ui/components/CatalogImage.kt`, `images/PosterUrlPolicy.kt` | `CatalogImageCacheKeyTest`, `BundledHomeSeedTest` |
| Poster blurry / too big download | `images/PosterUrlPolicy.kt`, `images/ImageSizing.kt` (hero w780 cards w342 detail w500 still w342) | CatalogImage*Test |
| Search old results / slow | `viewmodel/SearchViewModel.kt`, `data/local/CatalogFtsDao.kt` | `Apk4740SearchDetailTest` |
| Live TV black / voice only / exit dead | `ui/screens/LiveTvScreen.kt`, `viewmodel/LiveTvViewModel.kt` | `Apk4740HomeLiveProfileTest`, device |
| Kids lock leak / PIN wrong | `viewmodel/KidsLock.kt`, `KidsLockViewModel.kt`, `AdultPolicy.kt` | `AuditKidsUiTest` |
| Settings toggle lies / auto-scroll | `ui/screens/SettingsScreen.kt`, `viewmodel/SettingsViewModel.kt` | Settings*Test |
| Crash, no report received | `data/CrashRecorder.kt`, `data/CrashReporting.kt`, `data/CrashReportUploader.kt` | `CrashCompleteness20261230Test`, `CrashRecorderTest` |
| Quality wrong / remembered quality lost | `player/QualityLadder.kt`, `player/AutoDefaultQuality.kt`, `player/DeviceTier.kt` | `AutoDefaultQualityTest`, QualityLadder*Test |
| Filesunny 403/409, recipe copy loads legacy stream door | `player/recipe/RecipeRunner.kt` mint-before-stream (bbf387a/ac52df8/e42b0fb); backend `api/catalog_api.py` 9df8cf9 mint-first | `Filesunny403HardeningTest`, device isolated proof owed |
| TLS fail ZeroSSL CDN host | `res/raw/sectigo_public_server_authentication_root_r46.pem` (4dfd85f) | device |
| Quality ping-pong 720p<->360p remint loop | lowerBandRescue guard (be824f5) | unit + device |
| Host plays some, 403 others | `http/MediaHeaderResolver.kt`, `http/HeaderAwareHttpDataSource.kt`; backend `api/catalog_api.py` host_truth | ApiProvider*Test |
| Backend host on/off wrong, counts wrong | backend `admin/panel/admin_v2/host_control.py`, DB `hosts` table (live truth, never docs) | backend `tests/`, smoke |
| Backend API wrong tiers/proof fields | backend `api/catalog_api.py`, app `network/models/V2Wire.kt` | `tools/test_api_smoke.py` |

## Feature → file index (grep synonyms)
| Feature | Keywords / synonyms | File(s) |
|---|---|---|
| Sound-only | background audio, listen, screen off, audio only | `player/PlaybackService.kt`, `PipModeState.kt` |
| PiP | picture in picture, floating, mini player | `player/PipModeState.kt`, `PlayerScreen.kt` |
| Playlist | episodes list, all episodes, episode picker | `PlayerSheets.kt`, `EpisodeGuideNextPolicy.kt` |
| Speed | long press, 1.5x, fast forward hold | `PlayerGestures.kt`, `PlayerHud.kt` |
| Aspect | fill, crop, stretch, zoom, fit | `player/PlayerAuditPolicy.kt`, `PlayerScreen.kt` |
| Tracks | audio language, subtitles, CC, Hindi, dub | `AudioTrackMatcher.kt`, `LanguageDefaults.kt`, `player/subtitle/`, `BundleSubtitles.kt` |
| Quality | resolution, 720p, Auto, band, ladder | `QualityLadder.kt`, `AutoDefaultQuality.kt`, `DeviceTier.kt` |
| Mint | recipe, link resolve, host race, waves | `player/recipe/RecipeRunner.kt`, `RecipeEngine.kt`, `RecipeWave.kt` |
| Failover | host switch, backup copy, expired link | `RenditionFailover.kt`, `PlayerViewModel.kt` |
| Preload | warm, prewarm, next episode intro, buffer ahead | `DetailPreResolve.kt`, `MintWarmStarter.kt`, `player/BingePreloader.kt` |
| Download | save offline, pill, pause resume | `data/downloads/*`, `viewmodel/DownloadsViewModel.kt` |
| Keep/cache | ahead cache, smart download (separate from download!) | `data/cache/*` |
| Local files | offline play, downloaded, sidecars | `DownloadedLocalResolver.kt`, `OfflineSidecars.kt`, `LocalFilesScreen.kt` |
| Resume | continue watching, position, history | `ResumeSeed.kt`, `LocalResumeRepository.kt`, `WatchHistoryScreen.kt` |
| Images | poster, hero, thumbnail, cache size | `images/PosterUrlPolicy.kt`, `ui/components/CatalogImage.kt`, `ui/components/PosterPrefetch.kt` |
| Home | rails, hero carousel, sections | `HomeViewModel.kt`, `HomeScreen.kt`, backend `api/home_section_reader.py` |
| Search | find, FTS, suggest | `SearchViewModel.kt`, `CatalogFtsDao.kt` |
| Live TV | channels, Jalwa | `LiveTvViewModel.kt`, `LiveTvScreen.kt` |
| Kids | PIN, lock, adult filter | `KidsLock.kt`, `AdultPolicy.kt` |
| Crash | report, breadcrumb, ANR, FATAL | `CrashRecorder.kt`, `CrashReporting.kt`, backend `/admin/crash-reports` |
| Hosts | proven, conditional, enable, registry | backend `hosts` DB table, `host_control.py`, `ranking/` |
| Ads/VIP | premium, rewarded | `player/AdCadence.kt`, `VipViewModel.kt`, backend `api/ads_policy.py` |
| Share | LAN share | `share/LanShare*.kt` |
| Update | in-app update, version | `update/InAppUpdate.kt` |

## Proof matrix
| Case | Proof level | Status | Evidence |
|---|---|---|---|
| Fullscreen landscape + seek | device play | PASS | 30 Dec Revyl Pixel 7 |
| Portrait controls stay | device | PASS | 30 Dec |
| Speed feedback | device | PASS | 30 Dec |
| All-episodes playlist | device | PASS | 30 Dec |
| Hindi kept episode switch | device play | PASS | 30 Dec |
| PiP / Sound-only + exit | device | PASS | 30 Dec |
| Stacked Detail back one level | device | PASS | 30 Dec |
| Live TV fullscreen exit | device play | PASS | 30 Dec |
| Track pick + next episode plays | device play | PASS | 30 Dec (E1→E2) |
| Episode selector sync | device | PASS | 30 Dec |
| Portrait surface no tiling | device | PASS | 30 Dec |
| CI build/test/lint/Paparazzi/release | CI | PASS 5/5 at 4a493834 | run 52935381404, panel v52/code5366 `0.1.0.1370+4a49383` |
| Backend host rotation 18/18 | backend answer | PASS (not host proof) | 29-30 Dec |
| Host-by-host in-app | device play+download | 17/18 = 170/200 solid; vidbolt retest running, vixsrc demoted | 31 Dec device lanes |
| Filesunny isolated play+download | device play+download | OWED | fixes bbf387a/ac52df8/e42b0fb + backend 9df8cf9 |
| Cells at Work CODE BLACK E2 | checker only | vidbolt link111 extractor+checker PASS; catalog flip + device OWED, honestly unavailable until then | 31 Dec 1216 lane |
| 32-bit armeabi-v7a | device | OWED | CI artifact 0673453, no device proof yet |
| Download offline local play latest | download offline | PASS airplane-mode advancing play 31 Dec (reported; retest on next build with pill/mint fixes) | — |
| Crash report end-to-end no duplicate | device+backend | PASS 31 Dec ~12:07 PKT (26->27 one report, dedupe repeat; decline-path owed) | 1203 lane |
| Volume/brightness feedback sides | device visual | PASS 31 Dec (vol HUD right, bright HUD left) | 1203 lane |
| Tablet/foldable layout | device | OWED | sw>=600 code 32f12c6, no device proof |
| All screens 3-4 titles | device | OWED | — |
| Release keystore + real signing | release | DONE | 892bae3; keystore Frankfurt alias raddstream; one uninstall from debug-signed |
| Seekbar always-wide 108dp | device visual/code | DONE (owner decision) | 17c1853, goldens 4461da0 |

## Update protocol (every milestone, no exception)
1. Update `START_HERE.md` truth/proved/owed + relevant map sections + `index.json` counts/date. New file/feature/guard → add to map inventory + feature index.
2. Copy same 5 files to all 4 places: local `~/workspace/project-map/`, GitHub `docs/project-map/` (main only, CI green), Frankfurt `~/project-map/`, Mumbai `~/project-map/` (scp, explicit SSH key).
3. Verify: `sha256sum` all 5 files in all 4 places — identical. Report commit + CI + hashes. A map updated in one place only = not done.
