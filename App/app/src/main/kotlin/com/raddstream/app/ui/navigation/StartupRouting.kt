package com.raddstream.app.ui.navigation

/**
 * Where a cold start lands, as a pure rule — no store, no network, no clock.
 *
 * Fresh-start rule (25 Dec 2026): splash, then Home directly. No disclaimer
 * page, no "What you watch" page, no consent stop on a fresh install.
 * Disclaimer, watch choice and usage totals live in Settings, where the
 * viewer can read and change them. The Region route still exists for the
 * Settings door only; it is never a start destination.
 */
enum class StartDestination {
    Home,
}

@Suppress("UNUSED_PARAMETER")
fun resolveStartDestination(
    regionUnanswered: Boolean = false,
): StartDestination = StartDestination.Home
