package com.coowatch.push.core.api

import com.coowatch.push.core.model.AiPushJob
import com.coowatch.push.core.model.AiPushJobsResponse
import com.coowatch.push.core.model.ApiErrorResponse
import com.coowatch.push.core.model.AuthSession
import com.coowatch.push.core.model.BillingProductsResponse
import com.coowatch.push.core.model.BillingVerifyRequest
import com.coowatch.push.core.model.BillingVerifyResponse
import com.coowatch.push.core.model.CatalogDetailResponse
import com.coowatch.push.core.model.CatalogPageResponse
import com.coowatch.push.core.model.CatalogPreviewResponse
import com.coowatch.push.core.model.CoowatchApiException
import com.coowatch.push.core.model.CreateAiPushJobRequest
import com.coowatch.push.core.model.DemoAuthRequest
import com.coowatch.push.core.model.GoogleAuthRequest
import com.coowatch.push.core.model.LogoutResponse
import com.coowatch.push.core.model.MeResponse
import com.coowatch.push.core.model.PushArtifactDescriptor
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * HTTP client for the Coowatch mobile REST API (`/api/v1/mobile/...`).
 *
 * Uses OkHttp + `kotlinx.serialization` + cancellable coroutines.
 * Bearer tokens are attached automatically on authenticated API calls, and are ONLY attached
 * to [downloadArtifactBytes] when the target URL matches the API origin (never leaked to
 * third-party signed CDN URLs).
 */
class CoowatchApiClient(
    baseUrl: String,
    private val tokenStore: TokenStore,
    private val httpClient: OkHttpClient = defaultHttpClient(),
    private val json: Json = CoowatchJson.instance,
) {
    private val normalizedBaseUrl: HttpUrl = ensureTrailingSlash(baseUrl).toHttpUrl()

    // --- VERIFIED live backend endpoints (apps/accounts/mobile_urls.py) ---

    suspend fun authWithGoogle(idToken: String, deviceId: String = ""): AuthSession {
        val body = json.encodeToString(GoogleAuthRequest(idToken = idToken, deviceId = deviceId))
        val session: AuthSession = postJson(
            pathSegments = listOf("api", "v1", "mobile", "auth", "google"),
            bodyJson = body,
            authenticated = false,
        )
        tokenStore.saveToken(session.token, session.expiresAt)
        return session
    }

    suspend fun authDemo(deviceId: String = ""): AuthSession {
        val body = json.encodeToString(DemoAuthRequest(deviceId = deviceId))
        val session: AuthSession = postJson(
            pathSegments = listOf("api", "v1", "mobile", "auth", "demo"),
            bodyJson = body,
            authenticated = false,
        )
        tokenStore.saveToken(session.token, session.expiresAt)
        return session
    }

    suspend fun logout(): LogoutResponse {
        return try {
            postJson(
                pathSegments = listOf("api", "v1", "mobile", "auth", "logout"),
                bodyJson = "{}",
                authenticated = true,
            )
        } finally {
            tokenStore.clear()
        }
    }

    suspend fun getMe(): MeResponse {
        return getJson(
            pathSegments = listOf("api", "v1", "mobile", "me"),
            authenticated = true,
        )
    }

    // --- PROPOSED catalog endpoints (apps/catalog/mobile_urls.py currently empty) ---

    suspend fun getCatalog(
        query: String? = null,
        category: String? = null,
        cursor: String? = null,
        limit: Int = 20,
    ): CatalogPageResponse {
        val url = buildUrl(listOf("api", "v1", "mobile", "catalog")) {
            if (!query.isNullOrBlank()) addQueryParameter("q", query.trim())
            if (!category.isNullOrBlank()) addQueryParameter("category", category.trim())
            if (!cursor.isNullOrBlank()) addQueryParameter("cursor", cursor)
            addQueryParameter("limit", limit.coerceIn(1, 100).toString())
        }
        return executeJson(
            request = newRequestBuilder(url, authenticated = true).get().build(),
        )
    }

    suspend fun getCatalogDetail(listingId: String): CatalogDetailResponse {
        return getJson(
            pathSegments = listOf("api", "v1", "mobile", "catalog", listingId),
            authenticated = true,
        )
    }

    suspend fun getCatalogPreview(listingId: String): CatalogPreviewResponse {
        return getJson(
            pathSegments = listOf("api", "v1", "mobile", "catalog", listingId, "preview"),
            authenticated = true,
        )
    }

    suspend fun requestCatalogDownload(listingId: String): PushArtifactDescriptor {
        return postJson(
            pathSegments = listOf("api", "v1", "mobile", "catalog", listingId, "download"),
            bodyJson = "{}",
            authenticated = true,
        )
    }

    // --- PROPOSED billing endpoints (apps/billing/urls.py currently empty) ---

    suspend fun getBillingProducts(): BillingProductsResponse {
        return getJson(
            pathSegments = listOf("api", "v1", "mobile", "billing", "products"),
            authenticated = true,
        )
    }

    suspend fun verifyPurchase(request: BillingVerifyRequest): BillingVerifyResponse {
        val body = json.encodeToString(request)
        return postJson(
            pathSegments = listOf("api", "v1", "mobile", "billing", "verify"),
            bodyJson = body,
            authenticated = true,
        )
    }

    // --- PROPOSED AI custom watch face push endpoints (apps/ai_push/urls.py currently empty) ---

    suspend fun createAiPushJob(request: CreateAiPushJobRequest): AiPushJob {
        val body = json.encodeToString(request)
        return postJson(
            pathSegments = listOf("api", "v1", "mobile", "ai-push", "jobs"),
            bodyJson = body,
            authenticated = true,
        )
    }

    suspend fun getAiPushJob(jobId: String): AiPushJob {
        return getJson(
            pathSegments = listOf("api", "v1", "mobile", "ai-push", "jobs", jobId),
            authenticated = true,
        )
    }

    suspend fun listAiPushJobs(
        cursor: String? = null,
        limit: Int = 20,
    ): AiPushJobsResponse {
        val url = buildUrl(listOf("api", "v1", "mobile", "ai-push", "jobs")) {
            if (!cursor.isNullOrBlank()) addQueryParameter("cursor", cursor)
            addQueryParameter("limit", limit.coerceIn(1, 100).toString())
        }
        return executeJson(
            request = newRequestBuilder(url, authenticated = true).get().build(),
        )
    }

    /**
     * Downloads raw watch face APK bytes from a relative API path or absolute signed URL.
     * Bearer auth is attached ONLY when [downloadUrl] resolves to the same scheme/host/port
     * as the configured API base URL.
     */
    suspend fun downloadArtifactBytes(downloadUrl: String): ByteArray {
        val resolvedUrl = normalizedBaseUrl.resolve(downloadUrl)
            ?: throw IllegalArgumentException("Invalid artifact download URL: $downloadUrl")
        val sameOrigin = isSameOrigin(resolvedUrl, normalizedBaseUrl)
        val request = newRequestBuilder(
            url = resolvedUrl,
            authenticated = sameOrigin,
            accept = "application/vnd.android.package-archive, application/octet-stream, */*",
        ).get().build()

        return httpClient.newCall(request).await { response ->
            if (!response.isSuccessful) {
                throw parseApiException(response)
            }
            val body = response.body ?: throw CoowatchApiException(
                statusCode = response.code,
                errorCode = "EMPTY_RESPONSE",
                message = "Artifact download returned an empty body",
                requestId = response.header(HEADER_REQUEST_ID),
            )
            body.bytes()
        }
    }

    // --- Internal helpers ---

    private suspend inline fun <reified T> getJson(
        pathSegments: List<String>,
        authenticated: Boolean,
    ): T {
        val url = buildUrl(pathSegments)
        return executeJson(newRequestBuilder(url, authenticated = authenticated).get().build())
    }

    private suspend inline fun <reified T> postJson(
        pathSegments: List<String>,
        bodyJson: String,
        authenticated: Boolean,
    ): T {
        val url = buildUrl(pathSegments)
        val requestBody = bodyJson.toRequestBody(MEDIA_TYPE_JSON)
        return executeJson(newRequestBuilder(url, authenticated = authenticated).post(requestBody).build())
    }

    private suspend inline fun <reified T> executeJson(request: Request): T {
        val rawBody = httpClient.newCall(request).await { response ->
            if (!response.isSuccessful) {
                throw parseApiException(response)
            }
            response.body?.string().orEmpty()
        }
        return json.decodeFromString(rawBody)
    }

    private fun buildUrl(
        pathSegments: List<String>,
        customize: HttpUrl.Builder.() -> Unit = {},
    ): HttpUrl {
        val builder = normalizedBaseUrl.newBuilder()
        pathSegments.forEach { segment -> builder.addPathSegment(segment) }
        builder.customize()
        return builder.build()
    }

    private fun newRequestBuilder(
        url: HttpUrl,
        authenticated: Boolean,
        accept: String = "application/json",
    ): Request.Builder {
        val builder = Request.Builder()
            .url(url)
            .header("Accept", accept)
        if (authenticated) {
            val token = tokenStore.getToken()
            if (!token.isNullOrBlank()) {
                builder.header("Authorization", "Bearer $token")
            }
        }
        return builder
    }

    private fun parseApiException(response: Response): CoowatchApiException {
        val headerRequestId = response.header(HEADER_REQUEST_ID)
        val raw = runCatching { response.body?.string().orEmpty() }.getOrDefault("")
        val parsed = if (raw.isNotBlank()) {
            runCatching { json.decodeFromString<ApiErrorResponse>(raw) }.getOrNull()
        } else {
            null
        }
        val code = parsed?.code?.takeIf { it.isNotBlank() } ?: "HTTP_${response.code}"
        val message = parsed?.message?.takeIf { it.isNotBlank() }
            ?: response.message.ifBlank { "Request failed with HTTP ${response.code}" }
        val requestId = parsed?.requestId?.takeIf { it.isNotBlank() } ?: headerRequestId
        return CoowatchApiException(
            statusCode = response.code,
            errorCode = code,
            message = message,
            requestId = requestId,
        )
    }

    private fun isSameOrigin(a: HttpUrl, b: HttpUrl): Boolean {
        return a.scheme == b.scheme && a.host == b.host && a.port == b.port
    }

    private suspend fun <T> Call.await(block: (Response) -> T): T {
        return suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { cancel() }
            enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (!continuation.isCancelled) {
                        continuation.resumeWithException(e)
                    }
                }

                override fun onResponse(call: Call, response: Response) {
                    try {
                        val result = response.use(block)
                        if (continuation.isActive) {
                            continuation.resume(result)
                        }
                    } catch (t: Throwable) {
                        if (continuation.isActive) {
                            continuation.resumeWithException(t)
                        }
                    }
                }
            })
        }
    }

    companion object {
        private const val HEADER_REQUEST_ID = "X-Request-ID"
        private val MEDIA_TYPE_JSON = "application/json; charset=utf-8".toMediaType()

        fun defaultHttpClient(): OkHttpClient {
            return OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .build()
        }

        private fun ensureTrailingSlash(url: String): String {
            return if (url.endsWith("/")) url else "$url/"
        }
    }
}
