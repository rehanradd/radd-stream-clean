# Deep Audit: Player, Downloads, Fast Start, and Resource Use

**Audit date:** 2026-12-26

**Branch / baseline:** `main` at `04c7018f4cbcfbe4b30d432858554a71c9b19aee`

**Scope:** player and resume, downloads, crash handling, startup, search/cache, background work, memory, battery, and data use.

This is a source audit, not a runtime benchmark. Findings below are limited to behavior demonstrated by the current code. Intentional stale-cache behavior, bounded cache policies, and best-effort background work are not reported as defects. No application code was changed for this audit.

## Confirmed findings

### 1. Download-ledger hydration remains on the cold-start critical path

- **Problem:** `DeviceDownloadsRepository` synchronously reads, parses, recovers, serializes, sorts, and maps the persisted download ledger from its constructor. `RaddStreamApplication` injects this repository before `onCreate`; the repository itself documents that its initializer runs during Hilt injection, before a frame. Moving `autoResumeInterrupted()` to deferred startup therefore does not defer the initial ledger hydration.
- **User effect:** Cold start must wait for this work before the first frame. The work scales with the persisted ledger and includes synchronous `SharedPreferences` access and Gson processing; on slower storage or with many retained rows, this can delay the initial screen.
- **Proof:** `RaddStreamApplication.kt:78-79` injects the repository; `DeviceDownloadsRepository.kt:707-721` calls `load()`, recovery, `persist()`, and `emit()` in `init`, explicitly before any frame. `load()` reads SharedPreferences and parses JSON at `DeviceDownloadsRepository.kt:2611-2617`; `persist()` serializes synchronously at `2604-2609`; `emit()` sorts and maps every row at `2652-2655`. The first-frame/deferred-start boundary is documented and wired at `MainActivity.kt:173-187` and `DeferredStartup.kt:48-53`.
- **Fix idea:** Move ledger hydration/recovery off the constructor and main thread, publish an explicit loading/ready state, and gate operations that require the ledger until initialization completes.
- **Risk:** **Medium.** This is a startup-latency risk rather than a guaranteed delay on every device. Moving initialization introduces ordering/race risks for UI actions and service startup, so callers need a readiness barrier.

### 2. Playback end does not flush sub-threshold streamed usage

- **Problem:** The tracker documentation says `flush()` runs when playback ends, but the natural-end and service-teardown paths finish playback beacons without flushing `DataUsageTracker`. Streamed bytes below the 1 MB threshold can therefore remain pending after playback ends.
- **User effect:** The current process includes pending bytes in the Settings readout, but if it exits before another threshold-triggered or explicit flush, those bytes are absent from the persisted all-time total on the next launch. This affects persistence of the counter, not playback or the stream itself.
- **Proof:** The stated flush-on-playback-end behavior is in `DataUsageTracker.kt:41-52`; `recordStreamed()` only triggers a flush at `FLUSH_THRESHOLD_BYTES` (`1_000_000`) at `76-92`. Natural playback completion finishes the beacon at `PlaybackService.kt:3157-3164`, and service teardown does so at `3184-3190`, with no tracker flush in either path. Explicit flushes are present on download completion, for example `DownloadService.kt:1260-1265` and `2209-2215`.
- **Fix idea:** Call the application-scoped tracker’s `flush()` when a playback session ends, including the service-teardown path, while keeping the write off the playback hot path.
- **Risk:** **Low.** The discrepancy is limited to persistence of small usage totals; the counter is explicitly approximate, and flushing adds a small DataStore write at session end.

## Reviewed areas with no confirmed finding

- **Playback, cache, and resume:** The playback cache has an explicit LRU bound and is separate from retained downloads (`PlaybackCache.kt`). Resume writes include teardown handling and local-file persistence (`PlayerViewModel.kt`, `LocalResumeRepository.kt`). No additional reproducible playback, cache-eviction, or resume defect was established in this pass.
- **Download transfer, pause, and recovery:** The service persists resumable progress and re-queues interrupted work; the repository validates ledger rows. I did not establish a current claim-release, retry, or progress-accounting defect beyond finding 1.
- **Crash handling:** Crash recording is bounded by retained report count and chains to the prior handlers. No confirmed crash-reporting failure was established.
- **Search and API cache:** Cache freshness/stale behavior and disk fallback are covered by `ApiResponseCacheTest`; stale entries intentionally remain usable. The paging-source mutable state raised a concurrency question, but this audit did not establish a Paging execution path that makes it a demonstrated race, so it is not reported as a bug.
- **Background work:** The reviewed workers’ quiet failure/next-run behavior is intentional in their comments and scheduling policy. No confirmed battery or retry defect was established.
- **Memory and battery:** Reviewed image, response, and playback cache policies are bounded. No measured device profile or source-proven leak/runaway-work defect was established; no resource issue is asserted based only on an allocation or background job existing.
- **Data usage beyond finding 2:** Playback byte callbacks count network transfers and exclude cache hits; download paths count newly fetched bytes and flush on successful completion. No separate counting defect was established.

## Validation limits

This documentation-only audit did not run app tests or device benchmarks. Existing test sources cover data-usage counter behavior and cache behavior, but do not cover playback-end flushing or cold-start ledger hydration timing. Earlier Gradle attempts in this repository failed during plugin resolution, before test execution; that is not treated as an app test failure.
