package com.coowatch.push.mobile

import com.coowatch.push.core.api.CoowatchApiClient
import com.coowatch.push.core.api.InMemoryTokenStore
import com.coowatch.push.core.model.AiPushJobStatus
import com.coowatch.push.mobile.data.AiCustomRepository
import com.coowatch.push.mobile.data.AiPollingConfig
import com.coowatch.push.mobile.data.AiPollingTimeoutException
import com.coowatch.push.mobile.data.CatalogRepository
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AiPollingBackoffTest {

    private lateinit var server: MockWebServer
    private lateinit var apiClient: CoowatchApiClient

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        val tokenStore = InMemoryTokenStore(token = "test-member-token")
        apiClient = CoowatchApiClient(
            baseUrl = server.url("/").toString(),
            tokenStore = tokenStore,
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `exponential backoff grows monotonically and caps at maxIntervalMs`() {
        val config = AiPollingConfig(
            initialDelayMs = 500L,
            backoffMultiplier = 1.4,
            maxIntervalMs = 1_500L,
            maxTotalDurationMs = 10_000L,
            maxAttempts = 12,
        )

        val delays = (0..6).map { config.delayForAttemptMs(it) }
        assertEquals(500L, delays[0])
        assertTrue(delays[1] > delays[0])
        assertTrue(delays[2] > delays[1])
        assertEquals(1_500L, delays.last())
        assertTrue(delays.all { it in 500L..1_500L })

        assertTrue(config.shouldContinue(elapsedMs = 9_999L, attemptsCompleted = 11))
        assertFalse(config.shouldContinue(elapsedMs = 10_000L, attemptsCompleted = 2))
        assertFalse(config.shouldContinue(elapsedMs = 1_000L, attemptsCompleted = 12))
    }

    @Test
    fun `pollUntilTerminal progresses through states and completes inside 10s budget`() = runTest {
        server.enqueue(jsonResponse("""{"id":"job-1","status":"generating","progress":35,"theme":"tide"}"""))
        server.enqueue(jsonResponse("""{"id":"job-1","status":"compiling","progress":65,"theme":"tide"}"""))
        server.enqueue(
            jsonResponse(
                """{"id":"job-1","status":"ready","progress":100,"theme":"tide",""" +
                    """"download_url":"/artifacts/job-1.apk","validation_token":"tok-1",""" +
                    """"package_name":"com.coowatch.watchface.ai1","version_code":1,""" +
                    """"sha256":"0000000000000000000000000000000000000000000000000000000000000000"}""",
            ),
        )

        var fakeClockMs = 0L
        val recordedDelays = mutableListOf<Long>()
        val repo = AiCustomRepository(
            apiClient = apiClient,
            catalogRepository = CatalogRepository(apiClient),
            pollingConfig = AiPollingConfig(),
            delayFn = { ms ->
                recordedDelays.add(ms)
                fakeClockMs += ms
            },
            clockMs = { fakeClockMs },
        )

        val seenStatuses = mutableListOf<String>()
        val result = repo.pollUntilTerminal("job-1") { job ->
            seenStatuses.add(job.status)
        }

        assertTrue(result.isSuccess)
        assertEquals(listOf("generating", "compiling", "ready"), seenStatuses)
        assertEquals(3, recordedDelays.size)
        assertTrue(fakeClockMs <= 10_000L)
        assertTrue(result.getOrThrow().isReady())
    }

    @Test
    fun `pollUntilTerminal times out cleanly when deadline is reached`() = runTest {
        repeat(15) {
            server.enqueue(jsonResponse("""{"id":"job-slow","status":"compiling","progress":60,"theme":"dusk"}"""))
        }

        var fakeClockMs = 0L
        val repo = AiCustomRepository(
            apiClient = apiClient,
            catalogRepository = CatalogRepository(apiClient),
            pollingConfig = AiPollingConfig(
                initialDelayMs = 2_000L,
                backoffMultiplier = 1.5,
                maxIntervalMs = 3_000L,
                maxTotalDurationMs = 7_500L,
                maxAttempts = 10,
            ),
            delayFn = { ms -> fakeClockMs += ms },
            clockMs = { fakeClockMs },
        )

        val result = repo.pollUntilTerminal("job-slow")
        assertTrue(result.isFailure)
        val err = result.exceptionOrNull()
        assertTrue(err is AiPollingTimeoutException)
        assertEquals(AiPushJobStatus.COMPILING, (err as AiPollingTimeoutException).lastStatus)
        assertTrue(fakeClockMs <= 7_500L)
    }

    @Test
    fun `pollUntilTerminal returns failure immediately when backend reports failed status`() = runTest {
        server.enqueue(
            jsonResponse("""{"id":"job-bad","status":"failed","progress":0,"error":"WFF validation failed"}"""),
        )

        var fakeClockMs = 0L
        val repo = AiCustomRepository(
            apiClient = apiClient,
            catalogRepository = CatalogRepository(apiClient),
            delayFn = { ms -> fakeClockMs += ms },
            clockMs = { fakeClockMs },
        )

        val result = repo.pollUntilTerminal("job-bad")
        assertTrue(result.isFailure)
        assertEquals("WFF validation failed", result.exceptionOrNull()?.message)
    }

    private fun jsonResponse(body: String): MockResponse = MockResponse()
        .setResponseCode(200)
        .addHeader("Content-Type", "application/json")
        .setBody(body)
}
