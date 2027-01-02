package com.raddstream.app.network

import com.raddstream.app.brand.Brand
import com.raddstream.app.network.models.PanelControl
import com.raddstream.app.network.models.VipRemoteConfig

/**
 * Exact admin control contract, verified against live Frankfurt
 * control_settings + keys injected by remote-config = 277 live keys.
 *
 * App keys (239) decode in [PanelControl], resolve here with live
 * defaults/clamps, persist in PanelControlState, and name a consumer in
 * [consumerByKey]. Server-only keys (38) are not decoded here: the server,
 * scraper or ranking side owns them, so an app field would be a lie.
 * Explicit user picks win over panel defaults; panel caps still cap.
 */
object PanelKnobs {
    val appKeys = setOf(
        "default_region", "default_audio_language", "default_subtitle_language",
        "subtitle_default_on", "autoplay_next", "config_poll_s",
        "race_hosts", "stall_switch_s", "first_frame_timeout_s", "seek_step_s", "speed_max",
        "download_parts_max", "download_chunk_mb", "max_parallel_downloads", "download_default_quality",
        "search_min_chars", "search_result_limit", "search_persons_enabled", "suggest_limit",
        "catalog_page_size",
        "ad_preroll_gap_min", "ad_native_every_posters", "ad_daily_cap", "rewarded_vip_hours",
        "kill_switch_play", "kill_switch_download",
        "premium_access_quality", "premium_access_download", "premium_access_offline", "premium_access_no_ads", "premium_access_early", "premium_access_uhd_hdr", "premium_access_live_sports", "premium_access_ai_dub_sub", "premium_access_request_title", "premium_access_priority_support", "premium_access_download_720", "premium_access_download_1080", "premium_access_audio_boost", "premium_access_video_enhance", "premium_access_subtitle_style", "premium_access_prewarm_next", "premium_access_fast_start", "audio_boost_max_pct", "video_enhance_default", "subtitle_style_default", "prewarm_next_enabled", "download_quality_cap_free",
        "future_tracking_enabled", "ranking_beacon_enabled", "future_login_enabled", "future_login_otp_enabled", "future_sms_retriever_enabled", "future_sms_user_consent_enabled", "future_permissions_enabled", "future_permission_notifications_enabled", "future_permission_media_enabled", "future_permission_location_enabled", "future_permission_contacts_enabled", "future_permission_camera_mic_enabled",
        "ad_place_home_slider_below", "ad_place_home_rails", "ad_place_continue_watching", "ad_place_poster_grid", "ad_place_search_results", "ad_place_browse_grid", "ad_place_detail", "ad_place_detail_related", "ad_place_player_preroll", "ad_place_player_pause", "ad_place_player_midroll", "ad_place_next_episode", "ad_place_downloads", "ad_place_live_tv", "ad_place_my_list", "ad_place_profile", "ad_place_person", "ad_place_app_open", "ad_place_rewarded_vip", "ad_place_download_click", "ad_place_download_started", "ad_place_rewarded_download", "ad_home_rails_every", "ad_search_every_posters", "ad_browse_every_posters", "ad_detail_related_every", "ad_midroll_every_minutes", "ad_downloads_every_items", "ad_live_tv_every_channels", "ad_max_per_hour", "ad_max_per_session", "ad_min_session_min", "ad_app_open_gap_min", "ad_skip_after_seconds", "ad_show_to_premium", "ad_show_to_trial", "premium_access_live_tv", "premium_access_pure_cinema",
        "design_brand_color", "design_accent_color", "design_background_color", "design_surface_color", "design_text_color", "design_muted_color", "design_on_brand_color", "design_button_height_dp", "design_button_min_width_dp", "design_button_padding_h_dp", "design_button_text_sp", "design_button_radius_dp", "design_card_radius_dp", "design_poster_radius_dp", "design_poster_aspect_x100", "design_spacing_scale_pct", "design_font_scale_pct", "design_hero_height_dp", "design_rail_title_sp", "design_bottom_bar_height_dp", "design_icon_size_dp", "design_chip_radius_dp", "ui_bottom_bar_show", "ui_tab_home_show", "ui_tab_search_show", "ui_tab_live_tv_show", "ui_tab_downloads_show", "ui_tab_profile_show", "ui_tab_labels_show", "ui_tab_icons_show", "ui_tab_home_label", "ui_tab_search_label", "ui_tab_live_tv_label", "ui_tab_downloads_label", "ui_tab_profile_label", "ui_tab_order", "feature_show_play", "feature_show_download", "feature_show_trailer", "feature_show_my_list", "feature_show_search", "feature_show_live_tv", "feature_show_profile", "feature_show_continue_watching", "feature_show_more_like_this", "feature_show_quality", "feature_show_audio", "feature_show_subtitles", "feature_show_next_episode", "feature_show_shiny_buttons", "feature_show_live_inline", "feature_show_onboarding_cards", "feature_show_swipe_tabs", "feature_show_detail_inline", "feature_show_language_cards", "feature_show_language_badge", "feature_show_home_live_header", "feature_show_detail_like_share", "feature_show_score", "feature_show_short_drama", "ui_icon_tab_home", "ui_icon_tab_home_url", "ui_icon_tab_home_color", "ui_icon_tab_home_show", "ui_icon_tab_search", "ui_icon_tab_search_url", "ui_icon_tab_search_color", "ui_icon_tab_search_show", "ui_icon_tab_live_tv", "ui_icon_tab_live_tv_url", "ui_icon_tab_live_tv_color", "ui_icon_tab_live_tv_show", "ui_icon_tab_downloads", "ui_icon_tab_downloads_url", "ui_icon_tab_downloads_color", "ui_icon_tab_downloads_show", "ui_icon_tab_profile", "ui_icon_tab_profile_url", "ui_icon_tab_profile_color", "ui_icon_tab_profile_show", "ui_icon_btn_play", "ui_icon_btn_play_url", "ui_icon_btn_play_color", "ui_icon_btn_play_show", "ui_icon_btn_download", "ui_icon_btn_download_url", "ui_icon_btn_download_color", "ui_icon_btn_download_show", "ui_icon_btn_trailer", "ui_icon_btn_trailer_url", "ui_icon_btn_trailer_color", "ui_icon_btn_trailer_show", "ui_icon_btn_my_list", "ui_icon_btn_my_list_url", "ui_icon_btn_my_list_color", "ui_icon_btn_my_list_show", "helper_mode_enabled", "helper_default_on", "helper_wifi_only_default", "helper_charging_only_default", "helper_daily_cap", "helper_data_mb_day", "helper_battery_min_pct", "helper_task_link_proving", "helper_task_cache_refresh", "helper_task_metadata_refresh", "helper_task_host_feedback", "helper_reward_enabled", "helper_reward_premium_hours_day", "helper_reward_required_tasks_day", "helper_reward_required_minutes_day", "premium_for_all_enabled", "script_engine_enabled", "script_test_mode", "script_version", "script_kill_switch", "brand_app_name", "brand_header_title", "brand_tagline", "brand_about_text", "brand_support_text", "brand_support_url", "brand_privacy_text", "brand_terms_text", "text_empty", "text_welcome", "text_update", "text_maintenance", "text_play_label", "text_download_label", "config_schema_version", "config_version", "config_rollout_pct", "config_test_device", "config_kill_switch", "codec_pack_enabled", "codec_pack_version", "codec_pack_url", "codec_pack_sha256", "codec_pack_size_mb", "codec_pack_signature",
    )
    val serverOnlyKeys = setOf(
        "guest_download_limit", "hero_source", "hide_unproven", "min_recipes_visible",
        "exploration_rate_pct", "success_weight", "fail_weight_403", "fail_weight_timeout",
        "premium_trial_days", "ban_enforcement", "device_limit", "device_limit_enforced",
        "device_limit_note", "scraper_enabled", "scraper_interval_h", "scraper_max_titles_run",
        "scraper_proof_required", "kill_switch_scraper",
        "apk_update_url", "latest_version_code", "latest_version_name",
        "probe_enabled", "probe_frequency", "probe_batch_size", "probe_daily_cap",
        "probe_assign_policy", "probe_assign_target", "probe_min_recheck_interval", "probe_stop",
        "admin_ip_allowlist", "app_rules_enabled", "app_rules_json",
        // Cast removed 28 Dec 2026: panel may still serve these; the
        // app no longer decodes or consumes them.
        "premium_access_cast", "feature_show_cast",
        "ui_icon_btn_cast", "ui_icon_btn_cast_url",
        "ui_icon_btn_cast_color", "ui_icon_btn_cast_show",
    )
    val liveKeys: Set<String> = appKeys + serverOnlyKeys

    /** Every decoded key -> its app consumer. Contract test pins this. */
    val consumerByKey = mapOf(
        "default_region" to "PanelControlState.defaultRegion/RegionViewModel",
        "default_audio_language" to "PanelControlState.defaultAudioLanguage",
        "default_subtitle_language" to "PanelControlState.defaultSubtitleLanguage",
        "subtitle_default_on" to "PanelControlState.subtitleDefaultOn",
        "autoplay_next" to "PanelControlState.autoplayNext",
        "config_poll_s" to "RemoteConfigWatcher poll delay",
        "race_hosts" to "PanelControlState.raceHosts",
        "stall_switch_s" to "PanelControlState.stallSwitchSeconds",
        "first_frame_timeout_s" to "PanelControlState.firstFrameTimeoutSeconds",
        "seek_step_s" to "PlayerViewModel seekStepMs",
        "speed_max" to "PanelControlState.speedMax",
        "download_parts_max" to "PanelControlState.downloadPartsMax",
        "download_chunk_mb" to "PanelControlState.downloadChunkMb",
        "max_parallel_downloads" to "PanelControlState.maxParallelDownloads",
        "download_default_quality" to "PanelControlState.downloadDefaultQuality",
        "search_min_chars" to "CatalogRepository.suggest",
        "search_result_limit" to "SearchViewModel paging + CatalogRepository.searchWorksV2",
        "search_persons_enabled" to "PanelControlState.searchPersonsEnabled",
        "suggest_limit" to "CatalogRepository.suggest",
        "catalog_page_size" to "BrowseViewModel paging + CatalogRepository browse/getPosts",
        "ad_preroll_gap_min" to "PanelControlState.adPrerollGapMin",
        "ad_native_every_posters" to "PanelControlState.adNativeEveryPosters",
        "ad_daily_cap" to "PanelControlState.adDailyCap",
        "rewarded_vip_hours" to "PanelControlState.rewardedVipHours",
        "kill_switch_play" to "PanelControlState.playEnabled",
        "kill_switch_download" to "RemoteConfigWatcher downloadsEnabled",
        "premium_access_quality" to "PanelKnobs.premiumAccessAllowed/quality",
        "premium_access_download" to "PanelKnobs.premiumAccessAllowed/download",
        "premium_access_offline" to "PanelKnobs.premiumAccessAllowed/offline",
        "premium_access_no_ads" to "PanelKnobs.premiumAccessAllowed/no_ads",
        "premium_access_early" to "PanelKnobs.premiumAccessAllowed/early",
        "premium_access_uhd_hdr" to "PanelKnobs.premiumAccessAllowed/uhd_hdr",
        "premium_access_live_sports" to "PanelKnobs.premiumAccessAllowed/live_sports",
        "premium_access_ai_dub_sub" to "PanelKnobs.premiumAccessAllowed/ai_dub_sub",
        "premium_access_request_title" to "PanelKnobs.premiumAccessAllowed/request_title",
        "premium_access_priority_support" to "PanelKnobs.premiumAccessAllowed/priority_support",
        "premium_access_download_720" to "PanelKnobs.premiumAccessAllowed/download_720",
        "premium_access_download_1080" to "PanelKnobs.premiumAccessAllowed/download_1080",
        "premium_access_audio_boost" to "PanelKnobs.premiumAccessAllowed/audio_boost",
        "premium_access_video_enhance" to "PanelKnobs.premiumAccessAllowed/video_enhance",
        "premium_access_subtitle_style" to "PanelKnobs.premiumAccessAllowed/subtitle_style",
        "premium_access_prewarm_next" to "PanelKnobs.premiumAccessAllowed/prewarm_next",
        "premium_access_fast_start" to "PanelKnobs.premiumAccessAllowed/fast_start",
        "audio_boost_max_pct" to "PanelKnobs.audioBoostMaxPct",
        "video_enhance_default" to "PanelKnobs.videoEnhanceDefault",
        "subtitle_style_default" to "PanelKnobs.subtitleStyleDefault",
        "prewarm_next_enabled" to "PanelKnobs.prewarmNextEnabled",
        "download_quality_cap_free" to "PanelKnobs.downloadQualityCapFree",
        "future_tracking_enabled" to "PanelKnobs.trackingAllowed legacy beacon fallback (panel+user consent)",
        "ranking_beacon_enabled" to "PanelKnobs.beaconPanelAllowed/trackingAllowed (panel+user consent)",
        "future_login_enabled" to "PanelKnobs.loginAllowed",
        "future_login_otp_enabled" to "PanelKnobs.smsOtpMode manual fallback",
        "future_sms_retriever_enabled" to "PanelKnobs.smsOtpMode SMS_RETRIEVER first",
        "future_sms_user_consent_enabled" to "PanelKnobs.smsOtpMode SMS_USER_CONSENT second",
        "future_permissions_enabled" to "PanelKnobs.permissionPromptAllowed master",
        "future_permission_notifications_enabled" to "PanelKnobs.permissionPromptAllowed/notifications",
        "future_permission_media_enabled" to "PanelKnobs.permissionPromptAllowed/media",
        "future_permission_location_enabled" to "PanelKnobs.permissionPromptAllowed/location",
        "future_permission_contacts_enabled" to "PanelKnobs.permissionPromptAllowed/contacts",
        "future_permission_camera_mic_enabled" to "PanelKnobs.permissionPromptAllowed/camera_mic",
        "ad_place_home_slider_below" to "PanelKnobs.adPlacementAllowed/ad_place_home_slider_below",
        "ad_place_home_rails" to "PanelKnobs.adPlacementAllowed/ad_place_home_rails",
        "ad_place_continue_watching" to "PanelKnobs.adPlacementAllowed/ad_place_continue_watching",
        "ad_place_poster_grid" to "PanelKnobs.adPlacementAllowed/ad_place_poster_grid",
        "ad_place_search_results" to "PanelKnobs.adPlacementAllowed/ad_place_search_results",
        "ad_place_browse_grid" to "PanelKnobs.adPlacementAllowed/ad_place_browse_grid",
        "ad_place_detail" to "PanelKnobs.adPlacementAllowed/ad_place_detail",
        "ad_place_detail_related" to "PanelKnobs.adPlacementAllowed/ad_place_detail_related",
        "ad_place_player_preroll" to "PanelKnobs.adPlacementAllowed/ad_place_player_preroll",
        "ad_place_player_pause" to "PanelKnobs.adPlacementAllowed/ad_place_player_pause",
        "ad_place_player_midroll" to "PanelKnobs.adPlacementAllowed/ad_place_player_midroll",
        "ad_place_next_episode" to "PanelKnobs.adPlacementAllowed/ad_place_next_episode",
        "ad_place_downloads" to "PanelKnobs.adPlacementAllowed/ad_place_downloads",
        "ad_place_live_tv" to "PanelKnobs.adPlacementAllowed/ad_place_live_tv",
        "ad_place_my_list" to "PanelKnobs.adPlacementAllowed/ad_place_my_list",
        "ad_place_profile" to "PanelKnobs.adPlacementAllowed/ad_place_profile",
        "ad_place_person" to "PanelKnobs.adPlacementAllowed/ad_place_person",
        "ad_place_app_open" to "PanelKnobs.adPlacementAllowed/ad_place_app_open",
        "ad_place_rewarded_vip" to "PanelKnobs.adPlacementAllowed/ad_place_rewarded_vip",
        "ad_place_download_click" to "PanelKnobs.adPlacementAllowed/ad_place_download_click",
        "ad_place_download_started" to "PanelKnobs.adPlacementAllowed/ad_place_download_started",
        "ad_place_rewarded_download" to "PanelKnobs.adPlacementAllowed/ad_place_rewarded_download",
        "ad_home_rails_every" to "PanelKnobs.adCap/ad_home_rails_every",
        "ad_search_every_posters" to "PanelKnobs.adCap/ad_search_every_posters",
        "ad_browse_every_posters" to "PanelKnobs.adCap/ad_browse_every_posters",
        "ad_detail_related_every" to "PanelKnobs.adCap/ad_detail_related_every",
        "ad_midroll_every_minutes" to "PanelKnobs.adCap/ad_midroll_every_minutes",
        "ad_downloads_every_items" to "PanelKnobs.adCap/ad_downloads_every_items",
        "ad_live_tv_every_channels" to "PanelKnobs.adCap/ad_live_tv_every_channels",
        "ad_max_per_hour" to "PanelKnobs.adCap/ad_max_per_hour",
        "ad_max_per_session" to "PanelKnobs.adCap/ad_max_per_session",
        "ad_min_session_min" to "PanelKnobs.adCap/ad_min_session_min",
        "ad_app_open_gap_min" to "PanelKnobs.adCap/ad_app_open_gap_min",
        "ad_skip_after_seconds" to "PanelKnobs.adCap/ad_skip_after_seconds",
        "ad_show_to_premium" to "PanelKnobs.adCap/ad_show_to_premium",
        "ad_show_to_trial" to "PanelKnobs.adCap/ad_show_to_trial",
        "premium_access_live_tv" to "PanelKnobs.premiumAccessAllowed/premium_access_live_tv",
        "premium_access_pure_cinema" to "PanelKnobs.premiumAccessAllowed/premium_access_pure_cinema",
        "brand_app_name" to "PanelKnobs.designTokens/brand_app_name",
        "brand_header_title" to "PanelKnobs.designTokens/brand_header_title",
        "brand_tagline" to "PanelKnobs.designTokens/brand_tagline",
        "brand_about_text" to "PanelKnobs.designTokens/brand_about_text",
        "brand_support_text" to "PanelKnobs.designTokens/brand_support_text",
        "brand_support_url" to "PanelKnobs.designTokens/brand_support_url",
        "brand_privacy_text" to "PanelKnobs.designTokens/brand_privacy_text",
        "brand_terms_text" to "PanelKnobs.designTokens/brand_terms_text",
        "text_empty" to "PanelKnobs.designTokens/text_empty",
        "text_welcome" to "PanelKnobs.designTokens/text_welcome",
        "text_update" to "PanelKnobs.designTokens/text_update",
        "text_maintenance" to "PanelKnobs.designTokens/text_maintenance",
        "text_play_label" to "PanelKnobs.designTokens/text_play_label",
        "text_download_label" to "PanelKnobs.designTokens/text_download_label",
        "config_schema_version" to "PanelKnobs.designTokens/config_schema_version",
        "config_version" to "PanelKnobs.designTokens/config_version",
        "config_rollout_pct" to "PanelKnobs.designTokens/config_rollout_pct",
        "config_test_device" to "PanelKnobs.designTokens/config_test_device",
        "config_kill_switch" to "PanelKnobs.designTokens/config_kill_switch",
        "codec_pack_enabled" to "PanelKnobs.designTokens/codec_pack_enabled",
        "codec_pack_version" to "PanelKnobs.designTokens/codec_pack_version",
        "codec_pack_url" to "PanelKnobs.designTokens/codec_pack_url",
        "codec_pack_sha256" to "PanelKnobs.designTokens/codec_pack_sha256",
        "codec_pack_size_mb" to "PanelKnobs.designTokens/codec_pack_size_mb",
        "codec_pack_signature" to "PanelKnobs.designTokens/codec_pack_signature",
        "design_brand_color" to "PanelKnobs.designTokens/design_brand_color",
        "design_accent_color" to "PanelKnobs.designTokens/design_accent_color",
        "design_background_color" to "PanelKnobs.designTokens/design_background_color",
        "design_surface_color" to "PanelKnobs.designTokens/design_surface_color",
        "design_text_color" to "PanelKnobs.designTokens/design_text_color",
        "design_muted_color" to "PanelKnobs.designTokens/design_muted_color",
        "design_on_brand_color" to "PanelKnobs.designTokens/design_on_brand_color",
        "design_button_height_dp" to "PanelKnobs.designTokens/design_button_height_dp",
        "design_button_min_width_dp" to "PanelKnobs.designTokens/design_button_min_width_dp",
        "design_button_padding_h_dp" to "PanelKnobs.designTokens/design_button_padding_h_dp",
        "design_button_text_sp" to "PanelKnobs.designTokens/design_button_text_sp",
        "design_button_radius_dp" to "PanelKnobs.designTokens/design_button_radius_dp",
        "design_card_radius_dp" to "PanelKnobs.designTokens/design_card_radius_dp",
        "design_poster_radius_dp" to "PanelKnobs.designTokens/design_poster_radius_dp",
        "design_poster_aspect_x100" to "PanelKnobs.designTokens/design_poster_aspect_x100",
        "design_spacing_scale_pct" to "PanelKnobs.designTokens/design_spacing_scale_pct",
        "design_font_scale_pct" to "PanelKnobs.designTokens/design_font_scale_pct",
        "design_hero_height_dp" to "PanelKnobs.designTokens/design_hero_height_dp",
        "design_rail_title_sp" to "PanelKnobs.designTokens/design_rail_title_sp",
        "design_bottom_bar_height_dp" to "PanelKnobs.designTokens/design_bottom_bar_height_dp",
        "design_icon_size_dp" to "PanelKnobs.designTokens/design_icon_size_dp",
        "design_chip_radius_dp" to "PanelKnobs.designTokens/design_chip_radius_dp",
        "ui_bottom_bar_show" to "PanelKnobs.designTokens/ui_bottom_bar_show",
        "ui_tab_home_show" to "PanelKnobs.designTokens/ui_tab_home_show",
        "ui_tab_search_show" to "PanelKnobs.designTokens/ui_tab_search_show",
        "ui_tab_live_tv_show" to "PanelKnobs.designTokens/ui_tab_live_tv_show",
        "ui_tab_downloads_show" to "PanelKnobs.designTokens/ui_tab_downloads_show",
        "ui_tab_profile_show" to "PanelKnobs.designTokens/ui_tab_profile_show",
        "ui_tab_labels_show" to "PanelKnobs.designTokens/ui_tab_labels_show",
        "ui_tab_icons_show" to "PanelKnobs.designTokens/ui_tab_icons_show",
        "ui_tab_home_label" to "PanelKnobs.designTokens/ui_tab_home_label",
        "ui_tab_search_label" to "PanelKnobs.designTokens/ui_tab_search_label",
        "ui_tab_live_tv_label" to "PanelKnobs.designTokens/ui_tab_live_tv_label",
        "ui_tab_downloads_label" to "PanelKnobs.designTokens/ui_tab_downloads_label",
        "ui_tab_profile_label" to "PanelKnobs.designTokens/ui_tab_profile_label",
        "ui_tab_order" to "PanelKnobs.designTokens/ui_tab_order",
        "feature_show_play" to "PanelKnobs.designTokens/feature_show_play",
        "feature_show_download" to "PanelKnobs.designTokens/feature_show_download",
        "feature_show_trailer" to "PanelKnobs.designTokens/feature_show_trailer",
        "feature_show_my_list" to "PanelKnobs.designTokens/feature_show_my_list",
        "feature_show_search" to "PanelKnobs.designTokens/feature_show_search",
        "feature_show_live_tv" to "PanelKnobs.designTokens/feature_show_live_tv",
        "feature_show_profile" to "PanelKnobs.designTokens/feature_show_profile",
        "feature_show_continue_watching" to "PanelKnobs.designTokens/feature_show_continue_watching",
        "feature_show_more_like_this" to "PanelKnobs.designTokens/feature_show_more_like_this",
        "feature_show_quality" to "PanelKnobs.designTokens/feature_show_quality",
        "feature_show_audio" to "PanelKnobs.designTokens/feature_show_audio",
        "feature_show_subtitles" to "PanelKnobs.designTokens/feature_show_subtitles",
        "feature_show_next_episode" to "PanelKnobs.designTokens/feature_show_next_episode",
        "feature_show_shiny_buttons" to "PanelKnobs.designTokens/feature_show_shiny_buttons",
        "feature_show_live_inline" to "PanelKnobs.designTokens/feature_show_live_inline",
        "feature_show_onboarding_cards" to "PanelKnobs.designTokens/feature_show_onboarding_cards",
        "feature_show_swipe_tabs" to "PanelKnobs.designTokens/feature_show_swipe_tabs",
        "feature_show_detail_inline" to "DetailScreen DetailHeroSection poster-vs-inline",
        "feature_show_language_cards" to "SearchScreen rememberSearchGroups collapseLanguagePosters",
        "feature_show_language_badge" to "PosterCard language pill",
        "feature_show_home_live_header" to "HomeScreen HomeHeader Live pill",
        "feature_show_detail_like_share" to "PanelKnobs.designTokens/feature_show_detail_like_share (Detail Like/Share deleted, owed)",
        "feature_show_score" to "FutureSections.visibleSections/feature_show_score",
        "feature_show_short_drama" to "FutureSections.visibleSections/feature_show_short_drama",
        "ui_icon_tab_home" to "PanelKnobs.designTokens/ui_icon_tab_home",
        "ui_icon_tab_home_url" to "PanelKnobs.designTokens/ui_icon_tab_home_url",
        "ui_icon_tab_home_color" to "PanelKnobs.designTokens/ui_icon_tab_home_color",
        "ui_icon_tab_home_show" to "PanelKnobs.designTokens/ui_icon_tab_home_show",
        "ui_icon_tab_search" to "PanelKnobs.designTokens/ui_icon_tab_search",
        "ui_icon_tab_search_url" to "PanelKnobs.designTokens/ui_icon_tab_search_url",
        "ui_icon_tab_search_color" to "PanelKnobs.designTokens/ui_icon_tab_search_color",
        "ui_icon_tab_search_show" to "PanelKnobs.designTokens/ui_icon_tab_search_show",
        "ui_icon_tab_live_tv" to "PanelKnobs.designTokens/ui_icon_tab_live_tv",
        "ui_icon_tab_live_tv_url" to "PanelKnobs.designTokens/ui_icon_tab_live_tv_url",
        "ui_icon_tab_live_tv_color" to "PanelKnobs.designTokens/ui_icon_tab_live_tv_color",
        "ui_icon_tab_live_tv_show" to "PanelKnobs.designTokens/ui_icon_tab_live_tv_show",
        "ui_icon_tab_downloads" to "PanelKnobs.designTokens/ui_icon_tab_downloads",
        "ui_icon_tab_downloads_url" to "PanelKnobs.designTokens/ui_icon_tab_downloads_url",
        "ui_icon_tab_downloads_color" to "PanelKnobs.designTokens/ui_icon_tab_downloads_color",
        "ui_icon_tab_downloads_show" to "PanelKnobs.designTokens/ui_icon_tab_downloads_show",
        "ui_icon_tab_profile" to "PanelKnobs.designTokens/ui_icon_tab_profile",
        "ui_icon_tab_profile_url" to "PanelKnobs.designTokens/ui_icon_tab_profile_url",
        "ui_icon_tab_profile_color" to "PanelKnobs.designTokens/ui_icon_tab_profile_color",
        "ui_icon_tab_profile_show" to "PanelKnobs.designTokens/ui_icon_tab_profile_show",
        "ui_icon_btn_play" to "PanelKnobs.designTokens/ui_icon_btn_play",
        "ui_icon_btn_play_url" to "PanelKnobs.designTokens/ui_icon_btn_play_url",
        "ui_icon_btn_play_color" to "PanelKnobs.designTokens/ui_icon_btn_play_color",
        "ui_icon_btn_play_show" to "PanelKnobs.designTokens/ui_icon_btn_play_show",
        "ui_icon_btn_download" to "PanelKnobs.designTokens/ui_icon_btn_download",
        "ui_icon_btn_download_url" to "PanelKnobs.designTokens/ui_icon_btn_download_url",
        "ui_icon_btn_download_color" to "PanelKnobs.designTokens/ui_icon_btn_download_color",
        "ui_icon_btn_download_show" to "PanelKnobs.designTokens/ui_icon_btn_download_show",
        "ui_icon_btn_trailer" to "PanelKnobs.designTokens/ui_icon_btn_trailer",
        "ui_icon_btn_trailer_url" to "PanelKnobs.designTokens/ui_icon_btn_trailer_url",
        "ui_icon_btn_trailer_color" to "PanelKnobs.designTokens/ui_icon_btn_trailer_color",
        "ui_icon_btn_trailer_show" to "PanelKnobs.designTokens/ui_icon_btn_trailer_show",
        "ui_icon_btn_my_list" to "PanelKnobs.designTokens/ui_icon_btn_my_list",
        "ui_icon_btn_my_list_url" to "PanelKnobs.designTokens/ui_icon_btn_my_list_url",
        "ui_icon_btn_my_list_color" to "PanelKnobs.designTokens/ui_icon_btn_my_list_color",
        "ui_icon_btn_my_list_show" to "PanelKnobs.designTokens/ui_icon_btn_my_list_show",
        "helper_mode_enabled" to "PanelKnobs.designTokens/helper_mode_enabled",
        "helper_default_on" to "PanelKnobs.designTokens/helper_default_on",
        "helper_wifi_only_default" to "PanelKnobs.designTokens/helper_wifi_only_default",
        "helper_charging_only_default" to "PanelKnobs.designTokens/helper_charging_only_default",
        "helper_daily_cap" to "PanelKnobs.designTokens/helper_daily_cap",
        "helper_data_mb_day" to "PanelKnobs.designTokens/helper_data_mb_day",
        "helper_battery_min_pct" to "PanelKnobs.designTokens/helper_battery_min_pct",
        "helper_task_link_proving" to "PanelKnobs.designTokens/helper_task_link_proving",
        "helper_task_cache_refresh" to "PanelKnobs.designTokens/helper_task_cache_refresh",
        "helper_task_metadata_refresh" to "PanelKnobs.designTokens/helper_task_metadata_refresh",
        "helper_task_host_feedback" to "PanelKnobs.designTokens/helper_task_host_feedback",
        "helper_reward_enabled" to "PanelKnobs.designTokens/helper_reward_enabled",
        "helper_reward_premium_hours_day" to "PanelKnobs.designTokens/helper_reward_premium_hours_day",
        "helper_reward_required_tasks_day" to "PanelKnobs.designTokens/helper_reward_required_tasks_day",
        "helper_reward_required_minutes_day" to "PanelKnobs.designTokens/helper_reward_required_minutes_day",
        "premium_for_all_enabled" to "PanelKnobs.designTokens/premium_for_all_enabled",
        "script_engine_enabled" to "PanelKnobs.designTokens/script_engine_enabled",
        "script_test_mode" to "PanelKnobs.designTokens/script_test_mode",
        "script_version" to "PanelKnobs.designTokens/script_version",
        "script_kill_switch" to "PanelKnobs.designTokens/script_kill_switch",
    )

    fun maintenanceMessage(cfg: VipRemoteConfig): String? =
        if (cfg.maintenanceMode) cfg.forceUpdate.maintenanceMessage.takeIf { it.isNotBlank() } ?: "Maintenance in progress. Please try again later." else null

    fun forceUpdateMessage(cfg: VipRemoteConfig, versionCode: Int): String? =
        if (cfg.forceUpdate.forceUpdate && cfg.forceUpdate.latestVersionCode > 0 && versionCode < cfg.forceUpdate.latestVersionCode)
            cfg.forceUpdate.forceUpdateMessage.takeIf { it.isNotBlank() } ?: "Please update the app to continue." else null

    fun defaultRegion(c: PanelControl, userPick: String? = null) = userPick?.takeIf { it.isNotBlank() } ?: c.defaultRegion?.takeIf { it.isNotBlank() } ?: "desi_dubs"
    fun defaultAudioLanguage(c: PanelControl, userPick: String? = null) = userPick?.takeIf { it.isNotBlank() } ?: c.defaultAudioLanguage?.takeIf { it.isNotBlank() } ?: "hi"
    fun defaultSubtitleLanguage(c: PanelControl, userPick: String? = null) = userPick?.takeIf { it.isNotBlank() } ?: c.defaultSubtitleLanguage?.takeIf { it.isNotBlank() } ?: "en"
    fun subtitleDefaultOn(c: PanelControl, userPick: Boolean? = null) = userPick ?: ((c.subtitleDefaultOn ?: 1) != 0)
    fun autoplayNext(c: PanelControl, userPick: Boolean? = null) = userPick ?: ((c.autoplayNext ?: 1) != 0)
    fun configPollSeconds(c: PanelControl) = (c.configPollSeconds ?: 300).coerceIn(60, 3600)

    fun raceHosts(c: PanelControl) = (c.raceHosts ?: 3).coerceIn(1, 6)
    fun stallSwitchSeconds(c: PanelControl) = (c.stallSwitchSeconds ?: 10).coerceIn(3, 60)
    fun firstFrameTimeoutSeconds(c: PanelControl) = (c.firstFrameTimeoutSeconds ?: 8).coerceIn(3, 30)
    fun seekStepSeconds(c: PanelControl, userPick: Int? = null) = userPick ?: (c.seekStepSeconds ?: 10).coerceIn(5, 60)
    /** Live speed_max is x100 (400 = 4.0x); a user pick is capped, never raised. */
    fun speedMax(c: PanelControl, userPick: Float? = null): Float {
        val cap = ((c.speedMax ?: 400) / 100f).coerceIn(1f, 4f)
        return (userPick ?: cap).coerceIn(0.25f, cap)
    }

    fun downloadPartsMax(c: PanelControl, userPick: Int? = null) = minOf(userPick ?: Int.MAX_VALUE, (c.downloadPartsMax ?: 8).coerceIn(1, 16)).coerceAtLeast(1)
    fun downloadChunkMb(c: PanelControl) = (c.downloadChunkMb ?: 4).coerceIn(1, 16)
    fun maxParallelDownloads(c: PanelControl, userPick: Int? = null) = minOf(userPick ?: Int.MAX_VALUE, (c.maxParallelDownloads ?: 2).coerceIn(1, 4)).coerceAtLeast(1)
    fun downloadDefaultQuality(c: PanelControl, userPick: String? = null): String {
        // Lane9: panel truth — a 2160p panel pick (a real Resolution
        // band) silently became 480p, and "720P"/" 720p " did too.
        // Normalise case/space and accept every band the catalog has.
        val pick = (userPick?.takeIf { it.isNotBlank() }
            ?: c.downloadDefaultQuality?.takeIf { it.isNotBlank() }
            ?: "480p").trim().lowercase()
        return if (pick in setOf("480p", "720p", "1080p", "2160p")) pick else "480p"
    }

    /** Live wire sends the free cap as an int (720) at top level and
     *  in control{}, but as "720p" in free_quality_cap/premium{}.
     *  Gson reads the int into the String field as "720"; rejecting
     *  the bare form silently reset an admin 480/1080 cap to 720p.
     *  One normaliser for every spelling; unknown stays 720p. */
    fun normalizeFreeQualityCap(raw: String?): String =
        when (raw?.trim()?.lowercase()) {
            "480", "480p", "sd" -> "480p"
            "1080", "1080p", "fhd", "fullhd" -> "1080p"
            else -> "720p"
        }

    fun searchMinChars(c: PanelControl) = (c.searchMinChars ?: 1).coerceIn(1, 5)
    fun searchResultLimit(c: PanelControl, userPick: Int? = null) = userPick ?: (c.searchResultLimit ?: 20).coerceIn(5, 100)
    fun searchPersonsEnabled(c: PanelControl) = (c.searchPersonsEnabled ?: 1) != 0
    fun suggestLimit(c: PanelControl) = (c.suggestLimit ?: 5).coerceIn(1, 20)
    fun catalogPageSize(c: PanelControl, userPick: Int? = null) = userPick ?: (c.catalogPageSize ?: 20).coerceIn(5, 100)

    fun adPrerollGapMin(c: PanelControl) = (c.adPrerollGapMin ?: 25).coerceIn(0, 1440)
    fun adNativeEveryPosters(c: PanelControl) = (c.adNativeEveryPosters ?: 12).coerceIn(0, 100)
    fun adDailyCap(c: PanelControl) = (c.adDailyCap ?: 0).coerceIn(0, 100)
    fun rewardedVipHours(c: PanelControl) = (c.rewardedVipHours ?: 4).coerceIn(0, 24)

    /** Ad place switch: exact panel 1 only; master Ads must also be on. */
    fun adPlacementOn(value: Int?) = value == 1
    fun adPlacementAllowed(masterAdsOn: Boolean, placeValue: Int?,
                           isPremium: Boolean, isTrial: Boolean,
                           showToPremium: Int?, showToTrial: Int?): Boolean {
        if (!masterAdsOn || !adPlacementOn(placeValue)) return false
        if (isPremium && showToPremium != 1) return false
        if (isTrial && !isPremium && showToTrial != 1) return false
        return true
    }
    fun adCap(value: Int?, default: Int, max: Int) = (value ?: default).coerceIn(0, max)


    /** Premium access mode: 0 free, 1 premium, 2 trial+premium, 3 off/hidden. Default free. */
    fun premiumAccessMode(mode: Int?) = (mode ?: 0).coerceIn(0, 3)
    fun premiumAccessAllowed(mode: Int?, isPremium: Boolean, isTrial: Boolean = false): Boolean =
        when (premiumAccessMode(mode)) { 0 -> true; 1 -> isPremium; 2 -> isPremium || isTrial; else -> false }
    fun audioBoostMaxPct(c: PanelControl) = (c.audioBoostMaxPct ?: 200).coerceIn(100, 200)
    fun videoEnhanceDefault(c: PanelControl) = (c.videoEnhanceDefault ?: 0).coerceIn(0, 3)
    fun subtitleStyleDefault(c: PanelControl) = (c.subtitleStyleDefault ?: 0).coerceIn(0, 9)
    fun prewarmNextEnabled(c: PanelControl) = (c.prewarmNextEnabled ?: 1) != 0
    /** Absent = ON (safe rescue); panel 0 kills decoder-rebuild step only. */
    fun frameFreezeDecoderFallbackEnabled(c: PanelControl) =
        (c.frameFreezeDecoderFallbackEnabled ?: 1) != 0
    fun downloadQualityCapFree(c: PanelControl) = (c.downloadQualityCapFree ?: 1080).coerceIn(480, 2160)
    /** Future toggles fail closed: only exact panel 1 enables; null/0/other = off. */
    fun futureToggle(value: Int?) = value == 1
    /**
     * Ranking-beacon panel leg: exact 1 on ranking_beacon_enabled
     * (backend default 1) OR legacy future_tracking_enabled. The
     * ranking{} beacon_enabled mirror only fills in when control{}
     * omits the key, so an explicit panel 0 still kills beacons.
     * Viewer consent is still required on top (see trackingAllowed
     * and PlaybackBeacons.gateOpen); consent default unchanged.
     */
    fun beaconPanelAllowed(c: PanelControl, rankingBeacon: Int? = null) =
        (c.rankingBeaconEnabled ?: rankingBeacon) == 1 ||
            futureToggle(c.futureTrackingEnabled)
    fun trackingAllowed(c: PanelControl, userConsented: Boolean, rankingBeacon: Int? = null) =
        beaconPanelAllowed(c, rankingBeacon) && userConsented
    fun loginAllowed(c: PanelControl) = futureToggle(c.futureLoginEnabled)
    enum class SmsOtpMode { OFF, MANUAL, SMS_RETRIEVER, SMS_USER_CONSENT }
    /** Retriever first, User Consent second, manual OTP fallback; all panel-off by default. */
    fun smsOtpMode(c: PanelControl): SmsOtpMode = when {
        !loginAllowed(c) || !futureToggle(c.futureLoginOtpEnabled) -> SmsOtpMode.OFF
        futureToggle(c.futureSmsRetrieverEnabled) -> SmsOtpMode.SMS_RETRIEVER
        futureToggle(c.futureSmsUserConsentEnabled) -> SmsOtpMode.SMS_USER_CONSENT
        else -> SmsOtpMode.MANUAL
    }
    /** Broad SMS/call permissions are never a panel option. */
    fun broadSmsPermissionAllowed() = false
    fun broadCallPermissionAllowed() = false
    fun permissionPromptAllowed(c: PanelControl, specific: Int?) =
        futureToggle(c.futurePermissionsEnabled) && futureToggle(specific)
    fun playEnabled(c: PanelControl) = (c.killSwitchPlay ?: 0) == 0
    fun downloadsEnabled(c: PanelControl) = (c.killSwitchDownload ?: 0) == 0

    // ── App Design puppet + safe rules (23 Dec 2026) ─────────────────
    private val hexRe = Regex("^#[0-9A-Fa-f]{6}$")
    private fun hex(v: String?, d: String) =
        v?.trim()?.uppercase()?.takeIf { hexRe.matches(it) } ?: d
    private fun show(v: Int?) = v != 0

    /**
     * Resolve panel design/ui/feature/icon/helper controls into tokens.
     * Every value is clamped/validated; bad = shipped default. Safe
     * rules then apply whitelist actions only — unknown action, target
     * or value is ignored, never executed. No code path exists here.
     */
    /** Panel pack version "2", "1.2", "1.2.3" -> comparable int code. */
    fun codecVersionCode(raw: String?): Int {
        val parts = raw?.trim()?.split(Regex("[^0-9]+"))
            ?.filter { it.isNotEmpty() }?.take(3)
            ?.map { it.toIntOrNull()?.coerceIn(0, 999) ?: 0 }
            .orEmpty()
        if (parts.isEmpty()) return 0
        return parts.getOrElse(0) { 0 } * 1_000_000 +
            parts.getOrElse(1) { 0 } * 1_000 +
            parts.getOrElse(2) { 0 }
    }


    /**
     * Lane5b brand clean for panel-served text: the panel may still
     * publish yesterday's words (the old name casing, the old tagline,
     * catalog/server/host/proven machinery). A viewer only ever meets
     * one name and plain words, so every painted panel string passes
     * here at decode. Legal privacy/terms bodies and URLs/emails are
     * NOT rewritten — only display copy is cleaned.
     */
    fun brandCleanPanelText(raw: String?, max: Int): String {
        var s = raw?.trim().orEmpty()
        if (s.isEmpty()) return ""
        val phrases = listOf(
            "Deep water. One current." to "Movies, shows and live TV, in one place.",
            "RaddStream" to Brand.name,
            "catalog address" to "address",
            "Catalog address" to "Address",
            "download engine" to "downloads",
            "Download engine" to "Downloads",
        )
        for ((from, to) in phrases) s = s.replace(from, to)
        // Any casing of the two-word name becomes the one brand name.
        s = s.replace(
            Regex(
                "(?i)\\b" + Regex.escape(Brand.name.substringBefore(" ")) + "\\s+" +
                    Regex.escape(Brand.name.substringAfter(" ")) + "\\b",
            ),
            Brand.name,
        )
        val words = listOf(
            "Netflix" to Brand.name,
            "catalogs" to "titles", "Catalogs" to "Titles",
            "catalog" to "library", "Catalog" to "Library",
            "servers" to "connections", "Servers" to "Connections",
            "server" to "connection", "Server" to "Connection",
            "hosts" to "versions", "Hosts" to "Versions",
            "host" to "version", "Host" to "Version",
            "recipes" to "versions", "Recipes" to "Versions",
            "recipe" to "version", "Recipe" to "Version",
            "engines" to "apps", "Engines" to "Apps",
            "engine" to "app", "Engine" to "App",
            "endpoints" to "addresses", "endpoint" to "address",
            "scrapers" to "checks", "scraper" to "check",
            "GitHub" to Brand.name,
            "RADD" to "Radd",
        )
        for ((from, to) in words) {
            s = s.replace(Regex("\\b" + Regex.escape(from) + "\\b"), to)
        }
        // Proven/verified are machinery adjectives: drop the word,
        // keep the quality/title it decorated.
        s = s.replace(Regex("(?i)\\s*\\b(proven|verified)\\b"), "")
        // Build numbers stay behind the version tap, never in copy.
        s = s.replace(Regex("(?i)\\s*\\(?build\\s+\\d+\\)?"), "")
        s = s.replace(Regex("[ \\t]{2,}"), " ").trim()
        s = s.replace(Regex("\\s+([.,!?])"), "$1")
        return s.take(max).trim()
    }

    fun designTokens(
        c: PanelControl,
        rules: List<com.raddstream.app.network.models.VipSafeRule> = emptyList(),
        hour: Int = -1, weekday: Int = -1, date: String = "",
        language: String = "", userType: String = "any",
        country: String = "", versionCode: Int = 0,
        codec: com.raddstream.app.network.models.VipCodecConfig? = null,
        branding: com.raddstream.app.network.models.VipBrandingConfig? = null,
        safety: com.raddstream.app.network.models.VipConfigSafety? = null,
        installKey: String = "",
        detail: com.raddstream.app.network.models.VipDetailConfig? = null,
        ads: com.raddstream.app.network.models.VipRemoteAds? = null,
        premiumForAll: Boolean = false,
        premiumEnabled: Boolean = false,
        premiumLocks: com.raddstream.app.network.models.VipPremiumLocks? = null,
        premiumTrialDays: Int? = null,
        premiumFreeEpisodes: Int? = null,
        premiumFreeQualityCap: String? = null,
        premiumFreeDownloadLimit: Int? = null,
        premiumFreeMyListLimit: Int? = null,
        premiumFreeLiveTvLimit: Int? = null,
        premiumPriceText: String? = null,
        premiumTrialEnabled: Boolean? = null,
    ): com.raddstream.app.data.AppDesignTokens {
        val d = com.raddstream.app.data.AppDesignTokens()
        val tabIds = listOf("home", "live_tv", "downloads", "my_list", "profile")
        val order = c.uiTabOrder?.split(",")?.map { it.trim() }
            ?.filter { it in tabIds }?.distinct()
            ?.takeIf { it.isNotEmpty() && "home" in it } ?: d.tabOrder
        fun icon(target: String, choice: String?, url: String?,
                 color: String?, showV: Int?) =
            com.raddstream.app.data.IconSpec(
                icon = choice?.takeIf {
                    it in setOf("home","search","live_tv","download","user",
                        "film","star","heart","bell","settings","grid",
                        "globe","history","award","tv","play")
                } ?: "",
                url = url?.trim()?.takeIf {
                    it.startsWith("https://") && it.length <= 500 &&
                        it.substringBefore("?").lowercase()
                            .let { u -> u.endsWith(".svg") ||
                                u.endsWith(".png") || u.endsWith(".webp") }
                } ?: "",
                color = color?.trim()?.uppercase()
                    ?.takeIf { hexRe.matches(it) } ?: "",
                show = show(showV),
            )
        // Ads adapter gates on the PAINT path: houseEligible alone
        // ignored test_mode (default ON) and rollout_pct (default
        // 0), so turning ads+house on would show the house card to
        // everyone while AdsAdapterPolicy.eligible (no caller)
        // said test devices / rollout bucket only. One truth now:
        // policy decides, houseEligible only names the bound SDK.
        val adsBound = ads != null && ads.houseEligible &&
            com.raddstream.app.player.AdsAdapterPolicy.eligible(
                ads,
                rolloutBucket = com.raddstream.app.player
                    .AdsAdapterPolicy.rolloutBucket(installKey),
                isTestDevice = (safety?.testDevicesFirst ?: true) &&
                    com.raddstream.app.data.ConfigSafety.isTestDevice(
                        installKey, safety?.testDeviceHashes ?: emptyList()),
                country = country,
            )
        var t = d.copy(
            brandColor = hex(c.designBrandColor, d.brandColor),
            accentColor = hex(c.designAccentColor, d.accentColor),
            backgroundColor = hex(c.designBackgroundColor, d.backgroundColor),
            surfaceColor = hex(c.designSurfaceColor, d.surfaceColor),
            textColor = hex(c.designTextColor, d.textColor),
            mutedColor = hex(c.designMutedColor, d.mutedColor),
            onBrandColor = hex(c.designOnBrandColor, d.onBrandColor),
            buttonHeightDp = (c.designButtonHeightDp ?: 52).coerceIn(40, 76),
            buttonMinWidthDp = (c.designButtonMinWidthDp ?: 120).coerceIn(64, 320),
            buttonPaddingHDp = (c.designButtonPaddingHDp ?: 20).coerceIn(8, 48),
            buttonTextSp = (c.designButtonTextSp ?: 16).coerceIn(12, 24),
            buttonRadiusDp = (c.designButtonRadiusDp ?: 14).coerceIn(0, 40),
            cardRadiusDp = (c.designCardRadiusDp ?: 16).coerceIn(0, 40),
            posterRadiusDp = (c.designPosterRadiusDp ?: 16).coerceIn(0, 40),
            posterAspectX100 = (c.designPosterAspectX100 ?: 67).coerceIn(50, 100),
            spacingScalePct = (c.designSpacingScalePct ?: 100).coerceIn(80, 130),
            fontScalePct = (c.designFontScalePct ?: 100).coerceIn(85, 130),
            heroHeightDp = (c.designHeroHeightDp ?: 420).coerceIn(240, 640),
            railTitleSp = (c.designRailTitleSp ?: 18).coerceIn(13, 28),
            bottomBarHeightDp = (c.designBottomBarHeightDp ?: 64).coerceIn(52, 88),
            iconSizeDp = (c.designIconSizeDp ?: 24).coerceIn(18, 36),
            chipRadiusDp = (c.designChipRadiusDp ?: 20).coerceIn(0, 40),
            bottomBarShow = show(c.uiBottomBarShow),
            tabLabelsShow = show(c.uiTabLabelsShow),
            tabIconsShow = show(c.uiTabIconsShow),
            tabOrder = order,
            tabShow = mapOf(
                "home" to show(c.uiTabHomeShow),
                "search" to show(c.uiTabSearchShow),
                "live_tv" to show(c.uiTabLiveTvShow),
                "downloads" to show(c.uiTabDownloadsShow),
                "my_list" to show(c.uiTabMyListShow),
                "profile" to show(c.uiTabProfileShow),
            ),
            tabLabels = mapOf(
                "home" to (branding?.tabs?.get("home")
                    ?: c.uiTabHomeLabel ?: "Home"),
                "search" to (branding?.tabs?.get("search")
                    ?: c.uiTabSearchLabel ?: "Search"),
                "live_tv" to (branding?.tabs?.get("live_tv")
                    ?: c.uiTabLiveTvLabel ?: "Live TV"),
                "downloads" to (branding?.tabs?.get("downloads")
                    ?: c.uiTabDownloadsLabel ?: "Downloads"),
                "my_list" to (branding?.tabs?.get("my_list")
                    ?: c.uiTabMyListLabel ?: "My List"),
                "profile" to (branding?.tabs?.get("profile")
                    ?: c.uiTabProfileLabel ?: "Profile"),
            ).mapValues { (_, v) -> v.trim().take(24) },
            icons = mapOf(
                "tab_home" to icon("tab_home", c.uiIconTabHome, c.uiIconTabHomeUrl, c.uiIconTabHomeColor, c.uiIconTabHomeShow),
                "tab_search" to icon("tab_search", c.uiIconTabSearch, c.uiIconTabSearchUrl, c.uiIconTabSearchColor, c.uiIconTabSearchShow),
                "tab_live_tv" to icon("tab_live_tv", c.uiIconTabLiveTv, c.uiIconTabLiveTvUrl, c.uiIconTabLiveTvColor, c.uiIconTabLiveTvShow),
                "tab_downloads" to icon("tab_downloads", c.uiIconTabDownloads, c.uiIconTabDownloadsUrl, c.uiIconTabDownloadsColor, c.uiIconTabDownloadsShow),
                "tab_profile" to icon("tab_profile", c.uiIconTabProfile, c.uiIconTabProfileUrl, c.uiIconTabProfileColor, c.uiIconTabProfileShow),
                "btn_play" to icon("btn_play", c.uiIconBtnPlay, c.uiIconBtnPlayUrl, c.uiIconBtnPlayColor, c.uiIconBtnPlayShow),
                "btn_download" to icon("btn_download", c.uiIconBtnDownload, c.uiIconBtnDownloadUrl, c.uiIconBtnDownloadColor, c.uiIconBtnDownloadShow),
                "btn_trailer" to icon("btn_trailer", c.uiIconBtnTrailer, c.uiIconBtnTrailerUrl, c.uiIconBtnTrailerColor, c.uiIconBtnTrailerShow),
                "btn_my_list" to icon("btn_my_list", c.uiIconBtnMyList, c.uiIconBtnMyListUrl, c.uiIconBtnMyListColor, c.uiIconBtnMyListShow),
            ),
            features = mapOf(
                "play" to show(c.featureShowPlay),
                "download" to show(c.featureShowDownload),
                "trailer" to show(c.featureShowTrailer),
                "my_list" to show(c.featureShowMyList),
                "search" to show(c.featureShowSearch),
                "live_tv" to show(c.featureShowLiveTv),
                "profile" to show(c.featureShowProfile),
                "continue_watching" to show(c.featureShowContinueWatching),
                "more_like_this" to show(c.featureShowMoreLikeThis),
                "quality" to show(c.featureShowQuality),
                "audio" to show(c.featureShowAudio),
                "subtitles" to show(c.featureShowSubtitles),
                "next_episode" to show(c.featureShowNextEpisode),
                // New-look mirror (24 Dec 2026): panel ON default,
                // missing = show, explicit OFF = plain behaviour.
                "shiny_buttons" to show(c.featureShowShinyButtons),
                "live_inline" to show(c.featureShowLiveInline),
                "onboarding_cards" to show(c.featureShowOnboardingCards),
                "swipe_tabs" to show(c.featureShowSwipeTabs),
                // Exact-look mirror (24 Dec 2026): inline/cards/badge
                // missing = show; home Live header + Like/Share are
                // owner-removed, so only explicit panel 1 arms them.
                "detail_inline" to show(c.featureShowDetailInline),
                "language_cards" to show(c.featureShowLanguageCards),
                "language_badge" to show(c.featureShowLanguageBadge),
                "home_live_header" to (c.featureShowHomeLiveHeader == 1),
                "detail_like_share" to (c.featureShowDetailLikeShare == 1),
                // Future sections fail closed: only explicit panel 1 arms them.
                "score" to (c.featureShowScore == 1),
                "short_drama" to (c.featureShowShortDrama == 1),
            ),
            helperEnabled = c.helperModeEnabled == 1,
            helperWifiOnlyDefault = c.helperWifiOnlyDefault == 1,
            helperChargingOnlyDefault = c.helperChargingOnlyDefault == 1,
            helperDailyCap = (c.helperDailyCap ?: 50).coerceIn(0, 500),
            helperDataMbDay = (c.helperDataMbDay ?: 5).coerceIn(0, 100),
            helperBatteryMinPct = (c.helperBatteryMinPct ?: 30).coerceIn(0, 90),
            helperRewardEnabled = c.helperRewardEnabled == 1,
            helperRewardHoursPerDay = (c.helperRewardPremiumHoursDay ?: 4).coerceIn(0, 24),
            helperRewardRequiredTasks = (c.helperRewardRequiredTasksDay ?: 10).coerceIn(1, 500),
            helperRewardRequiredMinutes = (c.helperRewardRequiredMinutesDay ?: 0).coerceIn(0, 1440),
            // Exact panel 1 (or structured premium_for_all) only;
            // absent = OFF, premium modes then decide (default free).
            premiumForAll = premiumForAll || c.premiumForAllEnabled == 1,
            // Master premium OFF default: locks hidden/free, rules stored.
            premiumEnabled = premiumEnabled,
            premiumLockedTitles = premiumLocks?.lockedTitleIds?.joinToString(",") ?: "",
            premiumFreeTitles = premiumLocks?.freeTitleIds?.joinToString(",") ?: "",
            premiumLockedSeasons = premiumLocks?.lockedSeasons?.joinToString(",") ?: "",
            premiumFreeSeasons = premiumLocks?.freeSeasons?.joinToString(",") ?: "",
            premiumLockedEpisodes = premiumLocks?.lockedEpisodes?.joinToString(",") ?: "",
            premiumFreeEpisodes = premiumLocks?.freeEpisodes?.joinToString(",") ?: "",
            premiumLockedQualities = premiumLocks?.lockedQualities?.joinToString(",") ?: "",
            premiumFreeQualities = premiumLocks?.freeQualities?.joinToString(",") ?: "",
            trailerEnabled = detail?.trailerEnabled ?: true,
            trailerAutoplay = detail?.trailerAutoplay ?: true,
            trailerMuted = detail?.trailerMuted ?: true,
            detailHeroMode = (detail?.heroMode ?: 1).coerceIn(0, 2),
            homeHeroTrailer = detail?.homeHeroTrailer ?: false,
            adsMasterEnabled = ads?.enabled ?: false,
            // House adapter is bound in this APK; third-party
            // providers stay unbound until their SDK lane lands,
            // so panel values alone can never paint a fake card.
            adsProviderBound = adsBound,
            adPlacements = run {
                val flat = mapOf(
                    "home_slider_below" to c.adPlaceHomeSliderBelow,
                    "home_rails" to c.adPlaceHomeRails,
                    "continue_watching" to c.adPlaceContinueWatching,
                    "poster_grid" to c.adPlacePosterGrid,
                    "search_results" to c.adPlaceSearchResults,
                    "browse_grid" to c.adPlaceBrowseGrid,
                    "detail" to c.adPlaceDetail,
                    "detail_related" to c.adPlaceDetailRelated,
                    "player_preroll" to c.adPlacePlayerPreroll,
                    "player_pause" to c.adPlacePlayerPause,
                    "player_midroll" to 0, // midroll removed: panel cannot enable it
                    "next_episode" to c.adPlaceNextEpisode,
                    "downloads" to c.adPlaceDownloads,
                    "live_tv" to c.adPlaceLiveTv,
                    "my_list" to c.adPlaceMyList,
                    "profile" to c.adPlaceProfile,
                    "person" to c.adPlacePerson,
                    "app_open" to c.adPlaceAppOpen,
                    "rewarded_vip" to c.adPlaceRewardedVip,
                    "download_click" to c.adPlaceDownloadClick,
                    "download_started" to c.adPlaceDownloadStarted,
                    "rewarded_download" to c.adPlaceRewardedDownload,
                )
                flat.mapValues { (place, v) ->
                    // Person page: flat ad_place_person absent/null is
                    // absolute OFF; nested placements must never turn it on.
                    if (place == "person") v == 1
                    else v?.let { it == 1 } ?: (ads?.placements?.get(place) == true)
                }
            },
            adEvery = run {
                val flat = mapOf(
                    "home_rails" to c.adHomeRailsEvery,
                    "poster_grid" to c.adNativeEveryPosters,
                    "search_results" to c.adSearchEveryPosters,
                    "browse_grid" to c.adBrowseEveryPosters,
                    "detail_related" to c.adDetailRelatedEvery,
                    "player_midroll_minutes" to c.adMidrollEveryMinutes,
                    "downloads" to c.adDownloadsEveryItems,
                    "live_tv" to c.adLiveTvEveryChannels,
                )
                flat.mapValues { (k, v) ->
                    (v ?: ads?.every?.get(k) ?: 0).coerceIn(0, 1000)
                }
            },
            // Structured present wins; structured absent falls back
            // to flat ad_show_to_* == 1; absent both = hide (false).
            adShowToPremium = ads?.showToPremium ?: (c.adShowToPremium == 1),
            adShowToTrial = ads?.showToTrial ?: (c.adShowToTrial == 1),
            adNativeInventory = (ads?.hasNativeInventory ?: false) ||
                adsBound,
            adRewardedInventory = ads?.hasRewardedInventory ?: false,
            adInterstitialInventory = ads?.hasInterstitialInventory ?: false,
            premiumAccessModes = mapOf(
                "quality" to c.premiumAccessQuality,
                "download" to c.premiumAccessDownload,
                "offline" to c.premiumAccessOffline,
                "no_ads" to c.premiumAccessNoAds,
                "early" to c.premiumAccessEarly,
                "uhd_hdr" to c.premiumAccessUhdHdr,
                "live_sports" to c.premiumAccessLiveSports,
                "ai_dub_sub" to c.premiumAccessAiDubSub,
                "request_title" to c.premiumAccessRequestTitle,
                "priority_support" to c.premiumAccessPrioritySupport,
                "download_720" to c.premiumAccessDownload720,
                "download_1080" to c.premiumAccessDownload1080,
                "audio_boost" to c.premiumAccessAudioBoost,
                "video_enhance" to c.premiumAccessVideoEnhance,
                "subtitle_style" to c.premiumAccessSubtitleStyle,
                "prewarm_next" to c.premiumAccessPrewarmNext,
                "fast_start" to c.premiumAccessFastStart,
                "live_tv" to c.premiumAccessLiveTv,
                "pure_cinema" to c.premiumAccessPureCinema,
            ).mapValues { premiumAccessMode(it.value) },
            // Structured branding{} wins; flat brand_*/text_* is the
            // legacy fallback. Blank/null = shipped word (safe default).
            appName = (branding?.appName ?: c.brandAppName)
                ?.trim()?.take(40) ?: "",
            headerTitle = (branding?.headerLogoText ?: c.brandHeaderTitle)
                ?.trim()?.take(40) ?: "",
            tagline = (branding?.tagline ?: c.brandTagline)
                ?.trim()?.take(120) ?: "",
            aboutText = (branding?.aboutText ?: c.brandAboutText)
                ?.trim()?.take(2000) ?: "",
            supportText = (branding?.supportText ?: c.brandSupportText)
                ?.trim()?.take(1000) ?: "",
            supportUrl = c.brandSupportUrl?.trim()
                ?.takeIf { it.startsWith("https://") && it.length <= 500 } ?: "",
            privacyText = (branding?.privacyText ?: c.brandPrivacyText)
                ?.trim()?.take(5000) ?: "",
            termsText = (branding?.termsText ?: c.brandTermsText)
                ?.trim()?.take(5000) ?: "",
            emptyText = (branding?.emptyStateText ?: c.textEmpty)
                ?.trim()?.take(300) ?: "",
            welcomeText = (branding?.welcomeText ?: c.textWelcome)
                ?.trim()?.take(500) ?: "",
            updateText = (branding?.updateMessage ?: c.textUpdate)
                ?.trim()?.take(500) ?: "",
            maintenanceText = (branding?.maintenanceMessage
                ?: c.textMaintenance)?.trim()?.take(500) ?: "",
            playLabel = (branding?.buttons?.get("play")
                ?: c.textPlayLabel)?.trim()?.take(24) ?: "",
            downloadLabel = (branding?.buttons?.get("download")
                ?: c.textDownloadLabel)?.trim()?.take(24) ?: "",
            headerLogoUrl = branding?.headerLogoUrl?.trim()
                ?.takeIf { it.startsWith("https://") && it.length <= 500 }
                ?: "",
            settingsTitle = branding?.settingsTitle?.trim()?.take(40) ?: "",
            aboutTitle = branding?.aboutTitle?.trim()?.take(40) ?: "",
            contactTitle = branding?.contactTitle?.trim()?.take(40) ?: "",
            contactText = branding?.contactText?.trim()?.take(1000) ?: "",
            supportTitle = branding?.supportTitle?.trim()?.take(40) ?: "",
            supportEmail = branding?.supportEmail?.trim()?.take(120) ?: "",
            privacyTitle = branding?.privacyTitle?.trim()?.take(60) ?: "",
            privacyUrl = branding?.privacyUrl?.trim()
                ?.takeIf { it.startsWith("https://") && it.length <= 500 }
                ?: "",
            termsTitle = branding?.termsTitle?.trim()?.take(60) ?: "",
            termsUrl = branding?.termsUrl?.trim()
                ?.takeIf { it.startsWith("https://") && it.length <= 500 }
                ?: "",
            emptyTitle = branding?.emptyStateTitle?.trim()?.take(80) ?: "",
            emptyButton = branding?.emptyStateButton?.trim()?.take(40) ?: "",
            welcomeTitle = branding?.welcomeTitle?.trim()?.take(80) ?: "",
            onboardingTitle = branding?.onboardingTitle?.trim()
                ?.take(80) ?: "",
            onboardingText = branding?.onboardingText?.trim()
                ?.take(500) ?: "",
            onboardingButton = branding?.onboardingButton?.trim()
                ?.take(40) ?: "",
            footerText = branding?.footerText?.trim()?.take(200) ?: "",
            trailerLabel = branding?.buttons?.get("trailer")
                ?.trim()?.take(24) ?: "",
            myListLabel = branding?.buttons?.get("my_list")
                ?.trim()?.take(24) ?: "",
            retryLabel = branding?.buttons?.get("retry")
                ?.trim()?.take(24) ?: "",
            searchHint = branding?.buttons?.get("search_hint")
                ?.trim()?.take(24) ?: "",
            // Config safety: structured config_safety{} wins.
            configSchemaVersion = (safety?.schemaVersion
                ?: c.configSchemaVersion ?: 1).coerceIn(0, 999),
            configVersion = (safety?.blockVersion
                ?: c.configVersion ?: 0).coerceIn(0, 1_000_000),
            configRolloutPct = (safety?.rolloutPct
                ?: c.configRolloutPct ?: 100).coerceIn(0, 100),
            // Lane4b: developer/test-device truth is the per-device
            // hash match only. The flat config_test_device flag rides
            // the same body to every phone, so honouring it made
            // every install a test device and bypassed rollout for
            // all; it is ignored. The staged copy then carries a
            // hash-verified flag into cold-start promotion.
            configTestDevice = (safety?.testDevicesFirst ?: true) &&
                com.raddstream.app.data.ConfigSafety.isTestDevice(
                    installKey, safety?.testDeviceHashes ?: emptyList()),
            configKillSwitch = safety?.killSwitch
                ?: (c.configKillSwitch == 1),
            configSignature = safety?.configSignature?.trim()
                ?.take(512) ?: "",
            configApplyRule = safety?.applyRule?.trim()?.take(32) ?: "",
            // Codec pack: structured codec{} wins.
            codecPackEnabled = codec?.enabled
                ?: (c.codecPackEnabled == 1),
            codecPackVersionName = (codec?.packVersion ?: "")
                .trim().take(32),
            codecPackVersion = (codec?.packVersion?.trim()
                ?.takeWhile { it.isDigit() }?.toIntOrNull()
                ?: c.codecPackVersion ?: 0).coerceIn(0, 1_000_000),
            codecPackUrl = (codec?.packUrl ?: c.codecPackUrl)?.trim()
                ?.takeIf { it.startsWith("https://") && it.length <= 500 }
                ?: "",
            codecPackSha256 = (codec?.packSha256 ?: c.codecPackSha256)
                ?.trim()?.lowercase()
                ?.takeIf { it.matches(Regex("^[0-9a-f]{64}$")) } ?: "",
            codecPackSizeMb = codec?.packSizeBytes?.let {
                ((it + 1_048_575) / 1_048_576).toInt()
            } ?: (c.codecPackSizeMb ?: 0).coerceIn(0, 200),
            codecPackSignature = c.codecPackSignature?.trim()
                ?.take(512) ?: "",
            codecAutoBackground = codec?.autoBackground ?: true,
            codecFirstSetupOnly = codec?.firstSetupOnly ?: true,
            codecPackWifiOnly = codec?.wifiOnly ?: true,
            codecPackRolloutPct = (codec?.rolloutPct ?: 100).coerceIn(0, 100),
            codecSetupTitle = codec?.setupTitle?.trim()?.take(60) ?: "",
            codecSetupText = codec?.setupText?.trim()?.take(300) ?: "",
            codecWaitingText = codec?.waitingText?.trim()?.take(300) ?: "",
            codecReadyText = codec?.readyText?.trim()?.take(200) ?: "",
            codecFailedText = codec?.failedText?.trim()?.take(300) ?: "",
            codecPromptTitle = codec?.promptTitle?.trim()?.take(60) ?: "",
            codecPromptText = codec?.promptText?.trim()?.take(300) ?: "",
            codecPromptButton = codec?.promptButton?.trim()?.take(40) ?: "",
            codecPromptLater = codec?.promptLater?.trim()?.take(40) ?: "",
        ).also {
            // Plan body vars (DEX): top-level key wins, control{}
            // mirror next, shipped default last. Blank top-level
            // (sanitized absent) must not shadow the mirror.
            it.premiumTrialDays = (premiumTrialDays ?: c.premiumTrialDays ?: d.premiumTrialDays).coerceIn(0, 90)
            it.premiumFreeEpisodeLimit = (premiumFreeEpisodes ?: c.premiumFreeEpisodes ?: d.premiumFreeEpisodeLimit).coerceIn(0, 100)
            it.premiumFreeQualityCap = (premiumFreeQualityCap?.takeIf { q -> q.isNotBlank() }
                ?: c.premiumFreeQualityCap?.takeIf { q -> q.isNotBlank() }
                ?: d.premiumFreeQualityCap)
                .let { normalizeFreeQualityCap(it) }
            it.premiumFreeDownloadLimit = (premiumFreeDownloadLimit ?: c.premiumFreeDownloadLimit ?: d.premiumFreeDownloadLimit).coerceIn(0, 1000)
            it.premiumFreeMyListLimit = (premiumFreeMyListLimit ?: c.premiumFreeMyListLimit ?: d.premiumFreeMyListLimit).coerceIn(0, 10000)
            it.premiumFreeLiveTvLimit = (premiumFreeLiveTvLimit ?: c.premiumFreeLiveTvLimit ?: d.premiumFreeLiveTvLimit).coerceIn(0, 10000)
            it.premiumPriceText = (premiumPriceText?.takeIf { t -> t.isNotBlank() }
                ?: c.premiumPriceText?.takeIf { t -> t.isNotBlank() } ?: "").trim().take(80)
            it.premiumTrialEnabled = premiumTrialEnabled ?: c.premiumTrialEnabled?.let { v -> v != 0 } ?: d.premiumTrialEnabled
            it.adsKillSwitch = ads?.killSwitch ?: false
            // Per-device truth: adsBound already folded master/kill/
            // eligible/adapter/test-mode/rollout-bucket/country/
            // consent/gates for THIS install. The old second gate
            // (test off + rollout 100 + no country lists) made
            // test-mode house ads unshowable even to test devices.
            it.adsEligible = adsBound
            it.adsProvider = ads?.adapterProvider?.take(32) ?: ""
            it.houseAdTitle = ads?.house?.title?.trim()?.take(80) ?: ""
            it.houseAdSubtitle = ads?.house?.subtitle?.trim()?.take(120) ?: ""
            it.houseAdTarget = ads?.house?.target?.trim()?.take(32)
                ?.ifBlank { "premium" } ?: "premium"
            it.houseAdUrl = ads?.house?.effectiveUrl?.take(1000) ?: ""
            it.adDailyCap = (ads?.maxPerDay ?: 0).coerceIn(0, 1000)
            it.adHourlyCap = (ads?.maxPerHour ?: 0).coerceIn(0, 1000)
            it.adSessionCap = (ads?.maxPerSession ?: 0).coerceIn(0, 1000)
        }.let { flat ->
            // Lane3: panel serves codec{} structured (flat codec_* keys
            // are stripped from control{} server-side), so structured
            // values win when the block is present.
            if (codec == null) flat else flat.copy(
                codecPackEnabled = codec.enabled,
                codecPackVersion = codecVersionCode(codec.packVersion)
                    .takeIf { it > 0 } ?: flat.codecPackVersion,
                codecPackUrl = codec.packUrl?.trim()
                    ?.takeIf { it.startsWith("https://") && it.length <= 500 }
                    ?: "",
                codecPackSha256 = codec.packSha256?.trim()?.lowercase()
                    ?.takeIf { it.matches(Regex("^[0-9a-f]{64}$")) } ?: "",
                codecPackSizeBytes = (codec.packSizeBytes ?: 0L)
                    .coerceIn(0L, 209_715_200L),
                codecPackSizeMb = ((codec.packSizeBytes ?: 0L) /
                    (1024L * 1024L)).toInt(),
                codecPackSignature = codec.packSignature?.trim()
                    ?.take(512) ?: flat.codecPackSignature,
                codecPackRolloutPct = (codec.rolloutPct ?: 100)
                    .coerceIn(0, 100),
                codecPackWifiOnly = codec.wifiOnly ?: true,
                codecSetupText = codec.setupText?.trim()?.take(300) ?: "",
                codecWaitingText = codec.waitingText?.trim()?.take(300) ?: "",
                // Per-ABI packs: keep only known ABIs with a complete
                // https URL + sha256 + exact size; half packs dropped.
                codecPacks = (codec.packs ?: emptyMap()).entries
                    .filter { (abi, _) -> abi in setOf(
                        "arm64-v8a", "armeabi-v7a", "x86", "x86_64") }
                    .mapNotNull { (abi, p) ->
                        val url = p.packUrl?.trim()?.takeIf {
                            it.startsWith("https://") && it.length <= 500 }
                        val sha = p.packSha256?.trim()?.lowercase()
                            ?.takeIf { it.matches(Regex("^[0-9a-f]{64}$")) }
                        val size = (p.packSizeBytes ?: 0L)
                            .coerceIn(0L, 209_715_200L)
                        if (url == null || sha == null || size <= 0L ||
                            p.packSignature.isNullOrBlank()) null
                        else listOf(abi, url, size.toString(), sha,
                            p.packSignature?.trim()?.take(512) ?: "")
                            .joinToString("|")
                    }.sorted().joinToString("\n"),
            )
        }
        // Safe rules: whitelist only. Unknown = ignored.
        val sections = setOf("hero","continue_watching","trending","movies",
            "series","anime","hindi")
        val buttons = setOf("play","download","trailer","my_list",
            "search","live_tv","profile")
        for (rule in rules.sortedBy { it.priority ?: 100 }.take(50)) {
            if (rule.enabled == 0) continue
            val w = rule.condition
            if (w.hourFrom != null && hour >= 0 && hour < w.hourFrom) continue
            if (w.hourTo != null && hour >= 0 && hour > w.hourTo) continue
            if (w.weekdays.isNotEmpty() && weekday >= 0 &&
                weekday !in w.weekdays) continue
            if (!w.country.isNullOrBlank() &&
                !w.country.equals(country, true)) continue
            if (!w.language.isNullOrBlank() &&
                !w.language.equals(language, true)) continue
            val ut = w.userType?.lowercase() ?: "any"
            if (ut != "any" && ut != userType.lowercase()) continue
            if (w.minVersionCode != null && versionCode < w.minVersionCode) continue
            if (w.maxVersionCode != null && versionCode > 0 &&
                versionCode > w.maxVersionCode) continue
            if (!w.startAt.isNullOrBlank() && date.isNotBlank() &&
                date < w.startAt) continue
            if (!w.endAt.isNullOrBlank() && date.isNotBlank() &&
                date > w.endAt) continue
            val then = rule.then ?: continue
            val target = then.target ?: continue
            val value = then.value?.toString() ?: ""
            t = when (then.action) {
                "hide_section" -> if (target in sections)
                    t.copy(hiddenSections = t.hiddenSections + target) else t
                "show_section" -> if (target in sections)
                    t.copy(hiddenSections = t.hiddenSections - target) else t
                "hide_button" -> if (target in buttons)
                    t.copy(features = t.features + (target to false)) else t
                "show_button" -> if (target in buttons)
                    t.copy(features = t.features + (target to true)) else t
                "set_theme_color" -> {
                    val col = hex(value, "")
                    if (col.isEmpty()) t else when (target) {
                        "brand" -> t.copy(brandColor = col)
                        "accent" -> t.copy(accentColor = col)
                        "background" -> t.copy(backgroundColor = col)
                        "surface" -> t.copy(surfaceColor = col)
                        "text" -> t.copy(textColor = col)
                        else -> t
                    }
                }
                "show_banner" -> if (target == "home")
                    t.copy(bannerText = value.take(120)) else t
                "show_toast" -> if (target == "app")
                    t.copy(toastText = value.take(120)) else t
                "open_screen" -> if (target in tabIds)
                    t.copy(openScreen = target) else t
                "set_section_order" -> {
                    val parts = value.split(",").map { it.trim() }
                        .filter { it in sections }.distinct()
                    if (parts.isEmpty()) t
                    else t.copy(sectionOrderOverride = parts)
                }
                "set_feature" -> if (target in t.features)
                    t.copy(features = t.features +
                        (target to (value == "1" || value == "1.0" ||
                            value.equals("true", true)))) else t
                "set_ads" -> t.copy(adsOverride =
                    value == "1" || value == "1.0" ||
                        value.equals("true", true))
                "set_trailer" -> t.copy(trailerOverride =
                    value == "1" || value == "1.0" ||
                        value.equals("true", true))
                else -> t // unknown action ignored, never executed
            }
        }
        // Panel-served display text is brand-cleaned at decode, so a
        // stale published value can never repaint old machinery words.
        fun clean(value: String, max: Int) = brandCleanPanelText(value, max)
        return t.copy(
            tabLabels = t.tabLabels.mapValues { (_, v) -> clean(v, 24) },
            appName = clean(t.appName, 40),
            headerTitle = clean(t.headerTitle, 40),
            tagline = clean(t.tagline, 120),
            aboutText = clean(t.aboutText, 2000),
            supportText = clean(t.supportText, 1000),
            emptyText = clean(t.emptyText, 300),
            welcomeText = clean(t.welcomeText, 500),
            updateText = clean(t.updateText, 500),
            maintenanceText = clean(t.maintenanceText, 500),
            playLabel = clean(t.playLabel, 24),
            downloadLabel = clean(t.downloadLabel, 24),
            settingsTitle = clean(t.settingsTitle, 40),
            aboutTitle = clean(t.aboutTitle, 40),
            contactTitle = clean(t.contactTitle, 40),
            contactText = clean(t.contactText, 1000),
            supportTitle = clean(t.supportTitle, 40),
            privacyTitle = clean(t.privacyTitle, 60),
            termsTitle = clean(t.termsTitle, 60),
            emptyTitle = clean(t.emptyTitle, 80),
            emptyButton = clean(t.emptyButton, 40),
            welcomeTitle = clean(t.welcomeTitle, 80),
            onboardingTitle = clean(t.onboardingTitle, 80),
            onboardingText = clean(t.onboardingText, 500),
            onboardingButton = clean(t.onboardingButton, 40),
            footerText = clean(t.footerText, 200),
            trailerLabel = clean(t.trailerLabel, 24),
            myListLabel = clean(t.myListLabel, 24),
            retryLabel = clean(t.retryLabel, 24),
            searchHint = clean(t.searchHint, 24),
            bannerText = clean(t.bannerText, 120),
            toastText = clean(t.toastText, 120),
            codecSetupTitle = clean(t.codecSetupTitle, 60),
            codecSetupText = clean(t.codecSetupText, 300),
            codecWaitingText = clean(t.codecWaitingText, 300),
            codecReadyText = clean(t.codecReadyText, 200),
            codecFailedText = clean(t.codecFailedText, 300),
            codecPromptTitle = clean(t.codecPromptTitle, 60),
            codecPromptText = clean(t.codecPromptText, 300),
            codecPromptButton = clean(t.codecPromptButton, 40),
            codecPromptLater = clean(t.codecPromptLater, 40),
        ).also {
            // Codec/rule copy() chain drops body-var plan fields:
            // recompute from panel params, never from t (defaults).
            it.premiumTrialDays = (premiumTrialDays ?: c.premiumTrialDays ?: d.premiumTrialDays).coerceIn(0, 90)
            it.premiumFreeEpisodeLimit = (premiumFreeEpisodes ?: c.premiumFreeEpisodes ?: d.premiumFreeEpisodeLimit).coerceIn(0, 100)
            it.premiumFreeQualityCap = (premiumFreeQualityCap?.takeIf { q -> q.isNotBlank() }
                ?: c.premiumFreeQualityCap?.takeIf { q -> q.isNotBlank() }
                ?: d.premiumFreeQualityCap)
                .let { normalizeFreeQualityCap(it) }
            it.premiumFreeDownloadLimit = (premiumFreeDownloadLimit ?: c.premiumFreeDownloadLimit ?: d.premiumFreeDownloadLimit).coerceIn(0, 1000)
            it.premiumFreeMyListLimit = (premiumFreeMyListLimit ?: c.premiumFreeMyListLimit ?: d.premiumFreeMyListLimit).coerceIn(0, 10000)
            it.premiumFreeLiveTvLimit = (premiumFreeLiveTvLimit ?: c.premiumFreeLiveTvLimit ?: d.premiumFreeLiveTvLimit).coerceIn(0, 10000)
            it.premiumPriceText = (premiumPriceText?.takeIf { x -> x.isNotBlank() }
                ?: c.premiumPriceText?.takeIf { x -> x.isNotBlank() } ?: "").trim().take(80)
            it.premiumTrialEnabled = premiumTrialEnabled ?: c.premiumTrialEnabled?.let { v -> v != 0 } ?: d.premiumTrialEnabled
            it.adsKillSwitch = ads?.killSwitch ?: false
            // Per-device truth: adsBound already folded master/kill/
            // eligible/adapter/test-mode/rollout-bucket/country/
            // consent/gates for THIS install. The old second gate
            // (test off + rollout 100 + no country lists) made
            // test-mode house ads unshowable even to test devices.
            it.adsEligible = adsBound
            it.adsProvider = ads?.adapterProvider?.take(32) ?: ""
            it.houseAdTitle = ads?.house?.title?.trim()?.take(80) ?: ""
            it.houseAdSubtitle = ads?.house?.subtitle?.trim()?.take(120) ?: ""
            it.houseAdTarget = ads?.house?.target?.trim()?.take(32)
                ?.ifBlank { "premium" } ?: "premium"
            it.houseAdUrl = ads?.house?.effectiveUrl?.take(1000) ?: ""
            it.adDailyCap = (ads?.maxPerDay ?: 0).coerceIn(0, 1000)
            it.adHourlyCap = (ads?.maxPerHour ?: 0).coerceIn(0, 1000)
            it.adSessionCap = (ads?.maxPerSession ?: 0).coerceIn(0, 1000)
        }
    }
}
