package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

@Keep
@IgnoreExtraProperties
data class CompetitorInsight(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val platformKey: String = "youtube",
    val region: String = "Global",
    val niche: String = "",
    val handle: String = "",
    val followersEstimate: String = "",
    val postingFrequency: String = "",
    val strengths: String = "",
    val contentGaps: String = "",
    val viralHooks: String = "",
    val recommendedStrategy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ContentSuggestion(
    @DocumentId val id: String = "",
    val userId: String = "",
    val mediaType: String = "short_video",
    val title: String = "",
    val hook: String = "",
    val visualPrompt: String = "",
    val caption: String = "",
    val hashtags: String = "",
    val targetPlatform: String = "instagram",
    val bestTimeLabel: String = "19:00",
    val estimatedReach: String = "",
    val scheduled: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ScheduledPost(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val caption: String = "",
    val mediaType: String = "short_video",
    val mediaUri: String = "",
    val sourcePlatform: String = "youtube",
    val targetPlatforms: List<String> = emptyList(),
    val adaptedNotes: String = "{}",
    val scheduledDateKey: String = "",
    val scheduledTimeLabel: String = "19:00",
    val status: String = "scheduled",
    val publishedPlatforms: List<String> = emptyList(),
    val webhookSent: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AutomationConfig(
    @DocumentId val id: String = "",
    val userId: String = "",
    val autoCrossPost: Boolean = true,
    val webhookUrl: String = "",
    val defaultRegion: String = "Global",
    val defaultNiche: String = "",
    val targetPlatforms: List<String> = listOf("youtube", "facebook", "threads", "x", "instagram", "tiktok"),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class GeneratedCompetitorAnalysis(
    val followersEstimate: String,
    val postingFrequency: String,
    val strengths: String,
    val contentGaps: String,
    val viralHooks: String,
    val recommendedStrategy: String
)

data class GeneratedMediaIdea(
    val mediaType: String,
    val title: String,
    val hook: String,
    val visualPrompt: String,
    val caption: String,
    val hashtags: String,
    val targetPlatform: String,
    val bestTimeLabel: String,
    val estimatedReach: String
)

data class GeneratedScheduleItem(
    val title: String,
    val caption: String,
    val mediaType: String,
    val sourcePlatform: String,
    val targetPlatforms: List<String>,
    val dayOffset: Int,
    val timeLabel: String
)

fun decodeAdaptedCaptions(jsonText: String): Map<String, String> {
    if (jsonText.isBlank() || jsonText == "{}") return emptyMap()
    return try {
        val obj = JSONObject(jsonText)
        val map = linkedMapOf<String, String>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            map[k] = obj.optString(k, "")
        }
        map
    } catch (_: Exception) {
        emptyMap()
    }
}

fun encodeAdaptedCaptions(map: Map<String, String>): String {
    val obj = JSONObject()
    map.forEach { (k, v) -> obj.put(k, v) }
    return obj.toString().take(5900)
}

fun dayKeyWithOffset(daysFromToday: Int): String {
    val cal = Calendar.getInstance()
    cal.add(Calendar.DAY_OF_YEAR, daysFromToday)
    return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)
}

fun formatScheduleDateLabel(dayKey: String, languageCode: String): String {
    return try {
        val parsed = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(dayKey) ?: return dayKey
        val locale = Locale.forLanguageTag(languageCode)
        SimpleDateFormat("EEE, d MMM", locale).format(parsed)
    } catch (_: Exception) {
        dayKey
    }
}

fun normalizeMediaType(raw: String): String {
    return when (raw.trim().lowercase(Locale.ROOT)) {
        "image", "photo", "صورة" -> "image"
        "carousel", "ألبوم" -> "carousel"
        "long_video", "video", "youtube", "فيديو طويل" -> "long_video"
        "text", "post", "نص" -> "text"
        else -> "short_video"
    }
}

fun sanitizePlatformKey(raw: String): String {
    val clean = raw.trim().lowercase(Locale.ROOT)
        .replace(Regex("[^a-z0-9_-]"), "")
        .take(40)
    return clean.ifBlank { "instagram" }
}
