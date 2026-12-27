package com.raddstream.app.diagnostics

/** Saved debug scripts: name + whitelist script text only, capped. */
object DiagnosticsScriptStore {
    const val MAX_SAVED = 20
    data class Saved(val name: String, val script: String)
    private val nameOk = Regex("[A-Za-z0-9 _-]{1,40}")
    fun validName(name: String) = nameOk.matches(name.trim())
    fun upsert(list: List<Saved>, name: String, script: String): List<Saved>? {
        val n = name.trim()
        if (!validName(n) || script.isBlank() ||
            script.toByteArray(Charsets.UTF_8).size > DiagnosticsScriptRunner.MAX_SCRIPT_BYTES) return null
        return (list.filterNot { it.name.equals(n, true) } + Saved(n, script)).takeLast(MAX_SAVED)
    }
    fun encode(list: List<Saved>): String =
        list.joinToString("\n@@\n") { it.name + "\n" + it.script }
    fun decode(text: String): List<Saved> =
        text.split("\n@@\n").mapNotNull { block ->
            val lines = block.lines(); if (lines.size < 2) null
            else Saved(lines[0].trim(), lines.drop(1).joinToString("\n"))
                .takeIf { validName(it.name) && it.script.isNotBlank() }
        }.takeLast(MAX_SAVED)
}
