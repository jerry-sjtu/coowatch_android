package com.coowatch.push.mobile.data

import com.coowatch.push.core.api.CoowatchApiClient
import com.coowatch.push.core.crypto.Sha256
import com.coowatch.push.core.model.CatalogDetailResponse
import com.coowatch.push.core.model.CatalogPageResponse
import com.coowatch.push.core.model.CatalogPreviewResponse
import com.coowatch.push.core.model.PushArtifactDescriptor
import com.coowatch.push.core.protocol.WatchFaceSyncProtocol
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Verified watch face APK bytes paired with the backend's push artifact descriptor.
 * Guarantee: [apkBytes] has already passed SHA-256 verification and package-namespace checks.
 */
data class VerifiedWatchFaceArtifact(
    val descriptor: PushArtifactDescriptor,
    val apkBytes: ByteArray,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is VerifiedWatchFaceArtifact) return false
        return descriptor == other.descriptor && apkBytes.contentEquals(other.apkBytes)
    }

    override fun hashCode(): Int {
        var result = descriptor.hashCode()
        result = 31 * result + apkBytes.contentHashCode()
        return result
    }
}

/**
 * Exception raised when a downloaded watch face APK fails client-side integrity or policy checks
 * prior to being sent over the Wearable Data Layer.
 */
class ArtifactVerificationException(message: String) : SecurityException(message)

/**
 * Repository for browsing the watch face catalog, loading listing details, requesting signed
 * push download descriptors, downloading APK bytes, and enforcing SHA-256 verification.
 */
class CatalogRepository(
    private val apiClient: CoowatchApiClient,
) {
    suspend fun browse(
        query: String? = null,
        category: String? = null,
        cursor: String? = null,
        limit: Int = 20,
    ): Result<CatalogPageResponse> = runCatching {
        apiClient.getCatalog(
            query = query,
            category = category,
            cursor = cursor,
            limit = limit,
        )
    }

    suspend fun getDetail(listingId: String): Result<CatalogDetailResponse> = runCatching {
        apiClient.getCatalogDetail(listingId)
    }

    suspend fun getPreview(listingId: String): Result<CatalogPreviewResponse> = runCatching {
        apiClient.getCatalogPreview(listingId)
    }

    /**
     * Requests a signed download descriptor from the backend (which enforces entitlement),
     * downloads the APK bytes, and verifies:
     * 1. `packageName` belongs to `com.coowatch.watchface.*`
     * 2. `validationToken` is non-blank
     * 3. SHA-256 digest matches `descriptor.sha256` (constant-time compare)
     * 4. APK size is non-empty and within safety bounds
     */
    suspend fun downloadAndVerifyCatalogArtifact(
        listingId: String,
    ): Result<VerifiedWatchFaceArtifact> = runCatching {
        val descriptor = apiClient.requestCatalogDownload(listingId)
        downloadAndVerifyArtifact(descriptor)
    }

    /**
     * Downloads and verifies an artifact described by any [PushArtifactDescriptor]
     * (used for both catalog downloads and AI-generated custom watch faces).
     */
    suspend fun downloadAndVerifyArtifact(
        descriptor: PushArtifactDescriptor,
    ): VerifiedWatchFaceArtifact = withContext(Dispatchers.IO) {
        if (!WatchFaceSyncProtocol.isValidWatchFacePackageName(descriptor.packageName)) {
            throw ArtifactVerificationException(
                "Invalid watch face package name: ${descriptor.packageName}",
            )
        }
        if (descriptor.validationToken.isBlank()) {
            throw ArtifactVerificationException("Missing Watch Face Push validation token.")
        }
        if (!Sha256.isValidHex(descriptor.sha256)) {
            throw ArtifactVerificationException("Invalid SHA-256 checksum format from server.")
        }

        val bytes = apiClient.downloadArtifactBytes(descriptor.downloadUrl)
        verifyApkBytes(descriptor, bytes)
        VerifiedWatchFaceArtifact(descriptor = descriptor, apkBytes = bytes)
    }

    companion object {
        // Wear OS watch face APKs are compact WFF bundles; cap at 20 MiB to guard memory.
        const val MAX_APK_BYTES: Int = 20 * 1024 * 1024

        fun verifyApkBytes(descriptor: PushArtifactDescriptor, bytes: ByteArray) {
            if (bytes.isEmpty()) {
                throw ArtifactVerificationException("Downloaded APK is empty.")
            }
            if (bytes.size > MAX_APK_BYTES) {
                throw ArtifactVerificationException(
                    "Downloaded APK exceeds maximum size (${bytes.size} bytes).",
                )
            }
            if (!Sha256.matches(bytes, descriptor.sha256)) {
                throw ArtifactVerificationException(
                    "APK SHA-256 checksum verification failed. Push aborted.",
                )
            }
        }
    }
}
