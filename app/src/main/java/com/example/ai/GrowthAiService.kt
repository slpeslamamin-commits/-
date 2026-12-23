package com.example.ai

import com.example.data.CompetitorInsight
import com.example.data.DiscoveredCompetitor
import com.example.data.GeneratedCompetitorAnalysis
import com.example.data.GeneratedMediaIdea
import com.example.data.GeneratedScheduleItem
import com.example.data.normalizeMediaType
import com.example.data.sanitizePlatformKey
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

class GrowthAiService {

    private val primaryModelName = "gemini-4-hydrogen"
    private val fallbackModelName = "gemini-3.5-flash-lite"

    private val competitorSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "followersEstimate" to Schema.string("Estimated audience size tier or numeric estimate"),
                "postingFrequency" to Schema.string("Recommended or typical posting cadence"),
                "strengths" to Schema.string("Top 3 concise strengths"),
                "contentGaps" to Schema.string("Top 3 missed opportunities to outperform them"),
                "viralHooks" to Schema.string("3 attention-grabbing opening hooks inspired by this niche"),
                "recommendedStrategy" to Schema.string("Actionable growth plan across social platforms")
            )
        )
    }

    private val autoDiscoverCompetitorsSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "competitors" to Schema.array(
                    items = Schema.obj(
                        properties = mapOf(
                            "name" to Schema.string("Realistic competitor channel concept or well-known niche archetype name"),
                            "platformKey" to Schema.string("One of: youtube, facebook, threads, x, instagram, tiktok"),
                            "archetypeTag" to Schema.string("Short style descriptor (no fabricated real account handle URL)"),
                            "scaleTier" to Schema.string("Audience tier label ONLY (e.g. صاعد / متوسط / متقدم or Emerging / Mid-tier / Leading) — strictly NO fabricated exact subscriber or view counts"),
                            "bestPostingWindow" to Schema.string("Best posting window in HH:mm format and weekly cadence"),
                            "viewsBoost" to Schema.string("Viral title formulas + first 3-second hook patterns to boost views"),
                            "engagementBoost" to Schema.string("Specific interactive question and CTA templates to boost comments and engagement"),
                            "contentGaps" to Schema.string("Missed topics and angles competitors ignore that the user can own"),
                            "globalReachPlan" to Schema.string("Cross-language, subtitles, Shorts/Reels adaptation ideas and best posting window")
                        )
                    )
                )
            )
        )
    }

    private val suggestionsSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "ideas" to Schema.array(
                    items = Schema.obj(
                        properties = mapOf(
                            "mediaType" to Schema.string("One of: image, carousel, short_video, long_video"),
                            "title" to Schema.string("Catchy title"),
                            "hook" to Schema.string("Strong opening hook in the first 3 seconds"),
                            "visualPrompt" to Schema.string("Detailed shot/design prompt for creating the image or video"),
                            "caption" to Schema.string("Ready-to-publish caption"),
                            "hashtags" to Schema.string("4-6 relevant hashtags separated by spaces"),
                            "targetPlatform" to Schema.string("One of: youtube, facebook, threads, x, instagram, tiktok"),
                            "bestTimeLabel" to Schema.string("Best posting time in HH:mm 24h format"),
                            "estimatedReach" to Schema.string("Short label e.g. High / Viral / Steady")
                        )
                    )
                )
            )
        )
    }

    private val scheduleSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "posts" to Schema.array(
                    items = Schema.obj(
                        properties = mapOf(
                            "title" to Schema.string("Short post title"),
                            "caption" to Schema.string("Post caption with CTA"),
                            "mediaType" to Schema.string("One of: image, carousel, short_video, long_video, text"),
                            "sourcePlatform" to Schema.string("One of: youtube, facebook, threads, x, instagram, tiktok"),
                            "targetPlatforms" to Schema.array(Schema.string("Platform keys to cross-post to")),
                            "dayOffset" to Schema.integer("Integer day offset from 0 to 6"),
                            "timeLabel" to Schema.string("Posting time in HH:mm 24h format")
                        )
                    )
                )
            )
        )
    }

    private val adaptSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "adaptations" to Schema.array(
                    items = Schema.obj(
                        properties = mapOf(
                            "platformKey" to Schema.string("Exact platform key requested"),
                            "adaptedText" to Schema.string("Platform-tailored caption, hook, CTA, and hashtags")
                        )
                    )
                )
            )
        )
    }

    private fun languageInstruction(languageCode: String): String {
        return when (languageCode.lowercase()) {
            "ar" -> "Respond strictly in clear, natural Arabic."
            "en" -> "Respond strictly in clear, natural English."
            else -> "Respond strictly in the language corresponding to ISO code '$languageCode'."
        }
    }

    private fun isTransientError(error: Throwable): Boolean {
        return when (error) {
            is TimeoutCancellationException -> true
            is RequestTimeoutException -> true
            is QuotaExceededException -> true
            is ServerException -> {
                val msg = error.message.orEmpty().lowercase()
                if ("app check" in msg || Regex("\\b(?:400|401|403)\\b").containsMatchIn(msg)) {
                    return false
                }
                Regex("\\b(?:429|503|504)\\b").containsMatchIn(msg) ||
                    msg.contains("unavailable") ||
                    msg.contains("deadline") ||
                    msg.contains("overload") ||
                    msg.contains("quota") ||
                    msg.contains("rate limit") ||
                    msg.contains("resource exhausted") ||
                    msg.contains("resource_exhausted")
            }
            else -> false
        }
    }

    private suspend fun generateJson(
        prompt: String,
        schema: Schema,
        maxTokens: Int = 4096
    ): JSONObject {
        val primaryModel by lazy {
            Firebase.ai.generativeModel(
                modelName = primaryModelName,
                generationConfig = generationConfig {
                    responseMimeType = "application/json"
                    responseSchema = schema
                    maxOutputTokens = maxTokens
                    thinkingConfig = thinkingConfig {
                        thinkingLevel = ThinkingLevel.LOW
                    }
                }
            )
        }
        val fallbackModel by lazy {
            Firebase.ai.generativeModel(
                modelName = fallbackModelName,
                generationConfig = generationConfig {
                    responseMimeType = "application/json"
                    responseSchema = schema
                    maxOutputTokens = maxTokens
                    thinkingConfig = thinkingConfig {
                        thinkingLevel = ThinkingLevel.MINIMAL
                    }
                }
            )
        }

        val rawText = try {
            withTimeout(25_000L) {
                val sb = StringBuilder()
                primaryModel.generateContentStream(prompt).collect { chunk ->
                    chunk.text?.let { sb.append(it) }
                }
                sb.toString()
            }
        } catch (err: Throwable) {
            if (err is CancellationException && err !is TimeoutCancellationException) {
                throw err
            }
            if (!isTransientError(err)) {
                throw err
            }
            withTimeout(35_000L) {
                val sb = StringBuilder()
                fallbackModel.generateContentStream(prompt).collect { chunk ->
                    chunk.text?.let { sb.append(it) }
                }
                sb.toString()
            }
        }

        if (rawText.isBlank()) {
            throw IllegalStateException("Empty AI response received.")
        }
        return JSONObject(rawText)
    }

    suspend fun analyzeCompetitor(
        name: String,
        platformKey: String,
        region: String,
        niche: String,
        handle: String,
        languageCode: String
    ): GeneratedCompetitorAnalysis {
        val prompt = buildString {
            appendLine("You are a global social media competitive intelligence strategist.")
            appendLine(languageInstruction(languageCode))
            appendLine("Analyze this competitor profile benchmark and provide realistic strategic insights based on global platform patterns for this niche and region.")
            appendLine("Competitor Name: $name")
            appendLine("Platform: $platformKey")
            appendLine("Region / Market: $region")
            appendLine("Niche / Industry: $niche")
            if (handle.isNotBlank()) appendLine("Handle: $handle")
            appendLine("Be concise, practical, and specific. Do not invent fake live API metrics; frame audience size as an estimate/tier.")
        }

        val json = generateJson(prompt, competitorSchema, maxTokens = 4096)
        return GeneratedCompetitorAnalysis(
            followersEstimate = json.optString("followersEstimate", "—").take(60),
            postingFrequency = json.optString("postingFrequency", "").take(160),
            strengths = json.optString("strengths", "").take(1200),
            contentGaps = json.optString("contentGaps", "").take(1200),
            viralHooks = json.optString("viralHooks", "").take(1200),
            recommendedStrategy = json.optString("recommendedStrategy", "").take(1500)
        )
    }

    suspend fun autoDiscoverCompetitors(
        niche: String,
        platform: String,
        targetMarket: String,
        userLinksSummary: String,
        languageCode: String
    ): List<DiscoveredCompetitor> {
        val isArabic = languageCode.lowercase() == "ar"
        val cleanNiche = niche.trim().ifBlank { if (isArabic) "صناعة المحتوى الرقمي" else "Digital Content Creation" }
        val cleanPlatform = sanitizePlatformKey(platform)
        val cleanMarket = targetMarket.trim().ifBlank { "Global" }

        val prompt = buildString {
            appendLine("You are a senior global social media growth and competitive intelligence strategist.")
            appendLine(languageInstruction(languageCode))
            appendLine("Discover and analyze 4 relevant competitor channel ideas / strategic benchmarks in this exact niche and target market.")
            appendLine("Primary Platform: $cleanPlatform")
            appendLine("Target Market / Region: $cleanMarket")
            appendLine("Niche / Field: $cleanNiche")
            if (userLinksSummary.isNotBlank()) {
                appendLine("Creator's Connected Profile & Links Context:")
                appendLine(userLinksSummary.take(1200))
            }
            appendLine()
            appendLine("CRITICAL HONESTY RULE:")
            appendLine("- Strictly DO NOT fabricate exact live subscriber, follower, or view counts.")
            appendLine("- Express scaleTier ONLY as a general benchmark tier label (e.g., صاعد / متوسط / رائد or Emerging / Mid-tier / Leading).")
            appendLine("- Frame these as AI strategy benchmarks, not scraped live profiles.")
            appendLine()
            appendLine("For EACH discovered competitor provide actionable output focused on these 4 KPIs:")
            appendLine("1. viewsBoost: Concrete viral title formulas + first 3-second hook patterns.")
            appendLine("2. engagementBoost: Specific interactive question and CTA templates to drive comments.")
            appendLine("3. contentGaps: Specific missed topics/formats competitors overlook that this creator can own.")
            appendLine("4. globalReachPlan: Cross-language/subtitle tips, Shorts/Reels adaptation ideas, and best posting window.")
        }

        val json = generateJson(prompt, autoDiscoverCompetitorsSchema, maxTokens = 8192)
        val array = json.optJSONArray("competitors") ?: return emptyList()
        val estimatePrefix = if (isArabic) "تقدير AI • " else "AI Est. • "
        val defaultArchetype = if (isArabic) "نموذج استراتيجي" else "AI Archetype"
        val results = mutableListOf<DiscoveredCompetitor>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val itemName = obj.optString("name", "").trim().take(80)
            if (itemName.isBlank()) continue
            val scaleTier = obj.optString("scaleTier", if (isArabic) "مرجع استراتيجي" else "Strategy Benchmark").trim()
            val archetype = obj.optString("archetypeTag", "").trim().take(58)
            val handleTag = if (archetype.isNotBlank()) "$defaultArchetype • $archetype" else defaultArchetype
            val resolvedPlatform = sanitizePlatformKey(obj.optString("platformKey", cleanPlatform).ifBlank { cleanPlatform })
            results.add(
                DiscoveredCompetitor(
                    name = itemName,
                    platformKey = resolvedPlatform,
                    region = cleanMarket.take(60),
                    niche = cleanNiche.take(80),
                    handle = handleTag.take(80),
                    analysis = GeneratedCompetitorAnalysis(
                        followersEstimate = (estimatePrefix + scaleTier).take(60),
                        postingFrequency = obj.optString("bestPostingWindow", "").trim().take(160),
                        // Map 4 KPIs cleanly into existing Firestore fields (zero schema changes):
                        // viralHooks -> Boost Views | strengths -> Boost Engagement | contentGaps -> Gaps | recommendedStrategy -> Global Reach
                        viralHooks = obj.optString("viewsBoost", "").trim().take(1200),
                        strengths = obj.optString("engagementBoost", "").trim().take(1200),
                        contentGaps = obj.optString("contentGaps", "").trim().take(1200),
                        recommendedStrategy = obj.optString("globalReachPlan", "").trim().take(1500)
                    )
                )
            )
        }
        return results.take(5)
    }

    suspend fun generateMediaSuggestions(
        niche: String,
        region: String,
        linkedPlatforms: List<String>,
        competitors: List<CompetitorInsight>,
        languageCode: String
    ): List<GeneratedMediaIdea> {
        val platformsText = linkedPlatforms.ifEmpty {
            listOf("youtube", "facebook", "threads", "x", "instagram", "tiktok")
        }.joinToString(", ")
        val competitorSummary = competitors.take(5).joinToString(" | ") {
            "${it.name} (${it.platformKey}, gap: ${it.contentGaps.take(80)})"
        }

        val prompt = buildString {
            appendLine("You are a viral content director specializing in future image and video ideas.")
            appendLine(languageInstruction(languageCode))
            appendLine("Generate exactly 5 high-performing future content suggestions mixing images, carousels, short videos, and long videos.")
            appendLine("Niche: $niche")
            appendLine("Target Region: $region")
            appendLine("Connected Platforms: $platformsText")
            if (competitorSummary.isNotBlank()) {
                appendLine("Competitor Gaps to Capitalize On: $competitorSummary")
            }
            appendLine("For each idea include a detailed visualPrompt that a creator can use to shoot or design the photo/video, a punchy hook, caption, hashtags, targetPlatform, and bestTimeLabel (HH:mm).")
        }

        val json = generateJson(prompt, suggestionsSchema, maxTokens = 6144)
        val array = json.optJSONArray("ideas") ?: return emptyList()
        val list = mutableListOf<GeneratedMediaIdea>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            list.add(
                GeneratedMediaIdea(
                    mediaType = normalizeMediaType(obj.optString("mediaType", "short_video")),
                    title = obj.optString("title", "").trim().take(140),
                    hook = obj.optString("hook", "").trim().take(300),
                    visualPrompt = obj.optString("visualPrompt", "").trim().take(1000),
                    caption = obj.optString("caption", "").trim().take(1500),
                    hashtags = obj.optString("hashtags", "").trim().take(400),
                    targetPlatform = sanitizePlatformKey(obj.optString("targetPlatform", "instagram")),
                    bestTimeLabel = obj.optString("bestTimeLabel", "19:00").trim().take(20).ifBlank { "19:00" },
                    estimatedReach = obj.optString("estimatedReach", "").trim().take(80)
                )
            )
        }
        return list.filter { it.title.isNotBlank() }
    }

    suspend fun generateWeeklySchedule(
        niche: String,
        region: String,
        linkedPlatforms: List<String>,
        languageCode: String
    ): List<GeneratedScheduleItem> {
        val activePlatforms = linkedPlatforms.ifEmpty {
            listOf("youtube", "facebook", "threads", "x", "instagram", "tiktok")
        }.distinct()

        val prompt = buildString {
            appendLine("You are a multi-platform social media scheduling manager.")
            appendLine(languageInstruction(languageCode))
            appendLine("Create a balanced 7-day publishing timeline (dayOffset from 0 to 6, 1 post per day = 7 total posts) designed for cross-posting from a source platform to all other connected platforms.")
            appendLine("Niche: $niche")
            appendLine("Target Region: $region")
            appendLine("Connected Platform Keys: ${activePlatforms.joinToString(", ")}")
            appendLine("Use exact platform keys from the list above. Provide HH:mm 24h posting time labels optimized for audience activity.")
        }

        val json = generateJson(prompt, scheduleSchema, maxTokens = 6144)
        val array = json.optJSONArray("posts") ?: return emptyList()
        val result = mutableListOf<GeneratedScheduleItem>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val targetsArr = obj.optJSONArray("targetPlatforms")
            val targets = mutableListOf<String>()
            if (targetsArr != null) {
                for (j in 0 until targetsArr.length()) {
                    val key = sanitizePlatformKey(targetsArr.optString(j, ""))
                    if (key.isNotBlank() && key !in targets) targets.add(key)
                }
            }
            val finalTargets = (if (targets.isEmpty()) activePlatforms else targets).take(20)
            result.add(
                GeneratedScheduleItem(
                    title = obj.optString("title", "").trim().take(140),
                    caption = obj.optString("caption", "").trim().take(2000),
                    mediaType = normalizeMediaType(obj.optString("mediaType", "short_video")),
                    sourcePlatform = sanitizePlatformKey(
                        obj.optString("sourcePlatform", finalTargets.firstOrNull() ?: "instagram")
                    ),
                    targetPlatforms = finalTargets,
                    dayOffset = obj.optInt("dayOffset", i).coerceIn(0, 6),
                    timeLabel = obj.optString("timeLabel", "19:00").trim().take(20).ifBlank { "19:00" }
                )
            )
        }
        return result.filter { it.title.isNotBlank() }
    }

    suspend fun adaptPostForPlatforms(
        caption: String,
        mediaType: String,
        sourcePlatform: String,
        targetPlatforms: List<String>,
        languageCode: String
    ): Map<String, String> {
        if (targetPlatforms.isEmpty()) return emptyMap()
        val prompt = buildString {
            appendLine("You are an expert cross-platform social media copywriter.")
            appendLine(languageInstruction(languageCode))
            appendLine("Adapt the following source post so it feels native on each target platform (adjust length, tone, hook, CTA, and hashtags for YouTube, Facebook, Threads, X, Instagram, TikTok, etc.).")
            appendLine("Media Type: $mediaType")
            appendLine("Source Platform: $sourcePlatform")
            appendLine("Target Platform Keys: ${targetPlatforms.joinToString(", ")}")
            appendLine("Original Post Content:")
            appendLine(caption)
        }

        val json = generateJson(prompt, adaptSchema, maxTokens = 4096)
        val array = json.optJSONArray("adaptations") ?: return emptyMap()
        val map = linkedMapOf<String, String>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val key = sanitizePlatformKey(obj.optString("platformKey", ""))
            val text = obj.optString("adaptedText", "").trim()
            if (key.isNotBlank() && text.isNotBlank()) {
                map[key] = text
            }
        }
        return map
    }
}
