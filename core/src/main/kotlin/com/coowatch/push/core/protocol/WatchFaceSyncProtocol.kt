package com.coowatch.push.core.protocol

import com.coowatch.push.core.api.CoowatchJson
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Shared Wear Data Layer protocol constants and serializable payloads used between
 * `:mobile` (`WatchPushBridge`) and `:wear` (`WearDataListenerService` / `WatchFacePushController`).
 *
 * Both companion apps MUST share [HOST_PACKAGE_NAME] (`com.coowatch.push`) so Google Play Services
 * Wearable Data Layer delivers messages and data items between phone and watch.
 * Pushed watch face APKs MUST use a package name under [WATCH_FACE_PACKAGE_PREFIX] and be signed
 * with a SEPARATE keystore from the host companion app.
 */
object WatchFaceSyncProtocol {
    const val HOST_PACKAGE_NAME = "com.coowatch.push"
    const val WATCH_FACE_PACKAGE_PREFIX = "com.coowatch.watchface"

    /**
     * Wear OS 6 Watch Face Push MVP slot cap enforced by Google Play / system policy.
     */
    const val MAX_PUSH_SLOTS = 1

    /**
     * Minimum Wear OS API level required for `androidx.wear.watchfacepush`.
     */
    const val MIN_WEAR_PUSH_SDK = 36

    // Wearable Data Layer paths
    const val PATH_PUSH_REQUEST = "/coowatch/push/request"
    const val PATH_PUSH_STATUS = "/coowatch/push/status"
    const val PATH_PUSH_ACTIVE = "/coowatch/push/active"
    const val PATH_PUSH_SLOTS = "/coowatch/push/slots"

    // Wearable Data Layer asset key for raw APK bytes
    const val ASSET_KEY_APK = "apk"

    // DataMap / JSON keys for push requests and status updates
    const val KEY_PACKAGE_NAME = "packageName"
    const val KEY_VERSION_CODE = "versionCode"
    const val KEY_SHA256 = "sha256"
    const val KEY_VALIDATION_TOKEN = "validationToken"
    const val KEY_LISTING_ID = "listingId"
    const val KEY_DISPLAY_NAME = "displayName"
    const val KEY_SOURCE = "source"
    const val KEY_REQUESTED_AT_EPOCH_MS = "requestedAtEpochMs"

    const val KEY_STATUS = "status"
    const val KEY_ERROR_CODE = "errorCode"
    const val KEY_ERROR_MESSAGE = "errorMessage"
    const val KEY_UPDATED_AT_EPOCH_MS = "updatedAtEpochMs"
    const val KEY_SLOT_USED = "slotUsed"
    const val KEY_SLOT_LIMIT = "slotLimit"
    const val KEY_ACTIVE_SLOT_ID = "activeSlotId"
    const val KEY_IS_ACTIVE = "isActive"

    // Push source wire values
    const val SOURCE_CATALOG = "catalog"
    const val SOURCE_AI_CUSTOM = "ai_custom"

    private val PACKAGE_SEGMENT_REGEX = Regex("^[a-z][a-z0-9_]*$")

    /**
     * Validates that [packageName] belongs to the `com.coowatch.watchface.*` namespace
     * and contains only valid Android package identifier segments.
     */
    fun isValidWatchFacePackageName(packageName: String): Boolean {
        val trimmed = packageName.trim()
        val prefixWithDot = "$WATCH_FACE_PACKAGE_PREFIX."
        if (!trimmed.startsWith(prefixWithDot)) return false
        val segments = trimmed.split('.')
        if (segments.size < 4) return false
        return segments.all { PACKAGE_SEGMENT_REGEX.matches(it) }
    }

    fun encodeStatusJson(
        payload: WatchFacePushStatusPayload,
        json: Json = CoowatchJson.instance,
    ): String = json.encodeToString(payload)

    fun decodeStatusJson(
        raw: String,
        json: Json = CoowatchJson.instance,
    ): WatchFacePushStatusPayload = json.decodeFromString(raw)

    fun encodeSlotsJson(
        payload: WatchFaceSlotsPayload,
        json: Json = CoowatchJson.instance,
    ): String = json.encodeToString(payload)

    fun decodeSlotsJson(
        raw: String,
        json: Json = CoowatchJson.instance,
    ): WatchFaceSlotsPayload = json.decodeFromString(raw)
}

/**
 * Origin of a watch face APK pushed from phone to watch.
 */
@Serializable
enum class PushSource(val wireValue: String) {
    @SerialName("catalog")
    CATALOG(WatchFaceSyncProtocol.SOURCE_CATALOG),

    @SerialName("ai_custom")
    AI_CUSTOM(WatchFaceSyncProtocol.SOURCE_AI_CUSTOM);

    companion object {
        fun fromWireValue(raw: String?): PushSource {
            return entries.firstOrNull { it.wireValue.equals(raw, ignoreCase = true) } ?: CATALOG
        }
    }
}

/**
 * End-to-end watch face push state reported from watch back to phone.
 */
@Serializable
enum class PushStatusState {
    IDLE,
    RECEIVING,
    VALIDATING,
    PUSHING,
    INSTALLED,
    FAILED;

    val isInProgress: Boolean
        get() = this == RECEIVING || this == VALIDATING || this == PUSHING

    val isTerminal: Boolean
        get() = this == INSTALLED || this == FAILED

    companion object {
        fun fromWireValue(raw: String?): PushStatusState {
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: IDLE
        }
    }
}

/**
 * Metadata companion to the APK `Asset` sent at [WatchFaceSyncProtocol.PATH_PUSH_REQUEST].
 */
@Serializable
data class WatchFacePushRequestPayload(
    val packageName: String,
    val versionCode: Int,
    val sha256: String,
    val validationToken: String,
    val listingId: String? = null,
    val displayName: String,
    val source: String = WatchFaceSyncProtocol.SOURCE_CATALOG,
    val requestedAtEpochMs: Long,
)

/**
 * Status payload sent from `:wear` to `:mobile` on [WatchFaceSyncProtocol.PATH_PUSH_STATUS].
 */
@Serializable
data class WatchFacePushStatusPayload(
    val status: PushStatusState,
    val packageName: String? = null,
    val versionCode: Int? = null,
    val displayName: String? = null,
    val listingId: String? = null,
    val slotId: String? = null,
    val isActive: Boolean = false,
    val errorCode: String? = null,
    val errorMessage: String? = null,
    val updatedAtEpochMs: Long = 0L,
)

/**
 * Slot inventory payload sent from `:wear` to `:mobile` on [WatchFaceSyncProtocol.PATH_PUSH_SLOTS]
 * and [WatchFaceSyncProtocol.PATH_PUSH_ACTIVE].
 */
@Serializable
data class WatchFaceSlotsPayload(
    val slotUsed: Int,
    val slotLimit: Int = WatchFaceSyncProtocol.MAX_PUSH_SLOTS,
    val activePackageName: String? = null,
    val activeDisplayName: String? = null,
    val activeVersionCode: Int? = null,
    val activeListingId: String? = null,
    val activeSlotId: String? = null,
    val isActiveWatchFace: Boolean = false,
    val updatedAtEpochMs: Long = 0L,
)
