package com.raddstream.app.player

/** Low-device tier: 2GB phones report <2GiB total; many never set isLowRamDevice. */
object DeviceTier {
    fun isLow(totalMemBytes: Long, isLowRamDevice: Boolean, sdkInt: Int): Boolean =
        isLowRamDevice ||
            (totalMemBytes in 1..(2.75 * 1024 * 1024 * 1024).toLong()) ||
            (sdkInt <= 28 && totalMemBytes in 1..(3.5 * 1024 * 1024 * 1024).toLong())
}
