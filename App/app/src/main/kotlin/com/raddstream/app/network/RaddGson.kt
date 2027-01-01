package com.raddstream.app.network

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.TypeAdapter
import com.google.gson.reflect.TypeToken
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import com.google.gson.stream.JsonWriter

/**
 * The one Gson configuration the whole app must use.
 *
 * WHY THE LENIENT ADAPTERS EXIST
 * ------------------------------
 * The backend is SQLite behind `json.dumps`, so the JSON type of a column follows the
 * column's storage affinity, not the model's intent:
 *  - `download_sources.is_temporary` / `is_resumable` are INTEGER 0/1 and arrive as
 *    `1` / `0` from `GET /api/v1/posts/{id}` (a bare `SELECT *`), while
 *    `resolve_live_source()` wraps them in `bool()` and arrives as `true` / `false` from
 *    `GET /api/v1/stream`. Same concept, two JSON spellings on two live endpoints, and
 *    `API_V2.md` §6 promises booleans again.
 *  - `posts.year` / `posts.tmdb_id` are INTEGER-affinity but SQLite keeps a value that
 *    does not look numeric (a `"2017-2019"` range some scrapers emit) as TEXT.
 *
 * Gson's built-in adapters throw `JsonSyntaxException` on those surprises, which in an
 * Android app means a crash on one bad catalog row. Each adapter below therefore accepts
 * every spelling the server can legitimately produce, maps what it cannot understand to
 * `null` (= "no evidence", never a fabricated value), and can never crash the client.
 *
 * Registration is by boxed hierarchy type, so it applies to the nullable Kotlin fields
 * (`Int?`, `Boolean?`, …) that the wire models use for exactly that reason.
 */
/**
 * Perf lane E: one shared instance. Gson is thread-safe and every
 * adapter below is stateless, but a fresh Gson per call (the old
 * behaviour) starts with a cold reflective-adapter cache, so the
 * first parse of each model type re-derives its adapter. Callers
 * that parse per-request (error envelopes, prepare) paid that on
 * every call. [buildRaddGson] keeps its name/API for all callers.
 */
private val sharedRaddGson: Gson by lazy { buildSharedRaddGson() }

fun buildRaddGson(): Gson = sharedRaddGson

private fun buildSharedRaddGson(): Gson = GsonBuilder()
    .registerTypeHierarchyAdapter(java.lang.Integer::class.java, LenientIntAdapter())
    .registerTypeHierarchyAdapter(java.lang.Long::class.java, LenientLongAdapter())
    .registerTypeHierarchyAdapter(java.lang.Double::class.java, LenientDoubleAdapter())
    .registerTypeHierarchyAdapter(java.lang.Boolean::class.java, LenientBooleanAdapter())
    // 24 Dec RecipeWire census: one shape surprise (numeric id,
    // headers as a name/value list, a lone string where a list
    // belongs) used to throw and kill the whole play response.
    // Same contract as the scalar adapters: normalize every
    // spelling the server can produce, unknown becomes empty/null.
    .registerTypeHierarchyAdapter(String::class.java, LenientStringAdapter())
    // Exact-type registration does not bind Kotlin Map/List wire
    // fields (variance/wildcard spellings), so match by raw type +
    // type arguments in a factory instead. Only String-valued
    // maps and String/Int lists are claimed; every other map/list
    // keeps Gson's default adapter.
    .registerTypeAdapterFactory(LenientShapeFactory())
    .create()

/** Claims Map<String,String>, List<String>, List<Int> in any
 *  wildcard spelling; everything else falls through to Gson. */
class LenientShapeFactory : com.google.gson.TypeAdapterFactory {
    override fun <T> create(
        gson: Gson,
        type: TypeToken<T>,
    ): TypeAdapter<T>? {
        val raw = type.rawType
        val args = (type.type as? java.lang.reflect.ParameterizedType)
            ?.actualTypeArguments ?: return null
        fun argClass(a: java.lang.reflect.Type): Class<*>? = when (a) {
            is Class<*> -> a
            is java.lang.reflect.WildcardType ->
                a.upperBounds.firstOrNull() as? Class<*>
            else -> null
        }
        val classes = args.map { argClass(it) }
        @Suppress("UNCHECKED_CAST")
        return when {
            raw == Map::class.java && classes ==
                listOf(String::class.java, String::class.java) ->
                LenientStringMapAdapter() as TypeAdapter<T>
            raw == List::class.java &&
                classes == listOf(String::class.java) ->
                LenientStringListAdapter() as TypeAdapter<T>
            raw == List::class.java && classes ==
                listOf(java.lang.Integer::class.java) ->
                LenientIntListAdapter() as TypeAdapter<T>
            else -> null
        }
    }
}

/** String | number | boolean -> String; object/array -> null (skipped). */
class LenientStringAdapter : TypeAdapter<String?>() {
    override fun write(out: JsonWriter, value: String?) {
        if (value == null) out.nullValue() else out.value(value)
    }

    override fun read(reader: JsonReader): String? = when (reader.peek()) {
        JsonToken.NULL -> { reader.nextNull(); null }
        JsonToken.STRING, JsonToken.NUMBER -> reader.nextString()
        JsonToken.BOOLEAN -> reader.nextBoolean().toString()
        else -> { reader.skipValue(); null }
    }
}

/**
 * Map<String,String> from: an object (scalar values stringified,
 * nested values skipped), a list of {name|key, value} objects or
 * [name, value] pairs, or "Name: value" lines. Anything else is
 * an empty map, never a throw — headers/fields must not kill a
 * whole recipe response.
 */
class LenientStringMapAdapter : TypeAdapter<Map<String, String>?>() {
    override fun write(out: JsonWriter, value: Map<String, String>?) {
        if (value == null) { out.nullValue(); return }
        out.beginObject()
        for ((k, v) in value) out.name(k).value(v)
        out.endObject()
    }

    override fun read(reader: JsonReader): Map<String, String>? {
        val out = LinkedHashMap<String, String>()
        when (reader.peek()) {
            JsonToken.NULL -> { reader.nextNull(); return null }
            JsonToken.BEGIN_OBJECT -> {
                reader.beginObject()
                while (reader.hasNext()) {
                    val name = reader.nextName()
                    when (reader.peek()) {
                        JsonToken.STRING, JsonToken.NUMBER ->
                            out[name] = reader.nextString()
                        JsonToken.BOOLEAN ->
                            out[name] = reader.nextBoolean().toString()
                        else -> reader.skipValue()
                    }
                }
                reader.endObject()
            }
            JsonToken.BEGIN_ARRAY -> {
                reader.beginArray()
                while (reader.hasNext()) {
                    when (reader.peek()) {
                        JsonToken.BEGIN_OBJECT -> {
                            var name: String? = null
                            var value: String? = null
                            reader.beginObject()
                            while (reader.hasNext()) {
                                val key = reader.nextName()
                                val scalar = when (reader.peek()) {
                                    JsonToken.STRING, JsonToken.NUMBER ->
                                        reader.nextString()
                                    JsonToken.BOOLEAN ->
                                        reader.nextBoolean().toString()
                                    else -> { reader.skipValue(); null }
                                }
                                when (key.lowercase()) {
                                    "name", "key", "header" -> name = scalar
                                    "value", "val" -> value = scalar
                                }
                            }
                            reader.endObject()
                            if (!name.isNullOrBlank() && value != null) {
                                out[name] = value
                            }
                        }
                        JsonToken.BEGIN_ARRAY -> {
                            val pair = ArrayList<String>()
                            reader.beginArray()
                            while (reader.hasNext()) {
                                when (reader.peek()) {
                                    JsonToken.STRING, JsonToken.NUMBER ->
                                        pair += reader.nextString()
                                    JsonToken.BOOLEAN ->
                                        pair += reader.nextBoolean().toString()
                                    else -> reader.skipValue()
                                }
                            }
                            reader.endArray()
                            if (pair.size >= 2 && pair[0].isNotBlank()) {
                                out[pair[0]] = pair[1]
                            }
                        }
                        else -> reader.skipValue()
                    }
                }
                reader.endArray()
            }
            JsonToken.STRING -> {
                for (line in reader.nextString().lines()) {
                    val idx = line.indexOf(':')
                    if (idx > 0) {
                        out[line.substring(0, idx).trim()] =
                            line.substring(idx + 1).trim()
                    }
                }
            }
            else -> reader.skipValue()
        }
        return out
    }
}

/** List<String> from an array of scalars or one lone scalar. */
class LenientStringListAdapter : TypeAdapter<List<String>?>() {
    override fun write(out: JsonWriter, value: List<String>?) {
        if (value == null) { out.nullValue(); return }
        out.beginArray()
        for (item in value) out.value(item)
        out.endArray()
    }

    override fun read(reader: JsonReader): List<String>? {
        val out = ArrayList<String>()
        when (reader.peek()) {
            JsonToken.NULL -> { reader.nextNull(); return null }
            JsonToken.BEGIN_ARRAY -> {
                reader.beginArray()
                while (reader.hasNext()) {
                    when (reader.peek()) {
                        JsonToken.STRING, JsonToken.NUMBER ->
                            out += reader.nextString()
                        JsonToken.BOOLEAN ->
                            out += reader.nextBoolean().toString()
                        else -> reader.skipValue()
                    }
                }
                reader.endArray()
            }
            JsonToken.STRING, JsonToken.NUMBER -> out += reader.nextString()
            JsonToken.BOOLEAN -> out += reader.nextBoolean().toString()
            else -> reader.skipValue()
        }
        return out
    }
}

/** List<Int> from an array or one lone number/string (expect_status). */
class LenientIntListAdapter : TypeAdapter<List<Int>?>() {
    override fun write(out: JsonWriter, value: List<Int>?) {
        if (value == null) { out.nullValue(); return }
        out.beginArray()
        for (item in value) out.value(item.toLong())
        out.endArray()
    }

    override fun read(reader: JsonReader): List<Int>? {
        val out = ArrayList<Int>()
        when (reader.peek()) {
            JsonToken.NULL -> { reader.nextNull(); return null }
            JsonToken.BEGIN_ARRAY -> {
                reader.beginArray()
                while (reader.hasNext()) {
                    when (reader.peek()) {
                        JsonToken.NUMBER, JsonToken.STRING ->
                            parseLenientInt(reader.nextString())
                                ?.let { out += it }
                        else -> reader.skipValue()
                    }
                }
                reader.endArray()
            }
            JsonToken.NUMBER, JsonToken.STRING ->
                parseLenientInt(reader.nextString())?.let { out += it }
            else -> reader.skipValue()
        }
        return out
    }
}

/** Integer | "2026" | "2026.0" | null → Int?. Anything unparseable is null, not 0. */
class LenientIntAdapter : TypeAdapter<Int?>() {
    override fun write(out: JsonWriter, value: Int?) {
        if (value == null) out.nullValue() else out.value(value.toLong())
    }

    override fun read(reader: JsonReader): Int? = when (reader.peek()) {
        JsonToken.NULL -> { reader.nextNull(); null }
        JsonToken.BOOLEAN -> { reader.nextBoolean(); null }
        JsonToken.BEGIN_OBJECT, JsonToken.BEGIN_ARRAY -> { reader.skipValue(); null }
        else -> parseLenientInt(reader.nextString())
    }
}

/** Same contract as [LenientIntAdapter] for 64-bit columns (`file_size_bytes`). */
class LenientLongAdapter : TypeAdapter<Long?>() {
    override fun write(out: JsonWriter, value: Long?) {
        if (value == null) out.nullValue() else out.value(value)
    }

    override fun read(reader: JsonReader): Long? = when (reader.peek()) {
        JsonToken.NULL -> { reader.nextNull(); null }
        JsonToken.BOOLEAN -> { reader.nextBoolean(); null }
        JsonToken.BEGIN_OBJECT, JsonToken.BEGIN_ARRAY -> { reader.skipValue(); null }
        else -> parseLenientLong(reader.nextString())
    }
}

/** REAL columns (`speed_mbps`, `imdb_rating` if a future build sends a number). */
class LenientDoubleAdapter : TypeAdapter<Double?>() {
    override fun write(out: JsonWriter, value: Double?) {
        if (value == null) out.nullValue() else out.value(value)
    }

    override fun read(reader: JsonReader): Double? = when (reader.peek()) {
        JsonToken.NULL -> { reader.nextNull(); null }
        JsonToken.BOOLEAN -> { reader.nextBoolean(); null }
        JsonToken.BEGIN_OBJECT, JsonToken.BEGIN_ARRAY -> { reader.skipValue(); null }
        else -> reader.nextString().trim().toDoubleOrNull()
    }
}

/**
 * Boolean | 0/1 | "true"/"false" | null → Boolean?.
 * This is the field type that the previous model got wrong (`isTemporary: Int?` against a
 * JSON boolean), so both spellings are now legal by design on every endpoint.
 */
class LenientBooleanAdapter : TypeAdapter<Boolean?>() {
    override fun write(out: JsonWriter, value: Boolean?) {
        if (value == null) out.nullValue() else out.value(value)
    }

    override fun read(reader: JsonReader): Boolean? = when (reader.peek()) {
        JsonToken.NULL -> { reader.nextNull(); null }
        JsonToken.BOOLEAN -> reader.nextBoolean()
        JsonToken.BEGIN_OBJECT, JsonToken.BEGIN_ARRAY -> { reader.skipValue(); null }
        else -> parseLenientBoolean(reader.nextString())
    }
}

internal fun parseLenientInt(raw: String?): Int? {
    val text = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    text.toIntOrNull()?.let { return it }
    val asDouble = text.toDoubleOrNull()
    if (asDouble != null && asDouble.isFinite()) return asDouble.toInt()
    // "S07", "(01-06)" and friends: first digit run is the number, if any.
    return Regex("\\d+").find(text)?.value?.toIntOrNull()
}

internal fun parseLenientLong(raw: String?): Long? {
    val text = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    text.toLongOrNull()?.let { return it }
    val asDouble = text.toDoubleOrNull()
    if (asDouble != null && asDouble.isFinite()) return asDouble.toLong()
    return Regex("\\d+").find(text)?.value?.toLongOrNull()
}

internal fun parseLenientBoolean(raw: String?): Boolean? {
    val text = raw?.trim()?.lowercase() ?: return null
    return when (text) {
        "true", "1", "yes", "y" -> true
        "false", "0", "no", "n" -> false
        else -> null
    }
}
