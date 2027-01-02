package com.raddstream.app.player

import com.raddstream.app.network.models.VipRemoteAds

/**
 * Ads adapter registry (2 Jan 2027 owner order): choose any network
 * in admin, integrate once, start showing from the panel.
 *
 * Honest build truth: only [HouseAdsAdapter] is bound in this APK
 * (own Premium creative, no SDK). A third-party provider selected
 * in admin is configured + gated, but [sdkIntegrated] is false and
 * nothing fills — no fake creative, no placeholder — until that
 * network's SDK lane lands and flips its spec here. Adding a
 * network = one spec row + its [AdProvider] binding in AdModule;
 * placements, caps, kill switch and rollout already apply.
 */
data class AdsAdapterSpec(
    val provider: String,
    val label: String,
    val sdkIntegrated: Boolean,
    val requiresSdkBuild: Boolean,
    val thirdParty: Boolean,
    val formats: Set<AdFormat>,
)

object AdsAdapterRegistry {
    private val nativeAll = setOf(
        AdFormat.NATIVE, AdFormat.INTERSTITIAL, AdFormat.REWARDED,
    )

    val SPECS: Map<String, AdsAdapterSpec> = listOf(
        AdsAdapterSpec("none", "No ads", false, false, false, emptySet()),
        AdsAdapterSpec(
            "house", "House (own Premium promotion)",
            true, false, false, setOf(AdFormat.NATIVE),
        ),
        AdsAdapterSpec("mintegral", "Mintegral", false, true, true, nativeAll),
        // Interim direct-link/smartlink inventory rides house slots;
        // the SDKs themselves are not integrated in this build.
        AdsAdapterSpec("monetag", "Monetag", false, true, true, nativeAll),
        AdsAdapterSpec(
            "adsterra", "Adsterra", false, true, true,
            setOf(AdFormat.NATIVE, AdFormat.INTERSTITIAL),
        ),
        AdsAdapterSpec("inmobi", "InMobi", false, true, true, nativeAll),
        AdsAdapterSpec("startio", "Start.io", false, true, true, nativeAll),
        AdsAdapterSpec(
            "unity", "Unity Ads / LevelPlay", false, true, true,
            setOf(AdFormat.INTERSTITIAL, AdFormat.REWARDED),
        ),
        AdsAdapterSpec("liftoff", "Liftoff Monetize", false, true, true, nativeAll),
        AdsAdapterSpec(
            "ogury", "Ogury", false, true, true,
            setOf(AdFormat.NATIVE, AdFormat.INTERSTITIAL),
        ),
        AdsAdapterSpec("verve_hybid", "Verve HyBid", false, true, true, nativeAll),
        AdsAdapterSpec("moloco", "Moloco", false, true, true, nativeAll),
        AdsAdapterSpec(
            "custom", "Custom / other approved network",
            false, true, true, nativeAll,
        ),
    ).associateBy { it.provider }

    /** Admin name -> registry id. Unknown = custom, never a crash. */
    fun normalize(raw: String): String {
        val name = raw.trim().lowercase()
            .replace("-", "_").replace(" ", "_").replace(".", "")
        val alias = when (name) {
            "", "off" -> "none"
            "own", "house_ads" -> "house"
            "start_io" -> "startio"
            "unity_ads", "levelplay" -> "unity"
            "hybid", "verve" -> "verve_hybid"
            else -> name
        }
        return if (alias in SPECS) alias else "custom"
    }

    fun spec(raw: String): AdsAdapterSpec = SPECS.getValue(normalize(raw))
}

/**
 * One eligibility truth, mirroring backend `ads_policy.decide`
 * adapter layer: master ON, kill OFF, server eligible, bound SDK,
 * test-mode and rollout honoured. Caps/audience stay in
 * [AdCadence] + AppDesignTokens.adPlacementVisible.
 */
object AdsAdapterPolicy {
    fun eligible(
        ads: VipRemoteAds,
        rolloutBucket: Int? = null,
        isTestDevice: Boolean = false,
        country: String = "",
    ): Boolean {
        if (!ads.enabled || ads.killSwitch || !ads.eligibleToShow) {
            return false
        }
        val spec = AdsAdapterRegistry.spec(ads.adapterProvider)
        if (!spec.sdkIntegrated) return false
        // Server adapter truth must agree with this build: a body
        // claiming an SDK this APK does not bind (or denying the
        // one it does) never shows.
        if (!ads.adapter.sdkIntegrated) return false
        if (spec.provider == "none") return false
        if (spec.thirdParty) {
            // Every gate + a consent mode that allows ads, exactly
            // as backend adapter_wire folds into eligible_to_show;
            // re-checked here so a stale/forged eligible flag in a
            // cached body cannot arm a third-party network alone.
            if (!ads.gatesPass) return false
            if (ads.gates.isNotEmpty() && ads.gates.values.any { !it }) {
                return false
            }
            if (ads.consentMode.trim().lowercase() !in
                setOf("non_personalized", "personalized")
            ) return false
        }
        if (spec.provider == "house" &&
            ads.house.title.isBlank() && ads.house.effectiveUrl.isBlank()
        ) return false
        if (ads.testMode && !isTestDevice) return false
        if (rolloutBucket != null &&
            rolloutBucket.coerceIn(0, 99) >= ads.rolloutPct.coerceIn(0, 100)
        ) {
            return false
        }
        val cc = country.trim().uppercase()
        if (cc.isNotEmpty() && cc in ads.countryBlock) return false
        if (ads.countryAllow.isNotEmpty() && cc !in ads.countryAllow) {
            return false
        }
        return true
    }

    /** Stable 0-99 bucket from an install key; empty key = 99. */
    fun rolloutBucket(installKey: String): Int {
        if (installKey.isBlank()) return 99
        var h = 0
        for (c in installKey) h = (h * 31 + c.code) and 0x7fffffff
        return h % 100
    }
}

/**
 * House adapter: fills native card placements with the owner's own
 * Premium creative from admin. Real creative, no SDK, no network
 * call. Interstitial/rewarded never fill from house.
 */
class HouseAdsAdapter(
    override val config: AdProviderConfig,
    private val houseTitle: String,
) : AdProvider {
    override fun canFill(placement: String, format: AdFormat): Boolean =
        format == AdFormat.NATIVE && houseTitle.isNotBlank() &&
            AdsAdapterRegistry.normalize(config.provider) == "house"
}


/**
 * Latest verified remote-config ads block, published by
 * RemoteConfigWatcher on apply. Provider bindings read it at ask
 * time so panel provider/unit changes need no rebuild; absent =
 * ads OFF, fail-closed.
 */
object AdsConfigHolder {
    @Volatile var ads: VipRemoteAds? = null
        private set
    fun publish(ads: VipRemoteAds?) { this.ads = ads }
    fun clear() { ads = null }
}

/**
 * Monetag binding stub: no SDK dependency in this build, so it can
 * never fill — empty IDs, ads OFF, premium/trial (governor adFree)
 * and a future SDK lane all answer the same None today. Interim
 * Monetag Direct Link inventory rides house slots from config.
 */
class MonetagAdProvider(
    override val config: AdProviderConfig,
) : AdProvider {
    override fun canFill(placement: String, format: AdFormat): Boolean = false
}

/** InMobi binding stub: same fail-closed contract as Monetag. */
class InMobiAdProvider(
    override val config: AdProviderConfig,
) : AdProvider {
    override fun canFill(placement: String, format: AdFormat): Boolean = false
}

/** Adsterra binding stub: Smartlink rides house slots; no SDK. */
class AdsterraAdProvider(
    override val config: AdProviderConfig,
) : AdProvider {
    override fun canFill(placement: String, format: AdFormat): Boolean = false
}

/**
 * The AdModule provider binding: routes by the panel-named provider
 * in the latest verified config. Every route is fail-closed today
 * (house creative renders as cards via PanelAdCard, never through
 * the governor, so no impression is claimed without a paint;
 * third-party SDKs are not integrated). Swapping in a real SDK =
 * one stub body, caps/placements/kill already apply upstream.
 */
class RoutingAdProvider : AdProvider {
    override val config: AdProviderConfig
        get() = AdsConfigHolder.ads?.let { AdProviderConfig.from(it) }
            ?: AdProviderConfig.NONE
    override fun canFill(placement: String, format: AdFormat): Boolean {
        val ads = AdsConfigHolder.ads ?: return false
        if (!ads.enabled || ads.killSwitch || !ads.eligibleToShow) {
            return false
        }
        if (placement == "player_midroll" ||
            placement == "player_preroll"
        ) return false
        val provider: AdProvider = when (
            AdsAdapterRegistry.normalize(ads.adapterProvider)
        ) {
            "monetag" -> MonetagAdProvider(config)
            "inmobi" -> InMobiAdProvider(config)
            "adsterra" -> AdsterraAdProvider(config)
            "house" -> HouseAdsAdapter(config, ads.house.title)
            else -> NoAdProvider()
        }
        // House native fills cards only (see class doc): governor
        // surfaces must not record an impression nobody painted.
        if (provider is HouseAdsAdapter) return false
        return provider.canFill(placement, format)
    }
}
