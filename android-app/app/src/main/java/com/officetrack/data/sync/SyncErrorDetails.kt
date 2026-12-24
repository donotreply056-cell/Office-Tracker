package com.officetrack.data.sync

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import retrofit2.HttpException
import java.io.IOException

internal fun HttpException.errorDetail(): String {
    val body = try {
        response()?.errorBody()?.string()
    } catch (exception: IOException) {
        null
    }
    val parsed = body?.let {
        try {
            Json.parseToJsonElement(it)
        } catch (exception: SerializationException) {
            null
        }
    }
    val detail = ((parsed as? JsonObject)?.get("detail") as? JsonPrimitive)
        ?.contentOrNull
        ?.takeIf { it.isNotBlank() }
    return detail ?: message().takeIf { it.isNotBlank() } ?: "HTTP ${code()}"
}
