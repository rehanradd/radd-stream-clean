package com.raddstream.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** Owned/synthetic identity separation: E1 never seeds E3, fresh title own clock. */
class ResumeIdentityTest {

    @Test
    fun `opened episode wins over stale staged scope`() {
        // Scope staged for E1, bundle opened E3: identity is E3.
        val e3 = ResumeIdentity.identity("work-a", 10, 0L, 1, 1, 1, 3)
        assertEquals("work-a|10|0|1:3", e3)
        val e1 = ResumeIdentity.identity("work-a", 10, 0L, 1, 1, 1, 1)
        assertNotEquals(e1, e3)
    }

    @Test
    fun `degraded zero target falls back to scope episode`() {
        assertEquals(
            "work-a|10|0|2:5",
            ResumeIdentity.identity("work-a", 10, 0L, 2, 5, 0, 0),
        )
        // Movie: scope and target both 0/0 stays the movie identity.
        assertEquals(
            "work-a|10|0|0:0",
            ResumeIdentity.identity("work-a", 10, 0L, 0, 0, 0, 0),
        )
    }

    @Test
    fun `different title never shares identity or map key`() {
        val a = ResumeIdentity.identity("work-a", 10, 0L, 0, 0, 0, 0)
        val b = ResumeIdentity.identity("work-b", 11, 0L, 0, 0, 0, 0)
        assertNotEquals(a, b)
        assertNotEquals(
            ResumeIdentity.mapKey("handle-1", a),
            ResumeIdentity.mapKey("handle-1", b),
        )
    }

    @Test
    fun `same title episode re-mint keeps resume key`() {
        val id = ResumeIdentity.identity("work-a", 10, 0L, 1, 3, 1, 3)
        assertEquals(
            ResumeIdentity.mapKey("old-handle", id),
            ResumeIdentity.mapKey("new-minted-handle", id),
        )
    }

    @Test
    fun `unscoped files stay separate by handle`() {
        val id = ResumeIdentity.identity(null, 0, 0L, 0, 0, 0, 0)
        assertEquals("unscoped|0:0", id)
        assertNotEquals(
            ResumeIdentity.mapKey("file:///a.mkv", id),
            ResumeIdentity.mapKey("file:///b.mkv", id),
        )
    }

    @Test
    fun `pack episode switch resets identity`() {
        val e1 = ResumeIdentity.identity("work-a", 10, 0L, 1, 1, 1, 1)
        val e2 = ResumeIdentity.identity("work-a", 10, 0L, 1, 1, 1, 2)
        assertNotEquals(e1, e2)
        assertEquals(1 to 2, ResumeIdentity.resolveSeasonEpisode(1, 1, 1, 2))
    }
}
