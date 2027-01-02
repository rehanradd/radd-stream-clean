package com.raddstream.app.network.models

import com.google.gson.JsonElement
import com.google.gson.annotations.SerializedName

/**
 * GET /api/v1/app/remote-config — the one public body that carries the payment handles
 * the operator wants printed beside a Copy button.
 *
 * Everything here is display text, not a credential: the one row the admin panel publishes
 * has its secrets masked at the edge, so this projection has no richer second version to
 * leak (see `Fast_Fetch/admin_panel.py:remote_config`). A handle the operator has not
 * filled in comes back as an empty string, and the screen says so instead of inventing
 * an account a viewer could pay by mistake.
 *
 * **Link shorteners are retired — this app does not model them.** The client used to decode a
 * `link_shorteners` array off this body and asked nothing of it, and the owner has since
 * retired shortening from the project outright, so every byte path here is direct
 * (`ApiProvider.streamRedirectUrl` → `/api/v1/stream?id=<handle>`). A deployment whose remote
 * config still carries `link_shorteners` is not an error and needs no client code: Gson
 * ignores the key, and `VipRemoteConfigTest` pins that the rest of the body still decodes.
 *
 * **The operator tab list is retired the same way (P1-1, audit B-4).** The
 * panel's `tabs` tuning key used to order the bottom bar; the tab set is
 * now locked in code ([com.raddstream.app.ui.navigation.PanelTabs]) and
 * the panel keeps Search as a kill-switch only, through its feature flag.
 * A deployment whose remote config still carries `tabs` is not an error
 * and needs no client code: Gson ignores the key, and
 * `VipRemoteConfigTest` pins that the rest of the body still decodes.
 */
data class VipRemoteConfig(
    val success: Boolean = false,
    val currency: String = "PKR",
    @SerializedName("updated_at")
    val updatedAt: Long = 0L,
    /**
     * True when the server could not read its own settings row and answered
     * with shipped defaults instead: the shape is guaranteed, the values are
     * not the operator's decision. The app must keep its last cached config
     * and act on nothing in this body — treating unknown as `false` is how a
     * remote control fails open (see `admin_panel.remote_config`).
     */
    @SerializedName("settings_unavailable")
    val settingsUnavailable: Boolean = false,
    /**
     * The best picture a free viewer may play, as the operator set it in the
     * panel ("480p" or "720p"; "480p" when unset — the standing launch
     * default: playback always starts at 480p unless the viewer set
     * their own default). The quality gate reads it; any other value
     * decodes but is treated as "480p" by the gate.
     */
    @SerializedName("free_quality_cap")
    val freeQualityCap: String = "720p",
    /**
     * The version code of the APK the operator published, or 0 when they
     * published no code. The update notice compares it against this build;
     * a body with no code falls back to "a link means an update".
     */
    @SerializedName("apk_update_version_code")
    val apkUpdateVersionCode: Int = 0,
    /**
     * The published APK's size in bytes, or 0 when the operator published
     * none. The update dialog shows it ("Download size: 24 MB") so a viewer
     * on mobile data knows what the tap costs; a truncated fetch is not the
     * app's to detect, because the browser downloads the file, not this app.
     *
     * The server also publishes `apk_update_sha256`, which this model
     * deliberately does NOT decode: the app never holds the APK bytes, so a
     * digest it cannot check is a promise it cannot keep, and displaying a
     * hash the viewer cannot use would be machine code on screen. The
     * backend's UPD-1b rule ("no digest, no banner") is therefore NOT
     * enforced here — enforcing it would silently kill the force-update
     * card the owner ordered whenever the operator has not set a digest.
     * If the app ever downloads the APK itself, decode the digest then and
     * verify the bytes before offering the install.
     */
    @SerializedName("apk_update_size_bytes")
    val apkUpdateSizeBytes: Long = 0,
    /**
     * The lowest app version code the operator still supports, or 0 for "no
     * minimum". A build below it is told the update is required, not optional.
     */
    @SerializedName("min_version_code")
    val minVersionCode: Int = 0,
    /**
     * The operator's published force-update block (see [ForceUpdate]):
     * the latest APK, whether an older app must update, the copy for it,
     * the brand colours and the region order. Absent from an older
     * deployment — it decodes to [ForceUpdate]'s defaults, which mean "no
     * update published, no force, own brand, no order".
     */
    @SerializedName("force_update")
    val forceUpdate: ForceUpdate = ForceUpdate(),
    /** Operator switch: the phone shows a maintenance notice instead of the catalog. */
    @SerializedName("maintenance_mode")
    val maintenanceMode: Boolean = false,
    /** One-truth maintenance words (branding/force_update/top-level agree). */
    @SerializedName("maintenance_message")
    val maintenanceMessage: String = "",
    /** Admin support channels/FAQ; empty = app built-in help. */
    val support: VipRemoteSupport = VipRemoteSupport(),
    /** Admin push switches; senderBound=false until FCM lane lands. */
    val push: VipRemotePush = VipRemotePush(),
    /**
     * The build the operator currently publishes, or "" when they have not published one.
     * The body carries no version code, so a non-empty URL *is* the update signal; the
     * screen still validates it as http(s) before offering the button.
     */
    @SerializedName("apk_update_url")
    val apkUpdateUrl: String = "",
    val vip: VipRemotePricing = VipRemotePricing(),
    val payments: VipRemotePayments = VipRemotePayments(),
    /** Operator switches for whole surfaces; every one defaults ON when the body omits it. */
    @SerializedName("feature_flags")
    val featureFlags: VipRemoteFeatureFlags = VipRemoteFeatureFlags(),
    /** Ad-network ids, displayed nowhere: they only decide whether a slot has real inventory. */
    val ads: VipRemoteAds = VipRemoteAds(),
    /**
     * The server's own ad cadence, which outranks [ads] for the three caps because it is the
     * number the enforcement side reads. Absent from every deployment today, and an absent block
     * changes nothing: see [VipRemoteAdCadence].
     */
    val engagement: VipRemoteEngagement = VipRemoteEngagement(),
    /** Internal Host Debug knobs (bounded, no code). Absent = defaults. */
    @SerializedName("host_debug")
    val hostDebug: HostDebugRemoteConfig = HostDebugRemoteConfig(),
    /**
     * The operator's home feed, published by the admin panel and served on this
     * same body so no second call is needed: the sections the panel built, the
     * broadcasts it published, and the works it hid. All three default to empty,
     * which is the honest answer from a deployment with no panel wired — the app
     * then keeps its own rails, shows no banner, and hides nothing. A section
     * item is a full [Post], projected by the server exactly like a posts row,
     * so the rail needs no second fetch to render.
     */
    val sections: List<PanelSection> = emptyList(),
    /** slim=2 wire: each Post once, sections carry id refs into this. */
    val items: Map<String, com.raddstream.app.network.models.Post> = emptyMap(),
    /**
     * Home fix (Nov 2026): the operator's rail order, published by the admin
     * panel and served on this same body — the section keys (built-in keys
     * like "recent"/"movie"/"most_sources", or "panel:<key>" for a panel
     * section) in the order Home must render them. Empty from an older
     * deployment — the app then keeps its own order, exactly like the
     * sections above. [mergePanelFeed] applies it to the built-in rails
     * only: keys the list names move to the front in that order, keys it
     * does not name keep their relative order behind them, and an unknown
     * key is ignored — so a half-written list can never drop a rail. The
     * panel UI to set it is a follow-up; the wire field lands first so an
     * older panel body still decodes.
     */
    @SerializedName("home_section_order")
    val homeSectionOrder: List<String> = emptyList(),
    val broadcasts: List<PanelBroadcast> = emptyList(),
    @SerializedName("hidden_work_ids")
    val hiddenWorkIds: List<Int> = emptyList(),
    /**
     * The operator's theme knobs, published by the admin panel and served on
     * this same body: dark/light/system, an accent colour, dynamic colour,
     * and the hero's autoplay behaviour. Absent from an older deployment, it
     * decodes to [PanelTheme]'s defaults — dark, brand accent, hero on —
     * which is the app this build has always shipped.
     */
    val theme: PanelTheme = PanelTheme(),
    /**
     * The operator's disclaimer, published by the admin panel and served on
     * this same body. Empty text from an older deployment — or from a panel
     * where the operator has written nothing yet — no longer means "no
     * disclaimer published": [PanelDisclaimer.effective] falls back to the
     * shipped default text, so the app always has one to show. `version` is
     * what the app remembers having shown, so a new version is shown once more.
     */
    val disclaimer: PanelDisclaimer = PanelDisclaimer(),
    /**
     * The operator's device-prober block, published under `probe` on the
     * same body (design §10.2). Null from a deployment that predates the
     * prober keys — the watcher then leaves the stored config alone, so
     * an old server never overwrites the operator's live values with
     * shipped defaults. The server publishes the short key names
     * (`enabled`, `frequency`, `batch_size`, … — see
     * `Fast_Fetch/admin_panel.py::_probe_public`); the long
     * `probe_*` spellings are accepted as alternates.
     */
    @SerializedName("probe")
    val probe: VipRemoteProbe? = null,
    @SerializedName("app_tuning")
    val appTuning: AppTuning = AppTuning(),
    val ranking: RankingTuning = RankingTuning(),
    /** Gate OFF = Premium included for everyone; wording must say free, not member. */
    @SerializedName("premium_included")
    val premiumIncluded: Boolean = false,
    /** Panel premium-for-all switch; absent = OFF (gates then read modes). */
    @SerializedName("premium_for_all")
    val premiumForAll: Boolean = false,
    @SerializedName("premium_model")
    val premiumModel: String = "",
    /**
     * Master premium switch (owner 22:47 PKT). Default OFF: every lock
     * badge/sheet disappears and all content/qualities are free; saved
     * [premiumLocks] rules stay stored but inactive. ON: saved rules
     * apply on config refresh, no APK update. Same pattern as ads.
     */
    @SerializedName(value = "premium_enabled", alternate = ["premium_locks_enabled"])
    val premiumEnabled: Boolean = false,
    @SerializedName("premium_locks")
    val premiumLocks: VipPremiumLocks = VipPremiumLocks(),
    /** Panel control plane: 236 live keys, 204 app keys decoded here, 32 server-only (PanelKnobs). */
    val control: PanelControl = PanelControl(),
    /** Panel Detail/trailer block; absent = trailer hero off, backdrop hero as before. */
    val detail: VipDetailConfig = VipDetailConfig(),
    /** App Design puppet blocks; absent = shipped look (PanelKnobs.designTokens). */
    val design: VipDesignConfig = VipDesignConfig(),
    val ui: VipUiConfig = VipUiConfig(),
    val features: Map<String, Boolean> = emptyMap(),
    /** Safe rules: whitelist data only; unknown actions ignored by the app. */
    val rules: List<VipSafeRule> = emptyList(),
    val helper: VipHelperConfig = VipHelperConfig(),
    /** Panel codec pack block; absent = no pack, bundled decoder only. */
    val codec: VipCodecConfig? = null,
    /** Branding/text block; absent on old server = shipped words. */
    val branding: VipBrandingConfig? = null,
    /** Config-safety block: schema/version/rollout/kill/test hashes. */
    @SerializedName("config_safety")
    val configSafety: VipConfigSafety? = null,
    @SerializedName("region_order")
    val regionOrder: List<String> = emptyList(),
    /** Opaque host-isolation generation (no host name). Any change =
     *  purge every recipe/detail cache; absent on old servers,
     *  empty string = no isolation (a real value, restore purges). */
    @SerializedName("host_isolation_generation")
    val hostIsolationGeneration: String? = null,
    // Top-level config version/schema the backend names beside
    // control.config_version and config_safety.block_version.
    // JsonElement: number or numeric string both read, any
    // other shape stays unknown instead of crashing config.
    @SerializedName(value = "config_version", alternate = ["version"])
    val configVersionWire: JsonElement? = null,
    @SerializedName(value = "config_schema_version", alternate = ["schema_version"])
    val configSchemaVersionWire: JsonElement? = null,
) {
    // Premium/Free plan (1 Jan 2027): body vars, NOT constructor params.
    // Adding them to the constructor pushed it past the DEX register
    // limit -> VerifyError crash on launch (e4182f8, Limrun logcat).
    // Gson sets body fields reflectively the same way.
    @SerializedName("premium_trial_days") var premiumTrialDays: Int? = null
    @SerializedName("premium_free_episodes") var premiumFreeEpisodes: Int? = null
    @SerializedName("premium_free_quality_cap") var premiumFreeQualityCap: String? = null
    @SerializedName("premium_free_download_limit") var premiumFreeDownloadLimit: Int? = null
    @SerializedName("premium_free_mylist_limit") var premiumFreeMyListLimit: Int? = null
    @SerializedName("premium_free_livetv_limit") var premiumFreeLiveTvLimit: Int? = null
    @SerializedName("premium_price_text") var premiumPriceText: String? = null
    @SerializedName("premium_trial_enabled") var premiumTrialEnabled: Boolean? = null
    /** Home packet block; body var for the same DEX reason. Absent = no packet. */
    var packet: PacketRemoteConfig? = null

    // Structured safety block wins, then top-level, then the
    // flat control knob; absent everywhere stays unknown.
    /**
     * Crash scan 29 Dec: Gson writes explicit JSON nulls over Kotlin
     * non-null defaults ("sections": null). Every reader then NPEs.
     * Normalize once at the watcher door: null objects/lists/maps/
     * strings become defaults, null list elements are dropped.
     */
    @Suppress("UNNECESSARY_SAFE_CALL", "UNCHECKED_CAST")
    fun sanitized(): VipRemoteConfig = copy(
        currency = currency ?: "PKR",
        freeQualityCap = freeQualityCap ?: "720p",
        apkUpdateUrl = apkUpdateUrl ?: "",
        forceUpdate = forceUpdate ?: ForceUpdate(),
        vip = vip ?: VipRemotePricing(),
        // Deep-normalize payments too: Gson explicit nulls inside the
        // block (methods/plans/handles/instructions) otherwise NPE in
        // VipViewModel.withConfig and the Premium page shows a load
        // failure instead of the honest unavailable/methods state.
        payments = (payments ?: VipRemotePayments()).sanitized(),
        featureFlags = featureFlags ?: VipRemoteFeatureFlags(),
        ads = ads ?: VipRemoteAds(),
        engagement = engagement ?: VipRemoteEngagement(),
        hostDebug = hostDebug ?: HostDebugRemoteConfig(),
        // Element fields too: slim=3 sections carry ids but no
        // items, full sections carry items but no ids, and Gson
        // leaves the absent non-null list null (constructor
        // defaults are bypassed) for the next reader to NPE on.
        sections = (sections as List<PanelSection?>?)?.filterNotNull()
            ?.map { sec ->
                sec.copy(
                    key = sec.key ?: "",
                    title = sec.title ?: "",
                    items = (sec.items as List<Post?>?)
                        ?.filterNotNull() ?: emptyList(),
                    ids = (sec.ids as List<Int?>?)
                        ?.filterNotNull() ?: emptyList(),
                )
            } ?: emptyList(),
        items = (items as Map<String, com.raddstream.app.network.models.Post?>?)
            ?.filterValues { it != null }
            ?.mapValues { it.value!! } ?: emptyMap(),
        homeSectionOrder = (homeSectionOrder as List<String?>?)?.filterNotNull() ?: emptyList(),
        broadcasts = (broadcasts as List<PanelBroadcast?>?)?.filterNotNull() ?: emptyList(),
        hiddenWorkIds = (hiddenWorkIds as List<Int?>?)?.filterNotNull() ?: emptyList(),
        theme = theme ?: PanelTheme(),
        disclaimer = disclaimer ?: PanelDisclaimer(),
        appTuning = appTuning ?: AppTuning(),
        ranking = ranking ?: RankingTuning(),
        premiumModel = premiumModel ?: "",
        premiumLocks = premiumLocks ?: VipPremiumLocks(),
        control = control ?: PanelControl(),
        detail = detail ?: VipDetailConfig(),
        design = design ?: VipDesignConfig(),
        ui = ui ?: VipUiConfig(),
        features = (features as Map<String, Boolean?>?)
            ?.filterValues { it != null }?.mapValues { it.value!! } ?: emptyMap(),
        rules = (rules as List<VipSafeRule?>?)?.filterNotNull() ?: emptyList(),
        helper = helper ?: VipHelperConfig(),
        regionOrder = (regionOrder as List<String?>?)?.filterNotNull() ?: emptyList(),
    ).also {
        it.premiumTrialDays = premiumTrialDays
        it.premiumFreeEpisodes = premiumFreeEpisodes
        it.premiumFreeQualityCap = premiumFreeQualityCap
        it.premiumFreeDownloadLimit = premiumFreeDownloadLimit
        it.premiumFreeMyListLimit = premiumFreeMyListLimit
        it.premiumFreeLiveTvLimit = premiumFreeLiveTvLimit
        it.premiumPriceText = premiumPriceText
        it.premiumTrialEnabled = premiumTrialEnabled
        it.packet = packet
    }

    fun effectiveConfigVersion(): Long? =
        configSafety?.blockVersion?.toLong()
            ?: wireVersionNumber(configVersionWire)
            ?: control.configVersion?.toLong()

    fun effectiveConfigSchemaVersion(): Long? =
        configSafety?.schemaVersion?.toLong()
            ?: wireVersionNumber(configSchemaVersionWire)
            ?: control.configSchemaVersion?.toLong()
}

internal fun wireVersionNumber(el: JsonElement?): Long? {
    if (el == null || !el.isJsonPrimitive) return null
    val prim = el.asJsonPrimitive
    if (prim.isNumber) return runCatching { prim.asLong }.getOrNull()
    if (prim.isString) return prim.asString.trim().toLongOrNull()
    return null
}

/** Panel `control{}` app subset: exact live wire names only. Server-only keys are listed in PanelKnobs.serverOnlyKeys and deliberately not decoded.
 *
 * Body vars, NOT constructor params: at 255 ctor params the synthetic
 * default constructor needed 265 invoke words (255 + 8 mask ints +
 * marker + this), past the 255-word DEX invoke limit, so
 * [VipRemoteConfig.sanitized] and every PanelControl() default failed
 * verification (VerifyError) and Premium payment load died on device
 * even though the server answered 200. Gson sets body fields
 * reflectively the same way; readers are unchanged. Do not move these
 * back into a constructor. */
class PanelControl {
    @SerializedName("default_region") var defaultRegion: String? = null
    @SerializedName("default_audio_language") var defaultAudioLanguage: String? = null
    @SerializedName("default_subtitle_language") var defaultSubtitleLanguage: String? = null
    @SerializedName("subtitle_default_on") var subtitleDefaultOn: Int? = null
    @SerializedName("autoplay_next") var autoplayNext: Int? = null
    @SerializedName("config_poll_s") var configPollSeconds: Int? = null
    @SerializedName("race_hosts") var raceHosts: Int? = null
    @SerializedName("stall_switch_s") var stallSwitchSeconds: Int? = null
    @SerializedName("first_frame_timeout_s") var firstFrameTimeoutSeconds: Int? = null
    @SerializedName("seek_step_s") var seekStepSeconds: Int? = null
    @SerializedName("speed_max") var speedMax: Int? = null
    @SerializedName("download_parts_max") var downloadPartsMax: Int? = null
    @SerializedName("download_chunk_mb") var downloadChunkMb: Int? = null
    @SerializedName("max_parallel_downloads") var maxParallelDownloads: Int? = null
    @SerializedName("download_default_quality") var downloadDefaultQuality: String? = null
    @SerializedName("search_min_chars") var searchMinChars: Int? = null
    @SerializedName("search_result_limit") var searchResultLimit: Int? = null
    @SerializedName("search_persons_enabled") var searchPersonsEnabled: Int? = null
    @SerializedName("suggest_limit") var suggestLimit: Int? = null
    @SerializedName("catalog_page_size") var catalogPageSize: Int? = null
    @SerializedName("ad_preroll_gap_min") var adPrerollGapMin: Int? = null
    @SerializedName("ad_native_every_posters") var adNativeEveryPosters: Int? = null
    @SerializedName("ad_daily_cap") var adDailyCap: Int? = null
    @SerializedName("rewarded_vip_hours") var rewardedVipHours: Int? = null
    @SerializedName("payment_enabled") var paymentEnabled: Int? = null
    @SerializedName("payment_jazzcash_enabled") var paymentJazzcashEnabled: Int? = null
    @SerializedName("payment_easypaisa_enabled") var paymentEasypaisaEnabled: Int? = null
    @SerializedName("payment_raast_enabled") var paymentRaastEnabled: Int? = null
    @SerializedName("payment_monthly_days") var paymentMonthlyDays: Int? = null
    @SerializedName("payment_yearly_days") var paymentYearlyDays: Int? = null
    @SerializedName("payment_claim_expiry_days") var paymentClaimExpiryDays: Int? = null
    /** Receiving account name admin set; shown so payer can verify. */
    @SerializedName("payment_account_name") var paymentAccountName: String? = null
    @SerializedName("support_whatsapp_url") var supportWhatsappUrl: String? = null
    @SerializedName("support_telegram_url") var supportTelegramUrl: String? = null
    @SerializedName("support_sla_text") var supportSlaText: String? = null
    @SerializedName("push_enabled") var pushEnabled: Int? = null
    @SerializedName("push_provider") var pushProvider: String? = null
    @SerializedName("push_prompt_enabled") var pushPromptEnabled: Int? = null
    @SerializedName("kill_switch_play") var killSwitchPlay: Int? = null
    @SerializedName("kill_switch_download") var killSwitchDownload: Int? = null
    @SerializedName("premium_access_quality") var premiumAccessQuality: Int? = null
    @SerializedName("premium_access_download") var premiumAccessDownload: Int? = null
    @SerializedName("premium_access_offline") var premiumAccessOffline: Int? = null
    @SerializedName("premium_access_no_ads") var premiumAccessNoAds: Int? = null
    @SerializedName("premium_access_early") var premiumAccessEarly: Int? = null
    @SerializedName("premium_access_uhd_hdr") var premiumAccessUhdHdr: Int? = null
    @SerializedName("premium_access_live_sports") var premiumAccessLiveSports: Int? = null
    @SerializedName("premium_access_ai_dub_sub") var premiumAccessAiDubSub: Int? = null
    @SerializedName("premium_access_request_title") var premiumAccessRequestTitle: Int? = null
    @SerializedName("premium_access_priority_support") var premiumAccessPrioritySupport: Int? = null
    @SerializedName("premium_access_download_720") var premiumAccessDownload720: Int? = null
    @SerializedName("premium_access_download_1080") var premiumAccessDownload1080: Int? = null
    @SerializedName("premium_access_audio_boost") var premiumAccessAudioBoost: Int? = null
    @SerializedName("premium_access_video_enhance") var premiumAccessVideoEnhance: Int? = null
    @SerializedName("premium_access_subtitle_style") var premiumAccessSubtitleStyle: Int? = null
    @SerializedName("premium_access_prewarm_next") var premiumAccessPrewarmNext: Int? = null
    @SerializedName("premium_access_fast_start") var premiumAccessFastStart: Int? = null
    @SerializedName("audio_boost_max_pct") var audioBoostMaxPct: Int? = null
    @SerializedName("video_enhance_default") var videoEnhanceDefault: Int? = null
    @SerializedName("subtitle_style_default") var subtitleStyleDefault: Int? = null
    @SerializedName("prewarm_next_enabled") var prewarmNextEnabled: Int? = null
    @SerializedName("frame_freeze_decoder_fallback_enabled") var frameFreezeDecoderFallbackEnabled: Int? = null
    @SerializedName("download_quality_cap_free") var downloadQualityCapFree: Int? = null
    @SerializedName("future_tracking_enabled") var futureTrackingEnabled: Int? = null
    // Ranking beacons (2 Jan 2027): backend default 1, separate from
    // future_tracking (live 0) which starved link ranking of beacons.
    @SerializedName("ranking_beacon_enabled") var rankingBeaconEnabled: Int? = null
    @SerializedName("future_login_enabled") var futureLoginEnabled: Int? = null
    @SerializedName("future_login_otp_enabled") var futureLoginOtpEnabled: Int? = null
    @SerializedName("future_sms_retriever_enabled") var futureSmsRetrieverEnabled: Int? = null
    @SerializedName("future_sms_user_consent_enabled") var futureSmsUserConsentEnabled: Int? = null
    @SerializedName("future_permissions_enabled") var futurePermissionsEnabled: Int? = null
    @SerializedName("future_permission_notifications_enabled") var futurePermissionNotificationsEnabled: Int? = null
    @SerializedName("future_permission_media_enabled") var futurePermissionMediaEnabled: Int? = null
    @SerializedName("future_permission_location_enabled") var futurePermissionLocationEnabled: Int? = null
    @SerializedName("future_permission_contacts_enabled") var futurePermissionContactsEnabled: Int? = null
    @SerializedName("future_permission_camera_mic_enabled") var futurePermissionCameraMicEnabled: Int? = null
    @SerializedName("ad_place_home_slider_below") var adPlaceHomeSliderBelow: Int? = null
    @SerializedName("ad_place_home_rails") var adPlaceHomeRails: Int? = null
    @SerializedName("ad_place_continue_watching") var adPlaceContinueWatching: Int? = null
    @SerializedName("ad_place_poster_grid") var adPlacePosterGrid: Int? = null
    @SerializedName("ad_place_search_results") var adPlaceSearchResults: Int? = null
    @SerializedName("ad_place_browse_grid") var adPlaceBrowseGrid: Int? = null
    @SerializedName("ad_place_detail") var adPlaceDetail: Int? = null
    @SerializedName("ad_place_detail_related") var adPlaceDetailRelated: Int? = null
    @SerializedName("ad_place_player_preroll") var adPlacePlayerPreroll: Int? = null
    @SerializedName("ad_place_player_pause") var adPlacePlayerPause: Int? = null
    @SerializedName("ad_place_player_midroll") var adPlacePlayerMidroll: Int? = null
    @SerializedName("ad_place_next_episode") var adPlaceNextEpisode: Int? = null
    @SerializedName("ad_place_downloads") var adPlaceDownloads: Int? = null
    @SerializedName("ad_place_live_tv") var adPlaceLiveTv: Int? = null
    @SerializedName("ad_place_my_list") var adPlaceMyList: Int? = null
    @SerializedName("ad_place_profile") var adPlaceProfile: Int? = null
    @SerializedName("ad_place_person") var adPlacePerson: Int? = null
    @SerializedName("ad_place_app_open") var adPlaceAppOpen: Int? = null
    @SerializedName("ad_place_rewarded_vip") var adPlaceRewardedVip: Int? = null
    @SerializedName("ad_place_download_click") var adPlaceDownloadClick: Int? = null
    @SerializedName("ad_place_download_started") var adPlaceDownloadStarted: Int? = null
    @SerializedName("ad_place_rewarded_download") var adPlaceRewardedDownload: Int? = null
    @SerializedName("ad_home_rails_every") var adHomeRailsEvery: Int? = null
    @SerializedName("ad_search_every_posters") var adSearchEveryPosters: Int? = null
    @SerializedName("ad_browse_every_posters") var adBrowseEveryPosters: Int? = null
    @SerializedName("ad_detail_related_every") var adDetailRelatedEvery: Int? = null
    @SerializedName("ad_midroll_every_minutes") var adMidrollEveryMinutes: Int? = null
    @SerializedName("ad_downloads_every_items") var adDownloadsEveryItems: Int? = null
    @SerializedName("ad_live_tv_every_channels") var adLiveTvEveryChannels: Int? = null
    @SerializedName("ad_max_per_hour") var adMaxPerHour: Int? = null
    @SerializedName("ad_max_per_session") var adMaxPerSession: Int? = null
    @SerializedName("ad_min_session_min") var adMinSessionMin: Int? = null
    @SerializedName("ad_app_open_gap_min") var adAppOpenGapMin: Int? = null
    @SerializedName("ad_skip_after_seconds") var adSkipAfterSeconds: Int? = null
    @SerializedName("ad_show_to_premium") var adShowToPremium: Int? = null
    @SerializedName("ad_show_to_trial") var adShowToTrial: Int? = null
    @SerializedName("premium_access_live_tv") var premiumAccessLiveTv: Int? = null
    @SerializedName("premium_access_pure_cinema") var premiumAccessPureCinema: Int? = null
    @SerializedName("design_brand_color") var designBrandColor: String? = null
    @SerializedName("design_accent_color") var designAccentColor: String? = null
    @SerializedName("design_background_color") var designBackgroundColor: String? = null
    @SerializedName("design_surface_color") var designSurfaceColor: String? = null
    @SerializedName("design_text_color") var designTextColor: String? = null
    @SerializedName("design_muted_color") var designMutedColor: String? = null
    @SerializedName("design_on_brand_color") var designOnBrandColor: String? = null
    @SerializedName("design_button_height_dp") var designButtonHeightDp: Int? = null
    @SerializedName("design_button_min_width_dp") var designButtonMinWidthDp: Int? = null
    @SerializedName("design_button_padding_h_dp") var designButtonPaddingHDp: Int? = null
    @SerializedName("design_button_text_sp") var designButtonTextSp: Int? = null
    @SerializedName("design_button_radius_dp") var designButtonRadiusDp: Int? = null
    @SerializedName("design_card_radius_dp") var designCardRadiusDp: Int? = null
    @SerializedName("design_poster_radius_dp") var designPosterRadiusDp: Int? = null
    @SerializedName("design_poster_aspect_x100") var designPosterAspectX100: Int? = null
    @SerializedName("design_spacing_scale_pct") var designSpacingScalePct: Int? = null
    @SerializedName("design_font_scale_pct") var designFontScalePct: Int? = null
    @SerializedName("design_hero_height_dp") var designHeroHeightDp: Int? = null
    @SerializedName("design_rail_title_sp") var designRailTitleSp: Int? = null
    @SerializedName("design_bottom_bar_height_dp") var designBottomBarHeightDp: Int? = null
    @SerializedName("design_icon_size_dp") var designIconSizeDp: Int? = null
    @SerializedName("design_chip_radius_dp") var designChipRadiusDp: Int? = null
    @SerializedName("ui_bottom_bar_show") var uiBottomBarShow: Int? = null
    @SerializedName("ui_tab_home_show") var uiTabHomeShow: Int? = null
    @SerializedName("ui_tab_search_show") var uiTabSearchShow: Int? = null
    @SerializedName("ui_tab_live_tv_show") var uiTabLiveTvShow: Int? = null
    @SerializedName("ui_tab_downloads_show") var uiTabDownloadsShow: Int? = null
    @SerializedName("ui_tab_profile_show") var uiTabProfileShow: Int? = null
    @SerializedName("ui_tab_labels_show") var uiTabLabelsShow: Int? = null
    @SerializedName("ui_tab_icons_show") var uiTabIconsShow: Int? = null
    @SerializedName("ui_tab_home_label") var uiTabHomeLabel: String? = null
    @SerializedName("ui_tab_search_label") var uiTabSearchLabel: String? = null
    @SerializedName("ui_tab_live_tv_label") var uiTabLiveTvLabel: String? = null
    @SerializedName("ui_tab_downloads_label") var uiTabDownloadsLabel: String? = null
    @SerializedName("ui_tab_my_list_label") var uiTabMyListLabel: String? = null
    @SerializedName("ui_tab_my_list_show") var uiTabMyListShow: Int? = null
    @SerializedName("ui_tab_profile_label") var uiTabProfileLabel: String? = null
    @SerializedName("ui_tab_order") var uiTabOrder: String? = null
    @SerializedName("feature_show_play") var featureShowPlay: Int? = null
    @SerializedName("feature_show_download") var featureShowDownload: Int? = null
    @SerializedName("feature_show_trailer") var featureShowTrailer: Int? = null
    @SerializedName("feature_show_my_list") var featureShowMyList: Int? = null
    @SerializedName("feature_show_search") var featureShowSearch: Int? = null
    @SerializedName("feature_show_live_tv") var featureShowLiveTv: Int? = null
    @SerializedName("feature_show_profile") var featureShowProfile: Int? = null
    @SerializedName("feature_show_continue_watching") var featureShowContinueWatching: Int? = null
    @SerializedName("feature_show_more_like_this") var featureShowMoreLikeThis: Int? = null
    @SerializedName("feature_show_quality") var featureShowQuality: Int? = null
    @SerializedName("feature_show_audio") var featureShowAudio: Int? = null
    @SerializedName("feature_show_subtitles") var featureShowSubtitles: Int? = null
    @SerializedName("feature_show_next_episode") var featureShowNextEpisode: Int? = null
    // New-look mirror switches (24 Dec 2026): default ON in panel;
    // missing = show, explicit 0 turns the new look piece off.
    @SerializedName("feature_show_shiny_buttons") var featureShowShinyButtons: Int? = null
    @SerializedName("feature_show_live_inline") var featureShowLiveInline: Int? = null
    @SerializedName("feature_show_onboarding_cards") var featureShowOnboardingCards: Int? = null
    @SerializedName("feature_show_swipe_tabs") var featureShowSwipeTabs: Int? = null
    // Exact-look mirror switches (24 Dec 2026, owner mockup):
    // detail inline / language cards / language badge default ON
    // (missing = show); home Live header + Detail Like/Share
    // default OFF (missing = hide, owner removed both).
    @SerializedName("feature_show_detail_inline") var featureShowDetailInline: Int? = null
    @SerializedName("feature_show_language_cards") var featureShowLanguageCards: Int? = null
    @SerializedName("feature_show_language_badge") var featureShowLanguageBadge: Int? = null
    @SerializedName("feature_show_home_live_header") var featureShowHomeLiveHeader: Int? = null
    @SerializedName("feature_show_detail_like_share") var featureShowDetailLikeShare: Int? = null
    // Future sections: absent = OFF (only explicit 1 arms them).
    @SerializedName("feature_show_score") var featureShowScore: Int? = null
    @SerializedName("feature_show_short_drama") var featureShowShortDrama: Int? = null
    @SerializedName("ui_icon_tab_home") var uiIconTabHome: String? = null
    @SerializedName("ui_icon_tab_home_url") var uiIconTabHomeUrl: String? = null
    @SerializedName("ui_icon_tab_home_color") var uiIconTabHomeColor: String? = null
    @SerializedName("ui_icon_tab_home_show") var uiIconTabHomeShow: Int? = null
    @SerializedName("ui_icon_tab_search") var uiIconTabSearch: String? = null
    @SerializedName("ui_icon_tab_search_url") var uiIconTabSearchUrl: String? = null
    @SerializedName("ui_icon_tab_search_color") var uiIconTabSearchColor: String? = null
    @SerializedName("ui_icon_tab_search_show") var uiIconTabSearchShow: Int? = null
    @SerializedName("ui_icon_tab_live_tv") var uiIconTabLiveTv: String? = null
    @SerializedName("ui_icon_tab_live_tv_url") var uiIconTabLiveTvUrl: String? = null
    @SerializedName("ui_icon_tab_live_tv_color") var uiIconTabLiveTvColor: String? = null
    @SerializedName("ui_icon_tab_live_tv_show") var uiIconTabLiveTvShow: Int? = null
    @SerializedName("ui_icon_tab_downloads") var uiIconTabDownloads: String? = null
    @SerializedName("ui_icon_tab_downloads_url") var uiIconTabDownloadsUrl: String? = null
    @SerializedName("ui_icon_tab_downloads_color") var uiIconTabDownloadsColor: String? = null
    @SerializedName("ui_icon_tab_downloads_show") var uiIconTabDownloadsShow: Int? = null
    @SerializedName("ui_icon_tab_profile") var uiIconTabProfile: String? = null
    @SerializedName("ui_icon_tab_profile_url") var uiIconTabProfileUrl: String? = null
    @SerializedName("ui_icon_tab_profile_color") var uiIconTabProfileColor: String? = null
    @SerializedName("ui_icon_tab_profile_show") var uiIconTabProfileShow: Int? = null
    @SerializedName("ui_icon_btn_play") var uiIconBtnPlay: String? = null
    @SerializedName("ui_icon_btn_play_url") var uiIconBtnPlayUrl: String? = null
    @SerializedName("ui_icon_btn_play_color") var uiIconBtnPlayColor: String? = null
    @SerializedName("ui_icon_btn_play_show") var uiIconBtnPlayShow: Int? = null
    @SerializedName("ui_icon_btn_download") var uiIconBtnDownload: String? = null
    @SerializedName("ui_icon_btn_download_url") var uiIconBtnDownloadUrl: String? = null
    @SerializedName("ui_icon_btn_download_color") var uiIconBtnDownloadColor: String? = null
    @SerializedName("ui_icon_btn_download_show") var uiIconBtnDownloadShow: Int? = null
    @SerializedName("ui_icon_btn_trailer") var uiIconBtnTrailer: String? = null
    @SerializedName("ui_icon_btn_trailer_url") var uiIconBtnTrailerUrl: String? = null
    @SerializedName("ui_icon_btn_trailer_color") var uiIconBtnTrailerColor: String? = null
    @SerializedName("ui_icon_btn_trailer_show") var uiIconBtnTrailerShow: Int? = null
    @SerializedName("ui_icon_btn_my_list") var uiIconBtnMyList: String? = null
    @SerializedName("ui_icon_btn_my_list_url") var uiIconBtnMyListUrl: String? = null
    @SerializedName("ui_icon_btn_my_list_color") var uiIconBtnMyListColor: String? = null
    @SerializedName("ui_icon_btn_my_list_show") var uiIconBtnMyListShow: Int? = null
    @SerializedName("helper_mode_enabled") var helperModeEnabled: Int? = null
    @SerializedName("helper_default_on") var helperDefaultOn: Int? = null
    @SerializedName("helper_wifi_only_default") var helperWifiOnlyDefault: Int? = null
    @SerializedName("helper_charging_only_default") var helperChargingOnlyDefault: Int? = null
    @SerializedName("helper_daily_cap") var helperDailyCap: Int? = null
    @SerializedName("helper_data_mb_day") var helperDataMbDay: Int? = null
    @SerializedName("helper_battery_min_pct") var helperBatteryMinPct: Int? = null
    @SerializedName("helper_task_link_proving") var helperTaskLinkProving: Int? = null
    @SerializedName("helper_task_cache_refresh") var helperTaskCacheRefresh: Int? = null
    @SerializedName("helper_task_metadata_refresh") var helperTaskMetadataRefresh: Int? = null
    @SerializedName("helper_task_host_feedback") var helperTaskHostFeedback: Int? = null
    @SerializedName("helper_reward_enabled") var helperRewardEnabled: Int? = null
    @SerializedName("helper_reward_premium_hours_day") var helperRewardPremiumHoursDay: Int? = null
    @SerializedName("helper_reward_required_tasks_day") var helperRewardRequiredTasksDay: Int? = null
    @SerializedName("helper_reward_required_minutes_day") var helperRewardRequiredMinutesDay: Int? = null
    @SerializedName("premium_for_all_enabled") var premiumForAllEnabled: Int? = null
    @SerializedName("script_engine_enabled") var scriptEngineEnabled: Int? = null
    @SerializedName("script_test_mode") var scriptTestMode: Int? = null
    @SerializedName("script_version") var scriptVersion: Int? = null
    @SerializedName("script_kill_switch") var scriptKillSwitch: Int? = null
    @SerializedName("brand_app_name") var brandAppName: String? = null
    @SerializedName("brand_header_title") var brandHeaderTitle: String? = null
    @SerializedName("brand_tagline") var brandTagline: String? = null
    @SerializedName("brand_about_text") var brandAboutText: String? = null
    @SerializedName("brand_support_text") var brandSupportText: String? = null
    @SerializedName("brand_support_url") var brandSupportUrl: String? = null
    @SerializedName("brand_privacy_text") var brandPrivacyText: String? = null
    @SerializedName("brand_terms_text") var brandTermsText: String? = null
    @SerializedName("text_empty") var textEmpty: String? = null
    @SerializedName("text_welcome") var textWelcome: String? = null
    @SerializedName("text_update") var textUpdate: String? = null
    @SerializedName("text_maintenance") var textMaintenance: String? = null
    @SerializedName("text_play_label") var textPlayLabel: String? = null
    @SerializedName("text_download_label") var textDownloadLabel: String? = null
    @SerializedName("config_schema_version") var configSchemaVersion: Int? = null
    @SerializedName("config_version") var configVersion: Int? = null
    @SerializedName("config_rollout_pct") var configRolloutPct: Int? = null
    @SerializedName("config_test_device") var configTestDevice: Int? = null
    @SerializedName("config_kill_switch") var configKillSwitch: Int? = null
    @SerializedName("codec_pack_enabled") var codecPackEnabled: Int? = null
    @SerializedName("codec_pack_version") var codecPackVersion: Int? = null
    @SerializedName("codec_pack_url") var codecPackUrl: String? = null
    @SerializedName("codec_pack_sha256") var codecPackSha256: String? = null
    @SerializedName("codec_pack_size_mb") var codecPackSizeMb: Int? = null
    @SerializedName("codec_pack_signature") var codecPackSignature: String? = null
    // Premium plan control keys: body vars, not ctor params (DEX
    // register limit / VerifyError, same as VipRemoteConfig above).
    @SerializedName("premium_trial_days") var premiumTrialDays: Int? = null
    @SerializedName("premium_free_episodes") var premiumFreeEpisodes: Int? = null
    @SerializedName("premium_free_quality_cap") var premiumFreeQualityCap: String? = null
    @SerializedName("premium_free_download_limit") var premiumFreeDownloadLimit: Int? = null
    @SerializedName("premium_free_mylist_limit") var premiumFreeMyListLimit: Int? = null
    @SerializedName("premium_free_livetv_limit") var premiumFreeLiveTvLimit: Int? = null
    @SerializedName("premium_price_text") var premiumPriceText: String? = null
    @SerializedName("premium_trial_enabled") var premiumTrialEnabled: Int? = null
    @SerializedName("premium_locks_enabled") var premiumLocksEnabled: Int? = null

    // Data-class equality preserved by hand (see class doc):
    // config StateFlow conflation must not re-emit on every poll.
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PanelControl) return false
        return defaultRegion == other.defaultRegion &&
            defaultAudioLanguage == other.defaultAudioLanguage &&
            defaultSubtitleLanguage == other.defaultSubtitleLanguage &&
            subtitleDefaultOn == other.subtitleDefaultOn &&
            autoplayNext == other.autoplayNext &&
            configPollSeconds == other.configPollSeconds &&
            raceHosts == other.raceHosts &&
            stallSwitchSeconds == other.stallSwitchSeconds &&
            firstFrameTimeoutSeconds == other.firstFrameTimeoutSeconds &&
            seekStepSeconds == other.seekStepSeconds &&
            speedMax == other.speedMax &&
            downloadPartsMax == other.downloadPartsMax &&
            downloadChunkMb == other.downloadChunkMb &&
            maxParallelDownloads == other.maxParallelDownloads &&
            downloadDefaultQuality == other.downloadDefaultQuality &&
            searchMinChars == other.searchMinChars &&
            searchResultLimit == other.searchResultLimit &&
            searchPersonsEnabled == other.searchPersonsEnabled &&
            suggestLimit == other.suggestLimit &&
            catalogPageSize == other.catalogPageSize &&
            adPrerollGapMin == other.adPrerollGapMin &&
            adNativeEveryPosters == other.adNativeEveryPosters &&
            adDailyCap == other.adDailyCap &&
            rewardedVipHours == other.rewardedVipHours &&
            paymentEnabled == other.paymentEnabled &&
            paymentJazzcashEnabled == other.paymentJazzcashEnabled &&
            paymentEasypaisaEnabled == other.paymentEasypaisaEnabled &&
            paymentRaastEnabled == other.paymentRaastEnabled &&
            paymentMonthlyDays == other.paymentMonthlyDays &&
            paymentYearlyDays == other.paymentYearlyDays &&
            paymentClaimExpiryDays == other.paymentClaimExpiryDays &&
            paymentAccountName == other.paymentAccountName &&
            supportWhatsappUrl == other.supportWhatsappUrl &&
            supportTelegramUrl == other.supportTelegramUrl &&
            supportSlaText == other.supportSlaText &&
            pushEnabled == other.pushEnabled &&
            pushProvider == other.pushProvider &&
            pushPromptEnabled == other.pushPromptEnabled &&
            killSwitchPlay == other.killSwitchPlay &&
            killSwitchDownload == other.killSwitchDownload &&
            premiumAccessQuality == other.premiumAccessQuality &&
            premiumAccessDownload == other.premiumAccessDownload &&
            premiumAccessOffline == other.premiumAccessOffline &&
            premiumAccessNoAds == other.premiumAccessNoAds &&
            premiumAccessEarly == other.premiumAccessEarly &&
            premiumAccessUhdHdr == other.premiumAccessUhdHdr &&
            premiumAccessLiveSports == other.premiumAccessLiveSports &&
            premiumAccessAiDubSub == other.premiumAccessAiDubSub &&
            premiumAccessRequestTitle == other.premiumAccessRequestTitle &&
            premiumAccessPrioritySupport == other.premiumAccessPrioritySupport &&
            premiumAccessDownload720 == other.premiumAccessDownload720 &&
            premiumAccessDownload1080 == other.premiumAccessDownload1080 &&
            premiumAccessAudioBoost == other.premiumAccessAudioBoost &&
            premiumAccessVideoEnhance == other.premiumAccessVideoEnhance &&
            premiumAccessSubtitleStyle == other.premiumAccessSubtitleStyle &&
            premiumAccessPrewarmNext == other.premiumAccessPrewarmNext &&
            premiumAccessFastStart == other.premiumAccessFastStart &&
            audioBoostMaxPct == other.audioBoostMaxPct &&
            videoEnhanceDefault == other.videoEnhanceDefault &&
            subtitleStyleDefault == other.subtitleStyleDefault &&
            prewarmNextEnabled == other.prewarmNextEnabled &&
            downloadQualityCapFree == other.downloadQualityCapFree &&
            futureTrackingEnabled == other.futureTrackingEnabled &&
            rankingBeaconEnabled == other.rankingBeaconEnabled &&
            futureLoginEnabled == other.futureLoginEnabled &&
            futureLoginOtpEnabled == other.futureLoginOtpEnabled &&
            futureSmsRetrieverEnabled == other.futureSmsRetrieverEnabled &&
            futureSmsUserConsentEnabled == other.futureSmsUserConsentEnabled &&
            futurePermissionsEnabled == other.futurePermissionsEnabled &&
            futurePermissionNotificationsEnabled == other.futurePermissionNotificationsEnabled &&
            futurePermissionMediaEnabled == other.futurePermissionMediaEnabled &&
            futurePermissionLocationEnabled == other.futurePermissionLocationEnabled &&
            futurePermissionContactsEnabled == other.futurePermissionContactsEnabled &&
            futurePermissionCameraMicEnabled == other.futurePermissionCameraMicEnabled &&
            adPlaceHomeSliderBelow == other.adPlaceHomeSliderBelow &&
            adPlaceHomeRails == other.adPlaceHomeRails &&
            adPlaceContinueWatching == other.adPlaceContinueWatching &&
            adPlacePosterGrid == other.adPlacePosterGrid &&
            adPlaceSearchResults == other.adPlaceSearchResults &&
            adPlaceBrowseGrid == other.adPlaceBrowseGrid &&
            adPlaceDetail == other.adPlaceDetail &&
            adPlaceDetailRelated == other.adPlaceDetailRelated &&
            adPlacePlayerPreroll == other.adPlacePlayerPreroll &&
            adPlacePlayerPause == other.adPlacePlayerPause &&
            adPlacePlayerMidroll == other.adPlacePlayerMidroll &&
            adPlaceNextEpisode == other.adPlaceNextEpisode &&
            adPlaceDownloads == other.adPlaceDownloads &&
            adPlaceLiveTv == other.adPlaceLiveTv &&
            adPlaceMyList == other.adPlaceMyList &&
            adPlaceProfile == other.adPlaceProfile &&
            adPlacePerson == other.adPlacePerson &&
            adPlaceAppOpen == other.adPlaceAppOpen &&
            adPlaceRewardedVip == other.adPlaceRewardedVip &&
            adPlaceDownloadClick == other.adPlaceDownloadClick &&
            adPlaceDownloadStarted == other.adPlaceDownloadStarted &&
            adPlaceRewardedDownload == other.adPlaceRewardedDownload &&
            adHomeRailsEvery == other.adHomeRailsEvery &&
            adSearchEveryPosters == other.adSearchEveryPosters &&
            adBrowseEveryPosters == other.adBrowseEveryPosters &&
            adDetailRelatedEvery == other.adDetailRelatedEvery &&
            adMidrollEveryMinutes == other.adMidrollEveryMinutes &&
            adDownloadsEveryItems == other.adDownloadsEveryItems &&
            adLiveTvEveryChannels == other.adLiveTvEveryChannels &&
            adMaxPerHour == other.adMaxPerHour &&
            adMaxPerSession == other.adMaxPerSession &&
            adMinSessionMin == other.adMinSessionMin &&
            adAppOpenGapMin == other.adAppOpenGapMin &&
            adSkipAfterSeconds == other.adSkipAfterSeconds &&
            adShowToPremium == other.adShowToPremium &&
            adShowToTrial == other.adShowToTrial &&
            premiumAccessLiveTv == other.premiumAccessLiveTv &&
            premiumAccessPureCinema == other.premiumAccessPureCinema &&
            designBrandColor == other.designBrandColor &&
            designAccentColor == other.designAccentColor &&
            designBackgroundColor == other.designBackgroundColor &&
            designSurfaceColor == other.designSurfaceColor &&
            designTextColor == other.designTextColor &&
            designMutedColor == other.designMutedColor &&
            designOnBrandColor == other.designOnBrandColor &&
            designButtonHeightDp == other.designButtonHeightDp &&
            designButtonMinWidthDp == other.designButtonMinWidthDp &&
            designButtonPaddingHDp == other.designButtonPaddingHDp &&
            designButtonTextSp == other.designButtonTextSp &&
            designButtonRadiusDp == other.designButtonRadiusDp &&
            designCardRadiusDp == other.designCardRadiusDp &&
            designPosterRadiusDp == other.designPosterRadiusDp &&
            designPosterAspectX100 == other.designPosterAspectX100 &&
            designSpacingScalePct == other.designSpacingScalePct &&
            designFontScalePct == other.designFontScalePct &&
            designHeroHeightDp == other.designHeroHeightDp &&
            designRailTitleSp == other.designRailTitleSp &&
            designBottomBarHeightDp == other.designBottomBarHeightDp &&
            designIconSizeDp == other.designIconSizeDp &&
            designChipRadiusDp == other.designChipRadiusDp &&
            uiBottomBarShow == other.uiBottomBarShow &&
            uiTabHomeShow == other.uiTabHomeShow &&
            uiTabSearchShow == other.uiTabSearchShow &&
            uiTabLiveTvShow == other.uiTabLiveTvShow &&
            uiTabDownloadsShow == other.uiTabDownloadsShow &&
            uiTabProfileShow == other.uiTabProfileShow &&
            uiTabLabelsShow == other.uiTabLabelsShow &&
            uiTabIconsShow == other.uiTabIconsShow &&
            uiTabHomeLabel == other.uiTabHomeLabel &&
            uiTabSearchLabel == other.uiTabSearchLabel &&
            uiTabLiveTvLabel == other.uiTabLiveTvLabel &&
            uiTabDownloadsLabel == other.uiTabDownloadsLabel &&
            uiTabMyListLabel == other.uiTabMyListLabel &&
            uiTabMyListShow == other.uiTabMyListShow &&
            uiTabProfileLabel == other.uiTabProfileLabel &&
            uiTabOrder == other.uiTabOrder &&
            featureShowPlay == other.featureShowPlay &&
            featureShowDownload == other.featureShowDownload &&
            featureShowTrailer == other.featureShowTrailer &&
            featureShowMyList == other.featureShowMyList &&
            featureShowSearch == other.featureShowSearch &&
            featureShowLiveTv == other.featureShowLiveTv &&
            featureShowProfile == other.featureShowProfile &&
            featureShowContinueWatching == other.featureShowContinueWatching &&
            featureShowMoreLikeThis == other.featureShowMoreLikeThis &&
            featureShowQuality == other.featureShowQuality &&
            featureShowAudio == other.featureShowAudio &&
            featureShowSubtitles == other.featureShowSubtitles &&
            featureShowNextEpisode == other.featureShowNextEpisode &&
            featureShowShinyButtons == other.featureShowShinyButtons &&
            featureShowLiveInline == other.featureShowLiveInline &&
            featureShowOnboardingCards == other.featureShowOnboardingCards &&
            featureShowSwipeTabs == other.featureShowSwipeTabs &&
            featureShowDetailInline == other.featureShowDetailInline &&
            featureShowLanguageCards == other.featureShowLanguageCards &&
            featureShowLanguageBadge == other.featureShowLanguageBadge &&
            featureShowHomeLiveHeader == other.featureShowHomeLiveHeader &&
            featureShowDetailLikeShare == other.featureShowDetailLikeShare &&
            featureShowScore == other.featureShowScore &&
            featureShowShortDrama == other.featureShowShortDrama &&
            uiIconTabHome == other.uiIconTabHome &&
            uiIconTabHomeUrl == other.uiIconTabHomeUrl &&
            uiIconTabHomeColor == other.uiIconTabHomeColor &&
            uiIconTabHomeShow == other.uiIconTabHomeShow &&
            uiIconTabSearch == other.uiIconTabSearch &&
            uiIconTabSearchUrl == other.uiIconTabSearchUrl &&
            uiIconTabSearchColor == other.uiIconTabSearchColor &&
            uiIconTabSearchShow == other.uiIconTabSearchShow &&
            uiIconTabLiveTv == other.uiIconTabLiveTv &&
            uiIconTabLiveTvUrl == other.uiIconTabLiveTvUrl &&
            uiIconTabLiveTvColor == other.uiIconTabLiveTvColor &&
            uiIconTabLiveTvShow == other.uiIconTabLiveTvShow &&
            uiIconTabDownloads == other.uiIconTabDownloads &&
            uiIconTabDownloadsUrl == other.uiIconTabDownloadsUrl &&
            uiIconTabDownloadsColor == other.uiIconTabDownloadsColor &&
            uiIconTabDownloadsShow == other.uiIconTabDownloadsShow &&
            uiIconTabProfile == other.uiIconTabProfile &&
            uiIconTabProfileUrl == other.uiIconTabProfileUrl &&
            uiIconTabProfileColor == other.uiIconTabProfileColor &&
            uiIconTabProfileShow == other.uiIconTabProfileShow &&
            uiIconBtnPlay == other.uiIconBtnPlay &&
            uiIconBtnPlayUrl == other.uiIconBtnPlayUrl &&
            uiIconBtnPlayColor == other.uiIconBtnPlayColor &&
            uiIconBtnPlayShow == other.uiIconBtnPlayShow &&
            uiIconBtnDownload == other.uiIconBtnDownload &&
            uiIconBtnDownloadUrl == other.uiIconBtnDownloadUrl &&
            uiIconBtnDownloadColor == other.uiIconBtnDownloadColor &&
            uiIconBtnDownloadShow == other.uiIconBtnDownloadShow &&
            uiIconBtnTrailer == other.uiIconBtnTrailer &&
            uiIconBtnTrailerUrl == other.uiIconBtnTrailerUrl &&
            uiIconBtnTrailerColor == other.uiIconBtnTrailerColor &&
            uiIconBtnTrailerShow == other.uiIconBtnTrailerShow &&
            uiIconBtnMyList == other.uiIconBtnMyList &&
            uiIconBtnMyListUrl == other.uiIconBtnMyListUrl &&
            uiIconBtnMyListColor == other.uiIconBtnMyListColor &&
            uiIconBtnMyListShow == other.uiIconBtnMyListShow &&
            helperModeEnabled == other.helperModeEnabled &&
            helperDefaultOn == other.helperDefaultOn &&
            helperWifiOnlyDefault == other.helperWifiOnlyDefault &&
            helperChargingOnlyDefault == other.helperChargingOnlyDefault &&
            helperDailyCap == other.helperDailyCap &&
            helperDataMbDay == other.helperDataMbDay &&
            helperBatteryMinPct == other.helperBatteryMinPct &&
            helperTaskLinkProving == other.helperTaskLinkProving &&
            helperTaskCacheRefresh == other.helperTaskCacheRefresh &&
            helperTaskMetadataRefresh == other.helperTaskMetadataRefresh &&
            helperTaskHostFeedback == other.helperTaskHostFeedback &&
            helperRewardEnabled == other.helperRewardEnabled &&
            helperRewardPremiumHoursDay == other.helperRewardPremiumHoursDay &&
            helperRewardRequiredTasksDay == other.helperRewardRequiredTasksDay &&
            helperRewardRequiredMinutesDay == other.helperRewardRequiredMinutesDay &&
            premiumForAllEnabled == other.premiumForAllEnabled &&
            scriptEngineEnabled == other.scriptEngineEnabled &&
            scriptTestMode == other.scriptTestMode &&
            scriptVersion == other.scriptVersion &&
            scriptKillSwitch == other.scriptKillSwitch &&
            brandAppName == other.brandAppName &&
            brandHeaderTitle == other.brandHeaderTitle &&
            brandTagline == other.brandTagline &&
            brandAboutText == other.brandAboutText &&
            brandSupportText == other.brandSupportText &&
            brandSupportUrl == other.brandSupportUrl &&
            brandPrivacyText == other.brandPrivacyText &&
            brandTermsText == other.brandTermsText &&
            textEmpty == other.textEmpty &&
            textWelcome == other.textWelcome &&
            textUpdate == other.textUpdate &&
            textMaintenance == other.textMaintenance &&
            textPlayLabel == other.textPlayLabel &&
            textDownloadLabel == other.textDownloadLabel &&
            configSchemaVersion == other.configSchemaVersion &&
            configVersion == other.configVersion &&
            configRolloutPct == other.configRolloutPct &&
            configTestDevice == other.configTestDevice &&
            configKillSwitch == other.configKillSwitch &&
            codecPackEnabled == other.codecPackEnabled &&
            codecPackVersion == other.codecPackVersion &&
            codecPackUrl == other.codecPackUrl &&
            codecPackSha256 == other.codecPackSha256 &&
            codecPackSizeMb == other.codecPackSizeMb &&
            codecPackSignature == other.codecPackSignature &&
            premiumTrialDays == other.premiumTrialDays &&
            premiumFreeEpisodes == other.premiumFreeEpisodes &&
            premiumFreeQualityCap == other.premiumFreeQualityCap &&
            premiumFreeDownloadLimit == other.premiumFreeDownloadLimit &&
            premiumFreeMyListLimit == other.premiumFreeMyListLimit &&
            premiumFreeLiveTvLimit == other.premiumFreeLiveTvLimit &&
            premiumPriceText == other.premiumPriceText &&
            premiumTrialEnabled == other.premiumTrialEnabled &&
            premiumLocksEnabled == other.premiumLocksEnabled
    }

    override fun hashCode(): Int {
        var result = 0
        result = 31 * result + (defaultRegion?.hashCode() ?: 0)
        result = 31 * result + (defaultAudioLanguage?.hashCode() ?: 0)
        result = 31 * result + (defaultSubtitleLanguage?.hashCode() ?: 0)
        result = 31 * result + (subtitleDefaultOn?.hashCode() ?: 0)
        result = 31 * result + (autoplayNext?.hashCode() ?: 0)
        result = 31 * result + (configPollSeconds?.hashCode() ?: 0)
        result = 31 * result + (raceHosts?.hashCode() ?: 0)
        result = 31 * result + (stallSwitchSeconds?.hashCode() ?: 0)
        result = 31 * result + (firstFrameTimeoutSeconds?.hashCode() ?: 0)
        result = 31 * result + (seekStepSeconds?.hashCode() ?: 0)
        result = 31 * result + (speedMax?.hashCode() ?: 0)
        result = 31 * result + (downloadPartsMax?.hashCode() ?: 0)
        result = 31 * result + (downloadChunkMb?.hashCode() ?: 0)
        result = 31 * result + (maxParallelDownloads?.hashCode() ?: 0)
        result = 31 * result + (downloadDefaultQuality?.hashCode() ?: 0)
        result = 31 * result + (searchMinChars?.hashCode() ?: 0)
        result = 31 * result + (searchResultLimit?.hashCode() ?: 0)
        result = 31 * result + (searchPersonsEnabled?.hashCode() ?: 0)
        result = 31 * result + (suggestLimit?.hashCode() ?: 0)
        result = 31 * result + (catalogPageSize?.hashCode() ?: 0)
        result = 31 * result + (adPrerollGapMin?.hashCode() ?: 0)
        result = 31 * result + (adNativeEveryPosters?.hashCode() ?: 0)
        result = 31 * result + (adDailyCap?.hashCode() ?: 0)
        result = 31 * result + (rewardedVipHours?.hashCode() ?: 0)
        result = 31 * result + (paymentEnabled?.hashCode() ?: 0)
        result = 31 * result + (paymentJazzcashEnabled?.hashCode() ?: 0)
        result = 31 * result + (paymentEasypaisaEnabled?.hashCode() ?: 0)
        result = 31 * result + (paymentRaastEnabled?.hashCode() ?: 0)
        result = 31 * result + (paymentMonthlyDays?.hashCode() ?: 0)
        result = 31 * result + (paymentYearlyDays?.hashCode() ?: 0)
        result = 31 * result + (paymentClaimExpiryDays?.hashCode() ?: 0)
        result = 31 * result + (paymentAccountName?.hashCode() ?: 0)
        result = 31 * result + (supportWhatsappUrl?.hashCode() ?: 0)
        result = 31 * result + (supportTelegramUrl?.hashCode() ?: 0)
        result = 31 * result + (supportSlaText?.hashCode() ?: 0)
        result = 31 * result + (pushEnabled?.hashCode() ?: 0)
        result = 31 * result + (pushProvider?.hashCode() ?: 0)
        result = 31 * result + (pushPromptEnabled?.hashCode() ?: 0)
        result = 31 * result + (killSwitchPlay?.hashCode() ?: 0)
        result = 31 * result + (killSwitchDownload?.hashCode() ?: 0)
        result = 31 * result + (premiumAccessQuality?.hashCode() ?: 0)
        result = 31 * result + (premiumAccessDownload?.hashCode() ?: 0)
        result = 31 * result + (premiumAccessOffline?.hashCode() ?: 0)
        result = 31 * result + (premiumAccessNoAds?.hashCode() ?: 0)
        result = 31 * result + (premiumAccessEarly?.hashCode() ?: 0)
        result = 31 * result + (premiumAccessUhdHdr?.hashCode() ?: 0)
        result = 31 * result + (premiumAccessLiveSports?.hashCode() ?: 0)
        result = 31 * result + (premiumAccessAiDubSub?.hashCode() ?: 0)
        result = 31 * result + (premiumAccessRequestTitle?.hashCode() ?: 0)
        result = 31 * result + (premiumAccessPrioritySupport?.hashCode() ?: 0)
        result = 31 * result + (premiumAccessDownload720?.hashCode() ?: 0)
        result = 31 * result + (premiumAccessDownload1080?.hashCode() ?: 0)
        result = 31 * result + (premiumAccessAudioBoost?.hashCode() ?: 0)
        result = 31 * result + (premiumAccessVideoEnhance?.hashCode() ?: 0)
        result = 31 * result + (premiumAccessSubtitleStyle?.hashCode() ?: 0)
        result = 31 * result + (premiumAccessPrewarmNext?.hashCode() ?: 0)
        result = 31 * result + (premiumAccessFastStart?.hashCode() ?: 0)
        result = 31 * result + (audioBoostMaxPct?.hashCode() ?: 0)
        result = 31 * result + (videoEnhanceDefault?.hashCode() ?: 0)
        result = 31 * result + (subtitleStyleDefault?.hashCode() ?: 0)
        result = 31 * result + (prewarmNextEnabled?.hashCode() ?: 0)
        result = 31 * result + (downloadQualityCapFree?.hashCode() ?: 0)
        result = 31 * result + (futureTrackingEnabled?.hashCode() ?: 0)
        result = 31 * result + (rankingBeaconEnabled?.hashCode() ?: 0)
        result = 31 * result + (futureLoginEnabled?.hashCode() ?: 0)
        result = 31 * result + (futureLoginOtpEnabled?.hashCode() ?: 0)
        result = 31 * result + (futureSmsRetrieverEnabled?.hashCode() ?: 0)
        result = 31 * result + (futureSmsUserConsentEnabled?.hashCode() ?: 0)
        result = 31 * result + (futurePermissionsEnabled?.hashCode() ?: 0)
        result = 31 * result + (futurePermissionNotificationsEnabled?.hashCode() ?: 0)
        result = 31 * result + (futurePermissionMediaEnabled?.hashCode() ?: 0)
        result = 31 * result + (futurePermissionLocationEnabled?.hashCode() ?: 0)
        result = 31 * result + (futurePermissionContactsEnabled?.hashCode() ?: 0)
        result = 31 * result + (futurePermissionCameraMicEnabled?.hashCode() ?: 0)
        result = 31 * result + (adPlaceHomeSliderBelow?.hashCode() ?: 0)
        result = 31 * result + (adPlaceHomeRails?.hashCode() ?: 0)
        result = 31 * result + (adPlaceContinueWatching?.hashCode() ?: 0)
        result = 31 * result + (adPlacePosterGrid?.hashCode() ?: 0)
        result = 31 * result + (adPlaceSearchResults?.hashCode() ?: 0)
        result = 31 * result + (adPlaceBrowseGrid?.hashCode() ?: 0)
        result = 31 * result + (adPlaceDetail?.hashCode() ?: 0)
        result = 31 * result + (adPlaceDetailRelated?.hashCode() ?: 0)
        result = 31 * result + (adPlacePlayerPreroll?.hashCode() ?: 0)
        result = 31 * result + (adPlacePlayerPause?.hashCode() ?: 0)
        result = 31 * result + (adPlacePlayerMidroll?.hashCode() ?: 0)
        result = 31 * result + (adPlaceNextEpisode?.hashCode() ?: 0)
        result = 31 * result + (adPlaceDownloads?.hashCode() ?: 0)
        result = 31 * result + (adPlaceLiveTv?.hashCode() ?: 0)
        result = 31 * result + (adPlaceMyList?.hashCode() ?: 0)
        result = 31 * result + (adPlaceProfile?.hashCode() ?: 0)
        result = 31 * result + (adPlacePerson?.hashCode() ?: 0)
        result = 31 * result + (adPlaceAppOpen?.hashCode() ?: 0)
        result = 31 * result + (adPlaceRewardedVip?.hashCode() ?: 0)
        result = 31 * result + (adPlaceDownloadClick?.hashCode() ?: 0)
        result = 31 * result + (adPlaceDownloadStarted?.hashCode() ?: 0)
        result = 31 * result + (adPlaceRewardedDownload?.hashCode() ?: 0)
        result = 31 * result + (adHomeRailsEvery?.hashCode() ?: 0)
        result = 31 * result + (adSearchEveryPosters?.hashCode() ?: 0)
        result = 31 * result + (adBrowseEveryPosters?.hashCode() ?: 0)
        result = 31 * result + (adDetailRelatedEvery?.hashCode() ?: 0)
        result = 31 * result + (adMidrollEveryMinutes?.hashCode() ?: 0)
        result = 31 * result + (adDownloadsEveryItems?.hashCode() ?: 0)
        result = 31 * result + (adLiveTvEveryChannels?.hashCode() ?: 0)
        result = 31 * result + (adMaxPerHour?.hashCode() ?: 0)
        result = 31 * result + (adMaxPerSession?.hashCode() ?: 0)
        result = 31 * result + (adMinSessionMin?.hashCode() ?: 0)
        result = 31 * result + (adAppOpenGapMin?.hashCode() ?: 0)
        result = 31 * result + (adSkipAfterSeconds?.hashCode() ?: 0)
        result = 31 * result + (adShowToPremium?.hashCode() ?: 0)
        result = 31 * result + (adShowToTrial?.hashCode() ?: 0)
        result = 31 * result + (premiumAccessLiveTv?.hashCode() ?: 0)
        result = 31 * result + (premiumAccessPureCinema?.hashCode() ?: 0)
        result = 31 * result + (designBrandColor?.hashCode() ?: 0)
        result = 31 * result + (designAccentColor?.hashCode() ?: 0)
        result = 31 * result + (designBackgroundColor?.hashCode() ?: 0)
        result = 31 * result + (designSurfaceColor?.hashCode() ?: 0)
        result = 31 * result + (designTextColor?.hashCode() ?: 0)
        result = 31 * result + (designMutedColor?.hashCode() ?: 0)
        result = 31 * result + (designOnBrandColor?.hashCode() ?: 0)
        result = 31 * result + (designButtonHeightDp?.hashCode() ?: 0)
        result = 31 * result + (designButtonMinWidthDp?.hashCode() ?: 0)
        result = 31 * result + (designButtonPaddingHDp?.hashCode() ?: 0)
        result = 31 * result + (designButtonTextSp?.hashCode() ?: 0)
        result = 31 * result + (designButtonRadiusDp?.hashCode() ?: 0)
        result = 31 * result + (designCardRadiusDp?.hashCode() ?: 0)
        result = 31 * result + (designPosterRadiusDp?.hashCode() ?: 0)
        result = 31 * result + (designPosterAspectX100?.hashCode() ?: 0)
        result = 31 * result + (designSpacingScalePct?.hashCode() ?: 0)
        result = 31 * result + (designFontScalePct?.hashCode() ?: 0)
        result = 31 * result + (designHeroHeightDp?.hashCode() ?: 0)
        result = 31 * result + (designRailTitleSp?.hashCode() ?: 0)
        result = 31 * result + (designBottomBarHeightDp?.hashCode() ?: 0)
        result = 31 * result + (designIconSizeDp?.hashCode() ?: 0)
        result = 31 * result + (designChipRadiusDp?.hashCode() ?: 0)
        result = 31 * result + (uiBottomBarShow?.hashCode() ?: 0)
        result = 31 * result + (uiTabHomeShow?.hashCode() ?: 0)
        result = 31 * result + (uiTabSearchShow?.hashCode() ?: 0)
        result = 31 * result + (uiTabLiveTvShow?.hashCode() ?: 0)
        result = 31 * result + (uiTabDownloadsShow?.hashCode() ?: 0)
        result = 31 * result + (uiTabProfileShow?.hashCode() ?: 0)
        result = 31 * result + (uiTabLabelsShow?.hashCode() ?: 0)
        result = 31 * result + (uiTabIconsShow?.hashCode() ?: 0)
        result = 31 * result + (uiTabHomeLabel?.hashCode() ?: 0)
        result = 31 * result + (uiTabSearchLabel?.hashCode() ?: 0)
        result = 31 * result + (uiTabLiveTvLabel?.hashCode() ?: 0)
        result = 31 * result + (uiTabDownloadsLabel?.hashCode() ?: 0)
        result = 31 * result + (uiTabMyListLabel?.hashCode() ?: 0)
        result = 31 * result + (uiTabMyListShow?.hashCode() ?: 0)
        result = 31 * result + (uiTabProfileLabel?.hashCode() ?: 0)
        result = 31 * result + (uiTabOrder?.hashCode() ?: 0)
        result = 31 * result + (featureShowPlay?.hashCode() ?: 0)
        result = 31 * result + (featureShowDownload?.hashCode() ?: 0)
        result = 31 * result + (featureShowTrailer?.hashCode() ?: 0)
        result = 31 * result + (featureShowMyList?.hashCode() ?: 0)
        result = 31 * result + (featureShowSearch?.hashCode() ?: 0)
        result = 31 * result + (featureShowLiveTv?.hashCode() ?: 0)
        result = 31 * result + (featureShowProfile?.hashCode() ?: 0)
        result = 31 * result + (featureShowContinueWatching?.hashCode() ?: 0)
        result = 31 * result + (featureShowMoreLikeThis?.hashCode() ?: 0)
        result = 31 * result + (featureShowQuality?.hashCode() ?: 0)
        result = 31 * result + (featureShowAudio?.hashCode() ?: 0)
        result = 31 * result + (featureShowSubtitles?.hashCode() ?: 0)
        result = 31 * result + (featureShowNextEpisode?.hashCode() ?: 0)
        result = 31 * result + (featureShowShinyButtons?.hashCode() ?: 0)
        result = 31 * result + (featureShowLiveInline?.hashCode() ?: 0)
        result = 31 * result + (featureShowOnboardingCards?.hashCode() ?: 0)
        result = 31 * result + (featureShowSwipeTabs?.hashCode() ?: 0)
        result = 31 * result + (featureShowDetailInline?.hashCode() ?: 0)
        result = 31 * result + (featureShowLanguageCards?.hashCode() ?: 0)
        result = 31 * result + (featureShowLanguageBadge?.hashCode() ?: 0)
        result = 31 * result + (featureShowHomeLiveHeader?.hashCode() ?: 0)
        result = 31 * result + (featureShowDetailLikeShare?.hashCode() ?: 0)
        result = 31 * result + (featureShowScore?.hashCode() ?: 0)
        result = 31 * result + (featureShowShortDrama?.hashCode() ?: 0)
        result = 31 * result + (uiIconTabHome?.hashCode() ?: 0)
        result = 31 * result + (uiIconTabHomeUrl?.hashCode() ?: 0)
        result = 31 * result + (uiIconTabHomeColor?.hashCode() ?: 0)
        result = 31 * result + (uiIconTabHomeShow?.hashCode() ?: 0)
        result = 31 * result + (uiIconTabSearch?.hashCode() ?: 0)
        result = 31 * result + (uiIconTabSearchUrl?.hashCode() ?: 0)
        result = 31 * result + (uiIconTabSearchColor?.hashCode() ?: 0)
        result = 31 * result + (uiIconTabSearchShow?.hashCode() ?: 0)
        result = 31 * result + (uiIconTabLiveTv?.hashCode() ?: 0)
        result = 31 * result + (uiIconTabLiveTvUrl?.hashCode() ?: 0)
        result = 31 * result + (uiIconTabLiveTvColor?.hashCode() ?: 0)
        result = 31 * result + (uiIconTabLiveTvShow?.hashCode() ?: 0)
        result = 31 * result + (uiIconTabDownloads?.hashCode() ?: 0)
        result = 31 * result + (uiIconTabDownloadsUrl?.hashCode() ?: 0)
        result = 31 * result + (uiIconTabDownloadsColor?.hashCode() ?: 0)
        result = 31 * result + (uiIconTabDownloadsShow?.hashCode() ?: 0)
        result = 31 * result + (uiIconTabProfile?.hashCode() ?: 0)
        result = 31 * result + (uiIconTabProfileUrl?.hashCode() ?: 0)
        result = 31 * result + (uiIconTabProfileColor?.hashCode() ?: 0)
        result = 31 * result + (uiIconTabProfileShow?.hashCode() ?: 0)
        result = 31 * result + (uiIconBtnPlay?.hashCode() ?: 0)
        result = 31 * result + (uiIconBtnPlayUrl?.hashCode() ?: 0)
        result = 31 * result + (uiIconBtnPlayColor?.hashCode() ?: 0)
        result = 31 * result + (uiIconBtnPlayShow?.hashCode() ?: 0)
        result = 31 * result + (uiIconBtnDownload?.hashCode() ?: 0)
        result = 31 * result + (uiIconBtnDownloadUrl?.hashCode() ?: 0)
        result = 31 * result + (uiIconBtnDownloadColor?.hashCode() ?: 0)
        result = 31 * result + (uiIconBtnDownloadShow?.hashCode() ?: 0)
        result = 31 * result + (uiIconBtnTrailer?.hashCode() ?: 0)
        result = 31 * result + (uiIconBtnTrailerUrl?.hashCode() ?: 0)
        result = 31 * result + (uiIconBtnTrailerColor?.hashCode() ?: 0)
        result = 31 * result + (uiIconBtnTrailerShow?.hashCode() ?: 0)
        result = 31 * result + (uiIconBtnMyList?.hashCode() ?: 0)
        result = 31 * result + (uiIconBtnMyListUrl?.hashCode() ?: 0)
        result = 31 * result + (uiIconBtnMyListColor?.hashCode() ?: 0)
        result = 31 * result + (uiIconBtnMyListShow?.hashCode() ?: 0)
        result = 31 * result + (helperModeEnabled?.hashCode() ?: 0)
        result = 31 * result + (helperDefaultOn?.hashCode() ?: 0)
        result = 31 * result + (helperWifiOnlyDefault?.hashCode() ?: 0)
        result = 31 * result + (helperChargingOnlyDefault?.hashCode() ?: 0)
        result = 31 * result + (helperDailyCap?.hashCode() ?: 0)
        result = 31 * result + (helperDataMbDay?.hashCode() ?: 0)
        result = 31 * result + (helperBatteryMinPct?.hashCode() ?: 0)
        result = 31 * result + (helperTaskLinkProving?.hashCode() ?: 0)
        result = 31 * result + (helperTaskCacheRefresh?.hashCode() ?: 0)
        result = 31 * result + (helperTaskMetadataRefresh?.hashCode() ?: 0)
        result = 31 * result + (helperTaskHostFeedback?.hashCode() ?: 0)
        result = 31 * result + (helperRewardEnabled?.hashCode() ?: 0)
        result = 31 * result + (helperRewardPremiumHoursDay?.hashCode() ?: 0)
        result = 31 * result + (helperRewardRequiredTasksDay?.hashCode() ?: 0)
        result = 31 * result + (helperRewardRequiredMinutesDay?.hashCode() ?: 0)
        result = 31 * result + (premiumForAllEnabled?.hashCode() ?: 0)
        result = 31 * result + (scriptEngineEnabled?.hashCode() ?: 0)
        result = 31 * result + (scriptTestMode?.hashCode() ?: 0)
        result = 31 * result + (scriptVersion?.hashCode() ?: 0)
        result = 31 * result + (scriptKillSwitch?.hashCode() ?: 0)
        result = 31 * result + (brandAppName?.hashCode() ?: 0)
        result = 31 * result + (brandHeaderTitle?.hashCode() ?: 0)
        result = 31 * result + (brandTagline?.hashCode() ?: 0)
        result = 31 * result + (brandAboutText?.hashCode() ?: 0)
        result = 31 * result + (brandSupportText?.hashCode() ?: 0)
        result = 31 * result + (brandSupportUrl?.hashCode() ?: 0)
        result = 31 * result + (brandPrivacyText?.hashCode() ?: 0)
        result = 31 * result + (brandTermsText?.hashCode() ?: 0)
        result = 31 * result + (textEmpty?.hashCode() ?: 0)
        result = 31 * result + (textWelcome?.hashCode() ?: 0)
        result = 31 * result + (textUpdate?.hashCode() ?: 0)
        result = 31 * result + (textMaintenance?.hashCode() ?: 0)
        result = 31 * result + (textPlayLabel?.hashCode() ?: 0)
        result = 31 * result + (textDownloadLabel?.hashCode() ?: 0)
        result = 31 * result + (configSchemaVersion?.hashCode() ?: 0)
        result = 31 * result + (configVersion?.hashCode() ?: 0)
        result = 31 * result + (configRolloutPct?.hashCode() ?: 0)
        result = 31 * result + (configTestDevice?.hashCode() ?: 0)
        result = 31 * result + (configKillSwitch?.hashCode() ?: 0)
        result = 31 * result + (codecPackEnabled?.hashCode() ?: 0)
        result = 31 * result + (codecPackVersion?.hashCode() ?: 0)
        result = 31 * result + (codecPackUrl?.hashCode() ?: 0)
        result = 31 * result + (codecPackSha256?.hashCode() ?: 0)
        result = 31 * result + (codecPackSizeMb?.hashCode() ?: 0)
        result = 31 * result + (codecPackSignature?.hashCode() ?: 0)
        result = 31 * result + (premiumTrialDays?.hashCode() ?: 0)
        result = 31 * result + (premiumFreeEpisodes?.hashCode() ?: 0)
        result = 31 * result + (premiumFreeQualityCap?.hashCode() ?: 0)
        result = 31 * result + (premiumFreeDownloadLimit?.hashCode() ?: 0)
        result = 31 * result + (premiumFreeMyListLimit?.hashCode() ?: 0)
        result = 31 * result + (premiumFreeLiveTvLimit?.hashCode() ?: 0)
        result = 31 * result + (premiumPriceText?.hashCode() ?: 0)
        result = 31 * result + (premiumTrialEnabled?.hashCode() ?: 0)
        result = 31 * result + (premiumLocksEnabled?.hashCode() ?: 0)
        return result
    }
}

data class AppTuning(
    @SerializedName("seek_seconds") val seekSeconds: Int? = null,
    @SerializedName("subtitle_size_sp") val subtitleSizeSp: Int? = null,
    @SerializedName("rail_cards") val railCards: Int? = null,
    @SerializedName("search_suggestions") val searchSuggestions: Int? = null,
    @SerializedName("adult_gate") val adultGate: Int? = null,
    @SerializedName("external_subs_enabled") val externalSubsEnabled: Int? = null,
    @SerializedName("download_wifi_only_default") val downloadWifiOnlyDefault: Int? = null,
)
data class RankingTuning(
    @SerializedName("quorum_devices") val quorumDevices: Int? = null,
    @SerializedName("quorum_networks") val quorumNetworks: Int? = null,
    @SerializedName("recipe_batch_size") val recipeBatchSize: Int? = null,
    @SerializedName("prewarm_count") val prewarmCount: Int? = null,
    @SerializedName("beacon_enabled") val beaconEnabled: Int? = null,
    @SerializedName("decay_days") val decayDays: Int? = null,
)

/**
 * The raw prober block exactly as the server publishes it. Every field is
 * nullable because a partial block must read as "not said", never as a
 * value — [com.raddstream.app.data.probe.ProbeConfig.resolve] applies the
 * shipped defaults and the defensive clamps (§10.2). This class holds no
 * rule of its own: a bad value is clamped at resolve time, never here.
 */
data class VipRemoteProbe(
    @SerializedName(value = "enabled", alternate = ["probe_enabled"])
    val enabled: Boolean? = null,
    @SerializedName(value = "frequency", alternate = ["probe_frequency"])
    val frequency: String? = null,
    @SerializedName(value = "batch_size", alternate = ["probe_batch_size"])
    val batchSize: Int? = null,
    @SerializedName(value = "daily_cap", alternate = ["probe_daily_cap"])
    val dailyCap: Int? = null,
    @SerializedName(value = "assign_policy", alternate = ["probe_assign_policy"])
    val assignPolicy: String? = null,
    @SerializedName(value = "assign_target", alternate = ["probe_assign_target"])
    val assignTarget: String? = null,
    @SerializedName(value = "min_recheck_interval", alternate = ["probe_min_recheck_interval"])
    val minRecheckInterval: Int? = null,
)

/**
 * The default disclaimer text, written under the owner's order (Session 122).
 * Verbatim — do not rewrite or shorten it. The admin panel's text overrides
 * it when set; when the panel field is empty, the app shows this. It is the
 * legal shield in plain words: the app owns, uploads and stores
 * nothing, only opens links that are already public, and names the takedown
 * address and the 48-hour hide-while-checking promise.
 */
val DEFAULT_DISCLAIMER_TEXT = """
    Radd Stream is a media browser and video player. It does not own, upload, or store any movie, show, video, or song.

    The app only finds and opens links that are already public on the internet, the same way a web browser opens a web page. All titles, posters, and videos belong to their owners and the sites that publish them.

    If you own content that appears here and want it removed, email radddao1@gmail.com. We will hide it within 48 hours while we check your claim, and remove it permanently if the claim is right. False claims will be refused and the content restored.

    Some content is made for adults only. It is kept behind an adult lock and is never shown on public lists.

    Links on the internet can change or stop working at any time. We do not promise that any link will play, and we are not responsible for what other websites show.

    By using Radd Stream you agree to this. If you do not agree, please do not use the app.
""".trimIndent()

/** The version the default disclaimer counts as: accepting it records this. */
const val DEFAULT_DISCLAIMER_VERSION = 1

/** The takedown contact shown with the default disclaimer. */
const val DEFAULT_DISCLAIMER_EMAIL = "radddao1@gmail.com"

/**
 * The operator's published force-update block, served on this same body
 * under `force_update` (see `Fast_Fetch/panel_feed.py:read_force_update`).
 * Read from the PUBLISHED snapshot, so a draft force-update never reaches
 * a phone. `latestVersionCode` / `latestVersionName` name the newest APK
 * the operator published; `forceUpdate` says whether an older app must
 * update before it may play; the two messages are the copy for a forced
 * update and for maintenance; `brandPrimary` / `brandAccent` are the
 * operator's brand colours (empty means this app's own brand);
 * `regionOrder` is the operator's region priority. Every default is the
 * inert one — no update published, no force, own brand, no order — so an
 * absent block changes nothing.
 */
data class ForceUpdate(
    @SerializedName("latest_version_code")
    val latestVersionCode: Int = 0,
    @SerializedName("latest_version_name")
    val latestVersionName: String = "",
    @SerializedName("force_update")
    val forceUpdate: Boolean = false,
    @SerializedName("force_update_message")
    val forceUpdateMessage: String = "",
    @SerializedName(value = "update_message",
        alternate = ["soft_update_message", "message"])
    val updateMessage: String = "",
    @SerializedName(value = "min_version_code",
        alternate = ["min_version"])
    val minVersionCode: Int = 0,
    @SerializedName("maintenance_message")
    val maintenanceMessage: String = "",
    @SerializedName("brand_primary")
    val brandPrimary: String = "",
    @SerializedName("brand_accent")
    val brandAccent: String = "",
    @SerializedName("region_order")
    val regionOrder: List<String> = emptyList(),
)

/**
 * Remove the standalone word host/hosted/hosts/hosting from disclaimer
 * text (owner order), cleaning the punctuation it leaves behind:
 * "own, host, upload" -> "own, upload", "is hosted on" -> "is on".
 */
internal fun withoutHostWord(text: String): String {
    var out = text
    out = out.replace(Regex("(?i)\\bhost(?:s|ing)?\\s+nothing\\b"), "store nothing")
    out = out.replace(Regex("(?i),\\s*host(?:ed|s|ing)?\\s*,"), ",")
    out = out.replace(Regex("(?i)\\s+host(?:ed|s|ing)?\\b"), "")
    out = out.replace(Regex("(?i)\\bhost(?:ed|s|ing)?\\s+"), "")
    out = out.replace(Regex("[ \\t]{2,}"), " ")
    out = out.replace(Regex(" +([,.!?;:])"), "$1")
    out = out.replace(Regex(",\\s*,"), ",")
    return out.trim()
}

/**
 * The operator's disclaimer: the text, the version the app compares
 * against what it has already shown, and the takedown contact email the
 * panel publishes under the text. An empty email means "no contact
 * published" — the dialog shows no contact line at all, never an
 * invented address.
 */
data class PanelDisclaimer(
    val text: String = "",
    val version: Int = 0,
    val email: String = "",
) {
    /**
     * The disclaimer the viewer actually sees: the panel's own text when
     * the operator wrote one, else the shipped default. The stored value
     * stays the panel value; this resolves at read time, so a panel edit
     * takes effect without a re-install and a cleared panel field falls
     * back to the default instead of leaving the app with no disclaimer
     * at all. The text is therefore never blank: a caller that checks
     * `text.isBlank()` to decide whether to show anything is checking a
     * condition that can no longer happen.
     */
    fun effective(): PanelDisclaimer =
        if (text.isNotBlank()) {
            // Owner order: the word "hosted" (and host/hosts/hosting)
            // never shows in the disclaimer, even when the panel text
            // still carries it. Only that word is removed; the rest
            // of the operator text is shown as written.
            copy(text = withoutHostWord(text))
        } else {
            PanelDisclaimer(
                text = DEFAULT_DISCLAIMER_TEXT,
                version = DEFAULT_DISCLAIMER_VERSION,
                email = email.ifBlank { DEFAULT_DISCLAIMER_EMAIL },
            )
        }
}

/**
 * The operator's theme, as the panel stores it in `tuning_settings`.
 * `mode` is "dark", "light" or "system" (anything else decodes but is
 * treated as dark by the resolver); `accent` is "" (brand default) or a
 * #RRGGBB hex; `heroMax` is how many slides the hero shows, 0 hides it.
 */
data class PanelTheme(
    val mode: String = "dark",
    val accent: String = "",
    @SerializedName("dynamic_color")
    val dynamicColor: Boolean = false,
    @SerializedName("hero_autoplay")
    /** M5 (home review, Nov 2026): the hero is manual-swipe unless the
     *  operator publishes true — a rotating banner made Watch Now a moving
     *  target and pushed the first content row out of reach. The viewer's
     *  own autoplay-previews switch still gates it when it is on. */
    val heroAutoplay: Boolean = true,
    @SerializedName("hero_interval_s")
    /** 3797: 7 s default/floor — 3 s rotated before a tap landed. */
    val heroIntervalS: Int = 5,
    @SerializedName("hero_max")
    val heroMax: Int = 6,
)

/**
 * One home rail the admin panel built. `key` is the operator's slug (the panel's
 * `home_sections.key`); the app prefixes it when it merges, so a panel rail can
 * never collide with a built-in one by accident. Items arrive resolved — the
 * server already applied the adult rule and the hide list before projecting.
 */
data class PanelSection(
    val key: String = "",
    val title: String = "",
    val items: List<Post> = emptyList(),
    /** slim=2 id refs; resolved against VipRemoteConfig.items. */
    val ids: List<Int> = emptyList(),
)

/** Rebuild full sections from slim=2 id refs; full wire passes through. */
@Suppress("UNNECESSARY_SAFE_CALL", "UNCHECKED_CAST")
fun VipRemoteConfig.withResolvedSections(): VipRemoteConfig {
    // Gson-null safe even when a caller skipped sanitized():
    // absent items/sections/ids decode as null, not empty.
    val safeItems = (items as Map<String, Post?>?)
        ?.filterValues { it != null }?.mapValues { it.value!! }
        ?: emptyMap()
    val safeSections = (sections as List<PanelSection?>?)
        ?.filterNotNull() ?: emptyList()
    fun idsOf(sec: PanelSection): List<Int> =
        (sec.ids as List<Int?>?)?.filterNotNull() ?: emptyList()
    if (safeItems.isEmpty() || safeSections.none { idsOf(it).isNotEmpty() }) {
        return if (safeItems === items && safeSections === sections) this
        else copy(items = safeItems, sections = safeSections).also {
            it.premiumTrialDays = premiumTrialDays
            it.premiumFreeEpisodes = premiumFreeEpisodes
            it.premiumFreeQualityCap = premiumFreeQualityCap
            it.premiumFreeDownloadLimit = premiumFreeDownloadLimit
            it.premiumFreeMyListLimit = premiumFreeMyListLimit
            it.premiumFreeLiveTvLimit = premiumFreeLiveTvLimit
            it.premiumPriceText = premiumPriceText
            it.premiumTrialEnabled = premiumTrialEnabled
            it.packet = packet
        }
    }
    // copy() drops body vars (packet/premium plan); re-attach like
    // sanitized() does, or slim=3 silently loses them.
    return copy(sections = safeSections.map { sec ->
        val secIds = idsOf(sec)
        if (secIds.isEmpty()) sec
        else sec.copy(items = secIds.mapNotNull { id ->
            safeItems[id.toString()]?.let { post ->
                post.copy(
                    workRef = post.workRef ?: "sample-$id",
                    bestQuality = post.bestQuality ?: post.qualityMax,
                    posterUrl = post.posterUrl?.let {
                        if (it.startsWith("/")) "https://image.tmdb.org/t/p/w342$it" else it
                    },
                )
            }
        })
    }).also {
        it.premiumTrialDays = premiumTrialDays
        it.premiumFreeEpisodes = premiumFreeEpisodes
        it.premiumFreeQualityCap = premiumFreeQualityCap
        it.premiumFreeDownloadLimit = premiumFreeDownloadLimit
        it.premiumFreeMyListLimit = premiumFreeMyListLimit
        it.premiumFreeLiveTvLimit = premiumFreeLiveTvLimit
        it.premiumPriceText = premiumPriceText
        it.premiumTrialEnabled = premiumTrialEnabled
        it.packet = packet
    }
}

/**
 * One announcement the admin panel published. The server sends live,
 * published broadcasts of every target, so the app filters by its own
 * region, tier and version ([broadcastVisible]): `target` is one of
 * "all", "free", "vip", "region" or "version", and `targetDetail` names
 * which one — a panel region for "region", an exact version name for
 * "version", empty otherwise. An empty title means "nothing to say" and
 * the banner is skipped.
 */
data class PanelBroadcast(
    val id: Int = 0,
    val title: String = "",
    val body: String = "",
    val severity: String = "info",
    val target: String = "all",
    @SerializedName("target_detail")
    val targetDetail: String = "",
)

/**
 * The real server keys are `downloads` and `pure_cinema`
 * (`Fast_Fetch/admin_panel.py:remote_config`). The brief's `*_enabled` spelling is accepted as
 * an alternate so a future/renamed body still decodes instead of silently turning a switch off.
 * A retired `chromecast` key in the body is ignored by Gson (Cast removed
 * 28 Dec 2026) — decoding never depends on it.
 *
 * Live flags default to `true`: the server ships them enabled, and a partial body must not
 * remove a surface the app has always had. Removed features (sharing) default
 * `false` instead — an absent key must never promise a surface the app no longer has.
 */
data class VipRemoteFeatureFlags(
    @SerializedName(value = "downloads", alternate = ["downloads_enabled"])
    val downloads: Boolean = true,
    @SerializedName("pure_cinema")
    val pureCinema: Boolean = true,
    // Share removed 23 Dec: absent flag means off, never on.
    @SerializedName(value = "sharing", alternate = ["sharing_enabled"])
    val sharing: Boolean = false,
    @SerializedName(value = "search", alternate = ["search_enabled"])
    val search: Boolean = true,
    /**
     * The operator's choice to charge VIP for the top rungs. Defaults FALSE, the opposite of
     * the four flags above, because this one is not a feature the viewer already had: on, it
     * hides 1080p and 4K from everyone the ledger has not confirmed. A deployment that never
     * sets it must stay fully watchable, so an absent key means "do not restrict".
     */
    @SerializedName(value = "quality_gate", alternate = ["quality_gating_enabled"])
    val qualityGate: Boolean = false,
    // Coins removed for good 23 Dec 2026 by owner decision: no coins
    // flag is decoded; a served `coins` key is simply ignored.
)

/**
 * Saved premium lock rules from panel. Inactive while master
 * `premium_enabled` is OFF. Ids are catalog title ids; season keys are
 * "titleId:season", episode keys "titleId:season:episode", qualities are
 * bands like "1080p". Free lists are per-item overrides that win over
 * bulk locks. Empty = everything free (shipped default).
 */
data class VipPremiumLocks(
    @SerializedName("locked_title_ids") val lockedTitleIds: List<Int> = emptyList(),
    @SerializedName("free_title_ids") val freeTitleIds: List<Int> = emptyList(),
    @SerializedName("locked_seasons") val lockedSeasons: List<String> = emptyList(),
    @SerializedName("free_seasons") val freeSeasons: List<String> = emptyList(),
    @SerializedName("locked_episodes") val lockedEpisodes: List<String> = emptyList(),
    @SerializedName("free_episodes") val freeEpisodes: List<String> = emptyList(),
    @SerializedName("locked_qualities") val lockedQualities: List<String> = emptyList(),
    @SerializedName("free_qualities") val freeQualities: List<String> = emptyList(),
)

/**
 * Ad-network ids and the owner's three cadence caps.
 *
 * **The cadence numbers are the whole product decision, so their absence is load-bearing.** A
 * body that carries none of them must not read as "ads with no limits": `enabled` defaults FALSE,
 * and every interval defaults to zero, which [com.raddstream.app.player.AdCadenceLimits] answers
 * with the shipped cap rather than with unlimited. An older deployment therefore gets no ads at
 * all, and a deployment that switches ads on without ever publishing a cadence gets exactly
 * 1-per-25-minutes, 1-per-12-posters and 1-per-4-hours. This file deliberately holds no cap of
 * its own: the numbers have one owner, in the policy that enforces them, so the wire and the
 * enforcement cannot drift apart.
 *
 * The alternate spellings exist because the server fields are still landing on another lane's
 * branch (`q5-monet-fields-20261029`); accepting more than one spelling per key is how this body
 * has always absorbed a renamed server field, and an unknown key costs nothing — Gson skips it and
 * the default stands.
 */
data class VipRemoteAds(
    // Provider-agnostic ads config (owner 22:44 PKT): panel/server names
    // the network and unit ids, app code never hard-codes a network SDK
    // (no Google AdSense/AdMob). Ads stay OFF until enabled + placement
    // + a configured unit all agree; swapping network = panel values.
    @SerializedName(value = "provider", alternate = ["ad_provider", "network"])
    val provider: String = "",
    @SerializedName(value = "provider_app_id", alternate = ["app_id", "publisher_id"])
    val providerAppId: String = "",
    @SerializedName(value = "native_unit_id", alternate = ["native_banner_id", "feed_unit_id"])
    val nativeUnitId: String = "",
    @SerializedName(value = "interstitial_unit_id", alternate = ["interstitial_id", "natural_break_unit_id"])
    val interstitialUnitId: String = "",
    @SerializedName(value = "rewarded_unit_id", alternate = ["rewarded_zone_id", "rewarded_id"])
    val rewardedUnitId: String = "",
    // Legacy network-named ids, read only as fallback so an old panel
    // body keeps working; new panel writes use the generic keys above.
    @SerializedName("monetag_rewarded_zone_id")
    val monetagRewardedZoneId: String = "",
    @SerializedName("adsterra_native_banner_id")
    val adsterraNativeBannerId: String = "",
    /**
     * The operator's switch for the three capped surfaces. FALSE when absent, like
     * `quality_gate` above and for the same reason: an ad is not a feature the viewer already
     * had, so a deployment that never set it must keep showing them nothing.
     */
    @SerializedName(value = "ads_enabled", alternate = ["feature_ads", "enable_ads"])
    val enabled: Boolean = false,
    @SerializedName(value = "preroll_interval_minutes", alternate = ["pre_roll_interval_minutes", "preroll_minutes"])
    val prerollIntervalMinutes: Int = 0,
    @SerializedName(value = "feed_card_posters", alternate = ["native_card_every_posters", "feed_interval_posters"])
    val feedCardEveryPosters: Int = 0,
    @SerializedName(value = "app_open_interval_hours", alternate = ["app_open_hours", "open_interval_hours"])
    val appOpenIntervalHours: Int = 0,
    /**
     * How long a creative must watch for before it answers to a skip control. The policy caps the
     * answer at 5 s whatever the server says, so a misconfigured deployment cannot buy a
     * non-skippable ad with a body edit; a non-positive value falls back to the shipped cap.
     */
    @SerializedName(value = "ad_skip_after_seconds", alternate = ["skippable_after_seconds", "ads_skip_seconds", "skip_after_seconds"])
    val skippableAfterSeconds: Int = 0,
    /** Panel placement switches; absent = every place OFF (fail closed). */
    val placements: Map<String, Boolean> = emptyMap(),
    val every: Map<String, Int> = emptyMap(),
    // Nullable on purpose: absent structured value must fall back to
    // the flat control.ad_show_to_* knob in PanelKnobs. A non-null
    // false made that fallback dead whenever an ads object was served.
    // Absent both still hides ads from premium/trial (fail closed).
    @SerializedName(value = "max_per_day", alternate = ["ad_max_per_day", "daily_cap"])
    val maxPerDay: Int = 0,
    @SerializedName(value = "max_per_hour", alternate = ["ad_max_per_hour", "hourly_cap"])
    val maxPerHour: Int = 0,
    @SerializedName(value = "max_per_session", alternate = ["ad_max_per_session", "session_cap"])
    val maxPerSession: Int = 0,
    @SerializedName("show_to_premium") val showToPremium: Boolean? = null,
    @SerializedName("show_to_trial") val showToTrial: Boolean? = null,
    // Adapter layer (2 Jan 2027): absent = fail-closed defaults.
    @SerializedName("kill_switch") val killSwitch: Boolean = false,
    @SerializedName("rollout_pct") val rolloutPct: Int = 0,
    @SerializedName("test_mode") val testMode: Boolean = true,
    @SerializedName("gates_pass") val gatesPass: Boolean = false,
    val gates: Map<String, Boolean> = emptyMap(),
    @SerializedName("eligible_to_show") val eligibleToShow: Boolean = false,
    @SerializedName("consent_mode") val consentMode: String = "no_ads",
    @SerializedName("country_allow") val countryAllow: List<String> = emptyList(),
    @SerializedName("country_block") val countryBlock: List<String> = emptyList(),
    val adapter: VipRemoteAdAdapter = VipRemoteAdAdapter(),
    val house: VipRemoteHouseAd = VipRemoteHouseAd(),
) {
    /** Normalized registry id; legacy provider name is fallback. */
    val adapterProvider: String
        get() = adapter.provider.ifBlank { provider }
    val houseEligible: Boolean
        get() = enabled && !killSwitch && eligibleToShow &&
            adapter.sdkIntegrated &&
            (house.title.isNotBlank() || house.effectiveUrl.isNotBlank()) &&
            com.raddstream.app.player.AdsAdapterRegistry
                .normalize(adapterProvider) == "house"
    fun placementOn(place: String): Boolean =
        enabled && !killSwitch && eligibleToShow &&
            placements[place] == true

    /** True when the rewarded slot has a zone to request; an empty id means "no inventory". */
    /** Effective unit ids: generic panel key wins, legacy id is fallback. */
    val effectiveNativeUnitId: String
        get() = nativeUnitId.ifBlank { adsterraNativeBannerId }
    val effectiveRewardedUnitId: String
        get() = rewardedUnitId.ifBlank { monetagRewardedZoneId }
    val effectiveInterstitialUnitId: String
        get() = interstitialUnitId

    val hasRewardedInventory: Boolean
        get() = effectiveRewardedUnitId.isNotBlank()
    val hasInterstitialInventory: Boolean
        get() = effectiveInterstitialUnitId.isNotBlank()

    /**
     * The ids a native surface would need before it could fill anything. Two blank ids mean the
     * operator turned the switch on without configuring a network, and the rule for an ad that
     * cannot be filled is that nothing is shown.
     */
    val hasNativeInventory: Boolean
        get() = effectiveNativeUnitId.isNotBlank()
}

/** Adapter truth from backend ads_policy.adapter_wire. */
data class VipRemoteAdAdapter(
    val provider: String = "",
    val label: String = "",
    @SerializedName("sdk_integrated") val sdkIntegrated: Boolean = false,
    @SerializedName("requires_sdk_build")
    val requiresSdkBuild: Boolean = false,
    @SerializedName("third_party") val thirdParty: Boolean = false,
    val formats: List<String> = emptyList(),
    val status: String = "off",
)

/**
 * House creative from admin: own Premium/VPN/sponsor promotion, or
 * interim Monetag Direct Link / Adsterra Smartlink inventory. The
 * click URL rides ONLY from server config (house.url and aliases,
 * or an https target); no ad URL is ever hardcoded in the app.
 */
data class VipRemoteHouseAd(
    val title: String = "",
    val subtitle: String = "",
    val target: String = "premium",
    @SerializedName(value = "url", alternate = ["link_url", "click_url",
        "direct_link_url", "smartlink_url", "href"])
    val url: String = "",
) {
    /** https click URL from config, else blank (premium target). */
    val effectiveUrl: String
        get() = listOf(url, target).firstOrNull {
            it.trim().startsWith("https://") && it.trim().length <= 1000
        }?.trim().orEmpty()
}

/**
 * The engagement pillar's read projection — `Fast_Fetch/engagement.py:remote_view()`, published
 * under `/api/v1/app/remote-config` as `engagement`.
 *
 * Only `cadence` is decoded, and only because it is the one part of that body that changes what a
 * viewer sees: the caps on how often an ad may fire. The `wallet`, `streak` and `passes` shapes in
 * the same server object are not decoded — coins and daily check-in were removed 2026-11-17,
 * so no screen draws a balance or a streak any more, and a field decoded and then dropped is
 * exactly the `maintenanceMode` mistake this file's own watcher log records.
 */
data class VipRemoteEngagement(
    val cadence: VipRemoteAdCadence = VipRemoteAdCadence(),
)

/**
 * The server's own ad caps, in the server's own units.
 *
 * [appOpenGapMinutes] is MINUTES (`240`), while [VipRemoteAds.appOpenIntervalHours] is HOURS (`4`).
 * The two keys are therefore never alternates of each other — accepting `240` where `4` was meant
 * would be a ten-day app-open window bought with a rename — and
 * [com.raddstream.app.player.AdCadenceLimits] converts at one place, in the direction the names state.
 *
 * Every field defaults to zero, which means "this server said nothing" and lands on the shipped
 * cap, the same rule the `ads` block already follows. That makes the block safe to read before it
 * exists: no route serves `engagement` today, and every deployment still gets
 * 1-per-25-minutes, 1-per-12-posters and 1-per-4-hours, because the caps have one owner in the
 * policy and this file holds none of its own.
 */
data class VipRemoteAdCadence(
    @SerializedName(value = "ad_preroll_min_gap_minutes", alternate = ["preroll_min_gap_minutes"])
    val prerollGapMinutes: Int = 0,
    @SerializedName(value = "ad_native_card_every_posters", alternate = ["native_card_every_posters"])
    val feedCardEveryPosters: Int = 0,
    @SerializedName(value = "ad_app_open_min_gap_minutes", alternate = ["app_open_min_gap_minutes"])
    val appOpenGapMinutes: Int = 0,
)

data class VipRemotePricing(
    @SerializedName("monthly_pkr")
    val monthlyPkr: Int = 0,
    @SerializedName("yearly_pkr")
    val yearlyPkr: Int = 0,
)

data class VipRemoteSupport(
    @SerializedName("whatsapp_url") val whatsappUrl: String = "",
    @SerializedName("telegram_url") val telegramUrl: String = "",
    @SerializedName("sla_text") val slaText: String = "",
    val faq: List<VipRemoteFaq> = emptyList(),
)
data class VipRemoteFaq(val q: String = "", val a: String = "")
data class VipRemotePush(
    val enabled: Boolean = false,
    val provider: String = "none",
    @SerializedName("sender_bound") val senderBound: Boolean = false,
    @SerializedName("prompt_enabled") val promptEnabled: Boolean = false,
    @SerializedName("new_releases_enabled") val newReleasesEnabled: Boolean = false,
    @SerializedName("follow_series_enabled") val followSeriesEnabled: Boolean = false,
    @SerializedName("broadcast_enabled") val broadcastEnabled: Boolean = false,
)
data class VipRemotePaymentPlan(
    val plan: String = "",
    val days: Int = 0,
    @SerializedName("amount_pkr") val amountPkr: Int = 0,
)
data class VipRemotePayments(
    /**
     * Manual-payment master switch. Null = older config that never said:
     * a published number then means enabled (previous behaviour). An
     * explicit false hides the whole payment section even if numbers
     * are still present in the block.
     */
    val enabled: Boolean? = null,
    /** Admin-enabled method wire names; empty = derive from handles. */
    val methods: List<String> = emptyList(),
    /** Admin plan lengths; empty (placeholder handles) = control{} days. */
    val plans: List<VipRemotePaymentPlan> = emptyList(),
    @SerializedName("claim_expiry_days")
    val claimExpiryDays: Int? = null,
    val instructions: String = "",
    /** Receiving account name; backend may serve it here or in control{}. */
    @SerializedName("account_name") val accountName: String = "",
    val jazzcash: VipRemoteJazzCash = VipRemoteJazzCash(),
    val easypaisa: VipRemoteEasyPaisa = VipRemoteEasyPaisa(),
    val raast: VipRemoteRaast = VipRemoteRaast(),
) {
    /** Gson explicit-null guard for every nested payment field. */
    @Suppress("UNNECESSARY_SAFE_CALL", "UNCHECKED_CAST")
    fun sanitized(): VipRemotePayments = copy(
        methods = (methods as List<String?>?)?.filterNotNull() ?: emptyList(),
        plans = (plans as List<VipRemotePaymentPlan?>?)?.filterNotNull()
            ?.map { it.copy(plan = it.plan ?: "") } ?: emptyList(),
        instructions = instructions ?: "",
        accountName = accountName ?: "",
        jazzcash = (jazzcash ?: VipRemoteJazzCash()).let {
            it.copy(tillId = it.tillId ?: "",
                mobileAccount = it.mobileAccount ?: "")
        },
        easypaisa = (easypaisa ?: VipRemoteEasyPaisa()).let {
            it.copy(mobileNumber = it.mobileNumber ?: "")
        },
        raast = (raast ?: VipRemoteRaast()).let {
            it.copy(instantId = it.instantId ?: "")
        },
    )

    /** True when at least one enabled destination exists to pay to. */
    val hasAnyHandle: Boolean
        get() = enabled != false && (
            (jazzcash.enabled != false &&
                (jazzcash.tillId.isNotBlank() || jazzcash.mobileAccount.isNotBlank())) ||
                (easypaisa.enabled != false && easypaisa.mobileNumber.isNotBlank()) ||
                (raast.enabled != false && raast.instantId.isNotBlank())
            )
}

data class VipRemoteJazzCash(
    /** Null = not said, number present means enabled; false hides JazzCash. */
    val enabled: Boolean? = null,
    @SerializedName("till_id")
    val tillId: String = "",
    @SerializedName("mobile_account")
    val mobileAccount: String = "",
)

data class VipRemoteEasyPaisa(
    val enabled: Boolean? = null,
    @SerializedName("mobile_number")
    val mobileNumber: String = "",
)

data class VipRemoteRaast(
    val enabled: Boolean? = null,
    @SerializedName("instant_id")
    val instantId: String = "",
)

/**
 * Panel detail block (live 23 Dec): trailer switches + hero mode.
 * Every field is nullable with a null default (24 Dec defaults trap):
 * a partial `detail{}` from the server used to Gson-fill
 * hero_mode=0 / autoplay=false, silently overriding the shipped
 * inline defaults (hero_mode=1, autoplay on, muted) that PanelKnobs
 * applies for an absent block. Null = panel did not say = shipped
 * default; an explicit panel 0/false still wins.
 */
data class VipDetailConfig(
    @SerializedName("trailer_enabled") val trailerEnabled: Boolean? = null,
    @SerializedName("trailer_autoplay") val trailerAutoplay: Boolean? = null,
    @SerializedName("trailer_muted") val trailerMuted: Boolean? = null,
    /** 0 backdrop, 1 trailer/inline, 2 poster. Null = shipped 1. */
    @SerializedName("hero_mode") val heroMode: Int? = null,
    @SerializedName("home_hero_trailer") val homeHeroTrailer: Boolean? = null,
) {
    /** True only when panel allows trailer hero and this title has a trailer link. */
    fun trailerHeroOn(trailerUrl: String?): Boolean =
        (trailerEnabled ?: true) && (heroMode ?: 1) == 1 && !trailerUrl.isNullOrBlank()
    /** Trailer may be offered (badge/button) even when hero stays backdrop. */
    fun trailerOffered(trailerUrl: String?): Boolean =
        (trailerEnabled ?: true) && (heroMode ?: 1) != 2 && !trailerUrl.isNullOrBlank()
}


data class VipDesignConfig(
    @SerializedName("brand_color") val brandColor: String? = null,
    @SerializedName("accent_color") val accentColor: String? = null,
    @SerializedName("background_color") val backgroundColor: String? = null,
    @SerializedName("surface_color") val surfaceColor: String? = null,
    @SerializedName("text_color") val textColor: String? = null,
    @SerializedName("muted_color") val mutedColor: String? = null,
    @SerializedName("on_brand_color") val onBrandColor: String? = null,
    @SerializedName("button_height_dp") val buttonHeightDp: Int? = null,
    @SerializedName("button_min_width_dp") val buttonMinWidthDp: Int? = null,
    @SerializedName("button_padding_h_dp") val buttonPaddingHDp: Int? = null,
    @SerializedName("button_text_sp") val buttonTextSp: Int? = null,
    @SerializedName("button_radius_dp") val buttonRadiusDp: Int? = null,
    @SerializedName("card_radius_dp") val cardRadiusDp: Int? = null,
    @SerializedName("poster_radius_dp") val posterRadiusDp: Int? = null,
    @SerializedName("poster_aspect_x100") val posterAspectX100: Int? = null,
    @SerializedName("spacing_scale_pct") val spacingScalePct: Int? = null,
    @SerializedName("font_scale_pct") val fontScalePct: Int? = null,
    @SerializedName("hero_height_dp") val heroHeightDp: Int? = null,
    @SerializedName("rail_title_sp") val railTitleSp: Int? = null,
    @SerializedName("bottom_bar_height_dp") val bottomBarHeightDp: Int? = null,
    @SerializedName("icon_size_dp") val iconSizeDp: Int? = null,
    @SerializedName("chip_radius_dp") val chipRadiusDp: Int? = null,
)

data class VipIconConfig(
    val icon: String? = null, val url: String? = null,
    val color: String? = null, val show: Boolean? = null,
)

data class VipTabConfig(val show: Boolean? = null, val label: String? = null)

data class VipUiConfig(
    @SerializedName("bottom_bar_show") val bottomBarShow: Boolean? = null,
    @SerializedName("tab_labels_show") val tabLabelsShow: Boolean? = null,
    @SerializedName("tab_icons_show") val tabIconsShow: Boolean? = null,
    @SerializedName("tab_order") val tabOrder: List<String> = emptyList(),
    val tabs: Map<String, VipTabConfig> = emptyMap(),
    val icons: Map<String, VipIconConfig> = emptyMap(),
)

data class VipRuleWhen(
    @SerializedName("hour_from") val hourFrom: Int? = null,
    @SerializedName("hour_to") val hourTo: Int? = null,
    val weekdays: List<Int> = emptyList(),
    val country: String? = null, val language: String? = null,
    @SerializedName("user_type") val userType: String? = null,
    @SerializedName("min_version_code") val minVersionCode: Int? = null,
    @SerializedName("max_version_code") val maxVersionCode: Int? = null,
    @SerializedName("start_at") val startAt: String? = null,
    @SerializedName("end_at") val endAt: String? = null,
)

data class VipRuleThen(
    val action: String? = null, val target: String? = null,
    /** String, number or boolean on the wire; read via toString. */
    val value: Any? = null,
)

data class VipSafeRule(
    val id: String? = null, val name: String? = null,
    val enabled: Int? = null, val priority: Int? = null,
    val when_: VipRuleWhen? = null,
    @SerializedName("when") val whenBlock: VipRuleWhen? = null,
    val then: VipRuleThen? = null,
) {
    val condition: VipRuleWhen get() = whenBlock ?: when_ ?: VipRuleWhen()
}

data class VipHelperConfig(
    val enabled: Boolean? = null,
    @SerializedName("master_enabled") val masterEnabled: Boolean? = null,
    @SerializedName("kill_switch") val killSwitch: Boolean? = null,
    val schedule: String? = null,
    @SerializedName("premium_for_all") val premiumForAll: Boolean? = null,
    /** Signed script-bundle pin; null = default OFF, zero access. */
    val pack: VipHelperPack? = null,
    @SerializedName("default_on") val defaultOn: Boolean? = null,
    @SerializedName("wifi_only_default") val wifiOnlyDefault: Boolean? = null,
    @SerializedName("charging_only_default") val chargingOnlyDefault: Boolean? = null,
    @SerializedName("daily_cap") val dailyCap: Int? = null,
    @SerializedName("data_mb_day") val dataMbDay: Int? = null,
    @SerializedName("battery_min_pct") val batteryMinPct: Int? = null,
    @SerializedName("stop_on_playback") val stopOnPlayback: Boolean? = null,
    val tasks: Map<String, Boolean> = emptyMap(),
)

/** Panel helper-pack pin (script-bundle only, never native code). */
data class VipHelperPack(
    val version: Int? = null,
    val url: String? = null,
    val sha256: String? = null,
    @SerializedName("size_bytes") val sizeBytes: Int? = null,
    val kind: String? = null,
    val mode: String? = null,
    val schedule: String? = null,
    @SerializedName("min_app_version") val minAppVersion: Int? = null,
    val signature: String? = null,
)

/** Structured codec{} from /admin/branding-config (Lane3 wire truth). */
data class VipCodecConfig(
    val enabled: Boolean = false,
    @SerializedName("rollout_pct") val rolloutPct: Int? = null,
    @SerializedName("wifi_only") val wifiOnly: Boolean? = null,
    @SerializedName("pack_version") val packVersion: String? = null,
    @SerializedName("pack_url") val packUrl: String? = null,
    @SerializedName("pack_size_bytes") val packSizeBytes: Long? = null,
    @SerializedName("pack_sha256") val packSha256: String? = null,
    @SerializedName("pack_signature") val packSignature: String? = null,
    /** Per-ABI packs (Lane1): abi -> pack. App picks its own ABI. */
    val packs: Map<String, VipCodecPack>? = null,
    @SerializedName("setup_text") val setupText: String? = null,
    @SerializedName("waiting_text") val waitingText: String? = null,
    @SerializedName("auto_background") val autoBackground: Boolean? = null,
    @SerializedName("first_setup_only") val firstSetupOnly: Boolean? = null,
    @SerializedName("base_app_size_mb_approx") val baseAppSizeMb: Int? = null,
    @SerializedName("setup_title") val setupTitle: String? = null,
    @SerializedName("ready_text") val readyText: String? = null,
    @SerializedName("failed_text") val failedText: String? = null,
    @SerializedName("prompt_title") val promptTitle: String? = null,
    @SerializedName("prompt_text") val promptText: String? = null,
    @SerializedName("prompt_button") val promptButton: String? = null,
    @SerializedName("prompt_later") val promptLater: String? = null,
)

/** One ABI codec pack from codec.packs{} (Lane1 per-ABI wire). */
data class VipCodecPack(
    @SerializedName("pack_url") val packUrl: String? = null,
    @SerializedName("pack_size_bytes") val packSizeBytes: Long? = null,
    @SerializedName("pack_sha256") val packSha256: String? = null,
    @SerializedName("pack_signature") val packSignature: String? = null,
)

/**
 * Structured branding/text wire (23 Dec 2026). Server serves slim:
 * values equal to shipped defaults are omitted, so every field is
 * nullable and null/blank means "keep the built-in word".
 */
data class VipBrandingConfig(
    @SerializedName("app_name") val appName: String? = null,
    @SerializedName("header_logo_text") val headerLogoText: String? = null,
    @SerializedName("header_logo_url") val headerLogoUrl: String? = null,
    val tagline: String? = null,
    @SerializedName("settings_title") val settingsTitle: String? = null,
    @SerializedName("about_title") val aboutTitle: String? = null,
    @SerializedName("about_text") val aboutText: String? = null,
    @SerializedName("contact_title") val contactTitle: String? = null,
    @SerializedName("contact_text") val contactText: String? = null,
    @SerializedName("support_title") val supportTitle: String? = null,
    @SerializedName("support_text") val supportText: String? = null,
    @SerializedName("support_email") val supportEmail: String? = null,
    @SerializedName("privacy_title") val privacyTitle: String? = null,
    @SerializedName("privacy_text") val privacyText: String? = null,
    @SerializedName("privacy_url") val privacyUrl: String? = null,
    @SerializedName("terms_title") val termsTitle: String? = null,
    @SerializedName("terms_text") val termsText: String? = null,
    @SerializedName("terms_url") val termsUrl: String? = null,
    @SerializedName("empty_state_title") val emptyStateTitle: String? = null,
    @SerializedName("empty_state_text") val emptyStateText: String? = null,
    @SerializedName("empty_state_button") val emptyStateButton: String? = null,
    @SerializedName("welcome_title") val welcomeTitle: String? = null,
    @SerializedName("welcome_text") val welcomeText: String? = null,
    @SerializedName("onboarding_title") val onboardingTitle: String? = null,
    @SerializedName("onboarding_text") val onboardingText: String? = null,
    @SerializedName("onboarding_button") val onboardingButton: String? = null,
    @SerializedName("update_message") val updateMessage: String? = null,
    @SerializedName("maintenance_message") val maintenanceMessage: String? = null,
    @SerializedName("footer_text") val footerText: String? = null,
    val buttons: Map<String, String> = emptyMap(),
    val tabs: Map<String, String> = emptyMap(),
)

/** Config-safety wire; slim omits rollout=100/test-first/kill=off. */
data class VipConfigSafety(
    @SerializedName("schema_version") val schemaVersion: Int? = null,
    @SerializedName("block_version") val blockVersion: Int? = null,
    @SerializedName("rollout_pct") val rolloutPct: Int? = null,
    @SerializedName("test_devices_first") val testDevicesFirst: Boolean? = null,
    @SerializedName("test_device_hashes") val testDeviceHashes: List<String> = emptyList(),
    @SerializedName("kill_switch") val killSwitch: Boolean? = null,
    @SerializedName("apply_rule") val applyRule: String? = null,
    @SerializedName("signature_sha256") val signatureSha256: String? = null,
    /** Ed25519 base64 over "radd-config:v1:<block_version>:<signature_sha256>". */
    @SerializedName("config_signature") val configSignature: String? = null,
    /** v2 body binding: sha256 of canonical signed subset. */
    @SerializedName("body_sha256") val bodySha256: String? = null,
    /** Ed25519 base64 over "radd-config:v2:<block_version>:<body_sha256>". */
    @SerializedName("body_signature") val bodySignature: String? = null,
    /** v3 body binding: v2 subset + payments/ads/vip/packet/
     *  gateway/theme/helper/probe/engagement/app_tuning/ranking/
     *  detail (beast team2). Absent on old backends. */
    @SerializedName("body_sha256_v3") val bodySha256V3: String? = null,
    /** Ed25519 base64 over "radd-config:v3:<block_version>:<body_sha256_v3>". */
    @SerializedName("body_signature_v3") val bodySignatureV3: String? = null,
    /** v4 body binding: v3 subset + support/push/
     *  maintenance_message/apk_update_size_bytes + conditional
     *  design/ui/features/rules/broadcasts/hidden_work_ids. */
    @SerializedName("body_sha256_v4") val bodySha256V4: String? = null,
    /** Ed25519 base64 over "radd-config:v4:<block_version>:<body_sha256_v4>". */
    @SerializedName("body_signature_v4") val bodySignatureV4: String? = null,
    val serving: String? = null,
)

/** Backend host_debug block: tuning only, clamped in HostDebugConfig. */
data class HostDebugRemoteConfig(
    val enabled: Boolean = true,
    @SerializedName("title_count") val titleCount: Int = 100,
    @SerializedName("host_filter") val hostFilter: List<String> = emptyList(),
    @SerializedName("header_variant") val headerVariant: String = "corrected",
    @SerializedName("timeout_ms") val timeoutMs: Long = 20_000,
    @SerializedName("probe_depth") val probeDepth: String = "deep",
    @SerializedName("play_probe") val playProbe: Boolean = true,
    @SerializedName("download_bytes") val downloadBytes: Int = 65_536,
    /** Backend may allow upload; user consent in page still required. */
    @SerializedName("upload_enabled") val uploadEnabled: Boolean = true,
    /** Suggest auto-upload; page checkbox starts from this, user can untick. */
    @SerializedName("auto_upload_default") val autoUploadDefault: Boolean = false,
    /** EVERY enabled host in backend registry/templates. Debug run
     *  must iterate this list explicitly; random titles alone can
     *  miss a host. Empty on old backend = universe unknown. */
    val hosts: List<String> = emptyList(),
    /** Backend host->title index: one proven work/release per host,
     *  so coverage never depends on random scan luck. Absent on old
     *  backend = runner falls back to deep scan. */
    @SerializedName("host_titles")
    val hostTitles: List<HostDebugTitleWire> = emptyList(),
    /** Partitioned diagnostics plan-call budgets + caps
     *  (31 Dec 2026). Nullable wire fields: absent on an old
     *  backend = app defaults (seed 750 / coverage 6000 /
     *  phase2 750 / scan cap 2000 / 60min), never a Gson 0
     *  silently zeroing a partition. Clamped in
     *  HostDebugConfig.sanitized(). */
    @SerializedName("seed_plan_budget") val seedPlanBudget: Int? = null,
    @SerializedName("coverage_plan_budget") val coveragePlanBudget: Int? = null,
    @SerializedName("phase2_plan_budget") val phase2PlanBudget: Int? = null,
    @SerializedName("scan_title_cap") val scanTitleCap: Int? = null,
    @SerializedName("max_runtime_ms") val maxRuntimeMs: Long? = null,
    /** Per-host seed truth: seeded vs not_applicable + reason,
     *  debug_only for conditional/demoted hosts. Absent on old
     *  backend = runner keeps normal-plan seed behaviour. */
    @SerializedName("host_seed_status")
    val hostSeedStatus: List<HostDebugSeedStatusWire>? = null,
    @SerializedName("not_applicable_hosts")
    val notApplicableHosts: List<String>? = null,
    /** Debug-door path for debug-only seeds (backend-driven). */
    @SerializedName("seed_recipe_path") val seedRecipePath: String? = null,
    /** Operator seed-door knob; token rides only while on. */
    @SerializedName("seed_door_enabled") val seedDoorEnabled: Boolean? = null,
    /** Signed short-lived exact-seed token. Never logged. */
    @SerializedName("seed_token") val seedToken: String? = null,
    /** Blocked/debug-only database hosts outside the enabled
     *  registry list that Diagnostics must still capture
     *  (same root-cause logic as proven hosts). Either
     *  spelling; absent on current backend = those hosts are
     *  not served to Diagnostics at all. */
    @SerializedName("debug_hosts") val debugHosts: List<String>? = null,
    @SerializedName("blocked_hosts") val blockedHosts: List<String>? = null,
    @SerializedName("seed_token_expires_at")
    val seedTokenExpiresAt: Long? = null,
) {
    /** Token-safe: data-class toString would print seedToken. */
    override fun toString(): String =
        "HostDebugRemoteConfig(enabled=$enabled " +
            "seedDoorEnabled=$seedDoorEnabled " +
            "seedTokenPresent=${seedToken != null})"
}

/** One host_seed_status row (ids/reasons only, no secrets). */
data class HostDebugSeedStatusWire(
    val host: String? = null,
    val status: String? = null,
    val reason: String? = null,
    @SerializedName("seed_count") val seedCount: Int = 0,
    @SerializedName("debug_only") val debugOnly: Boolean = false,
)

/** One backend host-title seed (ids only, no URLs/secrets). */
data class HostDebugTitleWire(
    val host: String? = null,
    @SerializedName("work_id") val workId: Long = 0,
    @SerializedName("release_id") val releaseId: Long = 0,
    val title: String? = null,
)

/** Home packet remote-config block (2 Jan 2027). Advisory switches only;
 * packet content itself is Ed25519-signed in its manifest. */
data class PacketRemoteConfig(
    val schema: Int = 0,
    val kind: String = "",
    val enabled: Boolean = false,
    @SerializedName("sync_enabled") val syncEnabled: Boolean = false,
    val kill: Boolean = false,
    @SerializedName("rollout_pct") val rolloutPct: Int = 0,
    @SerializedName("ttl_hours") val ttlHours: Int = 6,
    val epoch: Long = 0,
    @SerializedName("manifest_url") val manifestUrl: String = "",
    @SerializedName("key_id") val keyId: String = "",
    @SerializedName("pubkey_hex") val pubkeyHex: String = "",
)
