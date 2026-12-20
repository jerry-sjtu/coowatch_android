package com.coowatch.push.mobile

import com.coowatch.push.core.model.AiPushQuota
import com.coowatch.push.core.model.Entitlements
import com.coowatch.push.core.model.SubscriptionInfo
import com.coowatch.push.mobile.data.BillingRepository
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EntitlementGatingTest {

    @Test
    fun `free watch faces are accessible without subscription or purchase`() {
        val empty = Entitlements()
        assertTrue(
            BillingRepository.canAccessCatalogItem(
                entitlements = empty,
                listingId = "listing-free",
                isFree = true,
                productId = null,
            ),
        )
        assertFalse(
            BillingRepository.canAccessCatalogItem(
                entitlements = empty,
                listingId = "listing-paid",
                isFree = false,
                productId = "wf_ocean_single",
            ),
        )
    }

    @Test
    fun `active subscription unlocks all catalog watch faces`() {
        val subscribed = Entitlements(
            subscription = SubscriptionInfo(
                productId = "coowatch_monthly",
                status = "active",
                autoRenewing = true,
            ),
        )
        assertTrue(
            BillingRepository.canAccessCatalogItem(
                entitlements = subscribed,
                listingId = "listing-any-pro",
                isFree = false,
                productId = "wf_ember_single",
            ),
        )
    }

    @Test
    fun `expired subscription does not unlock paid watch faces unless owned`() {
        val expired = Entitlements(
            subscription = SubscriptionInfo(
                productId = "coowatch_monthly",
                status = "expired",
                autoRenewing = false,
            ),
            purchasedListings = listOf("listing-owned"),
            purchasedProducts = listOf("wf_jade_single"),
        )
        assertFalse(
            BillingRepository.canAccessCatalogItem(
                entitlements = expired,
                listingId = "listing-locked",
                isFree = false,
                productId = "wf_dusk_single",
            ),
        )
        assertTrue(
            BillingRepository.canAccessCatalogItem(
                entitlements = expired,
                listingId = "listing-owned",
                isFree = false,
                productId = null,
            ),
        )
        assertTrue(
            BillingRepository.canAccessCatalogItem(
                entitlements = expired,
                listingId = "listing-other-id",
                isFree = false,
                productId = "wf_jade_single",
            ),
        )
    }

    @Test
    fun `server entitled flag grants access even if local entitlements are stale`() {
        val empty = Entitlements()
        assertTrue(
            BillingRepository.canAccessCatalogItem(
                entitlements = empty,
                listingId = "listing-server-ok",
                isFree = false,
                productId = "wf_pro",
                serverEntitledFlag = true,
            ),
        )
    }

    @Test
    fun `ai quota helper matches remaining count`() {
        assertFalse(Entitlements(aiPushQuota = AiPushQuota(limit = 5, used = 5, remaining = 0)).canGenerateAiPush())
        assertTrue(Entitlements(aiPushQuota = AiPushQuota(limit = 5, used = 2, remaining = 3)).canGenerateAiPush())
    }
}
