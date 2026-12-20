package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AnalyticsSummary
import com.example.data.LinkFilter
import com.example.data.LinkHubRepository
import com.example.data.PlatformPreset
import com.example.data.SocialLink
import com.example.data.ThemePreferences
import com.example.data.UiState
import com.example.data.UserProfile
import com.example.data.VisitEvent
import com.example.data.buildLast7DaysBuckets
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
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class EditorSheetState(
    val editingLink: SocialLink? = null,
    val preset: PlatformPreset? = null
)

class LinkHubViewModel(
    private val repository: LinkHubRepository,
    private val themePreferences: ThemePreferences,
    private val currentUserId: String
) : ViewModel() {

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedFilter = MutableStateFlow(LinkFilter.ALL)
    val selectedFilter: StateFlow<LinkFilter> = _selectedFilter.asStateFlow()

    private val _editorSheet = MutableStateFlow<EditorSheetState?>(null)
    val editorSheet: StateFlow<EditorSheetState?> = _editorSheet.asStateFlow()

    private val _isSaving = MutableStateFlow(false)
    val isSaving: StateFlow<Boolean> = _isSaving.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    val profileState: StateFlow<UiState<UserProfile?>> = repository.observeProfile(currentUserId)
        .map<UserProfile?, UiState<UserProfile?>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing profile", rootError)
            emit(UiState.Error(rootError.message ?: "تعذر تحميل بيانات الحساب"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val linksState: StateFlow<UiState<List<SocialLink>>> = repository.observeLinks(currentUserId)
        .map<List<SocialLink>, UiState<List<SocialLink>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing links", rootError)
            emit(UiState.Error(rootError.message ?: "تعذر تحميل الروابط"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val visitEventsState: StateFlow<UiState<List<VisitEvent>>> = repository.observeVisitEvents(currentUserId)
        .map<List<VisitEvent>, UiState<List<VisitEvent>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing visit events", rootError)
            emit(UiState.Error(rootError.message ?: "تعذر تحميل سجل الزيارات"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val analyticsSummary: StateFlow<AnalyticsSummary> = combine(
        linksState,
        visitEventsState,
        themePreferences.languageCodeFlow
    ) { linksUi, eventsUi, langCode ->
        val links = (linksUi as? UiState.Success)?.data.orEmpty()
        val events = (eventsUi as? UiState.Success)?.data.orEmpty()
        val buckets = buildLast7DaysBuckets(events, langCode)
        val totalFromLinks = links.sumOf { it.visitCount }
        val ranked = links.sortedByDescending { it.visitCount }
        AnalyticsSummary(
            totalVisits = totalFromLinks,
            activeCount = links.count { it.active },
            totalCount = links.size,
            topPlatform = ranked.firstOrNull { it.visitCount > 0L } ?: ranked.firstOrNull(),
            last7DaysVisits = buckets.sumOf { it.count },
            dailyBuckets = buckets,
            rankedLinks = ranked,
            recentEvents = events.take(20)
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = AnalyticsSummary()
    )

    val filteredLinks: StateFlow<List<SocialLink>> = combine(
        linksState,
        _searchQuery,
        _selectedFilter
    ) { linksUi, query, filter ->
        val all = (linksUi as? UiState.Success)?.data.orEmpty()
        val q = query.trim().lowercase()
        all.filter { link ->
            val matchesFilter = when (filter) {
                LinkFilter.ALL -> true
                LinkFilter.ACTIVE -> link.active
                LinkFilter.HIDDEN -> !link.active
                LinkFilter.CORE -> !link.customPlatform
                LinkFilter.CUSTOM -> link.customPlatform
            }
            val matchesQuery = q.isEmpty() ||
                link.title.lowercase().contains(q) ||
                link.handle.lowercase().contains(q) ||
                link.platformKey.lowercase().contains(q) ||
                link.url.lowercase().contains(q)
            matchesFilter && matchesQuery
        }.sortedWith(
            compareByDescending<SocialLink> { it.featured }.thenBy { it.sortOrder }
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = emptyList()
    )

    init {
        viewModelScope.launch {
            val localTheme = themePreferences.themeModeFlow.first()
            val result = repository.ensureUserProfile(currentUserId, localTheme)
            result.onFailure {
                _messages.emit("تعذر تهيئة بيانات الحساب السحابي، حاول مجدداً.")
            }
        }
        viewModelScope.launch {
            profileState.collect { state ->
                val remoteTheme = (state as? UiState.Success)?.data?.themeMode
                if (!remoteTheme.isNullOrBlank()) {
                    themePreferences.setThemeMode(remoteTheme)
                }
            }
        }
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setFilter(filter: LinkFilter) {
        _selectedFilter.value = filter
    }

    fun openAddSheet(preset: PlatformPreset? = null) {
        _editorSheet.value = EditorSheetState(editingLink = null, preset = preset)
    }

    fun openEditSheet(link: SocialLink) {
        _editorSheet.value = EditorSheetState(editingLink = link, preset = null)
    }

    fun dismissEditorSheet() {
        _editorSheet.value = null
    }

    fun saveLink(
        existingLink: SocialLink?,
        platformKey: String,
        title: String,
        handle: String,
        url: String,
        subtitle: String,
        colorHex: String,
        customPlatform: Boolean,
        active: Boolean,
        featured: Boolean
    ) {
        val currentLinks = (linksState.value as? UiState.Success)?.data.orEmpty()
        val sortOrder = existingLink?.sortOrder ?: ((currentLinks.maxOfOrNull { it.sortOrder } ?: -1L) + 1L)
        viewModelScope.launch {
            _isSaving.value = true
            val result = repository.saveLink(
                userId = currentUserId,
                existingLinkId = existingLink?.id,
                platformKey = platformKey,
                title = title,
                handle = handle,
                url = url,
                subtitle = subtitle,
                colorHex = colorHex,
                customPlatform = customPlatform,
                active = active,
                featured = featured,
                sortOrder = sortOrder
            )
            _isSaving.value = false
            result.onSuccess {
                _editorSheet.value = null
                _messages.emit(if (existingLink == null) "تمت إضافة المنصة بنجاح ✓" else "تم تحديث المنصة بنجاح ✓")
            }.onFailure { err ->
                _messages.emit(err.message ?: "تعذر حفظ المنصة، تحقق من البيانات.")
            }
        }
    }

    fun toggleActive(link: SocialLink) {
        viewModelScope.launch {
            val result = repository.toggleActive(currentUserId, link.id, !link.active)
            result.onSuccess {
                _messages.emit(if (!link.active) "تم تفعيل ${link.title} على الرابط الموحد" else "تم إخفاء ${link.title} من الرابط الموحد")
            }.onFailure {
                _messages.emit("تعذر تحديث حالة المنصة.")
            }
        }
    }

    fun toggleFeatured(link: SocialLink) {
        viewModelScope.launch {
            val result = repository.toggleFeatured(currentUserId, link.id, !link.featured)
            result.onSuccess {
                _messages.emit(if (!link.featured) "تم تثبيت ${link.title} في الأعلى" else "تم إلغاء تثبيت ${link.title}")
            }.onFailure {
                _messages.emit("تعذر تغيير التثبيت.")
            }
        }
    }

    fun moveLink(link: SocialLink, moveUp: Boolean) {
        val current = filteredLinks.value
        val idx = current.indexOfFirst { it.id == link.id }
        if (idx == -1) return
        val targetIdx = if (moveUp) idx - 1 else idx + 1
        if (targetIdx !in current.indices) return
        val other = current[targetIdx]
        if (link.featured != other.featured) {
            viewModelScope.launch {
                _messages.emit("المنصات المثبتة تظهر أولاً دائماً.")
            }
            return
        }
        viewModelScope.launch {
            repository.swapLinkOrder(currentUserId, link, other).onFailure {
                _messages.emit("تعذر إعادة ترتيب المنصات.")
            }
        }
    }

    fun deleteLink(link: SocialLink) {
        viewModelScope.launch {
            repository.deleteLink(currentUserId, link.id)
                .onSuccess {
                    _messages.emit("تم حذف ${link.title}")
                }
                .onFailure {
                    _messages.emit("تعذر حذف المنصة.")
                }
        }
    }

    fun recordVisit(link: SocialLink, source: String = "hub_tap") {
        viewModelScope.launch {
            repository.recordVisit(currentUserId, link, source).onFailure {
                Log.w(TAG, "Failed to record visit for ${link.id}", it)
            }
        }
    }

    fun resetAnalytics() {
        val currentLinks = (linksState.value as? UiState.Success)?.data.orEmpty()
        viewModelScope.launch {
            repository.resetAnalytics(currentUserId, currentLinks)
                .onSuccess {
                    _messages.emit("تم تصفير إحصائيات الزيارات بنجاح")
                }
                .onFailure {
                    _messages.emit("تعذر تصفير الإحصائيات.")
                }
        }
    }

    fun updateProfile(displayName: String, hubHandle: String, bio: String) {
        viewModelScope.launch {
            _isSaving.value = true
            val result = repository.updateProfile(currentUserId, displayName, hubHandle, bio)
            _isSaving.value = false
            result.onSuccess {
                _messages.emit("تم تحديث بيانات الرابط الموحد ✓")
            }.onFailure { err ->
                _messages.emit(err.message ?: "تعذر حفظ البيانات.")
            }
        }
    }

    fun updateThemeMode(mode: String) {
        viewModelScope.launch {
            themePreferences.setThemeMode(mode)
            repository.updateThemeMode(currentUserId, mode).onFailure {
                Log.w(TAG, "Failed to sync theme mode", it)
            }
        }
    }

    fun notifyMessage(message: String) {
        viewModelScope.launch {
            _messages.emit(message)
        }
    }

    private companion object {
        const val TAG = "LinkHubVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
