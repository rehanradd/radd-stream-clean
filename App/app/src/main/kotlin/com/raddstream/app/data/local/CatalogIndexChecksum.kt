package com.raddstream.app.data.local

import java.security.MessageDigest

/** Exact replica of backend catalog_index.py generation checksum. */
object CatalogIndexChecksum {
    fun generationOf(cards: List<CatalogCardEntity>): String {
        val digest = MessageDigest.getInstance("SHA-256")
        for (card in cards.sortedBy { it.workId }) {
            digest.update("${card.workId}:${rowHash(card)}\n".toByteArray(Charsets.UTF_8))
        }
        return digest.digest().hex().take(32)
    }

    fun rowHash(card: CatalogCardEntity): String {
        val canon = "{" +
            "\"poster_url\":${jsonValue(card.posterUrl)}," +
            "\"title\":${jsonValue(card.title)}," +
            "\"type\":${jsonValue(card.type)}," +
            "\"work_id\":${card.workId}," +
            "\"year\":${card.year?.toString() ?: "null"}" +
            "}"
        return MessageDigest.getInstance("SHA-256")
            .digest(canon.toByteArray(Charsets.UTF_8)).hex()
    }

    private fun jsonValue(value: String?): String {
        if (value == null) return "null"
        val out = StringBuilder("\"")
        for (ch in value) {
            when (ch) {
                '"' -> out.append("\\\"")
                '\\' -> out.append("\\\\")
                '\b' -> out.append("\\b")
                '\u000C' -> out.append("\\f")
                '\n' -> out.append("\\n")
                '\r' -> out.append("\\r")
                '\t' -> out.append("\\t")
                else -> if (ch.code < 0x20 || ch.code >= 0x7F) {
                    out.append("\\u%04x".format(ch.code))
                } else out.append(ch)
            }
        }
        return out.append('"').toString()
    }

    private fun ByteArray.hex(): String = joinToString("") { "%02x".format(it) }
}
