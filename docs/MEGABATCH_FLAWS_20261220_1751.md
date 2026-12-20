# Megabatch flaws proof 2026-12-20 17:51 PKT

- Base main 0664ebd; branch fix/megabatch-flaws-20261220-1722.
- App: tab fade-through floor alpha 0.25 (Search/Downloads black void), Detail first-landing reset (previousId sentinel 0), onboarding disclaimer overlay hides bottom nav. Regression test MegabatchFlawsTest.
- Backend live (Frankfurt, not in app repo): panel.env stale paths fixed (catalog DB, user_state DB, domain/host/status/fleet registry, backup marker dir); admin restarted; stats total 10746; remote-config API config_version 3 aligned in app_remote_config (was 0, region 1).
- DB backup before writes: backups/megabatch-20261220-1744/catalog-pre.db 1.8G SHA256 fed642df57ebaf8e240c7aa91e95baa4e2c526ff0a703b06be1daebaf81a5dac (prefix shown in terminal).
- DB counts before: titles 10777, home_rank gap 10757, poster gap 3, backdrop gap 82, industry 10777, trailer 2495, popularity 10757.
- Safe backfill after: home_rank 1..10777 distinct 10777 gap 0; poster/backdrop internal copy gaps 0. Remaining metadata gaps need source data, not invented.
- Own test media: 10 ffmpeg-generated items in /tmp/radd-test-media, each h264 640x360 + aac audio + mov_text subtitle, ffprobe verified. Limrun/adb not in Frankfurt PATH, so Limrun play/screenshots not done here.
- Player/download/Next-Prev/prewarm/preload/quality/audio/subtitle: existing code/tests inspected; no catalog recipe extraction or catalog play/download testing per boundary.
