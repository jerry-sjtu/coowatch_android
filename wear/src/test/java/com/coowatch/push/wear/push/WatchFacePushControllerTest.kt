package com.coowatch.push.wear.push

import com.coowatch.push.core.crypto.Sha256
import com.coowatch.push.core.protocol.PushStatusState
import com.coowatch.push.core.protocol.WatchFacePushStatusPayload
import com.coowatch.push.core.protocol.WatchFaceSyncProtocol
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class WatchFacePushControllerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class FakeWatchFacePushClient(
        var supported: Boolean = true,
        var remainingSlots: Int = 1,
        val slots: MutableList<WatchFaceSlotInfo> = mutableListOf(),
        var activePackage: String? = null,
        var addError: WatchFacePushFailure? = null,
        var setActiveError: WatchFacePushFailure? = null,
    ) : WatchFacePushClient {
        val calls = mutableListOf<String>()

        override fun isSupported(): Boolean = supported

        override suspend fun listWatchFaces(): ListWatchFacesResult {
            calls.add("list")
            return ListWatchFacesResult(
                installedSlots = slots.toList(),
                remainingSlotCount = remainingSlots,
            )
        }

        override suspend fun addWatchFace(apkFile: File, validationToken: String): WatchFaceSlotInfo {
            calls.add("add")
            addError?.let { throw it }
            val created = WatchFaceSlotInfo(
                slotId = "slot-${slots.size + 1}",
                packageName = "com.coowatch.watchface.tide_minimal",
                versionCode = 1,
            )
            slots.add(created)
            remainingSlots = (remainingSlots - 1).coerceAtLeast(0)
            return created
        }

        override suspend fun updateWatchFace(
            slotId: String,
            apkFile: File,
            validationToken: String,
        ): WatchFaceSlotInfo {
            calls.add("update:$slotId")
            val index = slots.indexOfFirst { it.slotId == slotId }
            val updated = WatchFaceSlotInfo(
                slotId = slotId,
                packageName = "com.coowatch.watchface.dusk_chrono",
                versionCode = 2,
            )
            if (index >= 0) slots[index] = updated
            return updated
        }

        override suspend fun removeWatchFace(slotId: String) {
            calls.add("remove:$slotId")
            slots.removeAll { it.slotId == slotId }
            remainingSlots = 1
            activePackage = null
        }

        override suspend fun isWatchFaceActive(packageName: String): Boolean =
            activePackage == packageName

        override suspend fun setWatchFaceAsActive(slotId: String) {
            calls.add("activate:$slotId")
            setActiveError?.let { throw it }
            activePackage = slots.firstOrNull { it.slotId == slotId }?.packageName
        }
    }

    private fun createValidator(): PushApkValidator = PushApkValidator(
        tempRootDir = tempFolder.root,
        requiredPackagePrefix = WatchFaceSyncProtocol.WATCH_FACE_PACKAGE_PREFIX,
        minSizeBytes = 16L,
        maxSizeBytes = 4096L,
    )

    private fun stageApk(validator: PushApkValidator, fill: Byte = 0x33): Pair<File, String> {
        val bytes = ByteArray(128) { fill }.apply {
            this[0] = 0x50
            this[1] = 0x4B
            this[2] = 0x03
            this[3] = 0x04
        }
        val file = validator.createTempApkFile("test")
        file.writeBytes(bytes)
        return file to Sha256.hex(bytes)
    }

    @Test
    fun decideSlotOperation_handlesAllSingleSlotCases() {
        assertEquals(
            SlotOperation.Add,
            WatchFacePushController.decideSlotOperation(
                ListWatchFacesResult(emptyList(), remainingSlotCount = 1),
            ),
        )
        assertEquals(
            SlotOperation.Update("slot-1"),
            WatchFacePushController.decideSlotOperation(
                ListWatchFacesResult(
                    installedSlots = listOf(WatchFaceSlotInfo("slot-1", "com.coowatch.watchface.a", 1)),
                    remainingSlotCount = 0,
                ),
            ),
        )
        assertEquals(
            SlotOperation.Update("slot-1"),
            WatchFacePushController.decideSlotOperation(
                ListWatchFacesResult(
                    installedSlots = listOf(WatchFaceSlotInfo("slot-1", "com.coowatch.watchface.a", 1)),
                    remainingSlotCount = 1,
                ),
            ),
        )
        assertEquals(
            SlotOperation.NoSlotsAvailable,
            WatchFacePushController.decideSlotOperation(
                ListWatchFacesResult(emptyList(), remainingSlotCount = 0),
            ),
        )
    }

    @Test
    fun pushValidatedApk_addsWhenEmptyAndActivatesAndDeletesTempFile() = runTest {
        val validator = createValidator()
        val client = FakeWatchFacePushClient(remainingSlots = 1)
        val controller = WatchFacePushController(client, validator, clock = { 1000L })
        val (apk, hash) = stageApk(validator)
        val statuses = mutableListOf<WatchFacePushStatusPayload>()

        val outcome = controller.pushValidatedApk(
            apkFile = apk,
            metadata = PushApkValidator.Metadata(
                packageName = "com.coowatch.watchface.tide_minimal",
                versionCode = 1,
                expectedSha256 = hash,
                validationToken = "tok_add",
                displayName = "Tide Minimal",
                listingId = "lst_tide",
            ),
            setAsActive = true,
            onStatus = { statuses.add(it) },
        )

        assertTrue(outcome is PushOutcome.Success)
        val success = outcome as PushOutcome.Success
        assertEquals(SlotOperation.Add, success.operation)
        assertEquals(listOf("list", "add", "activate:slot-1"), client.calls)
        assertEquals(
            listOf(PushStatusState.VALIDATING, PushStatusState.PUSHING, PushStatusState.INSTALLED),
            statuses.map { it.status },
        )
        assertTrue(success.slots.isActiveWatchFace)
        assertEquals(1, controller.uiState.value.slotUsed)
        assertEquals("Tide Minimal", controller.uiState.value.activeDisplayName)
        assertFalse("Temp APK must be deleted after push", apk.exists())
    }

    @Test
    fun pushValidatedApk_replacesExistingSlotWhenFull() = runTest {
        val validator = createValidator()
        val client = FakeWatchFacePushClient(
            remainingSlots = 0,
            slots = mutableListOf(
                WatchFaceSlotInfo("slot-existing", "com.coowatch.watchface.tide_minimal", 1),
            ),
        )
        val controller = WatchFacePushController(client, validator, clock = { 2000L })
        val (apk, hash) = stageApk(validator, fill = 0x55)

        val outcome = controller.pushValidatedApk(
            apkFile = apk,
            metadata = PushApkValidator.Metadata(
                packageName = "com.coowatch.watchface.dusk_chrono",
                versionCode = 2,
                expectedSha256 = hash,
                validationToken = "tok_update",
                displayName = "Dusk Chrono",
                listingId = "lst_dusk",
            ),
            setAsActive = true,
        )

        assertTrue(outcome is PushOutcome.Success)
        val success = outcome as PushOutcome.Success
        assertEquals(SlotOperation.Update("slot-existing"), success.operation)
        assertEquals(listOf("list", "update:slot-existing", "activate:slot-existing"), client.calls)
        assertEquals("Dusk Chrono", controller.uiState.value.activeDisplayName)
        assertEquals(2, controller.uiState.value.activeVersionCode)
        assertFalse(apk.exists())
    }

    @Test
    fun pushValidatedApk_succeedsWithWarningWhenSetActiveDenied() = runTest {
        val validator = createValidator()
        val client = FakeWatchFacePushClient(
            remainingSlots = 1,
            setActiveError = WatchFacePushFailure(
                code = WatchFacePushController.ERROR_PERMISSION_DENIED,
                message = "Missing SET_PUSHED_WATCH_FACE_AS_ACTIVE",
            ),
        )
        val controller = WatchFacePushController(client, validator)
        val (apk, hash) = stageApk(validator)

        val outcome = controller.pushValidatedApk(
            apkFile = apk,
            metadata = PushApkValidator.Metadata(
                packageName = "com.coowatch.watchface.tide_minimal",
                versionCode = 1,
                expectedSha256 = hash,
                validationToken = "tok_warn",
                displayName = "Tide Minimal",
            ),
            setAsActive = true,
        )

        assertTrue(outcome is PushOutcome.Success)
        val success = outcome as PushOutcome.Success
        assertFalse(success.slots.isActiveWatchFace)
        assertNotNull(success.activationWarning)
        assertEquals(PushStatusState.INSTALLED, success.status.status)
        assertFalse(apk.exists())
    }

    @Test
    fun pushValidatedApk_handlesHashFailureWithoutCallingClient() = runTest {
        val validator = createValidator()
        val client = FakeWatchFacePushClient()
        val controller = WatchFacePushController(client, validator)
        val (apk, _) = stageApk(validator)

        val outcome = controller.pushValidatedApk(
            apkFile = apk,
            metadata = PushApkValidator.Metadata(
                packageName = "com.coowatch.watchface.tide_minimal",
                versionCode = 1,
                expectedSha256 = "0".repeat(64),
                validationToken = "tok_bad_hash",
                displayName = "Broken",
            ),
        )

        assertTrue(outcome is PushOutcome.Failure)
        assertEquals(PushStatusState.FAILED, (outcome as PushOutcome.Failure).status.status)
        assertEquals(PushApkValidator.ErrorCode.SHA256_MISMATCH.name, outcome.status.errorCode)
        assertTrue("WatchFacePushClient must not be called on invalid APK", client.calls.isEmpty())
        assertFalse(apk.exists())
    }

    @Test
    fun pushValidatedApk_reportsUnsupportedDeviceAndDeletesTempFile() = runTest {
        val validator = createValidator()
        val client = FakeWatchFacePushClient(supported = false)
        val controller = WatchFacePushController(client, validator)
        val (apk, hash) = stageApk(validator)

        val outcome = controller.pushValidatedApk(
            apkFile = apk,
            metadata = PushApkValidator.Metadata(
                packageName = "com.coowatch.watchface.tide_minimal",
                versionCode = 1,
                expectedSha256 = hash,
                validationToken = "tok_unsup",
            ),
        )

        assertTrue(outcome is PushOutcome.Failure)
        assertEquals(WatchFacePushController.ERROR_UNSUPPORTED, (outcome as PushOutcome.Failure).status.errorCode)
        assertFalse(apk.exists())
    }

    @Test
    fun pushValidatedApk_propagatesAddFailureAndDeletesTempFile() = runTest {
        val validator = createValidator()
        val client = FakeWatchFacePushClient(
            addError = WatchFacePushFailure(
                code = WatchFacePushController.ERROR_INVALID_TOKEN,
                message = "Validation token rejected by system",
            ),
        )
        val controller = WatchFacePushController(client, validator)
        val (apk, hash) = stageApk(validator)

        val outcome = controller.pushValidatedApk(
            apkFile = apk,
            metadata = PushApkValidator.Metadata(
                packageName = "com.coowatch.watchface.tide_minimal",
                versionCode = 1,
                expectedSha256 = hash,
                validationToken = "tok_rejected",
            ),
        )

        assertTrue(outcome is PushOutcome.Failure)
        assertEquals(WatchFacePushController.ERROR_INVALID_TOKEN, (outcome as PushOutcome.Failure).status.errorCode)
        assertFalse(apk.exists())
    }

    @Test
    fun removeSlot_clearsMetadataAndSlotUsage() = runTest {
        val validator = createValidator()
        val store = InMemorySlotMetadataStore().apply {
            save(
                CachedSlotMetadata(
                    packageName = "com.coowatch.watchface.tide_minimal",
                    versionCode = 1,
                    displayName = "Tide Minimal",
                    listingId = "lst_tide",
                ),
            )
        }
        val client = FakeWatchFacePushClient(
            remainingSlots = 0,
            slots = mutableListOf(
                WatchFaceSlotInfo("slot-1", "com.coowatch.watchface.tide_minimal", 1),
            ),
            activePackage = "com.coowatch.watchface.tide_minimal",
        )
        val controller = WatchFacePushController(client, validator, metadataStore = store)

        val refreshed = controller.refreshState()
        assertEquals(1, refreshed.slotUsed)
        assertEquals("Tide Minimal", refreshed.activeDisplayName)
        assertTrue(refreshed.isActiveWatchFace)

        val afterRemove = controller.removeSlot("slot-1")
        assertEquals(0, afterRemove.slotUsed)
        assertNull(afterRemove.activeSlotId)
        assertNull(store.load())
        assertEquals(0, controller.uiState.value.slotUsed)
    }
}
