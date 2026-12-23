package com.raddstream.app.data

/**
 * Panel script architecture (owner decision 05:04 PKT 23 Dec 2026).
 * Safe Rules DSL runs today (whitelist actions only, interpreted in
 * PanelKnobs.designTokens). Sandboxed JavaScript is JS-ready through
 * this interface only: no JS engine is bundled yet, so [JsScriptEngine]
 * safely returns the last-good tokens and never crashes the app.
 * Whitelist APIs for a future engine: showBanner, hide/show button or
 * section, setThemeColor, setSectionOrder, getTime, getLanguage,
 * getUserType, requestHelperTask. NO file/contacts/camera/mic/
 * password/arbitrary network. Timeout 50ms, unknown API refused.
 */
interface ScriptEngine {
    fun apply(tokens: AppDesignTokens, scriptVersion: Int): AppDesignTokens
}

object SafeRulesScriptEngine : ScriptEngine {
    override fun apply(tokens: AppDesignTokens, scriptVersion: Int) = tokens
}

object JsScriptEngine : ScriptEngine {
    /** No engine bundled: broken/future JS is ignored, last good wins. */
    override fun apply(tokens: AppDesignTokens, scriptVersion: Int) = tokens
}
