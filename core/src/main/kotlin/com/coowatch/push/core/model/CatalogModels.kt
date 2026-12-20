package com.coowatch.push.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Catalog filter categories aligned with the mobile browse screen.
 */
enum class WatchFaceCategory(val displayName: String, val queryValue: String?) {
    ALL("All", null),
    ANALOG("Analog", "analog"),
    DIGITAL("Digital", "digital"),
    HEALTH("Health", "health"),
    MINIMAL("Minimal", "minimal"),
    SPORT("Sport", "sport"),
}

/**
 * Summary item returned by `GET /api/v1/mobile/catalog` (PROPOSED).
 */
@Serializable
data class CatalogItem(
    val id: String,
    val slug: String,
    val title: String,
    val subtitle: String = "",
    @SerialName("designer_name") val designerName: String,
    val category: String,
    @SerialName("preview_url") val previewUrl: String,
    @SerialName("ambient_preview_url") val ambientPreviewUrl: String? = null,
    @SerialName("version_name") val versionName: String = "1.0.0",
    @SerialName("version_code") val versionCode: Int = 1,
    @SerialName("wff_version") val wffVersion: Int = 2,
    @SerialName("is_free") val isFree: Boolean = false,
    @SerialName("product_id") val productId: String? = null,
    @SerialName("price_label") val priceLabel: String? = null,
    val entitled: Boolean = false,
    val tags: List<String> = emptyList(),
)

/**
 * Cursor-paginated catalog response for `GET /api/v1/mobile/catalog` (PROPOSED).
 */
@Serializable
data class CatalogPageResponse(
    val items: List<CatalogItem> = emptyList(),
    @SerialName("next_cursor") val nextCursor: String? = null,
)

/**
 * Full watch face listing detail for `GET /api/v1/mobile/catalog/{listing_id}` (PROPOSED).
 */
@Serializable
data class CatalogDetailResponse(
    val item: CatalogItem,
    val description: String = "",
    @SerialName("supported_complications") val supportedComplications: List<String> = emptyList(),
    @SerialName("release_notes") val releaseNotes: String? = null,
    @SerialName("min_sdk") val minSdk: Int = 36,
    @SerialName("package_name") val packageName: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
)

/**
 * Preview descriptor for `GET /api/v1/mobile/catalog/{listing_id}/preview` (PROPOSED).
 */
@Serializable
data class CatalogPreviewResponse(
    @SerialName("listing_id") val listingId: String,
    @SerialName("active_url") val activeUrl: String,
    @SerialName("ambient_url") val ambientUrl: String? = null,
    val frames: List<String> = emptyList(),
)

/**
 * Signed watch face push artifact descriptor returned by:
 * - `POST /api/v1/mobile/catalog/{listing_id}/download` (PROPOSED)
 * - Converted from a ready [AiPushJob] via [AiPushJob.toArtifactDescriptor]
 */
@Serializable
data class PushArtifactDescriptor(
    @SerialName("download_url") val downloadUrl: String,
    @SerialName("validation_token") val validationToken: String,
    val sha256: String,
    @SerialName("package_name") val packageName: String,
    @SerialName("version_code") val versionCode: Int,
    @SerialName("size_bytes") val sizeBytes: Long? = null,
    @SerialName("expires_at") val expiresAt: String? = null,
    @SerialName("entitlement_source") val entitlementSource: String? = null,
)
