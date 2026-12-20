package com.coowatch.push.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/**
 * Standard backend error envelope produced by `config.api.error_response`.
 */
@Serializable
data class ApiErrorResponse(
    val code: String = "UNKNOWN",
    val message: String = "",
    val details: Map<String, JsonElement> = emptyMap(),
    @SerialName("request_id") val requestId: String? = null,
)

/**
 * Exception thrown by [com.coowatch.push.core.api.CoowatchApiClient] for non-2xx HTTP responses.
 */
class CoowatchApiException(
    val statusCode: Int,
    val errorCode: String,
    override val message: String,
    val requestId: String? = null,
    cause: Throwable? = null,
) : RuntimeException(message, cause) {
    val isUnauthorized: Boolean get() = statusCode == 401
    val isForbidden: Boolean get() = statusCode == 403
    val isNotFound: Boolean get() = statusCode == 404
    val isRateLimited: Boolean get() = statusCode == 429
}
