package com.reel_library.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.reel_library.app.data.model.DailyGroqUsage
import com.reel_library.app.data.model.TokenPeriodAggregate
import com.reel_library.app.data.model.TokenUsageEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TokenUsageDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(log: TokenUsageEntity): Long

    @Query(
        """
        SELECT 
            dateString AS period,
            SUM(totalTokens) AS totalTokens,
            SUM(promptTokens) AS promptTokens,
            SUM(completionTokens) AS completionTokens,
            COUNT(*) AS requestCount,
            CAST(AVG(latencyMs) AS INTEGER) AS avgLatencyMs
        FROM token_usage_logs
        WHERE engineType = :engineType
        GROUP BY dateString
        ORDER BY dateString DESC
        """
    )
    fun getDayWiseConsumption(engineType: String): Flow<List<TokenPeriodAggregate>>

    @Query(
        """
        SELECT 
            monthString AS period,
            SUM(totalTokens) AS totalTokens,
            SUM(promptTokens) AS promptTokens,
            SUM(completionTokens) AS completionTokens,
            COUNT(*) AS requestCount,
            CAST(AVG(latencyMs) AS INTEGER) AS avgLatencyMs
        FROM token_usage_logs
        WHERE engineType = :engineType
        GROUP BY monthString
        ORDER BY monthString DESC
        """
    )
    fun getMonthWiseConsumption(engineType: String): Flow<List<TokenPeriodAggregate>>

    @Query(
        """
        SELECT * FROM token_usage_logs
        WHERE engineType = :engineType
        ORDER BY timestamp DESC
        LIMIT :limit
        """
    )
    fun getRecentLogs(engineType: String, limit: Int = 50): Flow<List<TokenUsageEntity>>

    @Query("DELETE FROM token_usage_logs")
    suspend fun clearAll()

    @Query(
        """
        SELECT 
            COUNT(*) AS totalCalls,
            COALESCE(SUM(CASE WHEN provider LIKE '%Whisper%' THEN 1 ELSE 0 END), 0) AS whisperCalls,
            COALESCE(SUM(CASE WHEN provider LIKE '%Whisper%' THEN 0 ELSE 1 END), 0) AS qwenCalls,
            COALESCE(SUM(totalTokens), 0) AS totalTokens,
            COALESCE(SUM(promptTokens), 0) AS promptTokens,
            COALESCE(SUM(completionTokens), 0) AS completionTokens
        FROM token_usage_logs
        WHERE engineType = 'CLOUD'
          AND provider LIKE '%Groq%'
          AND dateString = :dateString
        """
    )
    fun getGroqUsageForDate(dateString: String): Flow<DailyGroqUsage>

    @Query(
        """
        UPDATE token_usage_logs
        SET promptTokens = CASE WHEN latencyMs > 0 THEN CAST((latencyMs / 40) AS INTEGER) ELSE 24 END,
            completionTokens = CASE WHEN latencyMs > 0 THEN CAST((latencyMs / 4) AS INTEGER) ELSE 72 END,
            totalTokens = CASE WHEN latencyMs > 0 THEN CAST((latencyMs / 40) AS INTEGER) ELSE 24 END
        WHERE (provider LIKE '%Whisper%' OR payloadSnippet LIKE '%whisper%') AND promptTokens = 0
        """
    )
    suspend fun backfillWhisperLogsInputOutput()
}
