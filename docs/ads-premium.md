# Ads + Premium structure (owner 22:44-22:57 PKT)

Now: ads OFF, premium free for all. Panel ON later, no APK rebuild for
switches/units/caps. No Google AdSense/AdMob. Provider-agnostic:
`ads.provider`, `provider_app_id`, `native_unit_id`,
`interstitial_unit_id`, `rewarded_unit_id` from panel/server.
A future network SDK is one `AdProvider` binding in `AdModule`;
until then `NoAdProvider` fills nothing and layouts stay clean.

## Placements (all OFF default, fail-closed, VIP off)

Native: home_slider_below, home_rails, continue_watching, poster_grid,
search_results, browse_grid, detail (below cast), detail_related,
downloads, live_tv, my_list, profile, person, download_started.
Interstitial natural-break only: app_open, next_episode, player_pause,
download_click. Rewarded opt-in only: rewarded_vip, rewarded_download.
No mid-roll ever. No pre-roll delay to first frame. Download never
waits for an ad: enqueue first, ad decision parallel, no-fill = nothing.

Caps shipped ceilings, panel may only tighten: 6/day, 2/hour, 3/session,
pre-roll gap 25m, feed card 12 posters, app-open 4h, skip <=5s.
Download triggers today share one 25m window (any of click/started/
rewarded stamps all three) plus the global 6/2/3 caps; one download =
click OR started, not both. Finer per-trigger ceilings (click 2/day,
started every-2-starts) are NOT in code yet — owed, do not claim.

## Premium vs normal free (after premium-free period)

Master `premium_enabled` OFF = every lock hidden, all free, saved
`premium_locks` rules stored inactive. ON = saved rules apply on
config refresh. Server decides entitlement/locks; client flags are
UI only, locked play/download permission is server-side before any
recipe/download token. Mod APK cannot mint premium content.

| Thing | Normal free | Premium |
|---|---|---|
| Ads | Capped, skip <=5s, no mid-roll | No ads |
| Download ads | Click/started panel caps, never blocks | Never |
| Locked title/season/episode | Jade badge + premium sheet, free episodes playable | Open, no badge |
| Quality | Auto best free, locked bands visible greyed | All bands |
| Rewarded unlock | Opt-in watch ad for scoped download/ad-free | Not shown |
| Identity | Jade + charcoal, plain Sponsored | Jade crown, same speed |

Radd structure stays own and simple; borrow only best MovieBox parts:
swipe category tabs, clean search, simple downloads. Easier, not copy.

## Owed wiring (audited 25 Dec, honest list)

- Backend panel has no download_click/download_started/
  rewarded_download switches and catalog `_place_keys` does not serve
  them: panel cannot turn download ads on yet (app side ready, OFF).
- Backend ads{} serves only legacy monetag/adsterra ids, no generic
  provider/provider_app_id/native/interstitial/rewarded unit ids:
  interstitial inventory stays blank, so download_click/app_open/
  preroll/pause/next_episode cannot arm from panel yet.
- No ad SDK bound (`NoAdProvider`): expected until provider chosen;
  panel ON alone shows nothing until that one binding lands.
- Card placements poster_grid/search_results/browse_grid have no
  render caller; player_preroll/player_pause/next_episode have no
  trigger caller. Other cards + app_open/feed/download triggers wired.
- Server mints signed `premium_permission` and verifies a presented
  one, but app never stores/presents it (premium bearer still works).
  Client present-path owed; presenting a stale token must never 403
  a premium viewer, so it needs bound-scope storage + expiry care.
- Config signature is format-checked only, never verified against a
  key: signed-config verify owed server+app.
- Season lock has no season-row badge/guard of its own (episode taps
  and primary are guarded; server gate denies locked season content).
