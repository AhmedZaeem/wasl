package wasl.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.encodeToJsonElement

private val wire = Json { explicitNulls = false }

internal fun PageMessage.toWire(): String {
    val fields = wire.encodeToJsonElement(PageMessage.serializer(), this) as JsonObject
    return JsonObject(fields + ("v" to JsonPrimitive(1))).toString()
}
