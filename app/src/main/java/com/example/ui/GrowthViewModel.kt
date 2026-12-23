package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.GrowthAiService
import com.example.data.AutomationConfig
import com.example.data.CompetitorInsight
import com.example.data.ContentSuggestion
import com.example.data.GeneratedMediaIdea
import com.example.data.GrowthRepository
import com.example.data.ScheduledPost
import com.example.data.SocialLink
import com.example.data.UiState
import com.example.data.dayKeyWithOffset
import com.example.data.sanitizePlatformKey
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class GrowthViewModel(
    private val repository: GrowthRepository,
    private val aiService: GrowthAiService,
    private val currentUserId: String
) : ViewModel() {

    private val _isAnalyzingCompetitor = MutableStateFlow(false)
    val isAnalyzingCompetitor: StateFlow<Boolean> = _isAnalyzingCompetitor.asStateFlow()

    private val _isDiscoveringCompetitors = MutableStateFlow(false)
    val isDiscoveringCompetitors: StateFlow<Boolean> = _isDiscoveringCompetitors.asStateFlow()

    private val _isGeneratingIdeas = MutableStateFlow(false)
    val isGeneratingIdeas: StateFlow<Boolean> = _isGeneratingIdeas.asStateFlow()

    private val _isGeneratingSchedule = MutableStateFlow(false)
    val isGeneratingSchedule: StateFlow<Boolean> = _isGeneratingSchedule.asStateFlow()

    private val _isAdaptingPost = MutableStateFlow(false)
    val isAdaptingPost: StateFlow<Boolean> = _isAdaptingPost.asStateFlow()

    private val _isSendingWebhook = MutableStateFlow(false)
    val isSendingWebhook: StateFlow<Boolean> = _isSendingWebhook.asStateFlow()

    private val _adaptedCaptions = MutableStateFlow<Map<String, String>>(emptyMap())
    val adaptedCaptions: StateFlow<Map<String, String>> = _adaptedCaptions.asStateFlow()

    private val _aiError = MutableStateFlow<String?>(null)
    val aiError: StateFlow<String?> = _aiError.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    val competitorsState: StateFlow<UiState<List<CompetitorInsight>>> =
        repository.observeCompetitors(currentUserId)
            .map<List<CompetitorInsight>, UiState<List<CompetitorInsight>>> { UiState.Success(it) }
            .catch { error -> handleFlowError(error, "competitors") { emit(UiState.Error(it)) } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), UiState.Loading)

    val suggestionsState: StateFlow<UiState<List<ContentSuggestion>>> =
        repository.observeSuggestions(currentUserId)
            .map<List<ContentSuggestion>, UiState<List<ContentSuggestion>>> { UiState.Success(it) }
            .catch { error -> handleFlowError(error, "suggestions") { emit(UiState.Error(it)) } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), UiState.Loading)

    val scheduledPostsState: StateFlow<UiState<List<ScheduledPost>>> =
        repository.observeScheduledPosts(currentUserId)
            .map<List<ScheduledPost>, UiState<List<ScheduledPost>>> { UiState.Success(it) }
            .catch { error -> handleFlowError(error, "scheduledPosts") { emit(UiState.Error(it)) } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), UiState.Loading)

    val automationConfigState: StateFlow<UiState<AutomationConfig?>> =
        repository.observeAutomationConfig(currentUserId)
            .map<AutomationConfig?, UiState<AutomationConfig?>> { UiState.Success(it) }
            .catch { error -> handleFlowError(error, "automationConfig") { emit(UiState.Error(it)) } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), UiState.Loading)

    private suspend inline fun handleFlowError(
        error: Throwable,
        tag: String,
        emitError: (String) -> Unit
    ) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val root = firestoreError ?: error
        Log.w(TAG, "Error observing $tag", root)
        emitError(root.message ?: "Error loading data")
    }

    fun clearAiError() {
        _aiError.value = null
    }

    fun clearAdaptedCaptions() {
        _adaptedCaptions.value = emptyMap()
    }

    fun analyzeCompetitor(
        name: String,
        platformKey: String,
        region: String,
        niche: String,
        handle: String,
        languageCode: String
    ) {
        if (name.isBlank() || niche.isBlank()) return
        viewModelScope.launch {
            _isAnalyzingCompetitor.value = true
            _aiError.value = null
            try {
                val analysis = aiService.analyzeCompetitor(
                    name = name,
                    platformKey = platformKey,
                    region = region.ifBlank { "Global" },
                    niche = niche,
                    handle = handle,
                    languageCode = languageCode
                )
                repository.saveCompetitor(
                    userId = currentUserId,
                    name = name,
                    platformKey = platformKey,
                    region = region.ifBlank { "Global" },
                    niche = niche,
                    handle = handle,
                    analysis = analysis
                ).onSuccess {
                    _messages.emit(if (languageCode == "ar") "تم تحليل المنافس وحفظ النتائج ✓" else "Competitor analyzed and saved ✓")
                }.onFailure { err ->
                    _aiError.value = err.message
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Competitor analysis failed", e)
                _aiError.value = e.message ?: if (languageCode == "ar") "تعذر إكمال التحليل بالذكاء الاصطناعي." else "AI analysis failed."
            } finally {
                _isAnalyzingCompetitor.value = false
            }
        }
    }

    fun deleteCompetitor(competitorId: String) {
        viewModelScope.launch {
            repository.deleteCompetitor(currentUserId, competitorId)
        }
    }

    fun autoDiscoverCompetitors(
        nicheInput: String,
        profileBio: String,
        profileName: String,
        userLinks: List<SocialLink>,
        platformKey: String,
        region: String,
        languageCode: String
    ) {
        val isArabic = languageCode.lowercase() == "ar"
        val inferredFromLinks = userLinks
            .filter { it.active }
            .mapNotNull { it.subtitle.takeIf { s -> s.isNotBlank() } ?: it.title.takeIf { t -> t.isNotBlank() } }
            .distinct()
            .take(3)
            .joinToString(" / ")

        val effectiveNiche = when {
            nicheInput.isNotBlank() -> nicheInput.trim()
            profileBio.isNotBlank() -> profileBio.trim().take(80)
            inferredFromLinks.isNotBlank() -> inferredFromLinks.take(80)
            else -> ""
        }

        if (effectiveNiche.isBlank()) {
            val msg = if (isArabic) {
                "أدخل المجال/التخصص أو أضف نبذة وروابط في حسابك للاكتشاف التلقائي."
            } else {
                "Enter a niche or add a bio/connected links in your account first."
            }
            _aiError.value = msg
            viewModelScope.launch { _messages.emit(msg) }
            return
        }

        val linksSummary = buildString {
            if (profileName.isNotBlank()) appendLine("Profile Name: ${profileName.trim().take(80)}")
            if (profileBio.isNotBlank()) appendLine("Bio: ${profileBio.trim().take(280)}")
            val activeLinks = userLinks.filter { it.active }.take(10)
            if (activeLinks.isNotEmpty()) {
                appendLine("Connected Links:")
                activeLinks.forEach { link ->
                    val desc = listOfNotNull(
                        link.title.takeIf { it.isNotBlank() },
                        link.handle.takeIf { it.isNotBlank() },
                        link.subtitle.takeIf { it.isNotBlank() }
                    ).joinToString(" - ")
                    appendLine("* ${link.platformKey}: $desc")
                }
            }
        }.trim()

        viewModelScope.launch {
            _isDiscoveringCompetitors.value = true
            _aiError.value = null
            try {
                val discovered = aiService.autoDiscoverCompetitors(
                    niche = effectiveNiche,
                    platform = platformKey,
                    targetMarket = region.ifBlank { "Global" },
                    userLinksSummary = linksSummary,
                    languageCode = languageCode
                )
                if (discovered.isEmpty()) {
                    val emptyMsg = if (isArabic) {
                        "لم يتم العثور على اقتراحات، جرّب توضيح المجال أكثر."
                    } else {
                        "No competitor benchmarks returned. Try refining your niche."
                    }
                    _aiError.value = emptyMsg
                    _messages.emit(emptyMsg)
                } else {
                    repository.saveCompetitors(currentUserId, discovered)
                        .onSuccess {
                            _messages.emit(
                                if (isArabic) "تم اكتشاف وتحليل ${discovered.size} منافسين استراتيجيين وحفظهم ✓"
                                else "Discovered & analyzed ${discovered.size} strategic competitors ✓"
                            )
                        }
                        .onFailure { err ->
                            val errMsg = err.message ?: if (isArabic) "تعذر حفظ النتائج." else "Could not save results."
                            _aiError.value = errMsg
                            _messages.emit(errMsg)
                        }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Auto-discover competitors failed", e)
                val errMsg = e.message ?: if (isArabic) {
                    "تعذر اكتشاف المنافسين بالذكاء الاصطناعي."
                } else {
                    "AI competitor discovery failed."
                }
                _aiError.value = errMsg
                _messages.emit(errMsg)
            } finally {
                _isDiscoveringCompetitors.value = false
            }
        }
    }

    fun convertCompetitorToIdea(competitor: CompetitorInsight, languageCode: String) {
        val isArabic = languageCode.lowercase() == "ar"
        val extractedTime = Regex("\\b([01]?\\d|2[0-3]):[0-5]\\d\\b")
            .find(competitor.postingFrequency)?.value ?: "19:00"
        val platformKey = sanitizePlatformKey(competitor.platformKey)
        val ideaTitle = if (isArabic) {
            "فكرة متفوقة على: ${competitor.name}".take(140)
        } else {
            "Outperform angle: ${competitor.name}".take(140)
        }
        val ideaCaption = buildString {
            if (competitor.strengths.isNotBlank()) appendLine(competitor.strengths)
            if (competitor.recommendedStrategy.isNotBlank()) appendLine(competitor.recommendedStrategy)
        }.trim().take(1500)
        val ideaPrompt = competitor.contentGaps.ifBlank { competitor.recommendedStrategy }.take(1000)
        val tagNiche = competitor.niche.replace(Regex("[^\\p{L}\\p{N}]"), "").take(24)
        val hashtags = listOfNotNull(
            tagNiche.takeIf { it.isNotBlank() }?.let { "#$it" },
            "#$platformKey",
            "#ContentGrowth"
        ).joinToString(" ").take(400)

        val idea = GeneratedMediaIdea(
            mediaType = if (platformKey == "youtube") "long_video" else "short_video",
            title = ideaTitle,
            hook = competitor.viralHooks.take(300),
            visualPrompt = ideaPrompt,
            caption = ideaCaption,
            hashtags = hashtags,
            targetPlatform = platformKey,
            bestTimeLabel = extractedTime,
            estimatedReach = if (isArabic) "استراتيجية AI" else "AI Strategy"
        )

        viewModelScope.launch {
            repository.saveSuggestions(currentUserId, listOf(idea))
                .onSuccess {
                    _messages.emit(
                        if (isArabic) "تم تحويل التحليل إلى فكرة في قسم الأفكار ✓"
                        else "Sent to Ideas tab ✓"
                    )
                }
                .onFailure { err ->
                    val msg = err.message ?: if (isArabic) "تعذر حفظ الفكرة." else "Could not save idea."
                    _aiError.value = msg
                    _messages.emit(msg)
                }
        }
    }

    fun generateMediaSuggestions(
        niche: String,
        region: String,
        linkedPlatforms: List<String>,
        languageCode: String
    ) {
        if (niche.isBlank()) return
        val competitors = (competitorsState.value as? UiState.Success)?.data.orEmpty()
        viewModelScope.launch {
            _isGeneratingIdeas.value = true
            _aiError.value = null
            try {
                val ideas = aiService.generateMediaSuggestions(
                    niche = niche,
                    region = region.ifBlank { "Global" },
                    linkedPlatforms = linkedPlatforms,
                    competitors = competitors,
                    languageCode = languageCode
                )
                if (ideas.isNotEmpty()) {
                    repository.saveSuggestions(currentUserId, ideas)
                        .onSuccess {
                            _messages.emit(if (languageCode == "ar") "تم توليد ${ideas.size} أفكار للصور والفيديو ✓" else "Generated ${ideas.size} image & video ideas ✓")
                        }
                        .onFailure { _aiError.value = it.message }
                } else {
                    _aiError.value = if (languageCode == "ar") "لم يتم إرجاع اقتراحات، حاول مجدداً." else "No ideas returned. Try again."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Idea generation failed", e)
                _aiError.value = e.message ?: if (languageCode == "ar") "تعذر توليد الأفكار." else "Could not generate ideas."
            } finally {
                _isGeneratingIdeas.value = false
            }
        }
    }

    fun scheduleSuggestion(
        suggestion: ContentSuggestion,
        allPlatforms: List<String>,
        dayOffset: Int = 1,
        languageCode: String
    ) {
        viewModelScope.launch {
            val targets = (allPlatforms + suggestion.targetPlatform).distinct().take(20)
            val result = repository.saveScheduledPost(
                userId = currentUserId,
                title = suggestion.title,
                caption = buildString {
                    if (suggestion.hook.isNotBlank()) appendLine(suggestion.hook)
                    if (suggestion.caption.isNotBlank()) appendLine(suggestion.caption)
                    if (suggestion.hashtags.isNotBlank()) append(suggestion.hashtags)
                }.trim(),
                mediaType = suggestion.mediaType,
                mediaUri = "",
                sourcePlatform = suggestion.targetPlatform,
                targetPlatforms = targets,
                adaptedCaptions = emptyMap(),
                scheduledDateKey = dayKeyWithOffset(dayOffset),
                scheduledTimeLabel = suggestion.bestTimeLabel.ifBlank { "19:00" },
                status = "scheduled"
            )
            result.onSuccess {
                repository.markSuggestionScheduled(currentUserId, suggestion.id)
                _messages.emit(if (languageCode == "ar") "تمت جدولة الفكرة لجميع المنصات ✓" else "Scheduled across platforms ✓")
            }.onFailure {
                _messages.emit(it.message ?: "Error scheduling post")
            }
        }
    }

    fun deleteSuggestion(suggestionId: String) {
        viewModelScope.launch {
            repository.deleteSuggestion(currentUserId, suggestionId)
        }
    }

    fun generateWeeklySchedule(
        niche: String,
        region: String,
        linkedPlatforms: List<String>,
        languageCode: String
    ) {
        if (niche.isBlank()) return
        viewModelScope.launch {
            _isGeneratingSchedule.value = true
            _aiError.value = null
            try {
                val items = aiService.generateWeeklySchedule(
                    niche = niche,
                    region = region.ifBlank { "Global" },
                    linkedPlatforms = linkedPlatforms,
                    languageCode = languageCode
                )
                if (items.isNotEmpty()) {
                    repository.saveGeneratedSchedule(currentUserId, items)
                        .onSuccess {
                            _messages.emit(if (languageCode == "ar") "تم إنشاء جدول نشر أسبوعي (${items.size} منشورات) ✓" else "Weekly schedule created (${items.size} posts) ✓")
                        }
                        .onFailure { _aiError.value = it.message }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Schedule generation failed", e)
                _aiError.value = e.message ?: if (languageCode == "ar") "تعذر إنشاء الجدول." else "Could not generate schedule."
            } finally {
                _isGeneratingSchedule.value = false
            }
        }
    }

    fun addManualScheduledPost(
        title: String,
        caption: String,
        mediaType: String,
        mediaUri: String,
        sourcePlatform: String,
        targetPlatforms: List<String>,
        dateKey: String,
        timeLabel: String,
        languageCode: String,
        autoSendWebhook: Boolean = false
    ) {
        viewModelScope.launch {
            val adapted = _adaptedCaptions.value
            val result = repository.saveScheduledPost(
                userId = currentUserId,
                title = title,
                caption = caption,
                mediaType = mediaType,
                mediaUri = mediaUri,
                sourcePlatform = sourcePlatform,
                targetPlatforms = targetPlatforms,
                adaptedCaptions = adapted,
                scheduledDateKey = dateKey,
                scheduledTimeLabel = timeLabel,
                status = "ready"
            )
            result.onSuccess { postId ->
                _messages.emit(if (languageCode == "ar") "تم حفظ المنشور وتجهيزه للنشر على كل المنصات ✓" else "Saved & queued across connected platforms ✓")
                val webhookUrl = (automationConfigState.value as? UiState.Success)?.data?.webhookUrl.orEmpty()
                if (autoSendWebhook && webhookUrl.isNotBlank()) {
                    sendWebhookForPost(
                        postId = postId,
                        webhookUrl = webhookUrl,
                        title = title,
                        caption = caption,
                        mediaType = mediaType,
                        sourcePlatform = sourcePlatform,
                        targetPlatforms = targetPlatforms,
                        adapted = adapted,
                        dateKey = dateKey,
                        timeLabel = timeLabel,
                        languageCode = languageCode
                    )
                }
            }.onFailure { err ->
                _messages.emit(err.message ?: "Error saving post")
            }
        }
    }

    fun adaptPostForPlatforms(
        caption: String,
        mediaType: String,
        sourcePlatform: String,
        targetPlatforms: List<String>,
        languageCode: String
    ) {
        if (caption.isBlank() || targetPlatforms.isEmpty()) return
        viewModelScope.launch {
            _isAdaptingPost.value = true
            _aiError.value = null
            try {
                val map = aiService.adaptPostForPlatforms(
                    caption = caption,
                    mediaType = mediaType,
                    sourcePlatform = sourcePlatform,
                    targetPlatforms = targetPlatforms,
                    languageCode = languageCode
                )
                _adaptedCaptions.value = map
                _messages.emit(if (languageCode == "ar") "تم تكييف النص لكل المنصات المتصلة ✓" else "Adapted post for all selected platforms ✓")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Adaptation failed", e)
                _aiError.value = e.message ?: if (languageCode == "ar") "تعذر تكييف النص." else "Adaptation failed."
            } finally {
                _isAdaptingPost.value = false
            }
        }
    }

    fun sendWebhookForPost(
        postId: String,
        webhookUrl: String,
        title: String,
        caption: String,
        mediaType: String,
        sourcePlatform: String,
        targetPlatforms: List<String>,
        adapted: Map<String, String>,
        dateKey: String,
        timeLabel: String,
        languageCode: String
    ) {
        viewModelScope.launch {
            _isSendingWebhook.value = true
            val result = repository.sendCrossPostWebhook(
                webhookUrl = webhookUrl,
                title = title,
                caption = caption,
                mediaType = mediaType,
                sourcePlatform = sourcePlatform,
                targetPlatforms = targetPlatforms,
                adaptedCaptions = adapted,
                scheduledDateKey = dateKey,
                scheduledTimeLabel = timeLabel
            )
            _isSendingWebhook.value = false
            result.onSuccess { code ->
                repository.markWebhookSent(currentUserId, postId)
                _messages.emit(
                    if (languageCode == "ar") "تم إرسال المنشور للربط التلقائي (HTTP $code) ✓"
                    else "Dispatched to automation webhook (HTTP $code) ✓"
                )
            }.onFailure { err ->
                _messages.emit(err.message ?: "Webhook failed")
            }
        }
    }

    fun updatePostStatus(postId: String, status: String) {
        viewModelScope.launch {
            repository.updatePostStatus(currentUserId, postId, status)
        }
    }

    fun markPlatformPublished(post: ScheduledPost, platformKey: String) {
        viewModelScope.launch {
            repository.markPlatformPublished(currentUserId, post, platformKey)
        }
    }

    fun deleteScheduledPost(postId: String) {
        viewModelScope.launch {
            repository.deleteScheduledPost(currentUserId, postId)
        }
    }

    fun saveAutomationConfig(
        autoCrossPost: Boolean,
        webhookUrl: String,
        defaultRegion: String,
        defaultNiche: String,
        targetPlatforms: List<String>,
        languageCode: String
    ) {
        viewModelScope.launch {
            repository.saveAutomationConfig(
                userId = currentUserId,
                autoCrossPost = autoCrossPost,
                webhookUrl = webhookUrl,
                defaultRegion = defaultRegion,
                defaultNiche = defaultNiche,
                targetPlatforms = targetPlatforms
            ).onSuccess {
                _messages.emit(if (languageCode == "ar") "تم حفظ إعدادات النشر التلقائي ✓" else "Automation settings saved ✓")
            }.onFailure { err ->
                _messages.emit(err.message ?: "Error saving settings")
            }
        }
    }

    private companion object {
        const val TAG = "GrowthVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
