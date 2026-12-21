package com.reel_library.app.engine

import com.reel_library.app.data.model.FolderEntity
import com.reel_library.app.data.model.ReelSummary
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ApiRateLimiterTest {

    @Test
    fun parseRetryDelay_prefersRetryAfterHeader() {
        val delayMs = ApiRateLimiter.parseRetryDelayMs("5", "try again in 3s", attempt = 1)
        assertEquals(5_000L, delayMs)
    }

    @Test
    fun parseRetryDelay_parsesGroqSecondsAndMinutesMessage() {
        val secDelay = ApiRateLimiter.parseRetryDelayMs(null, "Rate limit reached. Please try again in 4.5s.", attempt = 1)
        assertEquals(5_000L, secDelay)

        val msDelay = ApiRateLimiter.parseRetryDelayMs(null, "Please try again in 400ms.", attempt = 1)
        assertEquals(ApiRateLimiter.MIN_RETRY_DELAY_MS, msDelay)

        val cappedDelay = ApiRateLimiter.parseRetryDelayMs(null, "Please try again in 2m30s.", attempt = 1)
        assertEquals(ApiRateLimiter.MAX_INLINE_RETRY_DELAY_MS, cappedDelay)
    }

    @Test
    fun isRateLimitAndDailyQuotaDetection() {
        assertTrue(ApiRateLimiter.isRateLimit(429, ""))
        assertTrue(ApiRateLimiter.isRateLimit(400, "tokens per minute exceeded"))
        assertFalse(ApiRateLimiter.isRateLimit(500, "internal server error"))

        assertTrue(ApiRateLimiter.isDailyQuotaExhausted("Limit reached: tokens per day (TPD)"))
        assertTrue(ApiRateLimiter.isDailyQuotaExhausted("insufficient_quota"))
        assertFalse(ApiRateLimiter.isDailyQuotaExhausted("Please try again in 5s. Rate limit TPM exceeded."))
    }

    @Test
    fun fallbackSummarizer_switchesOn429AndSkipsBackupOnNonRateLimit() = runBlocking {
        var backupCalls = 0
        val expectedSummary = ReelSummary("Backup Title", "Summary", listOf("Tip"), listOf("AI"))
        val backup = object : SummarizationEngine {
            override val name = "Backup"
            override suspend fun summarize(caption: String?, transcript: String): Result<ReelSummary> {
                backupCalls++
                return Result.success(expectedSummary)
            }
        }

        val rateLimitedPrimary = object : SummarizationEngine {
            override val name = "Primary"
            override suspend fun summarize(caption: String?, transcript: String): Result<ReelSummary> =
                Result.failure(Exception("Groq failed (429): rate_limit_exceeded"))
        }

        val res = FallbackSummarizerEngine(rateLimitedPrimary, listOf(backup)).summarize("cap", "tx", emptyList<FolderEntity>())
        assertTrue(res.isSuccess)
        assertEquals("Backup Title", res.getOrNull()?.title)
        assertEquals(1, backupCalls)

        val authFailPrimary = object : SummarizationEngine {
            override val name = "Primary"
            override suspend fun summarize(caption: String?, transcript: String): Result<ReelSummary> =
                Result.failure(Exception("Invalid API key (401)"))
        }
        val res2 = FallbackSummarizerEngine(authFailPrimary, listOf(backup)).summarize("cap", "tx")
        assertTrue(res2.isFailure)
        assertEquals(1, backupCalls)
    }

    @Test
    fun isTransientNetworkError_detectsDnsTimeoutAndConnectFailures() {
        assertTrue(ApiRateLimiter.isTransientNetworkError(java.net.UnknownHostException("www.instagram.com")))
        assertTrue(ApiRateLimiter.isTransientNetworkError(java.net.SocketTimeoutException("timeout")))
        assertTrue(ApiRateLimiter.isTransientNetworkMessage("""Unable to resolve host "www.instagram.com": No address associated with hostname"""))
        assertTrue(ApiRateLimiter.isTransientNetworkMessage("Failed to connect to api.groq.com"))
        assertFalse(ApiRateLimiter.isTransientNetworkMessage("Invalid API key (401)"))
    }

    @Test
    fun fallbackTranscriber_switchesOn429() = runBlocking {
        val primary = object : TranscriptionEngine {
            override val name = "Groq Whisper"
            override suspend fun transcribe(audioFile: File): Result<String> =
                Result.failure(Exception("Groq Transcription failed (429): rate limit"))
        }
        val backup = object : TranscriptionEngine {
            override val name = "OpenAI Whisper"
            override suspend fun transcribe(audioFile: File): Result<String> =
                Result.success("transcribed text")
        }
        val res = FallbackTranscriptionEngine(primary, listOf(backup)).transcribe(File("dummy.mp4"))
        assertTrue(res.isSuccess)
        assertEquals("transcribed text", res.getOrNull())
    }

    @Test
    fun parseGroqRateLimitHeaders_parsesValidAndRejectsEmpty() {
        val parsed = ApiRateLimiter.parseGroqRateLimitHeaders(
            limitRequests = "1000",
            remainingRequests = "987",
            resetRequests = "12m34s"
        )
        assertEquals(1000, parsed?.limitRequestsPerDay)
        assertEquals(987, parsed?.remainingRequestsPerDay)
        assertEquals("12m34s", parsed?.resetIn)

        val zeroRemaining = ApiRateLimiter.parseGroqRateLimitHeaders(
            limitRequests = "2000",
            remainingRequests = "0",
            resetRequests = "3h"
        )
        assertEquals(0, zeroRemaining?.remainingRequestsPerDay)

        val missing = ApiRateLimiter.parseGroqRateLimitHeaders(null, "", "10s")
        assertEquals(null, missing)

        val invalid = ApiRateLimiter.parseGroqRateLimitHeaders("0", "-1", null)
        assertEquals(null, invalid)
    }

    @Test
    fun evaluateGroqUsageWarning_triggersAt50And90AndRespectsAck() {
        // Below 50% -> no warning
        assertEquals(
            null,
            ApiRateLimiter.evaluateGroqUsageWarning(
                whisperLimit = 1000, whisperRemaining = 501,
                qwenLimit = 1000, qwenRemaining = 800,
                ack50Today = false, ack90Today = false
            )
        )

        // Exactly 50% -> 50% warning
        val warn50 = ApiRateLimiter.evaluateGroqUsageWarning(
            whisperLimit = 1000, whisperRemaining = 500,
            qwenLimit = 1000, qwenRemaining = 900,
            ack50Today = false, ack90Today = false
        )
        assertEquals(50, warn50?.thresholdPercent)
        assertEquals("Whisper (Audio)", warn50?.modelLabel)
        assertEquals(500, warn50?.usedCalls)

        // 50% acknowledged -> no warning until 90%
        assertEquals(
            null,
            ApiRateLimiter.evaluateGroqUsageWarning(
                whisperLimit = 1000, whisperRemaining = 200,
                qwenLimit = 1000, qwenRemaining = 900,
                ack50Today = true, ack90Today = false
            )
        )

        // 90% on Qwen -> 90% warning even if 50% was already acknowledged
        val warn90 = ApiRateLimiter.evaluateGroqUsageWarning(
            whisperLimit = 1000, whisperRemaining = 700,
            qwenLimit = 1000, qwenRemaining = 100,
            ack50Today = true, ack90Today = false
        )
        assertEquals(90, warn90?.thresholdPercent)
        assertEquals("Qwen (Summary)", warn90?.modelLabel)
        assertEquals(900, warn90?.usedCalls)

        // 90% acknowledged -> suppressed
        assertEquals(
            null,
            ApiRateLimiter.evaluateGroqUsageWarning(
                whisperLimit = 1000, whisperRemaining = 0,
                qwenLimit = 1000, qwenRemaining = 50,
                ack50Today = true, ack90Today = true
            )
        )
    }
}
