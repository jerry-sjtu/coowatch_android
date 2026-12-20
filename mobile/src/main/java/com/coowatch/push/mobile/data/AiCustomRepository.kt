package com.coowatch.push.mobile.data

import com.coowatch.push.core.api.CoowatchApiClient
import com.coowatch.push.core.model.AiPushJob
import com.coowatch.push.core.model.AiPushJobStatus
import com.coowatch.push.core.model.AiThemePreset
import com.coowatch.push.core.model.CreateAiPushJobRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/**
 * Configuration for bounded exponential backoff polling targeting <= 10 seconds end-to-end
 * AI watch face generation latency (fast initial checks, capped backoff, strict deadline).
 */
data class AiPollingConfig(
    val initialDelayMs: Long = 500L,
    val backoffMultiplier: Double = 1.4,
    val maxIntervalMs: Long = 1_500L,
    val maxTotalDurationMs: Long = 10_000L,
    val maxAttempts: Int = 12,
) {
    /**
     * Computes the delay before poll attempt [attemptIndex] (0-based).
     */
    fun delayForAttemptMs(attemptIndex: Int): Long {
        if (attemptIndex <= 0) return initialDelayMs.coerceAtMost(maxIntervalMs)
        var current = initialDelayMs.toDouble()
        repeat(attemptIndex) {
            current = (current * backoffMultiplier).coerceAtMost(maxIntervalMs.toDouble())
        }
        return current.toLong().coerceIn(0L, maxIntervalMs)
    }

    /**
     * Returns true if another poll attempt should be executed given elapsed time and attempts.
     */
    fun shouldContinue(elapsedMs: Long, attemptsCompleted: Int): Boolean {
        return attemptsCompleted < maxAttempts && elapsedMs < maxTotalDurationMs
    }
}

/**
 * Repository for AI custom watch face generation jobs, bounded polling with exponential
 * backoff (targeting <= 10s), job history, and artifact retrieval.
 */
class AiCustomRepository(
    private val apiClient: CoowatchApiClient,
    private val catalogRepository: CatalogRepository,
    private val pollingConfig: AiPollingConfig = AiPollingConfig(),
    private val delayFn: suspend (Long) -> Unit = { ms -> delay(ms) },
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    /**
     * Submits a new AI custom watch face job to `POST /api/v1/mobile/ai-push/jobs`.
     */
    suspend fun submitJob(
        prompt: String,
        theme: AiThemePreset = AiThemePreset.TIDE,
        style: String? = null,
        layout: String? = null,
        includeComplications: Boolean = false,
    ): Result<AiPushJob> {
        val cleaned = prompt.trim()
        if (cleaned.isEmpty()) {
            return Result.failure(IllegalArgumentException("Please enter a watch face prompt."))
        }
        return runCatching {
            apiClient.createAiPushJob(
                CreateAiPushJobRequest(
                    prompt = cleaned,
                    theme = theme.apiValue,
                    style = style?.takeIf { it.isNotBlank() },
                    layout = layout?.takeIf { it.isNotBlank() },
                    includeComplications = includeComplications,
                ),
            )
        }
    }

    /**
     * Fetches a single job snapshot.
     */
    suspend fun getJob(jobId: String): Result<AiPushJob> = runCatching {
        apiClient.getAiPushJob(jobId)
    }

    /**
     * Lists recent AI watch face generation jobs for the signed-in member.
     */
    suspend fun listJobs(limit: Int = 20): Result<List<AiPushJob>> = runCatching {
        apiClient.listAiPushJobs(limit = limit).jobs
    }

    /**
     * Polls an AI push job with bounded exponential backoff until it reaches a terminal state
     * (`ready` or `failed`), the caller cancels, or the polling deadline is reached.
     *
     * Calls [onUpdate] with each received job snapshot so the UI can show live stepped progress
     * (`Generating -> Compiling WFF -> Validating -> Ready`).
     */
    suspend fun pollUntilTerminal(
        jobId: String,
        initialJob: AiPushJob? = null,
        onUpdate: (AiPushJob) -> Unit = {},
    ): Result<AiPushJob> {
        val startedAtMs = clockMs()
        var latestJob = initialJob
        if (latestJob != null) {
            onUpdate(latestJob)
            if (latestJob.isTerminal()) {
                return finishResult(latestJob)
            }
        }

        var attempt = 0
        while (pollingConfig.shouldContinue(elapsedMs = clockMs() - startedAtMs, attemptsCompleted = attempt)) {
            val remainingBudgetMs = (pollingConfig.maxTotalDurationMs - (clockMs() - startedAtMs))
                .coerceAtLeast(0L)
            if (remainingBudgetMs <= 0L) break

            val plannedDelayMs = pollingConfig.delayForAttemptMs(attempt)
            val actualDelayMs = plannedDelayMs.coerceAtMost(remainingBudgetMs)
            if (actualDelayMs > 0L) {
                delayFn(actualDelayMs)
            }

            try {
                val polled = apiClient.getAiPushJob(jobId)
                latestJob = polled
                attempt += 1
                onUpdate(polled)
                if (polled.isTerminal()) {
                    return finishResult(polled)
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (t: Throwable) {
                return Result.failure(t)
            }
        }

        val timedOutStatus = latestJob?.parsedStatus() ?: AiPushJobStatus.QUEUED
        return Result.failure(
            AiPollingTimeoutException(
                jobId = jobId,
                lastStatus = timedOutStatus,
                message = "AI watch face build timed out while ${timedOutStatus.apiValue}. You can retry checking status.",
            ),
        )
    }

    /**
     * Downloads and SHA-256-verifies the APK for a ready AI job.
     */
    suspend fun downloadAndVerifyJobArtifact(job: AiPushJob): Result<VerifiedWatchFaceArtifact> = runCatching {
        val descriptor = job.toArtifactDescriptor()
            ?: throw IllegalStateException("AI watch face job is not ready to push yet.")
        catalogRepository.downloadAndVerifyArtifact(descriptor)
    }

    private fun finishResult(job: AiPushJob): Result<AiPushJob> {
        return if (job.isFailed()) {
            Result.failure(
                IllegalStateException(job.error?.ifBlank { null } ?: "AI watch face generation failed."),
            )
        } else {
            Result.success(job)
        }
    }
}

class AiPollingTimeoutException(
    val jobId: String,
    val lastStatus: AiPushJobStatus,
    override val message: String,
) : RuntimeException(message)
