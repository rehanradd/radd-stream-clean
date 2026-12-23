# Single-publisher rule for APK publishes

One publisher at a time. No exceptions, no parallel publish lanes.

## Why this exists

24 Dec 2026, about 01:09–01:16 PKT: two lanes published at once.
APK4423 (tip `b611bcb`, CI427 green, config v25) was the verified
publish. A second lane published APK4424 (tip `951392a`) as GitHub
Latest, deleted the 4423 release mid-publish, and overwrote
`radd-stream.apk` on Frankfurt and Mumbai with the 4424 file while
config still pointed at 4423. Cleanup restored 4423 everywhere and
removed the 4424 release, tag, and VM files.

Note on the record: CI428 for `951392a` was in fact green
(build/lint/paparazzi/test all success, run 51424279660); the
"lint-red" label in the publish report was wrong. 4424 was removed
because it was never the verified/config publish, not because its
CI failed. Verify CI from the run itself, never from a lane report.

## The rule

1. Before any publish step (release create/edit/delete, VM
   `radd-stream*.apk` copy, config flip), take the lock:
   `scripts/publish_lock.sh run <publish command...>`
   A second publisher is refused with exit 75 and the holder info.
   It waits, then re-verifies tip, CI, config, and download-back
   SHA from scratch. Never delete the lock file to force a publish.
2. Publish only the merge-tip CI artifact on `main`, all jobs green
   in the actual run. A newer tip landing mid-publish does not get
   published by the same run; it waits for its own verified publish.
3. Config flip, GitHub Latest, and both VM generic files must name
   the same build. Verify size + SHA256 download-back on both
   domains in the same minute before announcing the build.
4. Rollback file (`radd-stream-<previous>.apk`) is never deleted
   by a publish.
