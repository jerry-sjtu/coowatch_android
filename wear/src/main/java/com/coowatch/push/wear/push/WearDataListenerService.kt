package com.coowatch.push.wear.push

import android.util.Log
import com.coowatch.push.core.protocol.PushStatusState
import com.coowatch.push.core.protocol.WatchFacePushStatusPayload
import com.coowatch.push.core.protocol.WatchFaceSlotsPayload
import com.coowatch.push.core.protocol.WatchFaceSyncProtocol
import com.coowatch.push.wear.CoowatchWearApp
import com.google.android.gms.wearable.Asset
import com.google.android.gms.wearable.DataClient
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataItem
import com.google.android.gms.wearable.DataMap
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.MessageClient
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import java.io.File

/**
 * Receives watch face push requests from the paired phone companion (`com.coowatch.push`)
 * over the Google Play Services Wearable Data Layer.
 *
 * Handled paths (defined in [WatchFaceSyncProtocol]):
 * - `PATH_PUSH_REQUEST` (DataItem with `ASSET_KEY_APK` + metadata keys): stages APK into
 *   private `cacheDir/watchface_push_tmp`, validates SHA-256 & token via [PushApkValidator],
 *   installs/replaces the single Watch Face Push slot via [WatchFacePushController], reports
 *   live status to `PATH_PUSH_STATUS` and active slot state to `PATH_PUSH_ACTIVE` / `PATH_PUSH_SLOTS`,
 *   and deletes the temp APK on completion or failure.
 * - `PATH_PUSH_ACTIVE` / `PATH_PUSH_SLOTS` (Message): refreshes slot inventory and replies with
 *   current [WatchFaceSlotsPayload].
 */
class WearDataListenerService : WearableListenerService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val dataClient: DataClient by lazy { Wearable.getDataClient(applicationContext) }
    private val messageClient: MessageClient by lazy { Wearable.getMessageClient(applicationContext) }

    override fun onDataChanged(dataEvents: DataEventBuffer) {
        val requests = mutableListOf<PushRequestSnapshot>()
        for (event in dataEvents) {
            if (event.type != DataEvent.TYPE_CHANGED) continue
            val item = event.dataItem
            if (item.uri.path == WatchFaceSyncProtocol.PATH_PUSH_REQUEST) {
                extractPushRequest(item)?.let { requests.add(it) }
            }
        }
        dataEvents.release()

        if (requests.isEmpty()) return

        // WearableListenerService runs on a background thread; block until each request completes
        // so the system keeps the service alive for the APK transfer & push transaction.
        runBlocking(serviceScope.coroutineContext) {
            for (request in requests) {
                handlePushRequest(request)
            }
        }
    }

    override fun onMessageReceived(messageEvent: MessageEvent) {
        when (messageEvent.path) {
            WatchFaceSyncProtocol.PATH_PUSH_ACTIVE,
            WatchFaceSyncProtocol.PATH_PUSH_SLOTS,
            -> {
                runBlocking(serviceScope.coroutineContext) {
                    val app = application as CoowatchWearApp
                    val slots = app.pushController.refreshState()
                    publishSlots(slots, targetNodeId = messageEvent.sourceNodeId)
                }
            }
            WatchFaceSyncProtocol.PATH_PUSH_REQUEST -> {
                // Messages cannot carry large APK assets; if a phone sends a ping on this path,
                // report a clear status asking for a DataItem asset payload.
                runBlocking(serviceScope.coroutineContext) {
                    publishStatus(
                        WatchFacePushStatusPayload(
                            status = PushStatusState.FAILED,
                            errorCode = "MISSING_APK_ASSET",
                            errorMessage = "Push request message received without DataItem APK asset.",
                            updatedAtEpochMs = System.currentTimeMillis(),
                        ),
                        targetNodeId = messageEvent.sourceNodeId,
                    )
                }
            }
            else -> Log.d(TAG, "Ignoring unrecognized message path: ${messageEvent.path}")
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    private suspend fun handlePushRequest(request: PushRequestSnapshot) {
        val app = application as CoowatchWearApp
        val validator = app.apkValidator
        val controller = app.pushController
        var stagedFile: File? = null

        val metadata = request.metadata
        val displayName = metadata.displayName.ifBlank { metadata.packageName }

        // Ensure stale temp APKs from interrupted runs are purged opportunistically.
        validator.cleanupStaleTempFiles()

        val receivingStatus = WatchFacePushStatusPayload(
            status = PushStatusState.RECEIVING,
            packageName = metadata.packageName,
            versionCode = metadata.versionCode,
            displayName = displayName,
            listingId = metadata.listingId,
            updatedAtEpochMs = System.currentTimeMillis(),
        )
        controller.recordExternalStatus(receivingStatus)
        publishStatus(receivingStatus)

        val asset = request.apkAsset
        if (asset == null) {
            val failed = WatchFacePushStatusPayload(
                status = PushStatusState.FAILED,
                packageName = metadata.packageName,
                versionCode = metadata.versionCode,
                displayName = displayName,
                listingId = metadata.listingId,
                errorCode = "MISSING_APK_ASSET",
                errorMessage = "DataItem at ${WatchFaceSyncProtocol.PATH_PUSH_REQUEST} has no '${WatchFaceSyncProtocol.ASSET_KEY_APK}' asset.",
                updatedAtEpochMs = System.currentTimeMillis(),
            )
            controller.recordExternalStatus(failed)
            publishStatus(failed)
            return
        }

        // Check metadata before streaming APK bytes over Bluetooth/Wi-Fi.
        validator.validateMetadata(metadata)?.let { invalid ->
            val failed = WatchFacePushStatusPayload(
                status = PushStatusState.FAILED,
                packageName = metadata.packageName,
                versionCode = metadata.versionCode,
                displayName = displayName,
                listingId = metadata.listingId,
                errorCode = invalid.code.name,
                errorMessage = invalid.message,
                updatedAtEpochMs = System.currentTimeMillis(),
            )
            controller.recordExternalStatus(failed)
            publishStatus(failed)
            return
        }

        try {
            val fdResponse = dataClient.getFdForAsset(asset).await()
            val stream = fdResponse.inputStream
                ?: throw IllegalStateException("Wearable DataClient returned null InputStream for APK asset.")

            val stageResult = try {
                stream.use { input ->
                    validator.stageAndValidate(input, metadata)
                }
            } finally {
                runCatching { fdResponse.release() }
            }

            when (stageResult) {
                is PushApkValidator.ValidationResult.Invalid -> {
                    val failed = WatchFacePushStatusPayload(
                        status = PushStatusState.FAILED,
                        packageName = metadata.packageName,
                        versionCode = metadata.versionCode,
                        displayName = displayName,
                        listingId = metadata.listingId,
                        errorCode = stageResult.code.name,
                        errorMessage = stageResult.message,
                        updatedAtEpochMs = System.currentTimeMillis(),
                    )
                    controller.recordExternalStatus(failed)
                    publishStatus(failed)
                    return
                }
                is PushApkValidator.ValidationResult.Valid -> {
                    stagedFile = stageResult.apkFile
                }
            }

            val outcome = controller.pushValidatedApk(
                apkFile = stagedFile,
                metadata = metadata,
                setAsActive = true,
                onStatus = { status -> publishStatus(status) },
            )
            // pushValidatedApk always deletes stagedFile in finally, clear ref so outer finally is a no-op.
            stagedFile = null

            when (outcome) {
                is PushOutcome.Success -> publishSlots(outcome.slots)
                is PushOutcome.Failure -> publishSlots(outcome.slots)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed handling push request for ${metadata.packageName}", e)
            val failed = WatchFacePushStatusPayload(
                status = PushStatusState.FAILED,
                packageName = metadata.packageName,
                versionCode = metadata.versionCode,
                displayName = displayName,
                listingId = metadata.listingId,
                errorCode = "ASSET_TRANSFER_FAILED",
                errorMessage = e.message ?: "Failed to read pushed APK asset.",
                updatedAtEpochMs = System.currentTimeMillis(),
            )
            controller.recordExternalStatus(failed)
            publishStatus(failed)
        } finally {
            PushApkValidator.deleteQuietly(stagedFile)
        }
    }

    private fun extractPushRequest(item: DataItem): PushRequestSnapshot? {
        return try {
            val dataMap = DataMapItem.fromDataItem(item).dataMap
            val packageName = dataMap.getString(WatchFaceSyncProtocol.KEY_PACKAGE_NAME).orEmpty()
            val versionCode = readIntSafely(dataMap, WatchFaceSyncProtocol.KEY_VERSION_CODE)
            val sha256 = dataMap.getString(WatchFaceSyncProtocol.KEY_SHA256).orEmpty()
            val validationToken = dataMap.getString(WatchFaceSyncProtocol.KEY_VALIDATION_TOKEN).orEmpty()
            val listingId = dataMap.getString(WatchFaceSyncProtocol.KEY_LISTING_ID)
            val displayName = dataMap.getString(WatchFaceSyncProtocol.KEY_DISPLAY_NAME).orEmpty()
            val source = dataMap.getString(WatchFaceSyncProtocol.KEY_SOURCE)
                ?: WatchFaceSyncProtocol.SOURCE_CATALOG
            val asset = dataMap.getAsset(WatchFaceSyncProtocol.ASSET_KEY_APK)

            PushRequestSnapshot(
                metadata = PushApkValidator.Metadata(
                    packageName = packageName,
                    versionCode = versionCode,
                    expectedSha256 = sha256,
                    validationToken = validationToken,
                    displayName = displayName,
                    listingId = listingId,
                    source = source,
                ),
                apkAsset = asset,
            )
        } catch (e: Exception) {
            Log.e(TAG, "Malformed DataItem at ${item.uri}", e)
            null
        }
    }

    private fun readIntSafely(dataMap: DataMap, key: String): Int {
        val raw = dataMap.get<Any>(key) ?: return 0
        return when (raw) {
            is Int -> raw
            is Long -> raw.toInt()
            is String -> raw.toIntOrNull() ?: 0
            else -> 0
        }
    }

    private suspend fun publishStatus(
        payload: WatchFacePushStatusPayload,
        targetNodeId: String? = null,
    ) {
        val encoded = WatchFaceSyncProtocol.encodeStatusJson(payload)
        val bytes = encoded.toByteArray(Charsets.UTF_8)

        runCatching {
            val request = PutDataMapRequest.create(WatchFaceSyncProtocol.PATH_PUSH_STATUS).apply {
                dataMap.putString(WatchFaceSyncProtocol.KEY_STATUS, payload.status.name)
                payload.packageName?.let { dataMap.putString(WatchFaceSyncProtocol.KEY_PACKAGE_NAME, it) }
                payload.versionCode?.let { dataMap.putInt(WatchFaceSyncProtocol.KEY_VERSION_CODE, it) }
                payload.displayName?.let { dataMap.putString(WatchFaceSyncProtocol.KEY_DISPLAY_NAME, it) }
                payload.listingId?.let { dataMap.putString(WatchFaceSyncProtocol.KEY_LISTING_ID, it) }
                payload.slotId?.let { dataMap.putString(WatchFaceSyncProtocol.KEY_ACTIVE_SLOT_ID, it) }
                dataMap.putBoolean(WatchFaceSyncProtocol.KEY_IS_ACTIVE, payload.isActive)
                payload.errorCode?.let { dataMap.putString(WatchFaceSyncProtocol.KEY_ERROR_CODE, it) }
                payload.errorMessage?.let { dataMap.putString(WatchFaceSyncProtocol.KEY_ERROR_MESSAGE, it) }
                dataMap.putLong(WatchFaceSyncProtocol.KEY_UPDATED_AT_EPOCH_MS, payload.updatedAtEpochMs)
                dataMap.putString(KEY_JSON_PAYLOAD, encoded)
            }.asPutDataRequest().setUrgent()
            dataClient.putDataItem(request).await()
        }.onFailure { e ->
            Log.w(TAG, "Failed to put status DataItem", e)
        }

        sendMessageToNodes(
            path = WatchFaceSyncProtocol.PATH_PUSH_STATUS,
            data = bytes,
            targetNodeId = targetNodeId,
        )
    }

    private suspend fun publishSlots(
        payload: WatchFaceSlotsPayload,
        targetNodeId: String? = null,
    ) {
        publishSlotsSnapshot(
            context = applicationContext,
            payload = payload,
            targetNodeId = targetNodeId,
        )
    }

    private suspend fun sendMessageToNodes(
        path: String,
        data: ByteArray,
        targetNodeId: String?,
    ) {
        sendMessageToConnectedNodes(
            context = applicationContext,
            path = path,
            data = data,
            targetNodeId = targetNodeId,
        )
    }

    private data class PushRequestSnapshot(
        val metadata: PushApkValidator.Metadata,
        val apkAsset: Asset?,
    )

    companion object {
        private const val TAG = "WearDataListenerService"
        private const val KEY_JSON_PAYLOAD = "payloadJson"

        /**
         * Publishes the current 1-slot inventory to both `PATH_PUSH_ACTIVE` and `PATH_PUSH_SLOTS`
         * as urgent DataItems and Messages so the paired phone UI stays synchronized.
         */
        suspend fun publishSlotsSnapshot(
            context: android.content.Context,
            payload: WatchFaceSlotsPayload,
            targetNodeId: String? = null,
        ) {
            val appContext = context.applicationContext
            val dataClient = Wearable.getDataClient(appContext)
            val encoded = WatchFaceSyncProtocol.encodeSlotsJson(payload)
            val bytes = encoded.toByteArray(Charsets.UTF_8)

            listOf(
                WatchFaceSyncProtocol.PATH_PUSH_ACTIVE,
                WatchFaceSyncProtocol.PATH_PUSH_SLOTS,
            ).forEach { path ->
                runCatching {
                    val request = PutDataMapRequest.create(path).apply {
                        dataMap.putInt(WatchFaceSyncProtocol.KEY_SLOT_USED, payload.slotUsed)
                        dataMap.putInt(WatchFaceSyncProtocol.KEY_SLOT_LIMIT, payload.slotLimit)
                        payload.activePackageName?.let {
                            dataMap.putString(WatchFaceSyncProtocol.KEY_PACKAGE_NAME, it)
                        }
                        payload.activeDisplayName?.let {
                            dataMap.putString(WatchFaceSyncProtocol.KEY_DISPLAY_NAME, it)
                        }
                        payload.activeVersionCode?.let {
                            dataMap.putInt(WatchFaceSyncProtocol.KEY_VERSION_CODE, it)
                        }
                        payload.activeListingId?.let {
                            dataMap.putString(WatchFaceSyncProtocol.KEY_LISTING_ID, it)
                        }
                        payload.activeSlotId?.let {
                            dataMap.putString(WatchFaceSyncProtocol.KEY_ACTIVE_SLOT_ID, it)
                        }
                        dataMap.putBoolean(WatchFaceSyncProtocol.KEY_IS_ACTIVE, payload.isActiveWatchFace)
                        dataMap.putLong(WatchFaceSyncProtocol.KEY_UPDATED_AT_EPOCH_MS, payload.updatedAtEpochMs)
                        dataMap.putString(KEY_JSON_PAYLOAD, encoded)
                    }.asPutDataRequest().setUrgent()
                    dataClient.putDataItem(request).await()
                }.onFailure { e ->
                    Log.w(TAG, "Failed to put slots DataItem at $path", e)
                }
            }

            sendMessageToConnectedNodes(
                context = appContext,
                path = WatchFaceSyncProtocol.PATH_PUSH_ACTIVE,
                data = bytes,
                targetNodeId = targetNodeId,
            )
            sendMessageToConnectedNodes(
                context = appContext,
                path = WatchFaceSyncProtocol.PATH_PUSH_SLOTS,
                data = bytes,
                targetNodeId = targetNodeId,
            )
        }

        private suspend fun sendMessageToConnectedNodes(
            context: android.content.Context,
            path: String,
            data: ByteArray,
            targetNodeId: String?,
        ) {
            val appContext = context.applicationContext
            val messageClient = Wearable.getMessageClient(appContext)
            val nodeClient = Wearable.getNodeClient(appContext)
            val nodeIds = if (targetNodeId != null) {
                listOf(targetNodeId)
            } else {
                runCatching { nodeClient.connectedNodes.await().map { it.id } }
                    .getOrElse { emptyList() }
            }
            for (nodeId in nodeIds) {
                runCatching {
                    messageClient.sendMessage(nodeId, path, data).await()
                }.onFailure { e ->
                    Log.w(TAG, "Failed to send message $path to node $nodeId", e)
                }
            }
        }
    }
}
