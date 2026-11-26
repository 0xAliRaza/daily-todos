package com.aliraza.dailytodos.core.backup

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * Brings an older backup up to the current version before it is decoded, so decoding stays strict and
 * there is one set of file classes. Each step changes only what its version changed.
 */
internal object BackupUpgrade {
    fun toCurrent(root: JsonObject): JsonObject {
        var file = root
        if (file.version() == V1) file = v1ToV2(file)
        if (file.version() == V2) file = v2ToV3(file)
        return file
    }

    /** Version 2 records focus sessions and drops the "breaks" switch: every focus end offers a break. */
    private fun v1ToV2(file: JsonObject): JsonObject {
        val settings = file["settings"] as? JsonObject ?: return file
        return JsonObject(
            file + mapOf(
                "version" to JsonPrimitive(V2),
                "settings" to JsonObject(settings - "breaksEnabled"),
                "focusSessions" to JsonArray(emptyList()),
            ),
        )
    }

    /**
     * Version 3 drops the "undated tasks get tomorrow" switch: a task without a date stays undated. Tasks
     * gain an optional repeat, which older files simply lack.
     */
    private fun v2ToV3(file: JsonObject): JsonObject {
        val settings = file["settings"] as? JsonObject ?: return file
        return JsonObject(
            file + mapOf(
                "version" to JsonPrimitive(V3),
                "settings" to JsonObject(settings - "undatedGetsTomorrow"),
            ),
        )
    }

    private fun JsonObject.version(): Int? = get("version")?.jsonPrimitive?.intOrNull

    private const val V1 = 1
    private const val V2 = 2
    private const val V3 = 3
}
