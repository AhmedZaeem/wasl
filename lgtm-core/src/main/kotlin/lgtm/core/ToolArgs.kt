package lgtm.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import wasl.core.ToolInputError

internal fun badArgs(message: String): Nothing = throw ToolInputError("bad_args", message)

internal fun JsonObject.text(name: String, max: Int): String {
    val value = (this[name] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()
    if (value.isNullOrEmpty()) badArgs("$name must be a text that is not empty.")
    if (value.length > max) throw ToolInputError("too_long", "$name can have $max letters at most.")
    return value
}

internal fun JsonObject.number(name: String): Int =
    (this[name] as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull ?: badArgs("$name must be a whole number.")

internal fun JsonObject.items(name: String, sizes: IntRange): List<JsonElement> =
    (this[name] as? JsonArray)?.takeIf { it.size in sizes }
        ?: badArgs("$name must be a list of ${sizes.first} to ${sizes.last} items.")
