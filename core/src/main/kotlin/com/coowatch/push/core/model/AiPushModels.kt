package com.coowatch.push.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Visual theme presets for AI custom watch face generation.
 */
enum class AiThemePreset(val apiValue: String, val displayName: String) {
    TIDE("tide", "Tide"),
    DUSK("dusk", "Dusk"),
    JADE("jade", "Jade"),
    EMBER("ember", "Ember"),
    INK("ink", "Ink"),
}

/**
 * Lifecycle status of an AI watch face push generation job.
 */
enum class AiPushJobStatus(
    val apiValue: String,
    val isTerminal: Boolean,
    val progressHint: Int,
) {
    QUEUED("queued", isTerminal = false, progressHint = 10),
    GENERATING("generating", isTerminal = false, progressHint = 35),
    COMPILING("compiling", isTerminal = false, progressHint = 65),
    VALIDATING("validating", isTerminal = false, progressHint = 85),
    READY("ready", isTerminal = true, progressHint = 100),
    FAILED("failed", isTerminal = true, progressHint = 0);

    companion object {
        fun fromApiValue(raw: String): AiPushJobStatus {
            return entries.firstOrNull { it.apiValue.equals(raw, ignoreCase = true) } ?: QUEUED
        }
    }
}

/**
 * Request body for `POST /api/v1/mobile/ai-push/jobs` (PROPOSED).
 */
@Serializable
data class CreateAiPushJobRequest(
    val prompt: String,
    val theme: String = AiThemePreset.TIDE.apiValue,
    val style: String? = null,
    val layout: String? = null,
    val palette: String? = null,
    @SerialName("include_complications") val includeComplications: Boolean = false,
)

/**
 * Job representation for `POST /api/v1/mobile/ai-push/jobs` and
 * `GET /api/v1/mobile/ai-push/jobs/{job_id}` (PROPOSED).
 */
@Serializable
data class AiPushJob(
    val id: String,
    val status: String,
    val progress: Int = 0,
    val prompt: String = "",
    val theme: String = AiThemePreset.TIDE.apiValue,
    val style: String? = null,
    @SerialName("preview_url") val previewUrl: String? = null,
    @SerialName("ambient_preview_url") val ambientPreviewUrl: String? = null,
    @SerialName("download_url") val downloadUrl: String? = null,
    @SerialName("validation_token") val validationToken: String? = null,
    @SerialName("package_name") val packageName: String? = null,
    @SerialName("version_code") val versionCode: Int? = null,
    val sha256: String? = null,
    val error: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
) {
    fun parsedStatus(): AiPushJobStatus = AiPushJobStatus.fromApiValue(status)

    fun isTerminal(): Boolean = parsedStatus().isTerminal

    fun isReady(): Boolean = parsedStatus() == AiPushJobStatus.READY

    fun isFailed(): Boolean = parsedStatus() == AiPushJobStatus.FAILED

    /**
     * Converts a ready job into a [PushArtifactDescriptor] when all push metadata fields are present.
     */
    fun toArtifactDescriptor(): PushArtifactDescriptor? {
        if (!isReady()) return null
        val url = downloadUrl?.takeIf { it.isNotBlank() } ?: return null
        val token = validationToken?.takeIf { it.isNotBlank() } ?: return null
        val digest = sha256?.takeIf { it.isNotBlank() } ?: return null
        val pkg = packageName?.takeIf { it.isNotBlank() } ?: return null
        return PushArtifactDescriptor(
            downloadUrl = url,
            validationToken = token,
            sha256 = digest,
            packageName = pkg,
            versionCode = versionCode ?: 1,
            entitlementSource = "ai_custom",
        )
    }
}

/**
 * Paginated job list returned by `GET /api/v1/mobile/ai-push/jobs` (PROPOSED).
 */
@Serializable
data class AiPushJobsResponse(
    val jobs: List<AiPushJob> = emptyList(),
    @SerialName("next_cursor") val nextCursor: String? = null,
)
