package com.raddstream.app.data

import java.net.URLDecoder
import java.net.URLEncoder

/**
 * Server-driven design tokens (owner order 23 Dec 2026): the app is a
 * shell, the admin panel is the puppet master. Defaults are exactly
 * the shipped look; a missing/bad config value keeps the default, so
 * the panel can only restyle, never break, the app.
 */
data class IconSpec(
    val icon: String = "",
    val url: String = "",
    val color: String = "",
    val show: Boolean = true,
)

data class AppDesignTokens(
    val brandColor: String = "#2BC79A",
    val accentColor: String = "#2BC79A",
    val backgroundColor: String = "#0B0F10",
    val surfaceColor: String = "#141A1D",
    val textColor: String = "#F2F5F4",
    val mutedColor: String = "#8A9793",
    val onBrandColor: String = "#00281D",
    val buttonHeightDp: Int = 52,
    val buttonMinWidthDp: Int = 120,
    val buttonPaddingHDp: Int = 20,
    val buttonTextSp: Int = 16,
    val buttonRadiusDp: Int = 14,
    val cardRadiusDp: Int = 16,
    val posterRadiusDp: Int = 16,
    val posterAspectX100: Int = 67,
    val spacingScalePct: Int = 100,
    val fontScalePct: Int = 100,
    val heroHeightDp: Int = 420,
    val railTitleSp: Int = 18,
    val bottomBarHeightDp: Int = 64,
    val iconSizeDp: Int = 24,
    val chipRadiusDp: Int = 20,
    val bottomBarShow: Boolean = true,
    val tabLabelsShow: Boolean = true,
    val tabIconsShow: Boolean = true,
    val tabOrder: List<String> = listOf("home", "search", "live_tv", "downloads", "profile"),
    val tabShow: Map<String, Boolean> = emptyMap(),
    val tabLabels: Map<String, String> = emptyMap(),
    val icons: Map<String, IconSpec> = emptyMap(),
    /** feature_show_* gates; missing = show. */
    val features: Map<String, Boolean> = emptyMap(),
    // Safe-rules outcomes (whitelist actions only, unknown ignored).
    val bannerText: String = "",
    val toastText: String = "",
    val openScreen: String = "",
    val hiddenSections: Set<String> = emptySet(),
    val sectionOrderOverride: List<String> = emptyList(),
    val adsOverride: Boolean? = null,
    val trailerOverride: Boolean? = null,
    // User Helper Mode panel limits (user consent still required).
    val helperEnabled: Boolean = true,
    val helperWifiOnlyDefault: Boolean = true,
    val helperChargingOnlyDefault: Boolean = false,
    val helperDailyCap: Int = 50,
    val helperDataMbDay: Int = 5,
    val helperBatteryMinPct: Int = 30,
    val helperRewardEnabled: Boolean = true,
    val helperRewardHoursPerDay: Int = 4,
    val helperRewardRequiredTasks: Int = 10,
    val helperRewardRequiredMinutes: Int = 0,
    val premiumForAll: Boolean = true,
) {
    fun featureShown(key: String): Boolean = features[key] != false
    fun tabShown(id: String): Boolean = tabShow[id] != false
    fun tabLabel(id: String, fallback: String): String =
        tabLabels[id]?.takeIf { it.isNotBlank() } ?: fallback
    fun icon(target: String): IconSpec = icons[target] ?: IconSpec()

    /** One-string DataStore codec; every value URL-encoded. */
    fun encode(): String {
        val parts = mutableListOf<String>()
        fun put(k: String, v: Any?) {
            parts += k + "=" + URLEncoder.encode(v.toString(), "UTF-8")
        }
        put("brand", brandColor); put("accent", accentColor)
        put("bg", backgroundColor); put("surface", surfaceColor)
        put("text", textColor); put("muted", mutedColor)
        put("onbrand", onBrandColor)
        put("bh", buttonHeightDp); put("bw", buttonMinWidthDp)
        put("bp", buttonPaddingHDp); put("bt", buttonTextSp)
        put("br", buttonRadiusDp); put("cr", cardRadiusDp)
        put("pr", posterRadiusDp); put("pa", posterAspectX100)
        put("sp", spacingScalePct); put("fs", fontScalePct)
        put("hero", heroHeightDp); put("rail", railTitleSp)
        put("barh", bottomBarHeightDp); put("icon", iconSizeDp)
        put("chip", chipRadiusDp)
        put("bar", if (bottomBarShow) 1 else 0)
        put("labels", if (tabLabelsShow) 1 else 0)
        put("icons_show", if (tabIconsShow) 1 else 0)
        put("order", tabOrder.joinToString(","))
        tabShow.forEach { (k, v) -> put("tabshow_$k", if (v) 1 else 0) }
        tabLabels.forEach { (k, v) -> put("tablabel_$k", v) }
        icons.forEach { (k, v) ->
            put("icon_$k", listOf(v.icon, v.url, v.color,
                if (v.show) "1" else "0").joinToString("|"))
        }
        features.forEach { (k, v) -> put("feat_$k", if (v) 1 else 0) }
        put("banner", bannerText); put("toast", toastText)
        put("open", openScreen)
        put("hidden", hiddenSections.joinToString(","))
        put("secorder", sectionOrderOverride.joinToString(","))
        put("adsov", adsOverride?.let { if (it) 1 else 0 } ?: "")
        put("trailov", trailerOverride?.let { if (it) 1 else 0 } ?: "")
        put("henabled", if (helperEnabled) 1 else 0)
        put("hwifi", if (helperWifiOnlyDefault) 1 else 0)
        put("hcharge", if (helperChargingOnlyDefault) 1 else 0)
        put("hcap", helperDailyCap); put("hdata", helperDataMbDay)
        put("hbatt", helperBatteryMinPct)
        put("hrew", if (helperRewardEnabled) 1 else 0)
        put("hrew_h", helperRewardHoursPerDay)
        put("hrew_t", helperRewardRequiredTasks)
        put("hrew_m", helperRewardRequiredMinutes)
        put("pall", if (premiumForAll) 1 else 0)
        return parts.joinToString(";")
    }

    companion object {
        fun decode(raw: String?): AppDesignTokens {
            if (raw.isNullOrBlank()) return AppDesignTokens()
            val m = mutableMapOf<String, String>()
            raw.split(";").forEach { part ->
                val i = part.indexOf('=')
                if (i > 0) m[part.substring(0, i)] =
                    runCatching {
                        URLDecoder.decode(part.substring(i + 1), "UTF-8")
                    }.getOrDefault("")
            }
            fun s(k: String, d: String) = m[k]?.takeIf { it.isNotBlank() } ?: d
            fun n(k: String, d: Int) = m[k]?.toIntOrNull() ?: d
            fun b(k: String, d: Boolean) = m[k]?.let { it == "1" } ?: d
            val d = AppDesignTokens()
            return d.copy(
                brandColor = s("brand", d.brandColor),
                accentColor = s("accent", d.accentColor),
                backgroundColor = s("bg", d.backgroundColor),
                surfaceColor = s("surface", d.surfaceColor),
                textColor = s("text", d.textColor),
                mutedColor = s("muted", d.mutedColor),
                onBrandColor = s("onbrand", d.onBrandColor),
                buttonHeightDp = n("bh", d.buttonHeightDp),
                buttonMinWidthDp = n("bw", d.buttonMinWidthDp),
                buttonPaddingHDp = n("bp", d.buttonPaddingHDp),
                buttonTextSp = n("bt", d.buttonTextSp),
                buttonRadiusDp = n("br", d.buttonRadiusDp),
                cardRadiusDp = n("cr", d.cardRadiusDp),
                posterRadiusDp = n("pr", d.posterRadiusDp),
                posterAspectX100 = n("pa", d.posterAspectX100),
                spacingScalePct = n("sp", d.spacingScalePct),
                fontScalePct = n("fs", d.fontScalePct),
                heroHeightDp = n("hero", d.heroHeightDp),
                railTitleSp = n("rail", d.railTitleSp),
                bottomBarHeightDp = n("barh", d.bottomBarHeightDp),
                iconSizeDp = n("icon", d.iconSizeDp),
                chipRadiusDp = n("chip", d.chipRadiusDp),
                bottomBarShow = b("bar", true),
                tabLabelsShow = b("labels", true),
                tabIconsShow = b("icons_show", true),
                tabOrder = m["order"]?.split(",")?.filter { it.isNotBlank() }
                    ?.takeIf { it.isNotEmpty() } ?: d.tabOrder,
                tabShow = m.filterKeys { it.startsWith("tabshow_") }
                    .mapKeys { it.key.removePrefix("tabshow_") }
                    .mapValues { it.value == "1" },
                tabLabels = m.filterKeys { it.startsWith("tablabel_") }
                    .mapKeys { it.key.removePrefix("tablabel_") },
                icons = m.filterKeys { it.startsWith("icon_") && it != "icons_show" }
                    .mapKeys { it.key.removePrefix("icon_") }
                    .mapValues { (_, v) ->
                        val p = v.split("|")
                        IconSpec(p.getOrElse(0) { "" }, p.getOrElse(1) { "" },
                            p.getOrElse(2) { "" }, p.getOrElse(3) { "1" } == "1")
                    },
                features = m.filterKeys { it.startsWith("feat_") }
                    .mapKeys { it.key.removePrefix("feat_") }
                    .mapValues { it.value == "1" },
                bannerText = m["banner"] ?: "",
                toastText = m["toast"] ?: "",
                openScreen = m["open"] ?: "",
                hiddenSections = m["hidden"]?.split(",")
                    ?.filter { it.isNotBlank() }?.toSet() ?: emptySet(),
                sectionOrderOverride = m["secorder"]?.split(",")
                    ?.filter { it.isNotBlank() } ?: emptyList(),
                adsOverride = m["adsov"]?.takeIf { it.isNotBlank() }
                    ?.let { it == "1" },
                trailerOverride = m["trailov"]?.takeIf { it.isNotBlank() }
                    ?.let { it == "1" },
                helperEnabled = b("henabled", true),
                helperWifiOnlyDefault = b("hwifi", true),
                helperChargingOnlyDefault = b("hcharge", false),
                helperDailyCap = n("hcap", 50),
                helperDataMbDay = n("hdata", 5),
                helperBatteryMinPct = n("hbatt", 30),
                helperRewardEnabled = b("hrew", true),
                helperRewardHoursPerDay = n("hrew_h", 4),
                helperRewardRequiredTasks = n("hrew_t", 10),
                helperRewardRequiredMinutes = n("hrew_m", 0),
                premiumForAll = b("pall", true),
            )
        }
    }
}
