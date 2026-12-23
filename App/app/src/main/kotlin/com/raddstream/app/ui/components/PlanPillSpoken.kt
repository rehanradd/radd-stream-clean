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

/**
 * Recommended marker spoken line (23 Dec 2026): the quality sheet's
 * green dot and the batch row's star paint "this is the recommended
 * pick" but said nothing. The batch row has no caller today (see
 * DetailQualityBatchRow), so its star half is dormant; the sheet
 * dot half is live. The marker now speaks the one plain word
 * "Recommended" — unless the painted title beside it already says
 * it (the DOWNLOAD sheet's "Auto · Recommended" row), so the word
 * is heard exactly once. Painting is unchanged everywhere this is
 * used. Pure so the once-only rule is testable without a device.
 */
internal fun recommendedMarkerSpokenLine(paintedTitle: String): String? =
    if (Regex("""\bRecommended\b""", RegexOption.IGNORE_CASE).containsMatchIn(paintedTitle)) {
        null
    } else {
        "Recommended"
    }

/**
 * Quality selector chip spoken line (23 Dec 2026): the chip paints a
 * lock glyph plus the top band this viewer may not take ("4K"), and
 * used to speak jargon ("Upgrade to unlock 4K"). It now speaks the
 * painted band and the plain plan, in the same words as the sheet's
 * lock glyph: "4K picture quality, VIP plan" — no "upgrade",
 * "unlock", "locked" or "included" claim, and no band or cap is
 * invented here (a blank painted band speaks the plan only).
 * Painting is unchanged. Pure so the wording is testable.
 */
internal fun qualityPlanChipSpokenLine(paintedBand: String): String {
    val band = paintedBand.trim()
    val plan = planPillSpokenLine("VIP")
    return if (band.isEmpty()) plan else "$band picture quality, $plan"
}
