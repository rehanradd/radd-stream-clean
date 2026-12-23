package com.raddstream.app.share

import com.raddstream.app.data.RemoteFeatures
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * Lane6 (23 Dec owner decision): LAN share does not return and its
 * Settings card is gone, so serving is hard-off for every switch
 * combination — a stale persisted opt-in can never bind a socket
 * with no UI to stop it.
 */
class LanShareGateTest {

    @Test
    fun `share removed - even viewer plus operator never serves`() {
        assertFalse(LanShareRunner.shouldServe(wantedByViewer = true, allowedByOperator = true))
    }

    @Test
    fun `the operator can close a socket a viewer already opened`() {
        assertFalse(LanShareRunner.shouldServe(wantedByViewer = true, allowedByOperator = false))
    }

    @Test
    fun `the viewer can stop serving without the server doing anything`() {
        assertFalse(LanShareRunner.shouldServe(wantedByViewer = false, allowedByOperator = true))
    }

    @Test
    fun `nothing is served when nobody asked`() {
        assertFalse(LanShareRunner.shouldServe(wantedByViewer = false, allowedByOperator = false))
    }

    @Test
    fun `a board that has not answered yet keeps sharing off`() {
        assertFalse(RemoteFeatures().sharing)
        assertFalse(LanShareRunner.shouldServe(wantedByViewer = true, allowedByOperator = RemoteFeatures().sharing))
    }
}
