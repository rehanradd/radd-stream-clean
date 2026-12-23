package com.raddstream.app.player.recipe

import com.raddstream.app.BuildConfig
import com.raddstream.app.network.models.WireRecipe

/**
 * Debug-only forced-fallback proof toggle (Limrun): when ON in a
 * DEBUG build, the runner force-fails the best copy (and any
 * excluded host/recipe id) so silent fallback to the next copy is
 * proven on device. Release builds ignore every flag here — the
 * setters are no-ops and [filter] returns the list untouched, so
 * this can never affect a shipped APK even if a flag leaks.
 */
object DebugForceFail {
    @Volatile
    var forceFailBest: Boolean = false
        private set

    @Volatile
    var excludedHosts: Set<String> = emptySet()
        private set

    /** Toggle from the debug harness; returns the new state. */
    fun toggleForceFailBest(debugBuild: Boolean = BuildConfig.DEBUG): Boolean {
        if (!debugBuild) {
            forceFailBest = false
            return false
        }
        forceFailBest = !forceFailBest
        return forceFailBest
    }

    fun setExcludedHosts(
        hosts: Collection<String>,
        debugBuild: Boolean = BuildConfig.DEBUG,
    ) {
        excludedHosts = if (!debugBuild) emptySet() else
            hosts.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
    }

    fun clear() {
        forceFailBest = false
        excludedHosts = emptySet()
    }

    fun isActive(debugBuild: Boolean = BuildConfig.DEBUG): Boolean =
        debugBuild && (forceFailBest || excludedHosts.isNotEmpty())

    /**
     * Recipes the runner may try. Debug + toggle: excluded hosts /
     * recipe ids drop out, and force-fail-best drops the first
     * (best) remaining copy. Release: untouched.
     */
    fun filter(
        recipes: List<WireRecipe>,
        debugBuild: Boolean = BuildConfig.DEBUG,
    ): List<WireRecipe> {
        if (!isActive(debugBuild)) return recipes
        val kept = recipes.filter { recipe ->
            val host = recipe.host?.trim()?.lowercase()
            val id = recipe.recipeId?.trim()?.lowercase()
            host !in excludedHosts && id !in excludedHosts
        }
        return if (forceFailBest && kept.isNotEmpty()) kept.drop(1) else kept
    }
}
