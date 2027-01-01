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
