package com.raddstream.app.player

/** RAM tier decided at first install/first play; existing user settings never overwritten. */
enum class RamTier { LOW, MID, HIGH }

data class TierDefaults(
    val autoQualityCeiling: Int,
    val manualQualityCeiling: Int,
    val preloadIntroBytes: Long,
    val posterMemoryCapBytes: Long,
)

object DeviceTier {
    fun isLow(totalMemBytes: Long, isLowRamDevice: Boolean, sdkInt: Int): Boolean =
        tier(totalMemBytes, isLowRamDevice, sdkInt) == RamTier.LOW

    fun tier(totalMemBytes: Long, isLowRamDevice: Boolean, sdkInt: Int): RamTier = when {
        isLowRamDevice -> RamTier.LOW
        totalMemBytes in 1..(2.75 * 1024 * 1024 * 1024).toLong() -> RamTier.LOW
        sdkInt <= 28 && totalMemBytes in 1..(3.5 * 1024 * 1024 * 1024).toLong() -> RamTier.LOW
        totalMemBytes in 1..(5.5 * 1024 * 1024 * 1024).toLong() -> RamTier.MID
        else -> RamTier.HIGH
    }

    /** First-install defaults only; a saved user choice always wins over these. */
    fun defaults(tier: RamTier): TierDefaults = when (tier) {
        // 2GB: Auto 480, manual cap 720, intro preload small, posters capped.
        RamTier.LOW -> TierDefaults(480, 720, 4L * 1024 * 1024, 32L * 1024 * 1024)
        // 4GB: Auto 720, manual 1080.
        RamTier.MID -> TierDefaults(720, 1080, 8L * 1024 * 1024, 64L * 1024 * 1024)
        // 6GB+: Auto 720 start, manual full.
        RamTier.HIGH -> TierDefaults(720, 2160, 10L * 1024 * 1024, 0L)
    }
}
