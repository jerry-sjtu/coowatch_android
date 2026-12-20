package com.coowatch.push.mobile.data

import android.content.Context
import android.net.Uri
import com.coowatch.push.core.protocol.PushSource
import com.coowatch.push.core.protocol.PushStatusState
import com.coowatch.push.core.protocol.WatchFacePushStatusPayload
import com.coowatch.push.core.protocol.WatchFaceSlotsPayload
import com.coowatch.push.core.protocol.WatchFaceSyncProtocol
import com.google.android.gms.wearable.Asset
import com.google.android.gms.wearable.DataClient
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.MessageClient
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await

/**
 * Connected Wear OS watch node summary shown in the mobile UI.
 */
data class ConnectedWatchInfo(
    val isConnected: Boolean = false,
    val nodeId: String? = null,
    val displayName: String? = null,
    val isNearby: Boolean = false,
)

/**
 * Bridge over Google Play Services Wearable (`NodeClient`, `DataClient`, `MessageClient`)
 * linking `:mobile` and `:wear` (both sharing `applicationId = "com.coowatch.push"`).
 *
 * Uses exact shared constants from [WatchFaceSyncProtocol].
 */
class WatchPushBridge(
    context: Context,
) : DataClient.OnDataChangedListener, MessageClient.OnMessageReceivedListener {

    private val appContext = context.applicationContext
    private val nodeClient = Wearable.getNodeClient(appContext)
    private val dataClient = Wearable.getDataClient(appContext)
    private val messageClient = Wearable.getMessageClient(appContext)

    private val _connectedWatch = MutableStateFlow(ConnectedWatchInfo())
    val connectedWatch: StateFlow<ConnectedWatchInfo> = _connectedWatch.asStateFlow()

    private val _pushStatus = MutableStateFlow(
        WatchFacePushStatusPayload(status = PushStatusState.IDLE),
    )
    val pushStatus: StateFlow<WatchFacePushStatusPayload> = _pushStatus.asStateFlow()

    private val _slotsState = MutableStateFlow(
        WatchFaceSlotsPayload(
            slotUsed = 0,
            slotLimit = WatchFaceSyncProtocol.MAX_PUSH_SLOTS,
        ),
    )
    val slotsState: StateFlow<WatchFaceSlotsPayload> = _slotsState.asStateFlow()

    private var listening = false

    /**
     * Registers DataClient and MessageClient listeners for live status & slot updates from `:wear`.
     */
    fun startListening() {
        if (listening) return
        listening = true
        dataClient.addListener(this)
        messageClient.addListener(this)
    }

    /**
     * Unregisters Wearable listeners to prevent leaks.
     */
    fun stopListening() {
        if (!listening) return
        listening = false
        dataClient.removeListener(this)
        messageClient.removeListener(this)
    }

    /**
     * Queries connected Wear OS nodes via `NodeClient`. Prefers a nearby watch node.
     */
    suspend fun refreshConnectedWatch(): Result<ConnectedWatchInfo> = runCatching {
        val nodes = nodeClient.connectedNodes.await()
        val chosen = nodes.firstOrNull { it.isNearby } ?: nodes.firstOrNull()
        val info = if (chosen != null) {
            ConnectedWatchInfo(
                isConnected = true,
                nodeId = chosen.id,
                displayName = chosen.displayName,
                isNearby = chosen.isNearby,
            )
        } else {
            ConnectedWatchInfo(isConnected = false)
        }
        _connectedWatch.value = info
        info
    }.onFailure {
        _connectedWatch.value = ConnectedWatchInfo(isConnected = false)
    }

    /**
     * Loads the latest cached `/coowatch/push/slots` and `/coowatch/push/status` DataItems if present.
     */
    suspend fun syncCachedState() {
        runCatching {
            val buffer = dataClient.getDataItems(
                Uri.parse("wear://*${WatchFaceSyncProtocol.PATH_PUSH_SLOTS}"),
            ).await()
            try {
                buffer.firstOrNull()?.let { item ->
                    val dataMap = DataMapItem.fromDataItem(item).dataMap
                    _slotsState.value = WatchFaceSlotsPayload(
                        slotUsed = dataMap.getInt(WatchFaceSyncProtocol.KEY_SLOT_USED, 0),
                        slotLimit = dataMap.getInt(
                            WatchFaceSyncProtocol.KEY_SLOT_LIMIT,
                            WatchFaceSyncProtocol.MAX_PUSH_SLOTS,
                        ),
                        activePackageName = dataMap.getString(WatchFaceSyncProtocol.KEY_PACKAGE_NAME),
                        activeDisplayName = dataMap.getString(WatchFaceSyncProtocol.KEY_DISPLAY_NAME),
                        activeVersionCode = if (dataMap.containsKey(WatchFaceSyncProtocol.KEY_VERSION_CODE)) {
                            dataMap.getInt(WatchFaceSyncProtocol.KEY_VERSION_CODE)
                        } else {
                            null
                        },
                        activeListingId = dataMap.getString(WatchFaceSyncProtocol.KEY_LISTING_ID),
                        activeSlotId = dataMap.getString(WatchFaceSyncProtocol.KEY_ACTIVE_SLOT_ID),
                        isActiveWatchFace = dataMap.getBoolean(WatchFaceSyncProtocol.KEY_IS_ACTIVE, false),
                        updatedAtEpochMs = dataMap.getLong(WatchFaceSyncProtocol.KEY_UPDATED_AT_EPOCH_MS, 0L),
                    )
                }
            } finally {
                buffer.release()
            }
        }
    }

    /**
     * Sends a SHA-256-verified watch face APK and its push metadata to the watch at
     * [WatchFaceSyncProtocol.PATH_PUSH_REQUEST].
     */
    suspend fun sendWatchFacePush(
        artifact: VerifiedWatchFaceArtifact,
        displayName: String,
        listingId: String? = null,
        source: PushSource = PushSource.CATALOG,
    ): Result<Unit> = runCatching {
        val watch = refreshConnectedWatch().getOrNull()
        if (watch?.isConnected != true) {
            throw IllegalStateException("No Wear OS watch connected. Pair your watch and try again.")
        }

        val nowMs = System.currentTimeMillis()
        _pushStatus.value = WatchFacePushStatusPayload(
            status = PushStatusState.RECEIVING,
            packageName = artifact.descriptor.packageName,
            versionCode = artifact.descriptor.versionCode,
            displayName = displayName,
            listingId = listingId,
            updatedAtEpochMs = nowMs,
        )

        val request = PutDataMapRequest.create(WatchFaceSyncProtocol.PATH_PUSH_REQUEST).apply {
            dataMap.putAsset(
                WatchFaceSyncProtocol.ASSET_KEY_APK,
                Asset.createFromBytes(artifact.apkBytes),
            )
            dataMap.putString(
                WatchFaceSyncProtocol.KEY_PACKAGE_NAME,
                artifact.descriptor.packageName,
            )
            dataMap.putInt(
                WatchFaceSyncProtocol.KEY_VERSION_CODE,
                artifact.descriptor.versionCode,
            )
            dataMap.putString(
                WatchFaceSyncProtocol.KEY_SHA256,
                artifact.descriptor.sha256,
            )
            dataMap.putString(
                WatchFaceSyncProtocol.KEY_VALIDATION_TOKEN,
                artifact.descriptor.validationToken,
            )
            if (!listingId.isNullOrBlank()) {
                dataMap.putString(WatchFaceSyncProtocol.KEY_LISTING_ID, listingId)
            }
            dataMap.putString(WatchFaceSyncProtocol.KEY_DISPLAY_NAME, displayName)
            dataMap.putString(WatchFaceSyncProtocol.KEY_SOURCE, source.wireValue)
            // Always stamp timestamp so identical re-pushes still trigger onDataChanged on Wear.
            dataMap.putLong(WatchFaceSyncProtocol.KEY_REQUESTED_AT_EPOCH_MS, nowMs)
        }.asPutDataRequest().setUrgent()

        dataClient.putDataItem(request).await()
    }.onFailure { err ->
        _pushStatus.value = WatchFacePushStatusPayload(
            status = PushStatusState.FAILED,
            packageName = artifact.descriptor.packageName,
            displayName = displayName,
            listingId = listingId,
            errorCode = "DATA_LAYER_ERROR",
            errorMessage = err.message ?: "Failed to send watch face to watch.",
            updatedAtEpochMs = System.currentTimeMillis(),
        )
    }

    /**
     * Resets transient terminal push status back to IDLE (e.g., after snackbar dismissal).
     */
    fun resetStatusToIdle() {
        _pushStatus.value = WatchFacePushStatusPayload(status = PushStatusState.IDLE)
    }

    override fun onDataChanged(dataEvents: DataEventBuffer) {
        dataEvents.forEach { event ->
            if (event.type != DataEvent.TYPE_CHANGED) return@forEach
            val path = event.dataItem.uri.path ?: return@forEach
            val dataMap = DataMapItem.fromDataItem(event.dataItem).dataMap
            when (path) {
                WatchFaceSyncProtocol.PATH_PUSH_STATUS -> {
                    val statusRaw = dataMap.getString(WatchFaceSyncProtocol.KEY_STATUS)
                    _pushStatus.value = WatchFacePushStatusPayload(
                        status = PushStatusState.fromWireValue(statusRaw),
                        packageName = dataMap.getString(WatchFaceSyncProtocol.KEY_PACKAGE_NAME),
                        versionCode = if (dataMap.containsKey(WatchFaceSyncProtocol.KEY_VERSION_CODE)) {
                            dataMap.getInt(WatchFaceSyncProtocol.KEY_VERSION_CODE)
                        } else {
                            null
                        },
                        displayName = dataMap.getString(WatchFaceSyncProtocol.KEY_DISPLAY_NAME),
                        listingId = dataMap.getString(WatchFaceSyncProtocol.KEY_LISTING_ID),
                        slotId = dataMap.getString(WatchFaceSyncProtocol.KEY_ACTIVE_SLOT_ID),
                        isActive = dataMap.getBoolean(WatchFaceSyncProtocol.KEY_IS_ACTIVE, false),
                        errorCode = dataMap.getString(WatchFaceSyncProtocol.KEY_ERROR_CODE),
                        errorMessage = dataMap.getString(WatchFaceSyncProtocol.KEY_ERROR_MESSAGE),
                        updatedAtEpochMs = dataMap.getLong(
                            WatchFaceSyncProtocol.KEY_UPDATED_AT_EPOCH_MS,
                            System.currentTimeMillis(),
                        ),
                    )
                }

                WatchFaceSyncProtocol.PATH_PUSH_SLOTS,
                WatchFaceSyncProtocol.PATH_PUSH_ACTIVE,
                -> {
                    _slotsState.value = WatchFaceSlotsPayload(
                        slotUsed = dataMap.getInt(WatchFaceSyncProtocol.KEY_SLOT_USED, 0),
                        slotLimit = dataMap.getInt(
                            WatchFaceSyncProtocol.KEY_SLOT_LIMIT,
                            WatchFaceSyncProtocol.MAX_PUSH_SLOTS,
                        ),
                        activePackageName = dataMap.getString(WatchFaceSyncProtocol.KEY_PACKAGE_NAME),
                        activeDisplayName = dataMap.getString(WatchFaceSyncProtocol.KEY_DISPLAY_NAME),
                        activeVersionCode = if (dataMap.containsKey(WatchFaceSyncProtocol.KEY_VERSION_CODE)) {
                            dataMap.getInt(WatchFaceSyncProtocol.KEY_VERSION_CODE)
                        } else {
                            null
                        },
                        activeListingId = dataMap.getString(WatchFaceSyncProtocol.KEY_LISTING_ID),
                        activeSlotId = dataMap.getString(WatchFaceSyncProtocol.KEY_ACTIVE_SLOT_ID),
                        isActiveWatchFace = dataMap.getBoolean(WatchFaceSyncProtocol.KEY_IS_ACTIVE, false),
                        updatedAtEpochMs = dataMap.getLong(
                            WatchFaceSyncProtocol.KEY_UPDATED_AT_EPOCH_MS,
                            System.currentTimeMillis(),
                        ),
                    )
                }
            }
        }
    }

    override fun onMessageReceived(messageEvent: MessageEvent) {
        val raw = messageEvent.data?.toString(Charsets.UTF_8) ?: return
        when (messageEvent.path) {
            WatchFaceSyncProtocol.PATH_PUSH_STATUS -> {
                runCatching { WatchFaceSyncProtocol.decodeStatusJson(raw) }
                    .onSuccess { decoded -> _pushStatus.value = decoded }
            }

            WatchFaceSyncProtocol.PATH_PUSH_SLOTS,
            WatchFaceSyncProtocol.PATH_PUSH_ACTIVE,
            -> {
                runCatching { WatchFaceSyncProtocol.decodeSlotsJson(raw) }
                    .onSuccess { decoded -> _slotsState.value = decoded }
            }
        }
    }
}
