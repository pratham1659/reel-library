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
        val delayMs = ApiRateLimiter.parseRetryDelayMs("12", "try again in 3s", attempt = 1)
        assertEquals(12_000L, delayMs)
    }

    @Test
    fun parseRetryDelay_parsesGroqSecondsAndMinutesMessage() {
        val secDelay = ApiRateLimiter.parseRetryDelayMs(null, "Rate limit reached. Please try again in 8.5s.", attempt = 1)
        assertEquals(9_000L, secDelay)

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
}
