package com.coowatch.push.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EntitlementsTest {

    @Test
    fun `active subscription unlocks paid listings`() {
        val entitlements = Entitlements(
            subscription = SubscriptionInfo(
                productId = "coowatch_pass_monthly",
                status = "active",
                autoRenewing = true,
            ),
            aiPushQuota = AiPushQuota(limit = 20, used = 5, remaining = 15),
        )

        assertTrue(entitlements.hasActiveSubscription())
        assertTrue(entitlements.canAccessListing(listingId = "any-paid-id", isFree = false))
        assertTrue(entitlements.canGenerateAiPush())
    }

    @Test
    fun `single purchase unlocks matching listing or product only`() {
        val entitlements = Entitlements(
            subscription = SubscriptionInfo(
                productId = "coowatch_pass_monthly",
                status = "expired",
            ),
            purchasedListings = listOf("listing-owned"),
            purchasedProducts = listOf("wf_chrono_one"),
            aiPushQuota = AiPushQuota(limit = 20, used = 20, remaining = 0),
        )

        assertFalse(entitlements.hasActiveSubscription())
        assertTrue(entitlements.canAccessListing(listingId = "listing-free", isFree = true))
        assertTrue(entitlements.canAccessListing(listingId = "listing-owned"))
        assertTrue(entitlements.canAccessListing(listingId = "other-id", productId = "wf_chrono_one"))
        assertFalse(entitlements.canAccessListing(listingId = "locked-id", productId = "wf_locked"))
        assertFalse(entitlements.canGenerateAiPush())
    }

    @Test
    fun `ai push job converts to artifact descriptor only when ready and complete`() {
        val pendingJob = AiPushJob(
            id = "job-1",
            status = "compiling",
            progress = 65,
            downloadUrl = "https://cdn.example.com/face.apk",
            validationToken = "token-123",
            packageName = "com.coowatch.watchface.ai_job1",
            sha256 = "a".repeat(64),
        )
        assertFalse(pendingJob.isTerminal())
        assertNull(pendingJob.toArtifactDescriptor())

        val incompleteReadyJob = pendingJob.copy(status = "ready", validationToken = null)
        assertTrue(incompleteReadyJob.isTerminal())
        assertNull(incompleteReadyJob.toArtifactDescriptor())

        val readyJob = pendingJob.copy(status = "ready", versionCode = 3)
        val descriptor = readyJob.toArtifactDescriptor()
        assertNotNull(descriptor)
        assertEquals("https://cdn.example.com/face.apk", descriptor?.downloadUrl)
        assertEquals("token-123", descriptor?.validationToken)
        assertEquals(3, descriptor?.versionCode)
        assertEquals("ai_custom", descriptor?.entitlementSource)
    }
}
