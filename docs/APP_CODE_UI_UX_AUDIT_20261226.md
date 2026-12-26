# App Code and UI/UX Audit

Date: 2026-12-26

This is a read-only findings review. No app files or runtime behavior were changed.

## Code findings

### 1. Generated HTTPS share links may not match Android intent filters

**Severity:** High

The configured default server URL includes a path prefix:

- `network.default_server_url=https://code-radd.ccwu.cc/sample`

`DeepLinks.shareDetailUri()` and `DeepLinks.shareStreamUri()` build HTTPS URLs from `shareBase()`, which uses `Brand.defaultServerUrl`. The current configuration therefore produces URLs shaped like:

- `https://code-radd.ccwu.cc/sample/detail/<postId>`
- `https://code-radd.ccwu.cc/sample/stream/<streamId>/<title>`

The Android manifest intent filters only match paths beginning with:

- `/detail/`
- `/stream/`
- `/browse/`

Relevant files:

- `App/app/src/main/kotlin/com/raddstream/app/ui/navigation/DeepLinks.kt:45-48`
- `App/app/src/main/kotlin/com/raddstream/app/ui/navigation/DeepLinks.kt:56-76`
- `App/app/src/main/AndroidManifest.xml:155-175`
- `brand.properties:205`

**Impact:** An installed app may not open generated HTTPS share links for details or streams.

**Gap:** `DeepLinksTest` verifies that generated links parse back locally, but does not verify the path prefix against the manifest.

**Recommended review:**

- Decide whether share URLs should be host-root URLs or preserve the catalog base path.
- Align `shareBase()`, manifest `pathPrefix` values, and `DeepLinks.parse()` handling.
- Add a test covering the configured `/sample/detail/...` shape against manifest/intent-filter behavior.

### 2. External-video staging can block startup on the main thread

**Severity:** Medium

`MainActivity.takeLocalVideoFrom()` copies the complete incoming `content://` or `file://` stream synchronously during activity startup before Compose is set.

Relevant file:

- `App/app/src/main/kotlin/com/raddstream/app/MainActivity.kt:520-536`

**Impact:** Large videos or slow content providers can freeze the UI or trigger an ANR while opening a local file.

**Recommended review:**

- Validate the URI and MIME type before copying.
- Move copying to a background operation with lifecycle-safe cancellation.
- Expose progress or a clear staged-loading state.
- Consider avoiding a full copy for providers that support stable direct access.

### 3. Staged local videos can overwrite and accumulate

**Severity:** Medium

The staging file name is derived only from the incoming URI's last path segment:

- `cache/local-open/<incoming filename>`

Relevant file:

- `App/app/src/main/kotlin/com/raddstream/app/MainActivity.kt:523-536`

**Impact:**

- Different videos with the same filename overwrite the same staged file.
- Repeated imports add cache files that are not visibly lifecycle-managed.
- A player route that still references an earlier staged file could encounter unexpected content.

**Recommended review:**

- Generate a unique file name per open.
- Delete staged files after playback stops or route ownership is released.
- Apply cache size and stale-file cleanup.

## UI/UX observations

These observations come from the repository's Paparazzi snapshots and source review. They were not exercised with a live emulator or device.

### Home

- The loaded snapshot contains several dark blank poster areas. Verify whether this is missing catalog art, fallback behavior, or loading behavior that lasts too long.
- Confirm that every rail has a meaningful loading, partial-data, and no-art state.
- Verify long text, 1.3x font scaling, RTL, and narrow-width behavior on real devices.

### Search

- The large-font search snapshot has a crowded top suggestion area and result rows that appear to begin outside the visible left edge.
- Verify keyboard open/closed behavior, result scrolling, and bottom-navigation visibility.
- Check that the filter sheet and result header do not cover or duplicate search controls.

### Player

- The paused-player transport snapshot exposes the timeline but very little surrounding chrome. Verify that paused players preserve title, transport controls, quality/source affordances, and recovery actions.
- The repository's player comments indicate extensive prior fixes, but runtime validation is still required for auto-hide timing, PiP, controls on rotation, and Next/Previous behavior.

### Live TV

- Channel cards and category chips are generally clear in the snapshot.
- Verify the bottom list remains scrollable and that category/filter rows do not consume too much vertical space on short or landscape screens.

### Settings

- The snapshot is dense but organized into clear sections.
- Verify long setting summaries at large text scale and ensure switches/radio controls have full-row tap targets.
- Check sign-in/sign-up state, loading states, and failures for accidental loss of context.

### Detail

- The snapshot needs an explicit live check for story overflow, cast and season row wrapping, sticky/download actions, and footer clearance above the bottom navigation.
- Verify that primary play/download actions remain reachable while scrolling and that dialog/sheet close behavior is predictable.

## Cross-cutting UX risks

- Bottom navigation is hidden while the keyboard is visible and in onboarding/landscape conditions. Verify every route still offers a clear escape path.
- The app has many loading, empty, error, and stale-cache states. Check that each state has a recovery action, not only a spinner or dead screen.
- Large-font snapshots exist, but real TalkBack and 200% font scaling should be tested because snapshot coverage is not equivalent to accessibility validation.
- Dialogs and bottom sheets should be checked for focus retention, predictable Back behavior, and keyboard occlusion.
- Dark and light theme variants should be tested for contrast and border visibility; the repository contains many fixed visual geometry/rule tests but fewer live presentation checks.

## Validation status

- The worktree was not modified by this audit.
- The unit-test attempt did not reach tests because Gradle could not resolve AGP `9.1.1`.
- No emulator or `adb` session was available, so deep-link routing and external local-file handling could not be exercised on-device.
- Existing repository documentation states that live catalog playback/download testing was not completed in the earlier Mega-batch validation.

## Recommended next review order

1. Fix or explicitly prove the HTTPS share-link path mismatch.
2. Move external local-video staging off the main thread and make it unique/lifecycle-managed.
3. Perform live-device checks for Home, Search, Detail, Player, Downloads, Settings, and Live TV.
4. Add unit tests for share URL/manifest path alignment.
5. Add an instrumented test for external local-file opens with duplicate basenames and slow providers.
