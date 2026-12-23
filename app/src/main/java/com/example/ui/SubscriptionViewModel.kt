package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AccessState
import com.example.data.FreeEmailEntry
import com.example.data.ManualRequestPaymentGateway
import com.example.data.PaymentGateway
import com.example.data.SubscriptionPlan
import com.example.data.SubscriptionRepository
import com.example.data.SubscriptionRequest
import com.example.data.SubscriptionStatus
import com.example.data.UiState
import com.example.data.UserProfile
import com.example.data.evaluateAccessState
import com.example.data.isAppOwnerEmail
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
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SubscriptionViewModel(
    private val repository: SubscriptionRepository,
    private val currentUserId: String,
    private val currentUserEmail: String,
    val paymentGateway: PaymentGateway = ManualRequestPaymentGateway()
) : ViewModel() {

    val isOwner: Boolean = isAppOwnerEmail(currentUserEmail)

    private val _isSubmitting = MutableStateFlow(false)
    val isSubmitting: StateFlow<Boolean> = _isSubmitting.asStateFlow()

    private val _busyRequestId = MutableStateFlow<String?>(null)
    val busyRequestId: StateFlow<String?> = _busyRequestId.asStateFlow()

    private val _isBusyFreeEmails = MutableStateFlow(false)
    val isBusyFreeEmails: StateFlow<Boolean> = _isBusyFreeEmails.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private val _profileFlow = MutableStateFlow<UserProfile?>(null)

    val subscriptionStatus: StateFlow<SubscriptionStatus?> =
        repository.observeSubscriptionStatus(currentUserId)
            .catch { error ->
                if (error is CancellationException &&
                    generateSequence<Throwable>(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull() == null
                ) throw error
                Log.w(TAG, "Failed observing subscription status", error)
                emit(null)
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), null)

    val isWhitelistedFree: StateFlow<Boolean> =
        if (isOwner) {
            flowOf(false)
        } else {
            repository.checkIsEmailWhitelisted(currentUserEmail)
                .catch { error ->
                    if (error is CancellationException &&
                        generateSequence<Throwable>(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull() == null
                    ) throw error
                    Log.w(TAG, "Failed checking free email whitelist", error)
                    emit(false)
                }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), false)

    val accessState: StateFlow<AccessState> = combine(
        _profileFlow,
        subscriptionStatus,
        isWhitelistedFree
    ) { profile, status, whitelisted ->
        evaluateAccessState(
            email = currentUserEmail,
            profile = profile,
            subscription = status,
            isWhitelistedFree = whitelisted
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        if (isOwner) AccessState.OwnerFree else AccessState.Loading
    )

    val ownRequests: StateFlow<List<SubscriptionRequest>> =
        if (isOwner) {
            flowOf(emptyList())
        } else {
            repository.observeOwnRequests(currentUserId)
                .catch { error ->
                    if (error is CancellationException &&
                        generateSequence<Throwable>(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull() == null
                    ) throw error
                    Log.w(TAG, "Failed observing own upgrade requests", error)
                    emit(emptyList())
                }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), emptyList())

    val allRequestsForOwner: StateFlow<List<SubscriptionRequest>> =
        if (isOwner) {
            repository.observeAllRequestsForOwner()
                .catch { error ->
                    if (error is CancellationException &&
                        generateSequence<Throwable>(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull() == null
                    ) throw error
                    Log.w(TAG, "Failed observing all owner requests", error)
                    emit(emptyList())
                }
        } else {
            flowOf(emptyList())
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), emptyList())

    val freeEmailsForOwner: StateFlow<List<FreeEmailEntry>> =
        if (isOwner) {
            repository.observeFreeEmails()
                .catch { error ->
                    if (error is CancellationException &&
                        generateSequence<Throwable>(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull() == null
                    ) throw error
                    Log.w(TAG, "Failed observing free emails list", error)
                    emit(emptyList())
                }
        } else {
            flowOf(emptyList())
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), emptyList())

    fun syncProfile(profileState: UiState<UserProfile?>) {
        if (profileState is UiState.Success) {
            _profileFlow.value = profileState.data
        }
    }

    fun submitUpgradeRequest(plan: SubscriptionPlan, displayName: String, note: String, languageCode: String) {
        viewModelScope.launch {
            _isSubmitting.value = true
            val result = repository.submitUpgradeRequest(
                userId = currentUserId,
                email = currentUserEmail,
                displayName = displayName,
                plan = plan,
                note = note
            )
            _isSubmitting.value = false
            result.onSuccess {
                _messages.emit(
                    if (languageCode == "ar") {
                        "تم إرسال طلب الترقية إلى ${plan.arabicName} ($${plan.priceUsd}) ✓"
                    } else {
                        "Upgrade request sent for ${plan.englishName} ($${plan.priceUsd}) ✓"
                    }
                )
            }.onFailure { err ->
                _messages.emit(err.message ?: if (languageCode == "ar") "تعذر إرسال الطلب." else "Failed to send request.")
            }
        }
    }

    fun approveRequest(request: SubscriptionRequest, languageCode: String) {
        if (!isOwner || _busyRequestId.value != null) return
        viewModelScope.launch {
            _busyRequestId.value = request.id
            try {
                repository.approveRequest(currentUserEmail, request)
                    .onSuccess {
                        _messages.emit(
                            if (languageCode == "ar") "تم تفعيل/تمديد الاشتراك لـ ${request.email} ✓"
                            else "Subscription activated/extended for ${request.email} ✓"
                        )
                    }
                    .onFailure { err ->
                        _messages.emit(err.message ?: "Error approving request")
                    }
            } finally {
                _busyRequestId.value = null
            }
        }
    }

    fun rejectRequest(request: SubscriptionRequest, languageCode: String) {
        if (!isOwner || _busyRequestId.value != null) return
        viewModelScope.launch {
            _busyRequestId.value = request.id
            try {
                repository.rejectRequest(request)
                    .onSuccess {
                        _messages.emit(
                            if (languageCode == "ar") "تم رفض الطلب" else "Request rejected"
                        )
                    }
                    .onFailure { err ->
                        _messages.emit(err.message ?: "Error rejecting request")
                    }
            } finally {
                _busyRequestId.value = null
            }
        }
    }

    fun addFreeEmail(email: String, note: String, languageCode: String) {
        if (!isOwner || _isBusyFreeEmails.value) return
        val cleanEmail = email.trim().lowercase()
        viewModelScope.launch {
            _isBusyFreeEmails.value = true
            try {
                repository.addFreeEmail(
                    email = cleanEmail,
                    note = note,
                    addedByEmail = currentUserEmail
                ).onSuccess {
                    _messages.emit(
                        if (languageCode == "ar") "تمت إضافة $cleanEmail للقائمة المجانية ✓"
                        else "Added $cleanEmail to free whitelist ✓"
                    )
                }.onFailure { err ->
                    _messages.emit(
                        err.message ?: if (languageCode == "ar") "تعذر إضافة الإيميل." else "Failed to add email."
                    )
                }
            } finally {
                _isBusyFreeEmails.value = false
            }
        }
    }

    fun removeFreeEmail(email: String, languageCode: String) {
        if (!isOwner || _isBusyFreeEmails.value) return
        val cleanEmail = email.trim().lowercase()
        viewModelScope.launch {
            _isBusyFreeEmails.value = true
            try {
                repository.removeFreeEmail(cleanEmail)
                    .onSuccess {
                        _messages.emit(
                            if (languageCode == "ar") "تم إلغاء المجانية عن $cleanEmail"
                            else "Revoked free access for $cleanEmail"
                        )
                    }
                    .onFailure { err ->
                        _messages.emit(
                            err.message ?: if (languageCode == "ar") "تعذر إلغاء الإيميل." else "Failed to remove email."
                        )
                    }
            } finally {
                _isBusyFreeEmails.value = false
            }
        }
    }

    private companion object {
        const val TAG = "SubscriptionVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
