package com.coowatch.push.core.api

import kotlinx.serialization.json.Json

/**
 * Shared `kotlinx.serialization` JSON configuration across `:core`, `:mobile`, and `:wear`.
 */
object CoowatchJson {
    val instance: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
        isLenient = false
    }
}
