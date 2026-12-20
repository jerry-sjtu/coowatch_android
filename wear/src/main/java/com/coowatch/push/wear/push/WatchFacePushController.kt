package com.coowatch.push.wear.push

import android.content.Context
import android.content.SharedPreferences
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.wear.watchfacepush.WatchFacePushManager
import androidx.wear.watchfacepush.WatchFacePushManagerFactory
import com.coowatch.push.core.protocol.PushStatusState
import com.coowatch.push.core.protocol.WatchFacePushStatusPayload
import com.coowatch.push.core.protocol.WatchFaceSlotsPayload
import com.coowatch.push.core.protocol.WatchFaceSyncProtocol
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Metadata for an installed Watch Face Push slot returned by the system service.
 */
data class WatchFaceSlotInfo(
    val slotId: String,
    val packageName: String,
    val versionCode: Int,
)

/**
 * Snapshot of Watch Face Push slot usage for this companion app.
 */
data class ListWatchFacesResult(
    val installedSlots: List<WatchFaceSlotInfo>,
    val remainingSlotCount: Int,
)

/**
 * Friendly display metadata cached locally so the watch UI shows the human-readable name
 * and listing ID associated with the currently installed package.
 */
data class CachedSlotMetadata(
    val packageName: String,
    val versionCode: Int,
    val displayName: String,
    val listingId: String? = null,
)

/**
 * Abstraction over `androidx.wear.watchfacepush.WatchFacePushManager` so slot logic is
 * unit-testable and isolated from minor Jetpack alpha/RC API signature changes.
 */
interface WatchFacePushClient {
    fun isSupported(): Boolean
    suspend fun listWatchFaces(): ListWatchFacesResult
    suspend fun addWatchFace(apkFile: File, validationToken: String): WatchFaceSlotInfo
    suspend fun updateWatchFace(slotId: String, apkFile: File, validationToken: String): WatchFaceSlotInfo
    suspend fun removeWatchFace(slotId: String)
    suspend fun isWatchFaceActive(packageName: String): Boolean
    suspend fun setWatchFaceAsActive(slotId: String)
}

/**
 * Persistence contract for last-known human-readable metadata for the active pushed slot.
 */
interface SlotMetadataStore {
    fun load(): CachedSlotMetadata?
    fun save(metadata: CachedSlotMetadata)
    fun clear()
}

/**
 * Typed failure thrown by [WatchFacePushClient] implementations with protocol-friendly error codes.
 */
class WatchFacePushFailure(
    val code: String,
    override val message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

/**
 * Decision produced for the Wear OS 6 single-slot Watch Face Push constraint.
 */
sealed interface SlotOperation {
    data object Add : SlotOperation
    data class Update(val existingSlotId: String) : SlotOperation
    data object NoSlotsAvailable : SlotOperation
}

/**
 * UI-observable state for the Wear OS companion screen.
 */
data class WearPushUiState(
    val isSupported: Boolean = true,
    val hasPushPermission: Boolean = true,
    val hasSetActivePermission: Boolean = false,
    val isBusy: Boolean = false,
    val pushStatus: PushStatusState = PushStatusState.IDLE,
    val statusMessage: String? = null,
    val errorCode: String? = null,
    val errorMessage: String? = null,
    val slotUsed: Int = 0,
    val slotLimit: Int = WatchFaceSyncProtocol.MAX_PUSH_SLOTS,
    val activeSlotId: String? = null,
    val activePackageName: String? = null,
    val activeDisplayName: String? = null,
    val activeVersionCode: Int? = null,
    val activeListingId: String? = null,
    val isActiveWatchFace: Boolean = false,
    val updatedAtEpochMs: Long = 0L,
) {
    fun toSlotsPayload(): WatchFaceSlotsPayload = WatchFaceSlotsPayload(
        slotUsed = slotUsed,
        slotLimit = slotLimit,
        activePackageName = activePackageName,
        activeDisplayName = activeDisplayName,
        activeVersionCode = activeVersionCode,
        activeListingId = activeListingId,
        activeSlotId = activeSlotId,
        isActiveWatchFace = isActiveWatchFace,
        updatedAtEpochMs = updatedAtEpochMs,
    )
}

sealed interface PushOutcome {
    data class Success(
        val status: WatchFacePushStatusPayload,
        val slots: WatchFaceSlotsPayload,
        val operation: SlotOperation,
        val activationWarning: String? = null,
    ) : PushOutcome

    data class Failure(
        val status: WatchFacePushStatusPayload,
        val slots: WatchFaceSlotsPayload,
    ) : PushOutcome
}

/**
 * Coordinates APK validation, 1-slot add/replace logic, activation requests, and state reporting
 * for Watch Face Push on Wear OS 6 (API 36+).
 */
class WatchFacePushController(
    private val client: WatchFacePushClient,
    private val validator: PushApkValidator,
    private val metadataStore: SlotMetadataStore = InMemorySlotMetadataStore(),
    private val maxSlots: Int = WatchFaceSyncProtocol.MAX_PUSH_SLOTS,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    private val mutex = Mutex()

    private val _uiState = MutableStateFlow(
        WearPushUiState(
            isSupported = client.isSupported(),
            slotLimit = maxSlots,
        ),
    )
    val uiState: StateFlow<WearPushUiState> = _uiState.asStateFlow()

    fun updatePermissionState(
        hasPushPermission: Boolean,
        hasSetActivePermission: Boolean,
    ) {
        _uiState.value = _uiState.value.copy(
            hasPushPermission = hasPushPermission,
            hasSetActivePermission = hasSetActivePermission,
        )
    }

    /**
     * Queries installed Watch Face Push slots and whether the installed face is currently active.
     */
    suspend fun refreshState(): WatchFaceSlotsPayload = mutex.withLock {
        val now = clock()
        if (!client.isSupported()) {
            _uiState.value = _uiState.value.copy(
                isSupported = false,
                pushStatus = PushStatusState.FAILED,
                errorCode = ERROR_UNSUPPORTED,
                errorMessage = "Watch Face Push is not supported on this device.",
                updatedAtEpochMs = now,
            )
            return@withLock _uiState.value.toSlotsPayload()
        }

        _uiState.value = _uiState.value.copy(isBusy = true, errorCode = null, errorMessage = null)
        return@withLock try {
            val slotsPayload = queryCurrentSlotsLocked(now)
            _uiState.value = _uiState.value.copy(
                isSupported = true,
                isBusy = false,
                slotUsed = slotsPayload.slotUsed,
                slotLimit = slotsPayload.slotLimit,
                activeSlotId = slotsPayload.activeSlotId,
                activePackageName = slotsPayload.activePackageName,
                activeDisplayName = slotsPayload.activeDisplayName,
                activeVersionCode = slotsPayload.activeVersionCode,
                activeListingId = slotsPayload.activeListingId,
                isActiveWatchFace = slotsPayload.isActiveWatchFace,
                updatedAtEpochMs = now,
            )
            slotsPayload
        } catch (e: WatchFacePushFailure) {
            _uiState.value = _uiState.value.copy(
                isBusy = false,
                errorCode = e.code,
                errorMessage = e.message,
                updatedAtEpochMs = now,
            )
            _uiState.value.toSlotsPayload()
        } catch (e: Exception) {
            _uiState.value = _uiState.value.copy(
                isBusy = false,
                errorCode = ERROR_LIST_FAILED,
                errorMessage = e.message ?: "Failed to query watch face slots.",
                updatedAtEpochMs = now,
            )
            _uiState.value.toSlotsPayload()
        }
    }

    /**
     * Validates a staged APK file inside `cacheDir`, executes the 1-slot add/replace decision,
     * optionally attempts activation, reports intermediate [PushStatusState] transitions, and
     * guarantees deletion of the temp APK file.
     */
    suspend fun pushValidatedApk(
        apkFile: File,
        metadata: PushApkValidator.Metadata,
        setAsActive: Boolean = true,
        onStatus: suspend (WatchFacePushStatusPayload) -> Unit = {},
    ): PushOutcome = mutex.withLock {
        val displayName = metadata.displayName.ifBlank { metadata.packageName }

        suspend fun emitStatus(
            state: PushStatusState,
            slotId: String? = null,
            isActive: Boolean = false,
            errorCode: String? = null,
            errorMessage: String? = null,
            message: String? = null,
        ): WatchFacePushStatusPayload {
            val now = clock()
            val payload = WatchFacePushStatusPayload(
                status = state,
                packageName = metadata.packageName,
                versionCode = metadata.versionCode,
                displayName = displayName,
                listingId = metadata.listingId,
                slotId = slotId,
                isActive = isActive,
                errorCode = errorCode,
                errorMessage = errorMessage,
                updatedAtEpochMs = now,
            )
            _uiState.value = _uiState.value.copy(
                isBusy = state.isInProgress,
                pushStatus = state,
                statusMessage = message,
                errorCode = errorCode,
                errorMessage = errorMessage,
                updatedAtEpochMs = now,
            )
            onStatus(payload)
            return payload
        }

        if (!client.isSupported()) {
            PushApkValidator.deleteQuietly(apkFile)
            val status = emitStatus(
                state = PushStatusState.FAILED,
                errorCode = ERROR_UNSUPPORTED,
                errorMessage = "Watch Face Push is not supported on this watch.",
            )
            return@withLock PushOutcome.Failure(status = status, slots = _uiState.value.toSlotsPayload())
        }

        return@withLock validator.withValidatedTempApk(apkFile) { scopedFile ->
            emitStatus(
                state = PushStatusState.VALIDATING,
                message = "Validating $displayName",
            )

            val validation = validator.validateExistingFile(scopedFile, metadata)
            if (validation is PushApkValidator.ValidationResult.Invalid) {
                val status = emitStatus(
                    state = PushStatusState.FAILED,
                    errorCode = validation.code.name,
                    errorMessage = validation.message,
                )
                return@withValidatedTempApk PushOutcome.Failure(
                    status = status,
                    slots = _uiState.value.toSlotsPayload(),
                )
            }

            try {
                val listResult = client.listWatchFaces()
                val decision = decideSlotOperation(listResult, maxSlots)

                val pushLabel = when (decision) {
                    is SlotOperation.Add -> "Installing $displayName"
                    is SlotOperation.Update -> "Replacing slot with $displayName"
                    is SlotOperation.NoSlotsAvailable -> "No watch face slots available"
                }

                if (decision is SlotOperation.NoSlotsAvailable) {
                    val status = emitStatus(
                        state = PushStatusState.FAILED,
                        errorCode = ERROR_NO_SLOTS,
                        errorMessage = "All watch face slots are unavailable and none could be replaced.",
                    )
                    return@withValidatedTempApk PushOutcome.Failure(
                        status = status,
                        slots = queryCurrentSlotsSafe(),
                    )
                }

                emitStatus(
                    state = PushStatusState.PUSHING,
                    slotId = (decision as? SlotOperation.Update)?.existingSlotId,
                    message = pushLabel,
                )

                val installedSlot = when (decision) {
                    is SlotOperation.Add -> client.addWatchFace(
                        apkFile = validation.apkFile,
                        validationToken = metadata.validationToken,
                    )
                    is SlotOperation.Update -> client.updateWatchFace(
                        slotId = decision.existingSlotId,
                        apkFile = validation.apkFile,
                        validationToken = metadata.validationToken,
                    )
                    is SlotOperation.NoSlotsAvailable -> error("Unreachable")
                }

                metadataStore.save(
                    CachedSlotMetadata(
                        packageName = installedSlot.packageName,
                        versionCode = installedSlot.versionCode,
                        displayName = displayName,
                        listingId = metadata.listingId,
                    ),
                )

                var activationWarning: String? = null
                var isActive = false
                if (setAsActive) {
                    try {
                        client.setWatchFaceAsActive(installedSlot.slotId)
                        isActive = true
                    } catch (e: WatchFacePushFailure) {
                        activationWarning = e.message
                    } catch (e: Exception) {
                        activationWarning = e.message ?: "Could not automatically activate watch face."
                    }
                }
                if (!isActive) {
                    isActive = runCatching {
                        client.isWatchFaceActive(installedSlot.packageName)
                    }.getOrDefault(false)
                }

                val now = clock()
                val slotsPayload = WatchFaceSlotsPayload(
                    slotUsed = 1,
                    slotLimit = maxSlots,
                    activePackageName = installedSlot.packageName,
                    activeDisplayName = displayName,
                    activeVersionCode = installedSlot.versionCode,
                    activeListingId = metadata.listingId,
                    activeSlotId = installedSlot.slotId,
                    isActiveWatchFace = isActive,
                    updatedAtEpochMs = now,
                )

                _uiState.value = _uiState.value.copy(
                    isBusy = false,
                    pushStatus = PushStatusState.INSTALLED,
                    statusMessage = activationWarning?.let { "Installed (activate manually)" } ?: "Installed $displayName",
                    errorCode = null,
                    errorMessage = null,
                    slotUsed = slotsPayload.slotUsed,
                    slotLimit = slotsPayload.slotLimit,
                    activeSlotId = slotsPayload.activeSlotId,
                    activePackageName = slotsPayload.activePackageName,
                    activeDisplayName = slotsPayload.activeDisplayName,
                    activeVersionCode = slotsPayload.activeVersionCode,
                    activeListingId = slotsPayload.activeListingId,
                    isActiveWatchFace = slotsPayload.isActiveWatchFace,
                    updatedAtEpochMs = now,
                )

                val status = emitStatus(
                    state = PushStatusState.INSTALLED,
                    slotId = installedSlot.slotId,
                    isActive = isActive,
                    message = if (activationWarning == null) "Installed $displayName" else "Installed (tap Set Active)",
                )

                PushOutcome.Success(
                    status = status,
                    slots = slotsPayload,
                    operation = decision,
                    activationWarning = activationWarning,
                )
            } catch (e: WatchFacePushFailure) {
                val status = emitStatus(
                    state = PushStatusState.FAILED,
                    errorCode = e.code,
                    errorMessage = e.message,
                )
                PushOutcome.Failure(status = status, slots = queryCurrentSlotsSafe())
            } catch (e: Exception) {
                val status = emitStatus(
                    state = PushStatusState.FAILED,
                    errorCode = ERROR_PUSH_FAILED,
                    errorMessage = e.message ?: "Unexpected error pushing watch face.",
                )
                PushOutcome.Failure(status = status, slots = queryCurrentSlotsSafe())
            }
        }
    }

    /**
     * Marks the given [slotId] as the currently active watch face on the device.
     */
    suspend fun setActive(slotId: String): WatchFaceSlotsPayload = mutex.withLock {
        val now = clock()
        _uiState.value = _uiState.value.copy(isBusy = true, errorCode = null, errorMessage = null)
        return@withLock try {
            client.setWatchFaceAsActive(slotId)
            val slots = queryCurrentSlotsLocked(now).copy(isActiveWatchFace = true)
            _uiState.value = _uiState.value.copy(
                isBusy = false,
                statusMessage = "Watch face activated",
                slotUsed = slots.slotUsed,
                slotLimit = slots.slotLimit,
                activeSlotId = slots.activeSlotId,
                activePackageName = slots.activePackageName,
                activeDisplayName = slots.activeDisplayName,
                activeVersionCode = slots.activeVersionCode,
                activeListingId = slots.activeListingId,
                isActiveWatchFace = slots.isActiveWatchFace,
                updatedAtEpochMs = now,
            )
            slots
        } catch (e: WatchFacePushFailure) {
            _uiState.value = _uiState.value.copy(
                isBusy = false,
                errorCode = e.code,
                errorMessage = e.message,
                updatedAtEpochMs = now,
            )
            _uiState.value.toSlotsPayload()
        } catch (e: Exception) {
            _uiState.value = _uiState.value.copy(
                isBusy = false,
                errorCode = ERROR_ACTIVATE_FAILED,
                errorMessage = e.message ?: "Failed to set watch face as active.",
                updatedAtEpochMs = now,
            )
            _uiState.value.toSlotsPayload()
        }
    }

    /**
     * Removes the watch face occupying [slotId], freeing the single slot.
     */
    suspend fun removeSlot(slotId: String): WatchFaceSlotsPayload = mutex.withLock {
        val now = clock()
        _uiState.value = _uiState.value.copy(isBusy = true, errorCode = null, errorMessage = null)
        return@withLock try {
            client.removeWatchFace(slotId)
            metadataStore.clear()
            val slots = queryCurrentSlotsLocked(now)
            _uiState.value = _uiState.value.copy(
                isBusy = false,
                pushStatus = PushStatusState.IDLE,
                statusMessage = "Slot cleared",
                slotUsed = slots.slotUsed,
                slotLimit = slots.slotLimit,
                activeSlotId = slots.activeSlotId,
                activePackageName = slots.activePackageName,
                activeDisplayName = slots.activeDisplayName,
                activeVersionCode = slots.activeVersionCode,
                activeListingId = slots.activeListingId,
                isActiveWatchFace = slots.isActiveWatchFace,
                updatedAtEpochMs = now,
            )
            slots
        } catch (e: WatchFacePushFailure) {
            _uiState.value = _uiState.value.copy(
                isBusy = false,
                errorCode = e.code,
                errorMessage = e.message,
                updatedAtEpochMs = now,
            )
            _uiState.value.toSlotsPayload()
        } catch (e: Exception) {
            _uiState.value = _uiState.value.copy(
                isBusy = false,
                errorCode = ERROR_REMOVE_FAILED,
                errorMessage = e.message ?: "Failed to remove watch face slot.",
                updatedAtEpochMs = now,
            )
            _uiState.value.toSlotsPayload()
        }
    }

    /**
     * Records a failure that occurred before reaching [pushValidatedApk] (e.g., Data Layer asset
     * transfer error) so both the watch UI and phone status listener reflect the error.
     */
    fun recordExternalStatus(payload: WatchFacePushStatusPayload) {
        _uiState.value = _uiState.value.copy(
            isBusy = payload.status.isInProgress,
            pushStatus = payload.status,
            statusMessage = payload.displayName?.let {
                when (payload.status) {
                    PushStatusState.RECEIVING -> "Receiving $it"
                    PushStatusState.VALIDATING -> "Validating $it"
                    PushStatusState.PUSHING -> "Pushing $it"
                    PushStatusState.INSTALLED -> "Installed $it"
                    PushStatusState.FAILED -> null
                    PushStatusState.IDLE -> null
                }
            },
            errorCode = payload.errorCode,
            errorMessage = payload.errorMessage,
            updatedAtEpochMs = payload.updatedAtEpochMs,
        )
    }

    private suspend fun queryCurrentSlotsLocked(nowMs: Long): WatchFaceSlotsPayload {
        val result = client.listWatchFaces()
        val first = result.installedSlots.firstOrNull()
        val cached = metadataStore.load()?.takeIf {
            first != null && it.packageName == first.packageName
        }
        val isActive = if (first != null) {
            runCatching { client.isWatchFaceActive(first.packageName) }.getOrDefault(false)
        } else {
            false
        }
        return WatchFaceSlotsPayload(
            slotUsed = result.installedSlots.size.coerceAtMost(maxSlots),
            slotLimit = maxSlots,
            activePackageName = first?.packageName,
            activeDisplayName = cached?.displayName ?: first?.packageName?.substringAfterLast('.'),
            activeVersionCode = first?.versionCode,
            activeListingId = cached?.listingId,
            activeSlotId = first?.slotId,
            isActiveWatchFace = isActive,
            updatedAtEpochMs = nowMs,
        )
    }

    private suspend fun queryCurrentSlotsSafe(): WatchFaceSlotsPayload =
        runCatching { queryCurrentSlotsLocked(clock()) }.getOrElse { _uiState.value.toSlotsPayload() }

    companion object {
        const val ERROR_UNSUPPORTED = "WATCH_FACE_PUSH_UNSUPPORTED"
        const val ERROR_NO_SLOTS = "NO_SLOTS_AVAILABLE"
        const val ERROR_LIST_FAILED = "LIST_WATCH_FACES_FAILED"
        const val ERROR_PUSH_FAILED = "PUSH_WATCH_FACE_FAILED"
        const val ERROR_ACTIVATE_FAILED = "SET_ACTIVE_FAILED"
        const val ERROR_REMOVE_FAILED = "REMOVE_WATCH_FACE_FAILED"
        const val ERROR_PERMISSION_DENIED = "PERMISSION_DENIED"
        const val ERROR_INVALID_TOKEN = "INVALID_VALIDATION_TOKEN"
        const val ERROR_INVALID_APK = "INVALID_WATCH_FACE_APK"

        /**
         * Pure 1-slot decision helper:
         * - When a slot is already occupied, always UPDATE/replace that slot (works cleanly under
         *   the Wear OS 6 `MAX_PUSH_SLOTS = 1` cap without deleting first and leaving the watch empty).
         * - When no slot is occupied and [ListWatchFacesResult.remainingSlotCount] > 0, ADD.
         * - When no slot is occupied and remaining capacity is 0, report [SlotOperation.NoSlotsAvailable].
         */
        internal fun decideSlotOperation(
            listResult: ListWatchFacesResult,
            maxSlots: Int = WatchFaceSyncProtocol.MAX_PUSH_SLOTS,
        ): SlotOperation {
            val existing = listResult.installedSlots.firstOrNull()
            if (existing != null) {
                return SlotOperation.Update(existingSlotId = existing.slotId)
            }
            return if (listResult.remainingSlotCount > 0 && maxSlots > 0) {
                SlotOperation.Add
            } else {
                SlotOperation.NoSlotsAvailable
            }
        }
    }
}

class InMemorySlotMetadataStore : SlotMetadataStore {
    private var current: CachedSlotMetadata? = null
    override fun load(): CachedSlotMetadata? = current
    override fun save(metadata: CachedSlotMetadata) {
        current = metadata
    }
    override fun clear() {
        current = null
    }
}

class SharedPrefsSlotMetadataStore(
    context: Context,
) : SlotMetadataStore {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun load(): CachedSlotMetadata? {
        val pkg = prefs.getString(KEY_PACKAGE_NAME, null) ?: return null
        val display = prefs.getString(KEY_DISPLAY_NAME, null) ?: pkg
        val version = prefs.getInt(KEY_VERSION_CODE, 0)
        val listingId = prefs.getString(KEY_LISTING_ID, null)
        return CachedSlotMetadata(
            packageName = pkg,
            versionCode = version,
            displayName = display,
            listingId = listingId,
        )
    }

    override fun save(metadata: CachedSlotMetadata) {
        prefs.edit()
            .putString(KEY_PACKAGE_NAME, metadata.packageName)
            .putInt(KEY_VERSION_CODE, metadata.versionCode)
            .putString(KEY_DISPLAY_NAME, metadata.displayName)
            .putString(KEY_LISTING_ID, metadata.listingId)
            .apply()
    }

    override fun clear() {
        prefs.edit().clear().apply()
    }

    companion object {
        private const val PREFS_NAME = "coowatch_wear_slot_meta"
        private const val KEY_PACKAGE_NAME = "package_name"
        private const val KEY_VERSION_CODE = "version_code"
        private const val KEY_DISPLAY_NAME = "display_name"
        private const val KEY_LISTING_ID = "listing_id"
    }
}

/**
 * Isolated Jetpack Watch Face Push API adapter (`androidx.wear.watchfacepush`).
 *
 * All direct calls to [WatchFacePushManagerFactory] and [WatchFacePushManager] live here so
 * alpha/RC signature differences in Wear OS 6 SDK releases are contained to this single class.
 *
 * Note on Jetpack `1.0.0-alpha01` vs later `1.0.0-rc*` releases:
 * - `WatchFacePushManagerFactory.isSupported(context)` / `createWatchFacePushManager(context)`
 * - `listWatchFaces()` -> `installedWatchFaceDetails` + `remainingSlotCount`
 * - `addWatchFace(ParcelFileDescriptor, String)` -> `WatchFaceDetails`
 * - `updateWatchFace(String, ParcelFileDescriptor, String)` -> `WatchFaceDetails`
 * - `removeWatchFace(String)`
 * - `isWatchFaceActive(String)` -> `Boolean`
 * - `setWatchFaceAsActive(String)` (requires `SET_PUSHED_WATCH_FACE_AS_ACTIVE`)
 */
class AndroidWatchFacePushClient(
    private val context: Context,
) : WatchFacePushClient {
    private val appContext = context.applicationContext

    private val manager: WatchFacePushManager by lazy {
        WatchFacePushManagerFactory.createWatchFacePushManager(appContext)
    }

    override fun isSupported(): Boolean = try {
        WatchFacePushManagerFactory.isSupported(appContext)
    } catch (t: Throwable) {
        Log.w(TAG, "WatchFacePushManagerFactory.isSupported failed", t)
        false
    }

    override suspend fun listWatchFaces(): ListWatchFacesResult = withContext(Dispatchers.IO) {
        try {
            val response = manager.listWatchFaces()
            ListWatchFacesResult(
                installedSlots = response.installedWatchFaceDetails.map { details ->
                    WatchFaceSlotInfo(
                        slotId = details.slotId,
                        packageName = details.packageName,
                        versionCode = details.versionCode.toInt(),
                    )
                },
                remainingSlotCount = response.remainingSlotCount,
            )
        } catch (e: WatchFacePushManager.ListWatchFacesException) {
            throw WatchFacePushFailure(
                code = mapErrorCode(e.javaClass.simpleName, e.message),
                message = e.message ?: "Failed to list pushed watch faces.",
                cause = e,
            )
        } catch (e: SecurityException) {
            throw WatchFacePushFailure(
                code = WatchFacePushController.ERROR_PERMISSION_DENIED,
                message = e.message ?: "Missing PUSH_WATCH_FACES permission.",
                cause = e,
            )
        }
    }

    override suspend fun addWatchFace(
        apkFile: File,
        validationToken: String,
    ): WatchFaceSlotInfo = withContext(Dispatchers.IO) {
        try {
            ParcelFileDescriptor.open(apkFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                val details = manager.addWatchFace(pfd, validationToken)
                WatchFaceSlotInfo(
                    slotId = details.slotId,
                    packageName = details.packageName,
                    versionCode = details.versionCode.toInt(),
                )
            }
        } catch (e: WatchFacePushManager.AddWatchFaceException) {
            throw WatchFacePushFailure(
                code = mapErrorCode(e.javaClass.simpleName, e.message),
                message = e.message ?: "Watch Face Push rejected addWatchFace.",
                cause = e,
            )
        } catch (e: SecurityException) {
            throw WatchFacePushFailure(
                code = WatchFacePushController.ERROR_PERMISSION_DENIED,
                message = e.message ?: "Missing PUSH_WATCH_FACES permission.",
                cause = e,
            )
        }
    }

    override suspend fun updateWatchFace(
        slotId: String,
        apkFile: File,
        validationToken: String,
    ): WatchFaceSlotInfo = withContext(Dispatchers.IO) {
        try {
            ParcelFileDescriptor.open(apkFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                val details = manager.updateWatchFace(slotId, pfd, validationToken)
                WatchFaceSlotInfo(
                    slotId = details.slotId,
                    packageName = details.packageName,
                    versionCode = details.versionCode.toInt(),
                )
            }
        } catch (e: WatchFacePushManager.UpdateWatchFaceException) {
            throw WatchFacePushFailure(
                code = mapErrorCode(e.javaClass.simpleName, e.message),
                message = e.message ?: "Watch Face Push rejected updateWatchFace.",
                cause = e,
            )
        } catch (e: SecurityException) {
            throw WatchFacePushFailure(
                code = WatchFacePushController.ERROR_PERMISSION_DENIED,
                message = e.message ?: "Missing PUSH_WATCH_FACES permission.",
                cause = e,
            )
        }
    }

    override suspend fun removeWatchFace(slotId: String): Unit = withContext(Dispatchers.IO) {
        try {
            manager.removeWatchFace(slotId)
        } catch (e: WatchFacePushManager.RemoveWatchFaceException) {
            throw WatchFacePushFailure(
                code = mapErrorCode(e.javaClass.simpleName, e.message),
                message = e.message ?: "Watch Face Push rejected removeWatchFace.",
                cause = e,
            )
        } catch (e: SecurityException) {
            throw WatchFacePushFailure(
                code = WatchFacePushController.ERROR_PERMISSION_DENIED,
                message = e.message ?: "Missing PUSH_WATCH_FACES permission.",
                cause = e,
            )
        }
    }

    override suspend fun isWatchFaceActive(packageName: String): Boolean = withContext(Dispatchers.IO) {
        try {
            manager.isWatchFaceActive(packageName)
        } catch (e: WatchFacePushManager.IsWatchFaceActiveException) {
            Log.w(TAG, "isWatchFaceActive failed for $packageName", e)
            false
        } catch (e: SecurityException) {
            Log.w(TAG, "Permission missing for isWatchFaceActive", e)
            false
        }
    }

    override suspend fun setWatchFaceAsActive(slotId: String): Unit = withContext(Dispatchers.IO) {
        try {
            manager.setWatchFaceAsActive(slotId)
        } catch (e: WatchFacePushManager.SetWatchFaceAsActiveException) {
            throw WatchFacePushFailure(
                code = mapErrorCode(e.javaClass.simpleName, e.message),
                message = e.message ?: "Could not activate pushed watch face.",
                cause = e,
            )
        } catch (e: SecurityException) {
            throw WatchFacePushFailure(
                code = WatchFacePushController.ERROR_PERMISSION_DENIED,
                message = e.message ?: "Missing SET_PUSHED_WATCH_FACE_AS_ACTIVE permission.",
                cause = e,
            )
        }
    }

    private fun mapErrorCode(exceptionName: String, message: String?): String {
        val msg = message.orEmpty().lowercase()
        return when {
            "token" in msg -> WatchFacePushController.ERROR_INVALID_TOKEN
            "permission" in msg || "denied" in msg -> WatchFacePushController.ERROR_PERMISSION_DENIED
            "slot" in msg -> WatchFacePushController.ERROR_NO_SLOTS
            "package" in msg || "invalid" in msg || "malformed" in msg -> WatchFacePushController.ERROR_INVALID_APK
            exceptionName.contains("Add") -> "ADD_WATCH_FACE_FAILED"
            exceptionName.contains("Update") -> "UPDATE_WATCH_FACE_FAILED"
            exceptionName.contains("Remove") -> WatchFacePushController.ERROR_REMOVE_FAILED
            exceptionName.contains("SetWatchFaceAsActive") -> WatchFacePushController.ERROR_ACTIVATE_FAILED
            exceptionName.contains("List") -> WatchFacePushController.ERROR_LIST_FAILED
            else -> WatchFacePushController.ERROR_PUSH_FAILED
        }
    }

    companion object {
        private const val TAG = "WatchFacePushClient"
    }
}
