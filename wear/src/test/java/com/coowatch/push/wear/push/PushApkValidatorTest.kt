package com.coowatch.push.wear.push

import com.coowatch.push.core.crypto.Sha256
import com.coowatch.push.core.protocol.WatchFaceSyncProtocol
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File

class PushApkValidatorTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun createValidator(
        minBytes: Long = 16L,
        maxBytes: Long = 4096L,
    ): PushApkValidator = PushApkValidator(
        tempRootDir = tempFolder.root,
        requiredPackagePrefix = WatchFaceSyncProtocol.WATCH_FACE_PACKAGE_PREFIX,
        minSizeBytes = minBytes,
        maxSizeBytes = maxBytes,
    )

    private fun fakeApkBytes(size: Int = 128, fill: Byte = 0x2A): ByteArray {
        require(size >= 4)
        val bytes = ByteArray(size) { fill }
        // ZIP / APK local file header magic: PK\x03\x04
        bytes[0] = 0x50
        bytes[1] = 0x4B
        bytes[2] = 0x03
        bytes[3] = 0x04
        return bytes
    }

    private fun validMetadata(
        bytes: ByteArray,
        packageName: String = "com.coowatch.watchface.tide_minimal",
        validationToken: String = "tok_valid_123",
        versionCode: Int = 2,
        sha256: String = Sha256.hex(bytes),
    ): PushApkValidator.Metadata = PushApkValidator.Metadata(
        packageName = packageName,
        versionCode = versionCode,
        expectedSha256 = sha256,
        validationToken = validationToken,
        displayName = "Tide Minimal",
        listingId = "listing_01",
    )

    @Test
    fun stageAndValidate_acceptsValidApkAndUppercaseHash() {
        val validator = createValidator()
        val bytes = fakeApkBytes(256)
        val metadata = validMetadata(bytes, sha256 = Sha256.hex(bytes).uppercase())

        val result = validator.stageAndValidate(ByteArrayInputStream(bytes), metadata)

        assertTrue(result is PushApkValidator.ValidationResult.Valid)
        val valid = result as PushApkValidator.ValidationResult.Valid
        assertEquals(256L, valid.sizeBytes)
        assertEquals(Sha256.hex(bytes), valid.computedSha256)
        assertTrue(valid.apkFile.exists())
        assertTrue(
            valid.apkFile.canonicalPath.startsWith(
                File(tempFolder.root, PushApkValidator.TEMP_SUBDIR_NAME).canonicalPath + File.separator,
            ),
        )
        PushApkValidator.deleteQuietly(valid.apkFile)
    }

    @Test
    fun stageAndValidate_rejectsEmptyValidationToken() {
        val validator = createValidator()
        val bytes = fakeApkBytes()
        val result = validator.stageAndValidate(
            ByteArrayInputStream(bytes),
            validMetadata(bytes, validationToken = "   "),
        )
        assertTrue(result is PushApkValidator.ValidationResult.Invalid)
        assertEquals(
            PushApkValidator.ErrorCode.EMPTY_VALIDATION_TOKEN,
            (result as PushApkValidator.ValidationResult.Invalid).code,
        )
    }

    @Test
    fun stageAndValidate_rejectsInvalidPackagePrefix() {
        val validator = createValidator()
        val bytes = fakeApkBytes()
        val invalidPackages = listOf(
            "com.example.watchface.foo",
            "com.coowatch.watchface",
            "com.coowatch.push.face",
            "com.coowatch.watchface.BadCase",
            "com.coowatch.watchface..double",
        )
        for (pkg in invalidPackages) {
            val result = validator.stageAndValidate(
                ByteArrayInputStream(bytes),
                validMetadata(bytes, packageName = pkg),
            )
            assertTrue("Expected failure for $pkg", result is PushApkValidator.ValidationResult.Invalid)
            assertEquals(
                PushApkValidator.ErrorCode.INVALID_PACKAGE_NAME,
                (result as PushApkValidator.ValidationResult.Invalid).code,
            )
        }
    }

    @Test
    fun stageAndValidate_rejectsNonPositiveVersionCode() {
        val validator = createValidator()
        val bytes = fakeApkBytes()
        val result = validator.stageAndValidate(
            ByteArrayInputStream(bytes),
            validMetadata(bytes, versionCode = 0),
        )
        assertEquals(
            PushApkValidator.ErrorCode.INVALID_VERSION_CODE,
            (result as PushApkValidator.ValidationResult.Invalid).code,
        )
    }

    @Test
    fun stageAndValidate_rejectsSha256MismatchAndDeletesTempFile() {
        val validator = createValidator()
        val bytes = fakeApkBytes(128, fill = 0x11)
        val wrongHash = Sha256.hex(fakeApkBytes(128, fill = 0x22))

        val result = validator.stageAndValidate(
            ByteArrayInputStream(bytes),
            validMetadata(bytes, sha256 = wrongHash),
        )

        assertEquals(
            PushApkValidator.ErrorCode.SHA256_MISMATCH,
            (result as PushApkValidator.ValidationResult.Invalid).code,
        )
        assertNoTempFilesRemain()
    }

    @Test
    fun stageAndValidate_rejectsTooSmallAndDeletesTempFile() {
        val validator = createValidator(minBytes = 64L)
        val bytes = fakeApkBytes(size = 16)
        val result = validator.stageAndValidate(
            ByteArrayInputStream(bytes),
            validMetadata(bytes),
        )
        assertEquals(
            PushApkValidator.ErrorCode.FILE_TOO_SMALL,
            (result as PushApkValidator.ValidationResult.Invalid).code,
        )
        assertNoTempFilesRemain()
    }

    @Test
    fun stageAndValidate_rejectsTooLargeAndDeletesTempFile() {
        val validator = createValidator(maxBytes = 100L)
        val bytes = fakeApkBytes(size = 150)
        val result = validator.stageAndValidate(
            ByteArrayInputStream(bytes),
            validMetadata(bytes),
        )
        assertEquals(
            PushApkValidator.ErrorCode.FILE_TOO_LARGE,
            (result as PushApkValidator.ValidationResult.Invalid).code,
        )
        assertNoTempFilesRemain()
    }

    @Test
    fun stageAndValidate_rejectsNonZipHeaderAndDeletesTempFile() {
        val validator = createValidator()
        val junk = ByteArray(128) { 0x41 }
        val result = validator.stageAndValidate(
            ByteArrayInputStream(junk),
            validMetadata(junk),
        )
        assertEquals(
            PushApkValidator.ErrorCode.INVALID_APK_HEADER,
            (result as PushApkValidator.ValidationResult.Invalid).code,
        )
        assertNoTempFilesRemain()
    }

    @Test
    fun validateExistingFile_rejectsPathOutsideTempDirWithoutDeletingIt() {
        val validator = createValidator()
        val outsideFile = tempFolder.newFile("outside.apk")
        val bytes = fakeApkBytes(128)
        outsideFile.writeBytes(bytes)

        val result = validator.validateExistingFile(outsideFile, validMetadata(bytes))

        assertEquals(
            PushApkValidator.ErrorCode.UNSAFE_TEMP_PATH,
            (result as PushApkValidator.ValidationResult.Invalid).code,
        )
        assertTrue("External file must never be deleted", outsideFile.exists())
    }

    @Test
    fun withValidatedTempApk_deletesFileOnSuccessAndException() = runTest {
        val validator = createValidator()
        val file1 = validator.createTempApkFile("ok")
        file1.writeBytes(fakeApkBytes())
        validator.withValidatedTempApk(file1) { "done" }
        assertFalse(file1.exists())

        val file2 = validator.createTempApkFile("err")
        file2.writeBytes(fakeApkBytes())
        val thrown = runCatching {
            validator.withValidatedTempApk(file2) { throw IllegalStateException("boom") }
        }.exceptionOrNull()
        assertTrue(thrown is IllegalStateException)
        assertFalse(file2.exists())
    }

    @Test
    fun cleanupStaleTempFiles_removesOnlyExpiredFiles() {
        val validator = createValidator()
        val oldFile = validator.createTempApkFile("old").apply {
            writeBytes(fakeApkBytes())
            setLastModified(1_000L)
        }
        val freshFile = validator.createTempApkFile("fresh").apply {
            writeBytes(fakeApkBytes())
            setLastModified(100_000L)
        }

        val removed = validator.cleanupStaleTempFiles(maxAgeMs = 10_000L, nowMs = 105_000L)

        assertEquals(1, removed)
        assertFalse(oldFile.exists())
        assertTrue(freshFile.exists())
        PushApkValidator.deleteQuietly(freshFile)
    }

    private fun assertNoTempFilesRemain() {
        val dir = File(tempFolder.root, PushApkValidator.TEMP_SUBDIR_NAME)
        val remaining = dir.listFiles().orEmpty()
        assertTrue("Expected no temp APKs, found ${remaining.map { it.name }}", remaining.isEmpty())
    }
}
