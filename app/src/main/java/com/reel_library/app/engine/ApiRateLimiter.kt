package com.reel_library.app.engine

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Shared client-side rate limiter and Retry-After parser to prevent 429 bursts
 * and avoid wasting free-tier API quota on duplicate or daily-capped requests.
 */
object ApiRateLimiter {

    const val DEFAULT_MIN_INTERVAL_MS = 1_000L
    const val MIN_RETRY_DELAY_MS = 1_500L
    const val MAX_INLINE_RETRY_DELAY_MS = 8_000L

    private val paceMutex = Mutex()
    @Volatile
    private var lastRequestTimestampMs: Long = 0L

    private val minuteSecondRegex = Regex("""try again in\s+(?:(\d+)m)?\s*([\d.]+)(ms|s)""", RegexOption.IGNORE_CASE)

    /**
     * Serializes cloud API calls and enforces a minimum spacing between requests
     * so rapid multi-share actions don't burst straight into 429 TPM/RPM limits.
     */
    suspend fun <T> withPacing(
        minIntervalMs: Long = DEFAULT_MIN_INTERVAL_MS,
        block: suspend () -> T
    ): T {
        return paceMutex.withLock {
            val now = System.currentTimeMillis()
            val elapsed = now - lastRequestTimestampMs
            if (lastRequestTimestampMs > 0L && elapsed < minIntervalMs) {
                delay(minIntervalMs - elapsed)
            }
            try {
                block()
            } finally {
                lastRequestTimestampMs = System.currentTimeMillis()
            }
        }
    }

    /**
     * Parses Retry-After HTTP header (seconds) or Groq error message ("Please try again in 14.3s")
     * into a safe inline backoff duration in milliseconds.
     */
    fun parseRetryDelayMs(
        retryAfterHeader: String?,
        errorBody: String?,
        attempt: Int = 1
    ): Long {
        val headerSeconds = retryAfterHeader?.trim()?.toDoubleOrNull()
        if (headerSeconds != null && headerSeconds > 0.0) {
            return (headerSeconds * 1000.0).toLong()
                .coerceIn(MIN_RETRY_DELAY_MS, MAX_INLINE_RETRY_DELAY_MS)
        }

        if (!errorBody.isNullOrBlank()) {
            val match = minuteSecondRegex.find(errorBody)
            if (match != null) {
                val minutes = match.groupValues[1].toLongOrNull() ?: 0L
                val amount = match.groupValues[2].toDoubleOrNull() ?: 0.0
                val unit = match.groupValues[3].lowercase()
                val rawMs = (minutes * 60_000L) + if (unit == "ms") amount.toLong() else (amount * 1000.0).toLong()
                if (rawMs > 0L) {
                    return (rawMs + 500L).coerceIn(MIN_RETRY_DELAY_MS, MAX_INLINE_RETRY_DELAY_MS)
                }
            }
        }

        // Exponential fallback: 3s, 6s, 12s...
        val fallback = (3_000L * (1L shl (attempt - 1).coerceIn(0, 3)))
        return fallback.coerceIn(MIN_RETRY_DELAY_MS, MAX_INLINE_RETRY_DELAY_MS)
    }

    fun isRateLimit(statusCode: Int, errorBody: String?): Boolean {
        if (statusCode == 429) return true
        val lower = errorBody?.lowercase().orEmpty()
        return lower.contains("rate_limit") ||
            lower.contains("rate limit") ||
            lower.contains("tokens per minute") ||
            lower.contains("requests per minute")
    }

    fun isRateLimitMessage(message: String?): Boolean {
        if (message.isNullOrBlank()) return false
        val lower = message.lowercase()
        return lower.contains("(429)") ||
            lower.contains("rate_limit") ||
            lower.contains("rate limit") ||
            lower.contains("too many requests") ||
            lower.contains("quota") ||
            lower.contains("limit reached")
    }

    /**
     * Distinguishes hard daily quota limits (TPD / RPD) from short per-minute limits (TPM / RPM)
     * so we don't burn futile inline retries when the daily cap is already exhausted.
     */
    fun isDailyQuotaExhausted(errorBody: String?): Boolean {
        if (errorBody.isNullOrBlank()) return false
        val lower = errorBody.lowercase()
        return lower.contains("per day") ||
            lower.contains("requests per day") ||
            lower.contains("tokens per day") ||
            lower.contains("tpd") ||
            lower.contains("rpd") ||
            lower.contains("daily limit") ||
            lower.contains("daily quota") ||
            lower.contains("insufficient_quota")
    }

    /**
     * Detects transient connectivity/DNS/timeout errors so WorkManager retries
     * automatically once the phone has stable internet instead of failing permanently.
     */
    fun isTransientNetworkError(error: Throwable?): Boolean {
        if (error == null) return false
        if (error is java.net.UnknownHostException ||
            error is java.net.SocketTimeoutException ||
            error is java.net.ConnectException ||
            error is java.net.NoRouteToHostException ||
            error is java.io.InterruptedIOException
        ) {
            return true
        }
        return isTransientNetworkMessage(error.message) || isTransientNetworkError(error.cause)
    }

    fun isTransientNetworkMessage(message: String?): Boolean {
        if (message.isNullOrBlank()) return false
        val lower = message.lowercase()
        return lower.contains("unable to resolve host") ||
            lower.contains("no address associated with hostname") ||
            lower.contains("failed to connect") ||
            lower.contains("network is unreachable") ||
            lower.contains("software caused connection abort") ||
            lower.contains("connection reset") ||
            lower.contains("timed out") ||
            lower.contains("timeout") ||
            lower.contains("unexpected end of stream") ||
            lower.contains("eofexception")
    }

    /**
     * Parses Groq's `x-ratelimit-*-requests` HTTP response headers (Requests Per Day / RPD).
     * Returns null if neither limit nor remaining is present.
     */
    fun parseGroqRateLimitHeaders(
        limitRequests: String?,
        remainingRequests: String?,
        resetRequests: String?
    ): GroqRateLimitInfo? {
        val limit = limitRequests?.trim()?.toIntOrNull()?.takeIf { it > 0 }
        val remaining = remainingRequests?.trim()?.toIntOrNull()?.takeIf { it >= 0 }
        val reset = resetRequests?.trim()?.takeIf { it.isNotBlank() }
        if (limit == null && remaining == null) return null
        return GroqRateLimitInfo(
            limitRequestsPerDay = limit,
            remainingRequestsPerDay = remaining,
            resetIn = reset
        )
    }

    /**
     * Evaluates whether the 50% or 90% daily Groq quota warning dialog should be shown.
     * Uses Groq's live `x-ratelimit-*-requests` headers and picks whichever model has the highest usage.
     */
    fun evaluateGroqUsageWarning(
        whisperLimit: Int?,
        whisperRemaining: Int?,
        qwenLimit: Int?,
        qwenRemaining: Int?,
        ack50Today: Boolean,
        ack90Today: Boolean
    ): GroqUsageWarning? {
        data class ModelStat(val label: String, val limit: Int, val remaining: Int) {
            val used: Int = (limit - remaining).coerceIn(0, limit)
            val usedPercent: Int = ((used.toLong() * 100L) / limit.toLong()).toInt().coerceIn(0, 100)
        }

        val candidates = buildList {
            if (whisperLimit != null && whisperLimit > 0 && whisperRemaining != null) {
                add(ModelStat("Whisper (Audio)", whisperLimit, whisperRemaining.coerceAtLeast(0)))
            }
            if (qwenLimit != null && qwenLimit > 0 && qwenRemaining != null) {
                add(ModelStat("Qwen (Summary)", qwenLimit, qwenRemaining.coerceAtLeast(0)))
            }
        }
        val highest = candidates.maxByOrNull { it.usedPercent } ?: return null

        val threshold = when {
            highest.usedPercent >= 90 && !ack90Today -> 90
            highest.usedPercent >= 50 && highest.usedPercent < 90 && !ack50Today -> 50
            else -> return null
        }

        return GroqUsageWarning(
            thresholdPercent = threshold,
            modelLabel = highest.label,
            usedPercent = highest.usedPercent,
            usedCalls = highest.used,
            limitCalls = highest.limit,
            remainingCalls = highest.remaining
        )
    }
}

data class GroqRateLimitInfo(
    val limitRequestsPerDay: Int? = null,
    val remainingRequestsPerDay: Int? = null,
    val resetIn: String? = null
)

data class GroqUsageWarning(
    val thresholdPercent: Int,
    val modelLabel: String,
    val usedPercent: Int,
    val usedCalls: Int,
    val limitCalls: Int,
    val remainingCalls: Int
)
