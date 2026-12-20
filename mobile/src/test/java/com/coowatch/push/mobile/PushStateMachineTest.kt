package com.coowatch.push.mobile

import com.coowatch.push.core.crypto.Sha256
import com.coowatch.push.core.model.PushArtifactDescriptor
import com.coowatch.push.core.protocol.PushStatusState
import com.coowatch.push.core.protocol.WatchFaceSlotsPayload
import com.coowatch.push.mobile.data.ArtifactVerificationException
import com.coowatch.push.mobile.data.CatalogRepository
import com.coowatch.push.mobile.ui.PushPhase
import com.coowatch.push.mobile.ui.PushStateMachine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PushStateMachineTest {

    @Test
    fun `watch status maps cleanly onto PushPhase state machine`() {
        assertEquals(
            PushPhase.DOWNLOADING,
            PushStateMachine.fromWatchStatus(PushPhase.DOWNLOADING, PushStatusState.IDLE),
        )
        assertEquals(
            PushPhase.VERIFYING,
            PushStateMachine.fromWatchStatus(PushPhase.VERIFYING, PushStatusState.IDLE),
        )
        assertEquals(
            PushPhase.IDLE,
            PushStateMachine.fromWatchStatus(PushPhase.INSTALLED, PushStatusState.IDLE),
        )
        assertEquals(
            PushPhase.TRANSFERRING,
            PushStateMachine.fromWatchStatus(PushPhase.DOWNLOADING, PushStatusState.RECEIVING),
        )
        assertEquals(
            PushPhase.VERIFYING,
            PushStateMachine.fromWatchStatus(PushPhase.TRANSFERRING, PushStatusState.VALIDATING),
        )
        assertEquals(
            PushPhase.PUSHING_ON_WATCH,
            PushStateMachine.fromWatchStatus(PushPhase.VERIFYING, PushStatusState.PUSHING),
        )
        assertEquals(
            PushPhase.INSTALLED,
            PushStateMachine.fromWatchStatus(PushPhase.PUSHING_ON_WATCH, PushStatusState.INSTALLED),
        )
        assertEquals(
            PushPhase.FAILED,
            PushStateMachine.fromWatchStatus(PushPhase.PUSHING_ON_WATCH, PushStatusState.FAILED),
        )
    }

    @Test
    fun `isBusy accurately flags in-flight phases only`() {
        assertFalse(PushPhase.IDLE.isBusy)
        assertTrue(PushPhase.DOWNLOADING.isBusy)
        assertTrue(PushPhase.VERIFYING.isBusy)
        assertTrue(PushPhase.TRANSFERRING.isBusy)
        assertTrue(PushPhase.PUSHING_ON_WATCH.isBusy)
        assertFalse(PushPhase.INSTALLED.isBusy)
        assertFalse(PushPhase.FAILED.isBusy)
    }

    @Test
    fun `isSlotOverwrite detects 1-slot replacement accurately`() {
        val empty = WatchFaceSlotsPayload(slotUsed = 0, slotLimit = 1, activePackageName = null)
        assertFalse(PushStateMachine.isSlotOverwrite(empty, "com.coowatch.watchface.ocean"))

        val occupied = WatchFaceSlotsPayload(
            slotUsed = 1,
            slotLimit = 1,
            activePackageName = "com.coowatch.watchface.ocean",
        )
        assertFalse(PushStateMachine.isSlotOverwrite(occupied, "com.coowatch.watchface.ocean"))
        assertTrue(PushStateMachine.isSlotOverwrite(occupied, "com.coowatch.watchface.ember"))
        assertTrue(PushStateMachine.isSlotOverwrite(occupied, null))
    }

    @Test
    fun `verifyApkBytes accepts valid digest and rejects tampered or empty bytes`() {
        val apkBytes = "valid-wff-apk-payload".toByteArray()
        val digest = Sha256.hex(apkBytes)
        val descriptor = PushArtifactDescriptor(
            downloadUrl = "https://cdn.example.com/face.apk",
            validationToken = "valid-token-123",
            sha256 = digest,
            packageName = "com.coowatch.watchface.ocean",
            versionCode = 1,
        )

        CatalogRepository.verifyApkBytes(descriptor, apkBytes)

        val tamperedFailed = runCatching {
            CatalogRepository.verifyApkBytes(descriptor, "tampered-payload".toByteArray())
        }.exceptionOrNull()
        assertTrue(tamperedFailed is ArtifactVerificationException)

        val emptyFailed = runCatching {
            CatalogRepository.verifyApkBytes(descriptor, ByteArray(0))
        }.exceptionOrNull()
        assertTrue(emptyFailed is ArtifactVerificationException)
    }
}
