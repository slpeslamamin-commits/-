package com.example.data

import androidx.annotation.Keep
import androidx.compose.ui.graphics.Color
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class LinkFilter(val label: String) {
    ALL("الكل"),
    ACTIVE("النشطة"),
    HIDDEN("المخفية"),
    CORE("الأساسية"),
    CUSTOM("مخصصة")
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val email: String = "",
    val displayName: String = "",
    val hubHandle: String = "",
    val bio: String = "",
    val photoUrl: String = "",
    val themeMode: String = "system",
    val totalVisits: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SocialLink(
    @DocumentId val id: String = "",
    val userId: String = "",
    val platformKey: String = "custom",
    val title: String = "",
    val handle: String = "",
    val url: String = "",
    val subtitle: String = "",
    val colorHex: String = "#5B5CE6",
    val customPlatform: Boolean = false,
    val active: Boolean = true,
    val featured: Boolean = false,
    val sortOrder: Long = 0L,
    val visitCount: Long = 0L,
    val lastVisitedAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class VisitEvent(
    @DocumentId val id: String = "",
    val userId: String = "",
    val linkId: String = "",
    val platformKey: String = "",
    val platformTitle: String = "",
    val source: String = "hub_tap",
    val dayKey: String = "",
    @ServerTimestamp val visitedAt: Timestamp? = null
)

data class PlatformPreset(
    val key: String,
    val arabicName: String,
    val englishName: String,
    val colorHex: String,
    val urlPrefix: String,
    val placeholderHandle: String,
    val isCore: Boolean
)

data class DailyVisitBucket(
    val dayKey: String,
    val label: String,
    val count: Long
)

data class AnalyticsSummary(
    val totalVisits: Long = 0L,
    val activeCount: Int = 0,
    val totalCount: Int = 0,
    val topPlatform: SocialLink? = null,
    val last7DaysVisits: Long = 0L,
    val dailyBuckets: List<DailyVisitBucket> = emptyList(),
    val rankedLinks: List<SocialLink> = emptyList(),
    val recentEvents: List<VisitEvent> = emptyList()
)

object PlatformCatalog {
    val corePresets: List<PlatformPreset> = listOf(
        PlatformPreset(
            key = "youtube",
            arabicName = "يوتيوب",
            englishName = "YouTube",
            colorHex = "#FF0033",
            urlPrefix = "https://youtube.com/@",
            placeholderHandle = "channel",
            isCore = true
        ),
        PlatformPreset(
            key = "facebook",
            arabicName = "فيسبوك",
            englishName = "Facebook",
            colorHex = "#1877F2",
            urlPrefix = "https://facebook.com/",
            placeholderHandle = "username",
            isCore = true
        ),
        PlatformPreset(
            key = "threads",
            arabicName = "ثريدس",
            englishName = "Threads",
            colorHex = "#27272A",
            urlPrefix = "https://www.threads.net/@",
            placeholderHandle = "username",
            isCore = true
        ),
        PlatformPreset(
            key = "x",
            arabicName = "منصة إكس",
            englishName = "X",
            colorHex = "#0F172A",
            urlPrefix = "https://x.com/",
            placeholderHandle = "username",
            isCore = true
        ),
        PlatformPreset(
            key = "instagram",
            arabicName = "إنستغرام",
            englishName = "Instagram",
            colorHex = "#E1306C",
            urlPrefix = "https://instagram.com/",
            placeholderHandle = "username",
            isCore = true
        ),
        PlatformPreset(
            key = "tiktok",
            arabicName = "تيك توك",
            englishName = "TikTok",
            colorHex = "#00B4BD",
            urlPrefix = "https://tiktok.com/@",
            placeholderHandle = "username",
            isCore = true
        )
    )

    val extraPresets: List<PlatformPreset> = listOf(
        PlatformPreset(
            key = "snapchat",
            arabicName = "سناب شات",
            englishName = "Snapchat",
            colorHex = "#EAB308",
            urlPrefix = "https://snapchat.com/add/",
            placeholderHandle = "username",
            isCore = false
        ),
        PlatformPreset(
            key = "linkedin",
            arabicName = "لينكد إن",
            englishName = "LinkedIn",
            colorHex = "#0A66C2",
            urlPrefix = "https://linkedin.com/in/",
            placeholderHandle = "profile",
            isCore = false
        ),
        PlatformPreset(
            key = "telegram",
            arabicName = "تيليجرام",
            englishName = "Telegram",
            colorHex = "#229ED9",
            urlPrefix = "https://t.me/",
            placeholderHandle = "channel",
            isCore = false
        ),
        PlatformPreset(
            key = "whatsapp",
            arabicName = "واتساب",
            englishName = "WhatsApp",
            colorHex = "#25D366",
            urlPrefix = "https://wa.me/",
            placeholderHandle = "201000000000",
            isCore = false
        ),
        PlatformPreset(
            key = "twitch",
            arabicName = "تويتش",
            englishName = "Twitch",
            colorHex = "#9146FF",
            urlPrefix = "https://twitch.tv/",
            placeholderHandle = "channel",
            isCore = false
        ),
        PlatformPreset(
            key = "kick",
            arabicName = "كيك",
            englishName = "Kick",
            colorHex = "#16A34A",
            urlPrefix = "https://kick.com/",
            placeholderHandle = "channel",
            isCore = false
        ),
        PlatformPreset(
            key = "spotify",
            arabicName = "سبوتيفاي",
            englishName = "Spotify",
            colorHex = "#1DB954",
            urlPrefix = "https://open.spotify.com/artist/",
            placeholderHandle = "id",
            isCore = false
        ),
        PlatformPreset(
            key = "github",
            arabicName = "جيت هاب",
            englishName = "GitHub",
            colorHex = "#334155",
            urlPrefix = "https://github.com/",
            placeholderHandle = "username",
            isCore = false
        ),
        PlatformPreset(
            key = "behance",
            arabicName = "بيهانس",
            englishName = "Behance",
            colorHex = "#1769FF",
            urlPrefix = "https://behance.net/",
            placeholderHandle = "portfolio",
            isCore = false
        ),
        PlatformPreset(
            key = "website",
            arabicName = "موقع إلكتروني",
            englishName = "Website",
            colorHex = "#5B5CE6",
            urlPrefix = "https://",
            placeholderHandle = "mywebsite.com",
            isCore = false
        ),
        PlatformPreset(
            key = "custom",
            arabicName = "منصة أخرى",
            englishName = "Custom",
            colorHex = "#0EA5E9",
            urlPrefix = "https://",
            placeholderHandle = "example.com/me",
            isCore = false
        )
    )

    val allPresets: List<PlatformPreset> = corePresets + extraPresets

    val customColorChoices: List<String> = listOf(
        "#5B5CE6",
        "#0EA5E9",
        "#10B981",
        "#FF0033",
        "#E1306C",
        "#F59E0B",
        "#9146FF",
        "#1877F2",
        "#00B4BD",
        "#334155"
    )

    fun findPreset(key: String): PlatformPreset? =
        allPresets.firstOrNull { it.key == key.lowercase(Locale.ROOT) }
}

fun parseHexColor(hex: String, fallback: Color = Color(0xFF5B5CE6)): Color {
    return try {
        val cleaned = hex.trim().removePrefix("#")
        if (cleaned.length == 6) {
            Color(android.graphics.Color.parseColor("#$cleaned"))
        } else {
            fallback
        }
    } catch (_: IllegalArgumentException) {
        fallback
    }
}

fun sanitizeHubHandle(raw: String, fallbackEmail: String = ""): String {
    val source = raw.ifBlank { fallbackEmail.substringBefore("@") }
    val cleaned = source
        .lowercase(Locale.ROOT)
        .replace(Regex("[^a-z0-9._-]"), "_")
        .replace(Regex("_+"), "_")
        .trim('_', '.', '-')
        .take(32)
    return if (cleaned.length >= 2) cleaned else "my_hub"
}

fun normalizeLinkUrl(rawUrl: String, preset: PlatformPreset?, handle: String): String {
    val trimmed = rawUrl.trim()
    if (trimmed.startsWith("https://", ignoreCase = true) ||
        trimmed.startsWith("http://", ignoreCase = true) ||
        trimmed.startsWith("mailto:", ignoreCase = true) ||
        trimmed.startsWith("tel:", ignoreCase = true)
    ) {
        return trimmed
    }
    if (trimmed.isNotBlank()) {
        return "https://$trimmed"
    }
    val cleanHandle = handle.trim().removePrefix("@")
    if (preset != null && cleanHandle.isNotBlank()) {
        return if (preset.urlPrefix.endsWith("@") || preset.urlPrefix.endsWith("/")) {
            "${preset.urlPrefix}$cleanHandle"
        } else {
            "${preset.urlPrefix}/$cleanHandle"
        }
    }
    return ""
}

fun isValidDestinationUrl(url: String): Boolean {
    val u = url.trim()
    return u.length in 5..500 &&
        (u.startsWith("https://", ignoreCase = true) ||
            u.startsWith("http://", ignoreCase = true) ||
            u.startsWith("mailto:", ignoreCase = true) ||
            u.startsWith("tel:", ignoreCase = true))
}

fun currentDayKey(): String {
    val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    return sdf.format(Date())
}

fun buildLast7DaysBuckets(
    events: List<VisitEvent>,
    languageCode: String = "ar"
): List<DailyVisitBucket> {
    val locale = Locale.forLanguageTag(languageCode)
    val keyFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    val labelFmt = SimpleDateFormat("EEE", locale)
    val todayLabel = if (languageCode == "ar") "اليوم" else "Today"
    val countsByDay = events.groupingBy { it.dayKey }.eachCount()
    val cal = Calendar.getInstance()
    val result = mutableListOf<DailyVisitBucket>()
    for (daysAgo in 6 downTo 0) {
        val c = cal.clone() as Calendar
        c.add(Calendar.DAY_OF_YEAR, -daysAgo)
        val key = keyFmt.format(c.time)
        val label = if (daysAgo == 0) todayLabel else labelFmt.format(c.time)
        result.add(
            DailyVisitBucket(
                dayKey = key,
                label = label,
                count = (countsByDay[key] ?: 0).toLong()
            )
        )
    }
    return result
}

fun formatRelativeTime(timestamp: Timestamp?, languageCode: String = "ar"): String {
    val isArabic = languageCode == "ar"
    if (timestamp == null) return if (isArabic) "الآن" else "Now"
    val diffMs = (System.currentTimeMillis() - timestamp.toDate().time).coerceAtLeast(0L)
    val minutes = diffMs / 60_000L
    val hours = minutes / 60L
    val days = hours / 24L
    return when {
        minutes < 1 -> if (isArabic) "الآن" else "Now"
        minutes < 60 -> if (isArabic) "منذ $minutes د" else "${minutes}m ago"
        hours < 24 -> if (isArabic) "منذ $hours س" else "${hours}h ago"
        days < 7 -> if (isArabic) "منذ $days ي" else "${days}d ago"
        else -> SimpleDateFormat("d MMM", Locale.forLanguageTag(languageCode)).format(timestamp.toDate())
    }
}

fun buildUnifiedShareText(profile: UserProfile, links: List<SocialLink>): String {
    val activeLinks = links.filter { it.active }.sortedWith(
        compareByDescending<SocialLink> { it.featured }.thenBy { it.sortOrder }
    )
    val sb = StringBuilder()
    sb.appendLine("✨ ${profile.displayName.ifBlank { "رابطي" }}")
    if (profile.bio.isNotBlank()) {
        sb.appendLine(profile.bio)
    }
    sb.appendLine("🔗 rabti.me/@${profile.hubHandle}")
    if (activeLinks.isNotEmpty()) {
        sb.appendLine()
        activeLinks.forEach { link ->
            sb.appendLine("• ${link.title}: ${link.url}")
        }
    }
    return sb.toString().trim()
}
