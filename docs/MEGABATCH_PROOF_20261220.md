# Mega-batch proof flaws first 2026-12-20
Base main 4886d30 host animepeak0-a1 load 0.70/0.68/0.51 clean tree
Parked conditional-host extraction and catalog recipe extraction/testing
Lawful public-domain or own test media only for player/download tests
API 18082 health 200; v1 posts 200 0.100s 29848B; trending 200 0.108s 29848B; stats 200 0.516s; remote-config 200 0.332s 84971B
FLAW unversioned posts/trending/stats/remote-config 404; app uses /api/v1
FLAW? posts and trending identical size; verify ranking truth
Health posts_total 10746 playable 10746 downloadable 10746 best_quality 126 units 63248
DB titles 10777 posts_view 10777 episodes 55339 links 1583585 genres 21 title_genres 3220
Metadata gaps poster 3 backdrop 82 overview 0 year 0 rating 995; title_genres sparse
FK check no rows; quick_check ok; auto backups 20261220 exist; backup before writes
Admin/API active; localhost admin 403 strict-host; public admin and remote-config apply/restore pending
Player code buffering top-bar dot+text centre clear no big card; Next/Prev wired; Limrun runtime pending no limrun/adb in PATH
Checklist disclaimer home search detail quality/audio/subtitle play/pause/seek/gestures/PiP NextPrev timing prewarm/preload cache downloads pause/resume/offline profile/settings/help live-empty update
