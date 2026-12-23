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
import java.net.InetAddress
import java.net.URI
import java.net.URL
import java.util.Locale
import javax.net.ssl.HttpsURLConnection

/**
 * Defense-in-depth client-side validator for outbound Webhook URLs.
 *
 * IMPORTANT LIMITATION: Client-side validation on Android cannot fully guarantee immunity
 * against SSRF or DNS rebinding (TOCTOU between pre-flight DNS resolution and the socket
 * connect performed by HttpsURLConnection). Full SSRF isolation requires a server-side proxy
 * with socket-level IP pinning (planned for a future phase).
 */
internal object WebhookSecurityValidator {
    private const val MAX_WEBHOOK_URL_LENGTH = 500
    private val VALID_DOMAIN_REGEX = Regex("^([a-z0-9-]+\\.)+[a-z]{2,}$")
    private val BLOCKED_HOSTNAMES = setOf(
        "localhost",
        "localhost.localdomain",
        "ip6-localhost",
        "ip6-loopback"
    )
    private val BLOCKED_SUFFIXES = listOf(
        ".localhost",
        ".local",
        ".internal",
        ".home.arpa"
    )

    data class ValidatedWebhook(
        val uri: URI,
        val normalizedUrl: String,
        val host: String
    )

    fun validateUrlSyntax(rawUrl: String): ValidatedWebhook {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) {
            throw SecurityException("Webhook URL must not be empty.")
        }
        if (trimmed.length > MAX_WEBHOOK_URL_LENGTH) {
            throw SecurityException("Webhook URL exceeds maximum length of $MAX_WEBHOOK_URL_LENGTH characters.")
        }
        if (trimmed.any { it.isWhitespace() || it.code < 0x20 || it.code == 0x7F || it == '\\' }) {
            throw SecurityException("Webhook URL contains disallowed characters.")
        }

        val uri = try {
            URI(trimmed)
        } catch (e: Exception) {
            throw SecurityException("Webhook URL is malformed.", e)
        }

        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        if (scheme != "https") {
            throw SecurityException("Webhook URL must use https:// only.")
        }
        if (!uri.rawUserInfo.isNullOrEmpty()) {
            throw SecurityException("Webhook URL must not contain embedded credentials.")
        }
        val rawHost = uri.host
        if (rawHost.isNullOrBlank()) {
            throw SecurityException("Webhook URL must include a valid domain host.")
        }
        if (uri.port != -1 && uri.port !in 1..65535) {
            throw SecurityException("Webhook URL port is invalid.")
        }

        val host = rawHost.lowercase(Locale.ROOT)
        val hostWithoutTrailingDot = host.trimEnd('.')
        if (host.startsWith("[") || host.contains(":")) {
            throw SecurityException("Direct IPv6 webhook hosts are not allowed.")
        }
        if (host != hostWithoutTrailingDot) {
            throw SecurityException("Webhook hostname must not end with a trailing dot.")
        }
        if (host in BLOCKED_HOSTNAMES || BLOCKED_SUFFIXES.any { host.endsWith(it) }) {
            throw SecurityException("Local or internal webhook hostnames are not allowed.")
        }
        if (!VALID_DOMAIN_REGEX.matches(host)) {
            throw SecurityException("Webhook host must be a valid public domain name.")
        }
        val labels = host.split('.')
        if (labels.any { it.isEmpty() || it.startsWith('-') || it.endsWith('-') || it.length > 63 }) {
            throw SecurityException("Webhook hostname format is invalid.")
        }

        return ValidatedWebhook(
            uri = uri,
            normalizedUrl = trimmed,
            host = host
        )
    }

    fun validateResolvedHost(
        host: String,
        dnsResolver: (String) -> Array<InetAddress> = { InetAddress.getAllByName(it) }
    ): List<InetAddress> {
        val addresses = try {
            dnsResolver(host)
        } catch (e: Exception) {
            throw SecurityException("Could not resolve webhook host.", e)
        }
        if (addresses.isEmpty()) {
            throw SecurityException("Webhook host resolved to no IP addresses.")
        }
        for (addr in addresses) {
            if (isDisallowedAddress(addr)) {
                throw SecurityException("Webhook host resolved to a disallowed IP address.")
            }
        }
        return addresses.toList()
    }

    fun isDisallowedAddress(address: InetAddress): Boolean {
        if (address.isAnyLocalAddress ||
            address.isLoopbackAddress ||
            address.isLinkLocalAddress ||
            address.isSiteLocalAddress ||
            address.isMulticastAddress
        ) {
            return true
        }
        val bytes = address.address
        return when (bytes.size) {
            4 -> isDisallowedIpv4(bytes)
            16 -> isDisallowedIpv6(bytes)
            else -> true
        }
    }

    private fun isDisallowedIpv4(bytes: ByteArray): Boolean {
        val b0 = bytes[0].toInt() and 0xFF
        val b1 = bytes[1].toInt() and 0xFF
        val b2 = bytes[2].toInt() and 0xFF
        return when {
            b0 == 0 -> true                                   // 0.0.0.0/8 (current network)
            b0 == 10 -> true                                  // 10.0.0.0/8 (RFC 1918)
            b0 == 100 && b1 in 64..127 -> true                // 100.64.0.0/10 (RFC 6598 CGNAT)
            b0 == 127 -> true                                 // 127.0.0.0/8 (loopback)
            b0 == 169 && b1 == 254 -> true                    // 169.254.0.0/16 (link-local / metadata)
            b0 == 172 && b1 in 16..31 -> true                 // 172.16.0.0/12 (RFC 1918)
            b0 == 192 && b1 == 0 && (b2 == 0 || b2 == 2) -> true // 192.0.0.0/24, 192.0.2.0/24
            b0 == 192 && b1 == 168 -> true                    // 192.168.0.0/16 (RFC 1918)
            b0 == 198 && (b1 == 18 || b1 == 19) -> true       // 198.18.0.0/15 (benchmarking)
            b0 == 198 && b1 == 51 && b2 == 100 -> true        // 198.51.100.0/24 (TEST-NET-2)
            b0 == 203 && b1 == 0 && b2 == 113 -> true         // 203.0.113.0/24 (TEST-NET-3)
            b0 >= 224 -> true                                 // 224.0.0.0/4 multicast + 240.0.0.0/4 reserved
            else -> false
        }
    }

    private fun isDisallowedIpv6(bytes: ByteArray): Boolean {
        val b0 = bytes[0].toInt() and 0xFF
        val b1 = bytes[1].toInt() and 0xFF
        val b2 = bytes[2].toInt() and 0xFF
        val b3 = bytes[3].toInt() and 0xFF

        val isAllZeroPrefix12 = (0 until 12).all { bytes[it].toInt() == 0 }
        val isAllZeroPrefix10 = (0 until 10).all { bytes[it].toInt() == 0 }
        val isIpv4Mapped = isAllZeroPrefix10 &&
            (bytes[10].toInt() and 0xFF) == 0xFF &&
            (bytes[11].toInt() and 0xFF) == 0xFF
        val isNat64WellKnown = b0 == 0x00 && b1 == 0x64 && b2 == 0xFF && b3 == 0x9B &&
            (4 until 12).all { bytes[it].toInt() == 0 }
        val isNat64LocalUse = b0 == 0x00 && b1 == 0x64 && b2 == 0xFF && b3 == 0x9B &&
            (bytes[4].toInt() and 0xFF) == 0x00 && (bytes[5].toInt() and 0xFF) == 0x01
        val isDiscardPrefix = b0 == 0x01 && b1 == 0x00 &&
            (2 until 8).all { bytes[it].toInt() == 0 }

        if (isAllZeroPrefix12) {
            val tail = bytes.copyOfRange(12, 16)
            val isUnspecified = tail.all { it.toInt() == 0 }
            val isLoopback = tail[0].toInt() == 0 && tail[1].toInt() == 0 &&
                tail[2].toInt() == 0 && (tail[3].toInt() and 0xFF) == 1
            return isUnspecified || isLoopback || isDisallowedIpv4(tail)
        }
        if (isIpv4Mapped || isNat64WellKnown) {
            return isDisallowedIpv4(bytes.copyOfRange(12, 16))
        }
        if (isNat64LocalUse) return true                              // 64:ff9b:1::/48 (RFC 8215 local-use NAT64)
        if (isDiscardPrefix) return true                              // 100::/64
        if (b0 == 0x20 && b1 == 0x01 && b2 == 0x0D && b3 == 0xB8) return true // 2001:db8::/32
        if ((b0 and 0xFE) == 0xFC) return true                        // fc00::/7 (ULA)
        if (b0 == 0xFE && (b1 and 0xC0) == 0x80) return true          // fe80::/10 (link-local)
        if (b0 == 0xFE && (b1 and 0xC0) == 0xC0) return true          // fec0::/10 (site-local)
        if (b0 == 0xFF) return true                                   // ff00::/8 (multicast)
        return false
    }

    fun dispatchWebhookPost(
        rawUrl: String,
        jsonBody: String,
        dnsResolver: (String) -> Array<InetAddress> = { InetAddress.getAllByName(it) },
        connectionFactory: (URL) -> HttpURLConnection = { it.openConnection() as HttpURLConnection }
    ): Result<Int> {
        var conn: HttpURLConnection? = null
        return try {
            val validated = validateUrlSyntax(rawUrl)
            validateResolvedHost(validated.host, dnsResolver)

            val opened = connectionFactory(validated.uri.toURL())
            if (opened !is HttpsURLConnection) {
                opened.disconnect()
                return Result.failure(SecurityException("Only HTTPS webhook connections are allowed."))
            }
            conn = opened.apply {
                requestMethod = "POST"
                instanceFollowRedirects = false
                useCaches = false
                connectTimeout = 10_000
                readTimeout = 15_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Accept", "application/json, text/plain, */*")
            }
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(jsonBody)
                writer.flush()
            }
            val code = conn.responseCode
            when {
                code in 200..299 -> Result.success(code)
                code in 300..399 -> Result.failure(
                    SecurityException("Webhook redirects are not allowed (HTTP $code)")
                )
                else -> Result.failure(IllegalStateException("Webhook returned HTTP $code"))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }
}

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

    suspend fun saveCompetitors(
        userId: String,
        items: List<DiscoveredCompetitor>
    ): Result<Unit> = runCatchingFirestore(OperationType.WRITE, "users/$userId/competitors") {
        val batch = db.batch()
        items.take(5).forEach { item ->
            val ref = competitorsCol(userId).document()
            val data = hashMapOf(
                "userId" to userId,
                "name" to item.name.trim().take(80),
                "platformKey" to sanitizePlatformKey(item.platformKey),
                "region" to item.region.trim().take(60).ifBlank { "Global" },
                "niche" to item.niche.trim().take(80).ifBlank { "General" },
                "handle" to item.handle.trim().take(80),
                "followersEstimate" to item.analysis.followersEstimate.take(60),
                "postingFrequency" to item.analysis.postingFrequency.take(160),
                "strengths" to item.analysis.strengths.take(1200),
                "contentGaps" to item.analysis.contentGaps.take(1200),
                "viralHooks" to item.analysis.viralHooks.take(1200),
                "recommendedStrategy" to item.analysis.recommendedStrategy.take(1500),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            batch.set(ref, data)
        }
        batch.commit().await()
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
        val cleanUrl = webhookUrl.trim()
        if (cleanUrl.isNotEmpty()) {
            WebhookSecurityValidator.validateUrlSyntax(cleanUrl)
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
        WebhookSecurityValidator.dispatchWebhookPost(
            rawUrl = webhookUrl,
            jsonBody = payload.toString()
        )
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
