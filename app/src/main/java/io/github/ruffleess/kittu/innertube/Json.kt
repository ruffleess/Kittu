package io.github.ruffleess.kittu.innertube

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

fun JsonElement?.at(vararg path: Any): JsonElement? {
    var current: JsonElement? = this
    for (key in path) {
        current = when (key) {
            is String -> (current as? JsonObject)?.get(key)
            is Int -> (current as? JsonArray)?.getOrNull(key)
            else -> null
        } ?: return null
    }
    return current
}

val JsonElement?.str: String?
    get() = (this as? JsonPrimitive)?.takeIf { it.isString }?.content

val JsonElement?.raw: String?
    get() = (this as? JsonPrimitive)?.content

val JsonElement?.list: List<JsonElement>
    get() = (this as? JsonArray) ?: emptyList()

fun JsonElement?.findAll(key: String, out: MutableList<JsonElement> = mutableListOf()): List<JsonElement> {
    when (this) {
        is JsonObject -> for ((k, v) in this) {
            if (k == key) out.add(v) else v.findAll(key, out)
        }
        is JsonArray -> for (v in this) v.findAll(key, out)
        else -> Unit
    }
    return out
}

fun JsonElement?.findFirst(key: String): JsonElement? {
    when (this) {
        is JsonObject -> {
            this[key]?.let { return it }
            for (v in values) v.findFirst(key)?.let { return it }
        }
        is JsonArray -> for (v in this) v.findFirst(key)?.let { return it }
        else -> Unit
    }
    return null
}

fun JsonElement?.text(): String? {
    val runs = at("runs").list
    if (runs.isNotEmpty()) return runs.joinToString("") { it.at("text").str.orEmpty() }.ifBlank { null }
    return at("simpleText").str
}
