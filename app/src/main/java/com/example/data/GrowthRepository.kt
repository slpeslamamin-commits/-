package com.example.data

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.DocumentSnapshot.ServerTimestampBehavior
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

class GrowthRepository(
    private val db: FirebaseFirestore
) {
    private fun competitorsCol(userId: String) =
        db.collection("users").document(userId).collection("competitors")

    private fun suggestionsCol(userId: String) =
        db.collection("users").document(userId).collection("contentSuggestions")

    private fun scheduledPostsCol(userId: String) =
        db.collection("users").document(userId).collection("scheduledPosts")

    private fun configDoc(userId: String) =
        db.collection("users").document(userId).collection("automationSettings").document("config")

    fun observeCompetitors(userId: String): Flow<List<CompetitorInsight>> =
        competitorsCol(userId)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .snapshots()
            .map { snapshot ->
                snapshot.documents.mapNotNull { doc ->
                    doc.toObject(CompetitorInsight::class.java, ServerTimestampBehavior.ESTIMATE)
                }
            }

    fun observeSuggestions(userId: String): Flow<List<ContentSuggestion>> =
        suggestionsCol(userId)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .snapshots()
            .map { snapshot ->
                snapshot.documents.mapNotNull { doc ->
                    doc.toObject(ContentSuggestion::class.java, ServerTimestampBehavior.ESTIMATE)
                }
            }

    fun observeScheduledPosts(userId: String): Flow<List<ScheduledPost>> =
        scheduledPostsCol(userId)
            .orderBy("scheduledDateKey", Query.Direction.ASCENDING)
            .snapshots()
            .map { snapshot ->
                snapshot.documents.mapNotNull { doc ->
                    doc.toObject(ScheduledPost::class.java, ServerTimestampBehavior.ESTIMATE)
                }
            }

    fun observeAutomationConfig(userId: String): Flow<AutomationConfig?> =
        configDoc(userId)
            .snapshots()
            .map { doc ->
                if (doc.exists()) {
                    doc.toObject(AutomationConfig::class.java, ServerTimestampBehavior.ESTIMATE)
                } else {
                    null
                }
            }

    suspend fun saveCompetitor(
        userId: String,
        name: String,
        platformKey: String,
        region: String,
        niche: String,
        handle: String,
        analysis: GeneratedCompetitorAnalysis
    ): Result<Unit> = runCatchingFirestore(OperationType.CREATE, "users/$userId/competitors") {
        val data = hashMapOf(
            "userId" to userId,
            "name" to name.trim().take(80),
            "platformKey" to sanitizePlatformKey(platformKey),
            "region" to region.trim().take(60).ifBlank { "Global" },
            "niche" to niche.trim().take(80).ifBlank { "General" },
            "handle" to handle.trim().take(80),
            "followersEstimate" to analysis.followersEstimate.take(60),
            "postingFrequency" to analysis.postingFrequency.take(160),
            "strengths" to analysis.strengths.take(1200),
            "contentGaps" to analysis.contentGaps.take(1200),
            "viralHooks" to analysis.viralHooks.take(1200),
            "recommendedStrategy" to analysis.recommendedStrategy.take(1500),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        competitorsCol(userId).add(data).await()
    }

    suspend fun deleteCompetitor(userId: String, competitorId: String): Result<Unit> =
        runCatchingFirestore(OperationType.DELETE, "users/$userId/competitors/$competitorId") {
            competitorsCol(userId).document(competitorId).delete().await()
        }

    suspend fun saveSuggestions(
        userId: String,
        ideas: List<GeneratedMediaIdea>
    ): Result<Unit> = runCatchingFirestore(OperationType.WRITE, "users/$userId/contentSuggestions") {
        val batch = db.batch()
        ideas.forEach { idea ->
            val ref = suggestionsCol(userId).document()
            val data = hashMapOf(
                "userId" to userId,
                "mediaType" to normalizeMediaType(idea.mediaType),
                "title" to idea.title.take(140),
                "hook" to idea.hook.take(300),
                "visualPrompt" to idea.visualPrompt.take(1000),
                "caption" to idea.caption.take(1500),
                "hashtags" to idea.hashtags.take(400),
                "targetPlatform" to sanitizePlatformKey(idea.targetPlatform),
                "bestTimeLabel" to idea.bestTimeLabel.take(80).ifBlank { "19:00" },
                "estimatedReach" to idea.estimatedReach.take(80),
                "scheduled" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            batch.set(ref, data)
        }
        batch.commit().await()
    }

    suspend fun markSuggestionScheduled(userId: String, suggestionId: String): Result<Unit> =
        runCatchingFirestore(OperationType.UPDATE, "users/$userId/contentSuggestions/$suggestionId") {
            suggestionsCol(userId).document(suggestionId).update(
                mapOf(
                    "scheduled" to true,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        }

    suspend fun deleteSuggestion(userId: String, suggestionId: String): Result<Unit> =
        runCatchingFirestore(OperationType.DELETE, "users/$userId/contentSuggestions/$suggestionId") {
            suggestionsCol(userId).document(suggestionId).delete().await()
        }

    suspend fun saveScheduledPost(
        userId: String,
        title: String,
        caption: String,
        mediaType: String,
        mediaUri: String,
        sourcePlatform: String,
        targetPlatforms: List<String>,
        adaptedCaptions: Map<String, String>,
        scheduledDateKey: String,
        scheduledTimeLabel: String,
        status: String = "scheduled",
        webhookSent: Boolean = false
    ): Result<String> {
        return try {
            val cleanDate = if (Regex("^[0-9]{4}-[0-9]{2}-[0-9]{2}$").matches(scheduledDateKey)) {
                scheduledDateKey
            } else {
                currentDayKey()
            }
            val ref = scheduledPostsCol(userId).document()
            val data = hashMapOf(
                "userId" to userId,
                "title" to title.trim().take(140).ifBlank { "Post" },
                "caption" to caption.trim().take(2000),
                "mediaType" to normalizeMediaType(mediaType),
                "mediaUri" to mediaUri.trim().take(600),
                "sourcePlatform" to sanitizePlatformKey(sourcePlatform),
                "targetPlatforms" to targetPlatforms.map { sanitizePlatformKey(it) }.distinct().take(20),
                "adaptedNotes" to encodeAdaptedCaptions(adaptedCaptions),
                "scheduledDateKey" to cleanDate,
                "scheduledTimeLabel" to scheduledTimeLabel.trim().take(30).ifBlank { "19:00" },
                "status" to status.take(20),
                "publishedPlatforms" to emptyList<String>(),
                "webhookSent" to webhookSent,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            ref.set(data).await()
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "users/$userId/scheduledPosts")
            Result.failure(e)
        }
    }

    suspend fun saveGeneratedSchedule(
        userId: String,
        items: List<GeneratedScheduleItem>
    ): Result<Unit> = runCatchingFirestore(OperationType.WRITE, "users/$userId/scheduledPosts") {
        val batch = db.batch()
        items.forEach { item ->
            val ref = scheduledPostsCol(userId).document()
            val data = hashMapOf(
                "userId" to userId,
                "title" to item.title.take(140),
                "caption" to item.caption.take(2000),
                "mediaType" to normalizeMediaType(item.mediaType),
                "mediaUri" to "",
                "sourcePlatform" to sanitizePlatformKey(item.sourcePlatform),
                "targetPlatforms" to item.targetPlatforms.map { sanitizePlatformKey(it) }.distinct().take(20),
                "adaptedNotes" to "{}",
                "scheduledDateKey" to dayKeyWithOffset(item.dayOffset),
                "scheduledTimeLabel" to item.timeLabel.take(30).ifBlank { "19:00" },
                "status" to "scheduled",
                "publishedPlatforms" to emptyList<String>(),
                "webhookSent" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            batch.set(ref, data)
        }
        batch.commit().await()
    }

    suspend fun updatePostStatus(
        userId: String,
        postId: String,
        status: String
    ): Result<Unit> = runCatchingFirestore(OperationType.UPDATE, "users/$userId/scheduledPosts/$postId") {
        scheduledPostsCol(userId).document(postId).update(
            mapOf(
                "status" to status,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
    }

    suspend fun markPlatformPublished(
        userId: String,
        post: ScheduledPost,
        platformKey: String
    ): Result<Unit> = runCatchingFirestore(OperationType.UPDATE, "users/$userId/scheduledPosts/${post.id}") {
        val updated = (post.publishedPlatforms + sanitizePlatformKey(platformKey)).distinct().take(20)
        val allDone = post.targetPlatforms.isNotEmpty() &&
            post.targetPlatforms.all { it in updated }
        scheduledPostsCol(userId).document(post.id).update(
            mapOf(
                "publishedPlatforms" to updated,
                "status" to if (allDone) "published" else post.status,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
    }

    suspend fun markWebhookSent(userId: String, postId: String): Result<Unit> =
        runCatchingFirestore(OperationType.UPDATE, "users/$userId/scheduledPosts/$postId") {
            scheduledPostsCol(userId).document(postId).update(
                mapOf(
                    "webhookSent" to true,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        }

    suspend fun deleteScheduledPost(userId: String, postId: String): Result<Unit> =
        runCatchingFirestore(OperationType.DELETE, "users/$userId/scheduledPosts/$postId") {
            scheduledPostsCol(userId).document(postId).delete().await()
        }

    suspend fun saveAutomationConfig(
        userId: String,
        autoCrossPost: Boolean,
        webhookUrl: String,
        defaultRegion: String,
        defaultNiche: String,
        targetPlatforms: List<String>
    ): Result<Unit> = runCatchingFirestore(OperationType.WRITE, "users/$userId/automationSettings/config") {
        val cleanUrl = webhookUrl.trim().take(500)
        if (cleanUrl.isNotEmpty() &&
            !cleanUrl.startsWith("https://", ignoreCase = true) &&
            !cleanUrl.startsWith("http://", ignoreCase = true)
        ) {
            throw IllegalArgumentException("Webhook URL must start with https:// or http://")
        }
        val docRef = configDoc(userId)
        val existing = docRef.get().await()
        val data = hashMapOf<String, Any>(
            "userId" to userId,
            "autoCrossPost" to autoCrossPost,
            "webhookUrl" to cleanUrl,
            "defaultRegion" to defaultRegion.trim().take(60),
            "defaultNiche" to defaultNiche.trim().take(80),
            "targetPlatforms" to targetPlatforms.map { sanitizePlatformKey(it) }.distinct().take(20),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        if (existing.exists()) {
            docRef.update(data).await()
        } else {
            data["createdAt"] = FieldValue.serverTimestamp()
            docRef.set(data).await()
        }
    }

    /**
     * Dispatches a real JSON payload to the user's configured Zapier / Make / n8n Webhook URL
     * so connected platforms can automatically publish externally.
     */
    suspend fun sendCrossPostWebhook(
        webhookUrl: String,
        title: String,
        caption: String,
        mediaType: String,
        sourcePlatform: String,
        targetPlatforms: List<String>,
        adaptedCaptions: Map<String, String>,
        scheduledDateKey: String,
        scheduledTimeLabel: String
    ): Result<Int> = withContext(Dispatchers.IO) {
        try {
            val trimmed = webhookUrl.trim()
            if (!trimmed.startsWith("https://", ignoreCase = true) &&
                !trimmed.startsWith("http://", ignoreCase = true)
            ) {
                return@withContext Result.failure(
                    IllegalArgumentException("Webhook URL must start with https:// or http://")
                )
            }
            val payload = JSONObject().apply {
                put("title", title)
                put("caption", caption)
                put("mediaType", mediaType)
                put("sourcePlatform", sourcePlatform)
                put("targetPlatforms", JSONArray(targetPlatforms))
                put("adaptedCaptions", JSONObject(adaptedCaptions))
                put("scheduledDateKey", scheduledDateKey)
                put("scheduledTimeLabel", scheduledTimeLabel)
                put("sentAtMillis", System.currentTimeMillis())
            }
            val conn = (URL(trimmed).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10_000
                readTimeout = 15_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            }
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(payload.toString())
                writer.flush()
            }
            val code = conn.responseCode
            conn.disconnect()
            if (code in 200..299) {
                Result.success(code)
            } else {
                Result.failure(IllegalStateException("Webhook returned HTTP $code"))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend inline fun runCatchingFirestore(
        operationType: OperationType,
        path: String,
        block: () -> Unit
    ): Result<Unit> {
        return try {
            block()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, operationType, path)
            Result.failure(e)
        }
    }
}
