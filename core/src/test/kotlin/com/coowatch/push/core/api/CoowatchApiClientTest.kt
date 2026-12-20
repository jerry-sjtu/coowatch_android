package com.coowatch.push.core.api

import com.coowatch.push.core.model.BillingVerifyRequest
import com.coowatch.push.core.model.CoowatchApiException
import com.coowatch.push.core.model.CreateAiPushJobRequest
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class CoowatchApiClientTest {

    private lateinit var server: MockWebServer
    private lateinit var externalCdn: MockWebServer
    private lateinit var tokenStore: InMemoryTokenStore
    private lateinit var client: CoowatchApiClient

    @Before
    fun setUp() {
        server = MockWebServer()
        externalCdn = MockWebServer()
        server.start()
        externalCdn.start()
        tokenStore = InMemoryTokenStore()
        client = CoowatchApiClient(
            baseUrl = server.url("/").toString(),
            tokenStore = tokenStore,
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
        externalCdn.shutdown()
    }

    @Test
    fun `authWithGoogle sends expected JSON and persists bearer token`() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "token": "member-token-abc",
                      "expires_at": "2027-01-19T00:00:00+00:00",
                      "user": { "id": "11111111-1111-1111-1111-111111111111", "name": "Alice" }
                    }
                    """.trimIndent(),
                ),
        )

        val session = client.authWithGoogle(idToken = "google-jwt", deviceId = "pixel-9")

        assertEquals("member-token-abc", session.token)
        assertEquals("Alice", session.user.name)
        assertEquals("member-token-abc", tokenStore.getToken())

        val recorded = server.takeRequest()
        assertEquals("POST", recorded.method)
        assertEquals("/api/v1/mobile/auth/google", recorded.path)
        assertNull(recorded.getHeader("Authorization"))
        val body = recorded.body.readUtf8()
        assertTrue(body.contains("\"id_token\":\"google-jwt\""))
        assertTrue(body.contains("\"device_id\":\"pixel-9\""))
    }

    @Test
    fun `getMe attaches bearer token and parses live entitlements shape`() = runTest {
        tokenStore.saveToken("live-token")
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "id": "22222222-2222-2222-2222-222222222222",
                      "name": "Demo Member",
                      "entitlements": {
                        "subscription": null,
                        "purchased_listings": ["l-1"],
                        "purchased_products": ["wf_one"],
                        "ai_push_quota": { "limit": 20, "used": 2, "remaining": 18 }
                      }
                    }
                    """.trimIndent(),
                ),
        )

        val me = client.getMe()

        assertEquals("Demo Member", me.name)
        assertNull(me.entitlements.subscription)
        assertEquals(listOf("l-1"), me.entitlements.purchasedListings)
        assertEquals(18, me.entitlements.aiPushQuota.remaining)

        val recorded = server.takeRequest()
        assertEquals("GET", recorded.method)
        assertEquals("/api/v1/mobile/me", recorded.path)
        assertEquals("Bearer live-token", recorded.getHeader("Authorization"))
    }

    @Test
    fun `non-2xx response parses backend error envelope and request id`() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(401)
                .addHeader("X-Request-ID", "req-header-123")
                .setBody(
                    """
                    {
                      "code": "AUTHENTICATION_FAILED",
                      "message": "Invalid Google ID token",
                      "details": {},
                      "request_id": "req-body-456"
                    }
                    """.trimIndent(),
                ),
        )

        try {
            client.authWithGoogle("bad-token")
            fail("Expected CoowatchApiException")
        } catch (e: CoowatchApiException) {
            assertEquals(401, e.statusCode)
            assertEquals("AUTHENTICATION_FAILED", e.errorCode)
            assertEquals("Invalid Google ID token", e.message)
            assertEquals("req-body-456", e.requestId)
            assertTrue(e.isUnauthorized)
        }
    }

    @Test
    fun `getCatalog encodes query parameters and requestCatalogDownload parses descriptor`() = runTest {
        tokenStore.saveToken("tok")
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "items": [
                    {
                      "id": "listing-1",
                      "slug": "tide-minimal",
                      "title": "Tide Minimal",
                      "designer_name": "Studio A",
                      "category": "minimal",
                      "preview_url": "https://cdn.example.com/tide.png",
                      "wff_version": 2,
                      "is_free": true
                    }
                  ],
                  "next_cursor": "cursor-2"
                }
                """.trimIndent(),
            ),
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "download_url": "/media/face.apk",
                  "validation_token": "vt-xyz",
                  "sha256": "${"a".repeat(64)}",
                  "package_name": "com.coowatch.watchface.tide_minimal",
                  "version_code": 7
                }
                """.trimIndent(),
            ),
        )

        val page = client.getCatalog(query = "tide", category = "minimal", cursor = "c1", limit = 15)
        assertEquals(1, page.items.size)
        assertEquals("cursor-2", page.nextCursor)
        val listReq = server.takeRequest()
        assertEquals("/api/v1/mobile/catalog?q=tide&category=minimal&cursor=c1&limit=15", listReq.path)

        val descriptor = client.requestCatalogDownload("listing-1")
        assertEquals("vt-xyz", descriptor.validationToken)
        assertEquals(7, descriptor.versionCode)
        val dlReq = server.takeRequest()
        assertEquals("POST", dlReq.method)
        assertEquals("/api/v1/mobile/catalog/listing-1/download", dlReq.path)
    }

    @Test
    fun `verifyPurchase and aiPush endpoints serialize payloads`() = runTest {
        tokenStore.saveToken("tok")
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "verified": true,
                  "entitlements": {
                    "subscription": { "product_id": "pass_monthly", "status": "active", "auto_renewing": true },
                    "purchased_listings": [],
                    "purchased_products": [],
                    "ai_push_quota": { "limit": 20, "used": 0, "remaining": 20 }
                  }
                }
                """.trimIndent(),
            ),
        )
        server.enqueue(
            MockResponse().setResponseCode(201).setBody(
                """
                {
                  "id": "job-99",
                  "status": "queued",
                  "progress": 5,
                  "prompt": "minimal ocean dial",
                  "theme": "tide"
                }
                """.trimIndent(),
            ),
        )

        val verify = client.verifyPurchase(
            BillingVerifyRequest(
                purchaseToken = "play-token",
                productId = "pass_monthly",
                type = "subs",
            ),
        )
        assertTrue(verify.verified)
        assertTrue(verify.entitlements.hasActiveSubscription())
        val verifyReq = server.takeRequest()
        assertEquals("/api/v1/mobile/billing/verify", verifyReq.path)
        assertTrue(verifyReq.body.readUtf8().contains("\"purchase_token\":\"play-token\""))

        val job = client.createAiPushJob(
            CreateAiPushJobRequest(prompt = "minimal ocean dial", theme = "tide"),
        )
        assertEquals("job-99", job.id)
        val jobReq = server.takeRequest()
        assertEquals("/api/v1/mobile/ai-push/jobs", jobReq.path)
    }

    @Test
    fun `downloadArtifactBytes does not leak bearer token to external CDN origin`() = runTest {
        tokenStore.saveToken("secret-member-token")
        val apkBytes = byteArrayOf(0x50, 0x4B, 0x03, 0x04)

        externalCdn.enqueue(MockResponse().setResponseCode(200).setBody(okio.Buffer().write(apkBytes)))
        val externalBytes = client.downloadArtifactBytes(externalCdn.url("/signed/face.apk").toString())
        assertArrayEquals(apkBytes, externalBytes)
        val cdnReq = externalCdn.takeRequest()
        assertNull(cdnReq.getHeader("Authorization"))

        server.enqueue(MockResponse().setResponseCode(200).setBody(okio.Buffer().write(apkBytes)))
        val localBytes = client.downloadArtifactBytes("/api/v1/mobile/artifacts/face.apk")
        assertArrayEquals(apkBytes, localBytes)
        val apiReq = server.takeRequest()
        assertEquals("Bearer secret-member-token", apiReq.getHeader("Authorization"))
    }
}
