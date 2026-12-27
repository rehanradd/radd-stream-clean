package com.raddstream.app.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Owned-fixture purge decision: poisoned clocks clear exactly once. */
class ResumeIdentityPurgeTest {

    @Test
    fun `purge clears and marks only when not done`() = runBlocking {
        var clears = 0
        var marks = 0
        assertTrue(
            runResumeIdentityPurgeOnce(
                alreadyDone = false,
                clear = { clears++ },
                markDone = { marks++ },
            ),
        )
        assertEquals(1, clears)
        assertEquals(1, marks)
        // Second launch: identity-proved clocks are never purged.
        assertFalse(
            runResumeIdentityPurgeOnce(
                alreadyDone = true,
                clear = { clears++ },
                markDone = { marks++ },
            ),
        )
        assertEquals(1, clears)
        assertEquals(1, marks)
    }

    @Test
    fun `failed clear never marks done`() = runBlocking {
        var marks = 0
        val failed = runCatching {
            runResumeIdentityPurgeOnce(
                alreadyDone = false,
                clear = { throw IllegalStateException("owned fixture") },
                markDone = { marks++ },
            )
        }
        assertTrue(failed.isFailure)
        assertEquals(0, marks)
    }
}
