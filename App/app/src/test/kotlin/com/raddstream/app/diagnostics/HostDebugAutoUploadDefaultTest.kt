package com.raddstream.app.diagnostics

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 31 Dec 2026 audit: backend auto_upload_default must pre-tick
 *  the visible Diagnostics checkbox; operator touch wins. */
class HostDebugAutoUploadDefaultTest {
    @Test fun backendDefaultPreTicksUntouchedCheckbox() {
        assertTrue(hostDebugAutoUploadInitial(true, false, false))
        assertFalse(hostDebugAutoUploadInitial(false, false, true))
    }
    @Test fun operatorTouchWinsOverLateConfig() {
        assertFalse(hostDebugAutoUploadInitial(true, true, false))
        assertTrue(hostDebugAutoUploadInitial(false, true, true))
    }
    @Test fun unloadedConfigKeepsCurrent() {
        assertTrue(hostDebugAutoUploadInitial(null, false, true))
        assertFalse(hostDebugAutoUploadInitial(null, false, false))
    }
    @Test fun configFetchFailureDisablesUpload() {
        // F6: defaults had uploadEnabled=true, so a failed config
        // fetch re-enabled upload the backend may have disabled.
        assertFalse(hostDebugConfigOnFetchFailure().uploadEnabled)
        assertFalse(hostDebugConfigOnFetchFailure().sanitized().uploadEnabled)
    }
}
