package com.coowatch.push.core.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchFaceSyncProtocolTest {

    @Test
    fun `protocol constants match companion and Wear Data Layer specification`() {
        assertEquals("com.coowatch.push", WatchFaceSyncProtocol.HOST_PACKAGE_NAME)
        assertEquals("com.coowatch.watchface", WatchFaceSyncProtocol.WATCH_FACE_PACKAGE_PREFIX)
        assertEquals(1, WatchFaceSyncProtocol.MAX_PUSH_SLOTS)
        assertEquals(36, WatchFaceSyncProtocol.MIN_WEAR_PUSH_SDK)

        assertEquals("/coowatch/push/request", WatchFaceSyncProtocol.PATH_PUSH_REQUEST)
        assertEquals("/coowatch/push/status", WatchFaceSyncProtocol.PATH_PUSH_STATUS)
        assertEquals("/coowatch/push/active", WatchFaceSyncProtocol.PATH_PUSH_ACTIVE)
        assertEquals("/coowatch/push/slots", WatchFaceSyncProtocol.PATH_PUSH_SLOTS)
        assertEquals("apk", WatchFaceSyncProtocol.ASSET_KEY_APK)
    }

    @Test
    fun `package name validation enforces prefix and valid segments`() {
        assertTrue(WatchFaceSyncProtocol.isValidWatchFacePackageName("com.coowatch.watchface.minimal_01"))
        assertTrue(WatchFaceSyncProtocol.isValidWatchFacePackageName("com.coowatch.watchface.ai.custom123"))

        assertFalse(WatchFaceSyncProtocol.isValidWatchFacePackageName("com.coowatch.push"))
        assertFalse(WatchFaceSyncProtocol.isValidWatchFacePackageName("com.coowatch.watchface"))
        assertFalse(WatchFaceSyncProtocol.isValidWatchFacePackageName("com.coowatch.watchface."))
        assertFalse(WatchFaceSyncProtocol.isValidWatchFacePackageName("com.coowatch.watchface.UpperCase"))
        assertFalse(WatchFaceSyncProtocol.isValidWatchFacePackageName("com.evil.watchface.clone"))
        assertFalse(WatchFaceSyncProtocol.isValidWatchFacePackageName("com.coowatch.watchface.a-b"))
    }

    @Test
    fun `status payload round trips through JSON`() {
        val original = WatchFacePushStatusPayload(
            status = PushStatusState.INSTALLED,
            packageName = "com.coowatch.watchface.tide01",
            versionCode = 4,
            displayName = "Tide Minimal",
            listingId = "listing-123",
            slotId = "slot-1",
            isActive = true,
            updatedAtEpochMs = 1_766_192_000_000L,
        )

        val encoded = WatchFaceSyncProtocol.encodeStatusJson(original)
        val decoded = WatchFaceSyncProtocol.decodeStatusJson(encoded)

        assertEquals(original, decoded)
        assertTrue(decoded.status.isTerminal)
        assertFalse(decoded.status.isInProgress)
    }

    @Test
    fun `slots payload round trips through JSON`() {
        val original = WatchFaceSlotsPayload(
            slotUsed = 1,
            slotLimit = 1,
            activePackageName = "com.coowatch.watchface.ember",
            activeDisplayName = "Ember Chrono",
            activeVersionCode = 2,
            activeListingId = "listing-999",
            activeSlotId = "slot-1",
            isActiveWatchFace = true,
            updatedAtEpochMs = 1_766_192_100_000L,
        )

        val encoded = WatchFaceSyncProtocol.encodeSlotsJson(original)
        val decoded = WatchFaceSyncProtocol.decodeSlotsJson(encoded)

        assertEquals(original, decoded)
    }

    @Test
    fun `status and source wire parsers fall back safely`() {
        assertEquals(PushStatusState.PUSHING, PushStatusState.fromWireValue("pushing"))
        assertEquals(PushStatusState.IDLE, PushStatusState.fromWireValue("unknown_state"))
        assertEquals(PushSource.AI_CUSTOM, PushSource.fromWireValue("ai_custom"))
        assertEquals(PushSource.CATALOG, PushSource.fromWireValue(null))
    }
}
