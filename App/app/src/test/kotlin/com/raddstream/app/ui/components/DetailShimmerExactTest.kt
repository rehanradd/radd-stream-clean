package com.raddstream.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

/** Exact Detail shimmer: 1100ms, alpha 0.10, same geometry skeleton. */
class DetailShimmerExactTest {
    @Test fun shimmerExactTokens() {
        assertEquals(1100, SHIMMER_PERIOD_MS)
        assertEquals(0.10f, SHIMMER_HIGHLIGHT_ALPHA, 0.001f)
    }
}
