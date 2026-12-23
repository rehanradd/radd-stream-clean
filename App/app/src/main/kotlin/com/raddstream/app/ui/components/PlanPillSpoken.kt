package com.raddstream.app.ui.components

/**
 * Plan pill spoken line (23 Dec 2026): what a screen reader hears
 * for a plan/tier pill, in plain words — the painting is unchanged
 * everywhere this is used.
 *
 * Known painted words only:
 * - "VIP" -> "VIP plan". "VIP" covers more than one truth (a VIP
 *   viewer, a rung that needs VIP, a sheet row this viewer may not
 *   take), so the spoken line names the plan and claims neither
 *   "included" nor "locked".
 * - "Free · up to 720p" -> "Free plan, up to 720p picture
 *   quality": the middle dot is dropped and the cap says what it
 *   caps. The cap number is the painted one, never invented here.
 * - "Standard" -> "Standard plan". A Standard rung is NOT called
 *   free: with the gate off, or for a VIP viewer, that rung is not
 *   a free-plan fact, and this helper does not know the free cap.
 *
 * Any other painted text is spoken as painted, so a future
 * producer word is never lost or mislabelled. Pure so the wording
 * is testable without a device.
 */
internal fun planPillSpokenLine(painted: String): String = when {
    painted == "VIP" -> "VIP plan"
    painted == "Standard" -> "Standard plan"
    painted.startsWith("Free \u00b7 up to ") -> {
        val cap = painted.removePrefix("Free \u00b7 up to ").trim()
        if (cap.isEmpty()) painted else "Free plan, up to $cap picture quality"
    }
    else -> painted
}
