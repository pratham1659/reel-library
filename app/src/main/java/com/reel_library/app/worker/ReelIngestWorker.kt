package com.reel_library.app.worker

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.util.concurrent.TimeUnit
import com.reel_library.app.data.local.AppDatabase
import com.reel_library.app.data.model.FolderAutoRouter
import com.reel_library.app.data.model.FolderDefaults
import com.reel_library.app.data.model.IngestionStatus
import com.reel_library.app.data.model.ReelCategory
import com.reel_library.app.data.model.ReelClassifier
import com.reel_library.app.data.repository.PreferencesRepository
import com.reel_library.app.engine.ApiRateLimiter
import com.reel_library.app.engine.DualEngineDispatcher
import com.reel_library.app.engine.GroqWhisperEngine
import com.reel_library.app.engine.MockSummarizationEngine
import com.reel_library.app.engine.OpenAIWhisperEngine
import com.reel_library.app.engine.TranscriptOutcome
import com.reel_library.app.engine.Transcripts
import kotlinx.coroutines.flow.first
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json


class ReelIngestWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    private val db = AppDatabase.getInstance(appContext)
    private val preferencesRepository = PreferencesRepository(appContext)
    private val dispatcher = DualEngineDispatcher(appContext)

    override suspend fun doWork(): Result {
        val reelId = inputData.getLong(KEY_REEL_ID, -1L)
        val canonicalUrl = inputData.getString(KEY_CANONICAL_URL) ?: return Result.failure()

        if (reelId == -1L) return Result.failure()

        val dao = db.reelDao()

        try {
            // Step 1: Update status to EXTRACTING
            dao.updateStatus(reelId, IngestionStatus.EXTRACTING)

            val extractionResult = InstagramExtractor.extract(canonicalUrl, applicationContext.cacheDir)
            val metadata = extractionResult.getOrNull() ?: run {
                val extractErr = extractionResult.exceptionOrNull()
                if (extractErr is kotlinx.coroutines.CancellationException) throw extractErr
                if (ApiRateLimiter.isTransientNetworkError(extractErr) && runAttemptCount < MAX_NETWORK_RETRIES) {
                    dao.updateStatus(reelId, IngestionStatus.QUEUED, "Waiting for internet — retrying automatically.")
                    return Result.retry()
                }
                return handleError(reelId, "Failed to extract Instagram metadata: ${extractErr?.message}")
            }

            // Step 2: Update status to TRANSCRIBING
            dao.updateStatus(reelId, IngestionStatus.TRANSCRIBING)

            val currentPrefs = preferencesRepository.preferencesFlow.first()
            val transcriptionEngine = dispatcher.resolveTranscriptionEngine(currentPrefs)
            val transcriptOutcome = transcribeExtracted(metadata, transcriptionEngine)
            val transcript = transcriptOutcome.summaryInput

            // Check reel duration: if > 1 minute (60,000ms), extract all details & transcript
            // but skip AI token summarization until user explicitly runs it from the Reel Detail page.
            val durationMs = if (metadata.audioFile != null && metadata.audioFile.exists() && metadata.audioFile.length() > 0) {
                try {
                    val retriever = android.media.MediaMetadataRetriever()
                    retriever.setDataSource(metadata.audioFile.absolutePath)
                    val time = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)
                    retriever.release()
                    time?.toLongOrNull() ?: 0L
                } catch (e: Exception) {
                    0L
                }
            } else {
                0L
            }

            val existing = dao.findByCanonicalUrl(canonicalUrl)
            val cleanHandle = metadata.creatorHandle?.let {
                android.text.Html.fromHtml(it, android.text.Html.FROM_HTML_MODE_LEGACY).toString().trim()
            }
            val cleanCaption = metadata.caption?.let {
                android.text.Html.fromHtml(it, android.text.Html.FROM_HTML_MODE_LEGACY).toString().trim()
            }

            // Check if there is text content available (caption or audio transcript)
            val hasContentToSummarize = !cleanCaption.isNullOrBlank() || transcript.isNotBlank()

            val folderDao = db.folderDao()
            if (folderDao.count() == 0) {
                folderDao.insertAll(FolderDefaults.starterEntities())
            }
            val availableFolders = folderDao.getAllFoldersSync()

            if (!hasContentToSummarize) {
                // If neither audio nor caption could be extracted, record metadata cleanly
                if (existing != null) {
                    val fallbackTitle = cleanHandle?.let { "Instagram Reel by $it" } ?: "Instagram Reel #${existing.shortcode}"
                    val base = existing.copy(
                        creatorHandle = cleanHandle ?: existing.creatorHandle,
                        caption = null,
                        audioPath = null,
                        thumbnailUrl = metadata.thumbnailUrl ?: existing.thumbnailUrl,
                        transcript = null,
                        transcriptNote = transcriptOutcome.note ?: "Instagram audio stream and post caption were both unavailable.",
                        title = fallbackTitle,
                        oneLineSummary = "No caption or extractable audio was found to generate an AI summary.",
                        takeawaysJson = "[]",
                        tagsJson = Json.encodeToString(listOf("Content")),
                        engineUsed = "Metadata Only",
                        status = IngestionStatus.COMPLETED,
                        errorMessage = null
                    )
                    val targetFolderId = if (existing.isFolderManual && existing.folderId != null) {
                        existing.folderId
                    } else {
                        FolderAutoRouter.resolveFolderId(base, availableFolders)
                    }
                    dao.update(base.copy(folderId = targetFolderId))
                }
                val notifTitle = cleanHandle?.let { "Reel by $it saved" } ?: "Reel saved"
                postCompletionNotification(notifTitle, "Saved reel metadata.")
                return Result.success()
            }

            // Step 3: Update status to SUMMARIZING
            dao.updateStatus(reelId, IngestionStatus.SUMMARIZING)

            // Save extracted metadata & transcript BEFORE calling the LLM so zero progress is lost on 429
            val preSaveEntity = existing?.let {
                val base = it.copy(
                    creatorHandle = cleanHandle ?: it.creatorHandle,
                    caption = cleanCaption ?: it.caption,
                    thumbnailUrl = metadata.thumbnailUrl ?: it.thumbnailUrl,
                    transcript = transcriptOutcome.text,
                    transcriptNote = transcriptOutcome.note,
                    audioPath = metadata.audioFile?.absolutePath ?: it.audioPath,
                    title = it.title ?: cleanCaption?.take(60)?.ifBlank { null } ?: cleanHandle?.let { h -> "Reel by $h" }
                )
                val preFolderId = if (it.isFolderManual && it.folderId != null) {
                    it.folderId
                } else {
                    FolderAutoRouter.resolveFolderId(base, availableFolders)
                }
                base.copy(folderId = preFolderId)
            }
            if (preSaveEntity != null) {
                dao.update(preSaveEntity)
            }

            val summarizationEngine = dispatcher.resolveSummarizationEngine(currentPrefs)
            val summaryResult = summarizationEngine.summarize(cleanCaption, transcript, availableFolders)

            val summary = summaryResult.getOrElse { originalErr ->
                if (originalErr is kotlinx.coroutines.CancellationException) throw originalErr
                val errMsg = originalErr.message ?: "Unknown summarization error"
                if (errMsg.contains("Job was cancelled", ignoreCase = true) ||
                    (ApiRateLimiter.isTransientNetworkError(originalErr) && runAttemptCount < MAX_NETWORK_RETRIES)
                ) {
                    dao.updateStatus(reelId, IngestionStatus.QUEUED, "Connection interrupted — retrying automatically.")
                    return Result.retry()
                }
                if (ApiRateLimiter.isRateLimitMessage(errMsg)) {
                    val isDaily = ApiRateLimiter.isDailyQuotaExhausted(errMsg)
                    if (!isDaily && runAttemptCount < 2) {
                        dao.updateStatus(reelId, IngestionStatus.QUEUED, "Rate limited — retrying automatically shortly.")
                        return Result.retry()
                    }
                    // Daily limit reached (or retries exhausted): preserve extracted reel cleanly in its auto-routed folder
                    if (preSaveEntity != null) {
                        val fallbackTags = FolderAutoRouter.normalizeTags(
                            rawTags = emptyList(),
                            folders = availableFolders,
                            targetFolderId = preSaveEntity.folderId
                        )
                        dao.update(
                            preSaveEntity.copy(
                                tagsJson = Json.encodeToString(fallbackTags),
                                oneLineSummary = cleanCaption?.take(180)?.ifBlank { null },
                                status = IngestionStatus.FAILED,
                                errorMessage = if (isDaily) {
                                    "Daily API limit reached. Saved locally — tap Retry AI later."
                                } else {
                                    "API rate limit reached. Saved locally — tap Retry AI shortly."
                                }
                            )
                        )
                        return Result.failure()
                    }
                }
                return handleError(reelId, "Processing failed: $errMsg")
            }

            // Step 4: Persist finalized entity in Room DB
            if (existing != null) {
                val initialTags = summary.tags.map { it.trim().removePrefix("#") }.filter { it.isNotBlank() }

                val candidate = existing.copy(
                    creatorHandle = cleanHandle ?: existing.creatorHandle,
                    caption = cleanCaption ?: existing.caption,
                    audioPath = metadata.audioFile?.absolutePath,
                    thumbnailUrl = metadata.thumbnailUrl ?: existing.thumbnailUrl,
                    transcript = transcriptOutcome.text,
                    transcriptNote = transcriptOutcome.note,
                    title = summary.title,
                    oneLineSummary = summary.one_line_summary,
                    takeawaysJson = Json.encodeToString(summary.actionable_takeaways),
                    tagsJson = Json.encodeToString(initialTags),
                    engineUsed = if (transcriptOutcome.text != null) "${transcriptionEngine.name} + ${summarizationEngine.name}" else "Caption Analysis + ${summarizationEngine.name}",
                    status = IngestionStatus.COMPLETED,
                    errorMessage = null,
                    isContentOverride = if (summary.is_content_only) true else null
                )

                val targetFolderId = if (existing.isFolderManual && existing.folderId != null) {
                    existing.folderId
                } else {
                    FolderAutoRouter.resolveFolderId(
                        reel = candidate,
                        folders = availableFolders,
                        suggestedFolderName = summary.suggested_folder
                    )
                }

                val normalizedTags = FolderAutoRouter.normalizeTags(
                    rawTags = initialTags,
                    folders = availableFolders,
                    targetFolderId = targetFolderId
                )
                val finalTags = if (ReelClassifier.classify(candidate) == ReelCategory.CONTENT) {
                    ReelClassifier.ensureContentTag(normalizedTags)
                } else {
                    normalizedTags
                }
                dao.update(
                    candidate.copy(
                        tagsJson = Json.encodeToString(finalTags),
                        folderId = targetFolderId
                    )
                )
            }

            postCompletionNotification(summary.title, summary.one_line_summary)

            return Result.success()
        } catch (e: kotlinx.coroutines.CancellationException) {
            // Never mark a reel FAILED when WorkManager preempts/restarts/cancels the coroutine.
            throw e
        } catch (e: Exception) {
            if (ApiRateLimiter.isTransientNetworkError(e) && runAttemptCount < MAX_NETWORK_RETRIES) {
                dao.updateStatus(reelId, IngestionStatus.QUEUED, "Waiting for internet — retrying automatically.")
                return Result.retry()
            }
            return handleError(reelId, e.message ?: "Unknown ingestion error")
        }
    }

    private suspend fun transcribeExtracted(
        metadata: InstagramExtractor.ExtractedMetadata,
        engine: com.reel_library.app.engine.TranscriptionEngine
    ): TranscriptOutcome {
        val audio = metadata.audioFile
        val bytes = if (audio != null && audio.exists()) audio.length() else null
        val cloudUpload = engine is GroqWhisperEngine || engine is OpenAIWhisperEngine
        if (bytes == null || bytes <= 0L || (cloudUpload && bytes > TranscriptOutcome.MAX_UPLOAD_BYTES)) {
            return Transcripts.resolve(
                mediaNote = metadata.audioNote,
                audioBytes = bytes,
                transcription = null,
                cloudUpload = cloudUpload
            )
        }
        return Transcripts.resolve(
            mediaNote = metadata.audioNote,
            audioBytes = bytes,
            transcription = engine.transcribe(audio!!),
            cloudUpload = cloudUpload
        )
    }

    private suspend fun handleError(reelId: Long, error: String): Result {
        db.reelDao().updateStatus(reelId, IngestionStatus.FAILED, error)
        return Result.failure()
    }

    private fun postCompletionNotification(title: String, summary: String) {
        val channelId = "reel_library_ingestion"
        val notificationManager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Reel Ingestion Updates",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Notifications when a shared Instagram Reel has been summarized"
            }
            notificationManager.createNotificationChannel(channel)
        }

        val notification = NotificationCompat.Builder(applicationContext, channelId)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Reel Library: $title")
            .setContentText(summary)
            .setStyle(NotificationCompat.BigTextStyle().bigText(summary))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .build()

        notificationManager.notify(System.currentTimeMillis().toInt(), notification)
    }

    companion object {
        const val KEY_REEL_ID = "key_reel_id"
        const val KEY_CANONICAL_URL = "key_canonical_url"
        const val MAX_NETWORK_RETRIES = 5

        /**
         * Enqueues a ReelIngestWorker that waits for active internet connectivity and
         * uses exponential backoff so brief DNS/offline glitches don't permanently fail shares.
         */
        fun enqueue(
            context: Context,
            reelId: Long,
            canonicalUrl: String,
            shortcode: String,
            replaceExisting: Boolean = true
        ) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val workRequest = OneTimeWorkRequestBuilder<ReelIngestWorker>()
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .setInputData(
                    workDataOf(
                        KEY_REEL_ID to reelId,
                        KEY_CANONICAL_URL to canonicalUrl
                    )
                )
                .build()

            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                "ingest_$shortcode",
                if (replaceExisting) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
                workRequest
            )
        }
    }
}
