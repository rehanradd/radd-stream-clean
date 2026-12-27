# Host-play audit

**Date:** 2026-12-27
**Issue:** #33, “Audit host-play issue: proved 4/18, frozen frame, shared clock, greyed download”
**Audited snapshot:** `36e68e6` (`main`, grafted checkout)
**Scope:** Read-only audit of the Android client. No application code was changed.

## Reported evidence

Issue #33 reports that only `vixsrc`, `cineverse`, `vstream`, and `vidara` were
proved in-app; the 14 pending hosts are `vidout`, `vidrift`, `vsembed`,
`gd_mirror`, `earnvids`, `insertunit`, `streamhg`, `ultramod`, `mxdrop`,
`filesunny`, `todayfiles`, `videst`, `vidraft`, and `vidrock_dl`.

The supplied Build 5000 observations are: Gallerist's picture frozen while its
clock moved from 1:18 to 1:23 of 1:30:06; Pride S1E1 stayed Loading with an
unchanged frame while its clock moved from 18:52 to 19:07 of 54:32; Substitute
S1E1 stayed on its 0:00 / 54:00 poster; Download appeared disabled. The
separate owned HLS fixture (660 seconds, 720p, HTTP Range 206) passed in a
phone browser. The issue says the app's Downloads paste entry was missing in
Build 5000 and fixed in Build 5003.

Those are user-supplied runtime observations, not outcomes reproduced by this
source audit. A browser pass proves neither that the app sends the same
headers nor that its Media3 path selects the right manifest/progressive
extractor.

## Findings

### 1. High — Detail inline playback has no start or mid-play failover

- **File/line:** `App/app/src/main/kotlin/com/raddstream/app/ui/screens/DetailScreen.kt:4404-4418,4430-4455,4498-4508,4520-4532,4554-4556`; compare `App/app/src/main/kotlin/com/raddstream/app/player/PlaybackService.kt:1454-1592,2440-2497`.
- **Problem:** The Detail inline surface creates its own ExoPlayer for one preview URL. Its listener handles first frame and explicit player errors, but not a no-first-frame timeout or a mid-play stall. Its loading state remains true while the player is started and no first frame has rendered. The main playback service has bounded start/rung and mid-play watchdogs with recipe/rendition failover; inline playback does not use those paths.
- **User effect:** A preview that hangs without raising a Media3 error can remain on a poster or frozen picture with no automatic move to the next host. The issue's static-frame reports are consistent with this gap, although they do not identify which of the reported hosts or media types caused it.
- **Proof in code:** `DetailScreen.kt:4404-4418` builds the independent player; `4430-4455` only records state, first frame, or explicit error; `4520-4532` samples position but does not test for a stall; `4554-4556` keeps the loader up until first frame/error. In contrast, `PlaybackService.kt:1454-1535` handles hung starts and `2440-2497` handles mid-play stalls and attempts recipe fallback.
- **Exact fix:** Run Detail playback through the shared playback-service recovery path, or add equivalent bounded start and no-progress watchdogs to the inline player that advance the staged recipe/rendition plan and preserve headers and position. A timeout must not report a host as dead solely from one transient sample.
- **Risk:** Medium. Sharing the recovery path requires careful inline-to-fullscreen ownership and lifecycle handling; a local watchdog duplicates failover logic and can drift.
- **Test needed:** Fake a host that buffers without error or first frame, then another host that renders; assert a bounded silent fallback. Also test a rendered frame followed by a frozen playhead and verify the fallback retains the last confirmed position.

### 2. High — Inline playhead time can be banked without frame proof

- **File/line:** `App/app/src/main/kotlin/com/raddstream/app/ui/screens/DetailScreen.kt:4395-4400,4520-4525,4534-4545`; `App/app/src/main/kotlin/com/raddstream/app/viewmodel/DetailViewModel.kt:2717-2760`.
- **Problem:** The 500 ms inline ticker copies `player.currentPosition` into the displayed position without checking `firstFrameRendered` or a progress/stall verdict. Fullscreen transfer then sends that live position to the view model, which marks resume playable and writes the position to watch history.
- **User effect:** Media3 time can advance while the visible image has not advanced (or while the start poster remains). The clock may therefore look like playback is progressing and a transfer can bank a position the viewer never saw. This is one plausible explanation for the reported advancing clock, not proof of a single cross-title shared timer.
- **Proof in code:** Inline state is keyed to the preview's release/season/episode/URL (`DetailScreen.kt:4395-4400`), so this audit did **not** find evidence of one global clock shared across titles. The exact position is intentionally handed from inline to fullscreen at `4534-4545`; `DetailViewModel.kt:2734-2759` stores it as resume/watch-history state without a rendered-frame check.
- **Exact fix:** Treat rendered-frame playback as the gate for banking inline progress. Keep a separate provisional position for same-session handoff, but do not persist or label it as resume progress until a frame has rendered and playback has made confirmed progress; stop accepting progress after a stall/error.
- **Risk:** Medium. A strict first-frame gate must still preserve valid audio-only playback and intentional seeks.
- **Test needed:** A no-frame player whose reported current position advances must not write watch history or a resume point; after first-frame confirmation, position writes and inline-to-fullscreen handoff should work as before.

### 3. Medium — The 16-second download verdict budget covers sequential retries

- **File/line:** `App/app/src/main/kotlin/com/raddstream/app/viewmodel/DetailViewModel.kt:7283-7308,7309-7358,7360-7444,7445-7467`; `App/app/src/main/kotlin/com/raddstream/app/viewmodel/TwoButtonDetail.kt:1017-1067`.
- **Problem:** One 16-second `withTimeoutOrNull` wraps the initial copy-pinned prepare and subsequent unpinned same-print retry, then possible season/movie fallback prepares. The code comments say an all-band server prepare may use a 15-second deadline (`DetailViewModel.kt:7301-7308`). If the first call consumes most of that budget and returns no downloadable quality, the intended unpinned retry can be cancelled by the enclosing timeout. The resulting `None` is retryable in the current button policy, but a slow prepare can still leave the button disabled as `Loading` until the aggregate timeout.
- **User effect:** A playable-only copy followed by a downloadable sibling can still appear unavailable on a slow response, despite the code's same-print unpinned fallback. This is a remaining timeout risk; it is not proof that the Build 5000 screenshots were caused by it.
- **Proof in code:** The single 16-second timeout starts before the first request (`7285-7308`). The no-quality path starts a second request for the same print without `copyId` (`7329-7358`) and may then run more prepares (`7360-7444`). `None` becomes retryable (`TwoButtonDetail.kt:1059-1067`), while `Loading` is disabled (`1038`).
- **Exact fix:** Give the unpinned/scope fallback a guaranteed bounded request budget instead of charging it against a nearly exhausted first-call timeout; keep the UI in a retryable/loading state until that fallback finishes. Preserve the same print/episode scope and only offer qualities that the prepare response verifies.
- **Risk:** Medium. A longer worst-case wait may be visible; unbounded or repeated server calls would be worse, so each stage still needs a finite ceiling.
- **Test needed:** A fake pinned prepare that returns a play-only result near the server deadline, followed by a slower successful unpinned response, must yield `Ready`, not `None`/timeout. Also assert that the Download action remains scoped to the same print/episode.

### 4. Evidence gap — The 4/18 host count, server ranking, and unit availability are outside this checkout

- **File/line:** Client contract only: `App/app/src/main/kotlin/com/raddstream/app/network/RaddStreamApi.kt:572-596,617-635`; `App/app/src/main/kotlin/com/raddstream/app/network/models/V2CatalogWire.kt:397-420,756-775`; `App/app/src/main/kotlin/com/raddstream/app/viewmodel/ReleaseLayoutBuilder.kt:687-742`; `App/app/src/main/kotlin/com/raddstream/app/repository/CatalogRepository.kt:1599-1607`.
- **Problem:** This repository contains the Android client, not the server implementation of print projection, `recipes_for_unit`, host registry/ranking, or `download/prepare`. The client accepts server-ranked `/api/v2/play` data and episode `unit_id` values; it cannot prove why only four hosts are marked proved, whether the other 14 were omitted/filtered, or whether an episode guide unit maps to the expected print.
- **User effect:** A client-only audit cannot responsibly label any pending host dead, nor claim that a server availability count means a recipe can mint, play, or download. Treating those states as equivalent risks repeating the reported false availability/greyed-download experience.
- **Proof in code:** The API declarations call `/api/v2/play` and `/api/v2/download/prepare`, but no server source is present in the checkout. `WireEpisodeGuideEntry` exposes `unit_id`, runtime, and quality options (`V2CatalogWire.kt:397-420`); `ReleaseLayoutBuilder.guidePrintFor` maps a guide unit into a synthetic legacy print (`ReleaseLayoutBuilder.kt:687-742`). Whether the backend accepts and interprets that identifier correctly is not established here.
- **Exact fix:** In the server repository, trace the actual issue episode's unit ID through guide projection, `recipes_for_unit`, `/api/v2/play` ranking, and `/api/v2/download/prepare`. Return evidence separately for availability, recipe mint, media probe, first rendered frame, and downloadability; do not derive host proof from a registry flag or one HTTP response.
- **Risk:** High for diagnosis quality, not a demonstrated client defect. Changing host proof/rank without server evidence can demote working sources or promote conditional ones.
- **Test needed:** Server integration fixtures for the affected movie and each named episode must assert the exact unit/print identity, returned recipe IDs/copy IDs/ranks, and separate play/download verdicts. Repeat runtime observations across recipe refresh/expiry instead of classifying a host from one sample.

### 5. Evidence gap — No same-copy server payload exists to compare mint identity or play/download parity

- **File/line:** Client recipe contract: `App/app/src/main/kotlin/com/raddstream/app/network/models/RecipeWire.kt:457-480,603-611,741-779`; `App/app/src/main/kotlin/com/raddstream/app/player/recipe/RecipeEngine.kt:984-1045`; `App/app/src/main/kotlin/com/raddstream/app/player/recipe/RecipeRunner.kt:556-581,1087-1138`.
- **Problem:** The app has concrete expectations for recipe IDs/version/steps, TTL, allowed request headers, normalized protocol, media headers, and protocol-appropriate probing. But the issue supplies no sanitized `/api/v2/play` and `/api/v2/download/prepare` payload pair for the same episode and copy. There is therefore no evidence to identify a differing field or claim a host-specific token/referer/expiry/range defect.
- **User effect:** Guessing a “dead host” or changing recipe behavior from one failed link could mask a mismatch in a different field, such as protocol, output headers, range behavior, expiry, or episode-unit identity.
- **Proof in code:** `WireRecipe.validate` rejects missing recipe identity/version/steps/TTL and disallowed headers (`RecipeWire.kt:457-480`); the engine composes final media identity headers and referer (`RecipeEngine.kt:984-1045`); download minting prefers protocol-compatible recipes and probes manifests without Range (`RecipeRunner.kt:556-581,1087-1138`). Those are client expectations, not evidence of what the server sent for these titles.
- **Exact fix:** Capture redacted wire fixtures for the same `unit_id`/print and `copy_id` from Play and Download prepare, including recipe ID/rank, protocol/container/MIME, step and output-header *names* (not secret values), TTL/expiry fields, `can_download`, range result, and failure class. Compare those fields before changing code or host proof.
- **Risk:** Low for fixture capture; high if raw signed URLs, tokens, cookies, or secret header values are retained or shared. Keep fixtures redacted and use owned test endpoints.
- **Test needed:** Owned-fixture tests should mint a recipe and verify app-parsed protocol, final media header names, expiry behavior, and probe method/range. Add a server contract test that the same copy's Play and Download representations agree on copy identity and protocol while allowing `can_download=false` for a play-only copy.

## Confirmed fixes already present in this snapshot

These are real historical causes matching the reported symptom shape, but the
current checkout already contains code/tests for them. The issue's Build 5000
observations cannot establish whether the fix was present in that APK; verify
against the Build 5003 artifact before counting the runtime incident as closed.

1. **Extensionless HLS/DASH alias froze in Detail while another path worked.**
   `PlaybackMediaItemFactory.detailInlineItem` normalizes protocol aliases
   before setting manifest MIME (`App/app/src/main/kotlin/com/raddstream/app/player/PlaybackMediaItemFactory.kt:345-375`);
   aliases include `m3u8`, `manifest`, `apple_hls`, and `mpd`
   (`App/app/src/main/kotlin/com/raddstream/app/network/models/RecipeWire.kt:741-779`).
   `App/app/src/test/kotlin/com/raddstream/app/player/ProtocolAlias20261227Test.kt:12-77`
   covers HLS, DASH, unknown extension fallback, and progressive handling.
   This directly matches the “frozen on poster while Download passed” shape,
   but the actual Build 5000 payload was not supplied, so it is not attributed
   to the three named titles.
2. **Player-vs-download identity headers differed on a minted same copy.**
   The current engine preserves recipe identity headers for media and derives
   a Referer when absent (`App/app/src/main/kotlin/com/raddstream/app/player/recipe/RecipeEngine.kt:984-1045`);
   regression coverage is in
   `App/app/src/test/kotlin/com/raddstream/app/player/recipe/RecipeReaderAudit20261224Test.kt:414-447`.
   No live same-copy payload was available to establish whether this was the
   field mismatch in the issue evidence.
3. **A play-only pinned copy could hide a downloadable sibling.**
   Detail now retries the same print unpinned when the pinned prepare yields
   no downloadable qualities (`App/app/src/main/kotlin/com/raddstream/app/viewmodel/DetailViewModel.kt:7329-7358`).
   Download classification tests assert `can_download=false` is play-only and
   filtered (`App/app/src/test/kotlin/com/raddstream/app/data/downloads/DownloadSameCopyMegaBatchTest.kt:47-75`).
   The remaining timeout-budget risk is Finding 3.
4. **Duration and unknown quality are not independently shown to be defects.**
   `WireRecipe.durationTier` treats measured wrong duration as lower priority,
   unknown duration as unknown rather than proof of failure
   (`App/app/src/main/kotlin/com/raddstream/app/network/models/RecipeWire.kt:437-448`);
   `RecipeRunner` ranks by duration/proof groups and retains later fallbacks
   (`App/app/src/main/kotlin/com/raddstream/app/player/recipe/RecipeRunner.kt:653-699`).
   Server duration and quality truth for the reported titles remain unverified.

## Top five fixes, in priority order

1. **Give Detail inline playback the shared bounded start/stall failover path** (Finding 1).
2. **Only persist inline resume/watch progress after rendered-frame and progress confirmation** (Finding 2).
3. **Prevent the 16-second aggregate prepare timeout from cancelling the same-print unpinned retry** (Finding 3).
4. **Audit the affected guide unit through server `recipes_for_unit`, Play ranking, and Download prepare** (Finding 4).
5. **Compare redacted, same-copy Play/Download recipe payloads before changing host proof or recipe logic** (Finding 5).

## Validation limits

This was a source/documentation audit only: no device playback, server requests,
host scraping, app tests, or APK-to-source/build mapping was performed. The
checked-out tree is Android-only (`App/`, `docs/`, `scripts/`); server-side
availability, recipe minting, and host proof require the server repository and
sanitized runtime payloads. The app source now includes protocol-alias and
header-parity regressions, but those tests do not reproduce the reported
Build 5000 media or verify that Build 5003 contains the current source.

## Implementation and recipe-contract follow-up

The subsequent Build 5004 report prompted these app-only changes. Home and
design files were not changed.

1. **Inline fullscreen now preserves the selected preview and its position.**
   `DetailScreen.kt` forwards the callback's position/duration to
   `DetailViewModel.playPrimaryFromInline` instead of discarding them and
   starting a fresh `playPrimary` selection. Inline clock state stays at zero
   until `onRenderedFirstFrame`; no-first-frame playback hands off after the
   shared start-watchdog budget, and a stopped playhead after a rendered frame
   hands off through the shared player's recipe recovery path. The inline
   transfer uses the last confirmed position; a no-frame/zero-position
   handoff does not overwrite watch history or advertise resumable progress.
   Focused coverage is in `DetailInlinePlayerTest.kt` and
   `DetailPlayLoaderTest.kt`.
2. **Guide unit identifiers keep their namespace on every background request.**
   `releaseIdUsesLegacyNamespace(workId, guideUnitId)` treats a guide unit as a
   legacy release ID even when the enclosing work has a positive catalog ID.
   Download prepare and recipe-wave paths use the same helper as the primary
   request. `PreResolveTest.kt` covers the helper; `DetailPlayLoaderTest.kt`
   pins its background call-site wiring.
3. **Download prepare retries receive bounded time of their own.**
   Every prepare request is capped at 16 seconds, inside a 52-second maximum
   for pinned, unpinned same-print, and season/movie fallback stages. This
   avoids cancelling the unpinned retry merely because the pinned call used
   most of its time allowance. Download qualities still come only from
   successful verified prepare responses.
4. **Mint freshness honors the server's refresh window.**
   The captured recipes provide a 600-second mint TTL and a 480-second
   refresh point (also 120 seconds before expiry). `MintedRecipe` now treats
   the earliest supplied refresh deadline as stale and refuses that mint for
   inline preview; Play continues through its existing fresh-recipe path.
   `MintedRecipeRefreshTest.kt` covers explicit, derived, and TTL fallback
   boundaries. Active playback still uses the existing expiry/error remint
   recovery; this is not a new periodic player reload.

### Requested 18-host inventory against checked-in recipe evidence

The app repository does not contain the Frankfurt server implementation or a
payload for every host. The checked-in
`App/app/src/test/resources/universal-recipe-frame-20261224.json` is a
13-host fixture, not a complete 18-host contract capture.
`UniversalRecipeFrameTest.kt` now pins that coverage set and requires the 18
names to be partitioned into fixture-covered and un-fixtured hosts, so missing
samples are explicit.

| Host | Local evidence |
| --- | --- |
| `vixsrc` | No recipe in the fixture; existing fixture test treats it as absent/unproven. |
| `cineverse` | Fixture: progressive / MP4; bands 1080p/720p/540p; duration and tracks unknown. |
| `vstream` | Fixture: progressive / MP4; bands 1080p/720p/540p; duration 2,912 s; tracks unknown. |
| `vidara` | Fixture: HLS; bands 1080p/720p/480p; duration 2,967 s; tracks unknown. |
| `vidout` | Fixture: HLS; bands 1080p/720p/480p; duration 6,775 s; tracks unknown. |
| `vidrift` | Fixture: HLS; bands 1080p/720p; duration 2,977 s; multiple audio/subtitle languages proven. |
| `vsembed` | Fixture: progressive / MP4; bands 1080p/720p/540p; duration 2,912 s; tracks unknown. |
| `gd_mirror` | Fixture: progressive / MP4; bands 1080p/720p/540p; duration and tracks unknown. |
| `earnvids` | Fixture: HLS; bands 1080p/720p/480p; duration 6,775 s; tracks unknown. |
| `insertunit` | No recipe in the fixture; existing fixture test treats it as absent/unproven. |
| `streamhg` | Fixture: HLS; 1080p band only; duration and tracks unknown. |
| `ultramod` | Fixture: HLS; bands 1080p/720p/480p; duration 6,775 s; tracks unknown. |
| `mxdrop` | No recipe fixture in this checkout. |
| `filesunny` | Fixture: progressive; 720p band only; container, duration, and tracks unknown. |
| `todayfiles` | Fixture: progressive; 720p band only; container, duration, and tracks unknown. |
| `videst` | No recipe fixture in this checkout. |
| `vidraft` | Fixture: HLS; bands 720p/480p/360p; duration 8,260 s; audio languages hi/en/ta/te, subtitles proven absent. |
| `vidrock_dl` | No recipe fixture in this checkout. |

Across the 13 captured recipes, the app model reads protocol, recipe/mint TTL,
step and final-output headers, per-band quality options, duration/tracks truth,
and `download_only`. The fixture gives all 13 a 600-second mint TTL,
604,800-second recipe TTL, `download_only=false`, and Referer/User-Agent
headers. `video_codec` is null on every captured quality option. Eleven hosts
have no proven audio/subtitle-language list; `vidraft` and `vidrift` do. Most
duration and track truth is explicitly unknown. No fixture provides non-null per-quality
`seekable` or `resumable` truth, and `accepts_ranges` is absent. Some recipes
do say top-level `resume_supported=true`, which is not a per-URL Range result;
the app probes the minted direct media URL itself and derives range truth from
the response. Those absences must remain unknown, not be promoted to proven
values by the client.

The client contract is generic in `RecipeWire.kt` and `RecipeEngine.kt`; it
does not contain host-specific branches for these names. The locally
demonstrated protocol/header/expiry handling is therefore shared, but the
repository cannot establish what the server sends for the five un-fixtured
hosts or whether any recipe maps the reported guide unit through
`recipes_for_unit`. No server contract was changed. Capturing the missing
redacted payloads and checking `can_download`, copy identity, expiry, and
first-frame outcome remains necessary before attributing Build 5004 failures
to a particular host.
