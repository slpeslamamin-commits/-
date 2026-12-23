package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import java.util.Date
import java.util.concurrent.TimeUnit

const val OWNER_FREE_EMAIL = "slpeslamamin@gmail.com"
const val TRIAL_DURATION_DAYS = 3L
val TRIAL_DURATION_MILLIS = TimeUnit.DAYS.toMillis(TRIAL_DURATION_DAYS)

enum class SubscriptionPlan(
    val key: String,
    val priceUsd: Int,
    val durationDays: Long,
    val arabicName: String,
    val englishName: String,
    val arabicPeriod: String,
    val englishPeriod: String,
    val arabicBadge: String? = null,
    val englishBadge: String? = null
) {
    WEEKLY(
        key = "weekly",
        priceUsd = 5,
        durationDays = 7L,
        arabicName = "الخطة الأسبوعية",
        englishName = "Weekly Plan",
        arabicPeriod = "كل أسبوع",
        englishPeriod = "per week"
    ),
    MONTHLY(
        key = "monthly",
        priceUsd = 15,
        durationDays = 30L,
        arabicName = "الخطة الشهرية",
        englishName = "Monthly Plan",
        arabicPeriod = "كل شهر",
        englishPeriod = "per month",
        arabicBadge = "الأكثر طلباً",
        englishBadge = "Most Popular"
    ),
    YEARLY(
        key = "yearly",
        priceUsd = 120,
        durationDays = 365L,
        arabicName = "الخطة السنوية",
        englishName = "Yearly Plan",
        arabicPeriod = "كل سنة",
        englishPeriod = "per year",
        arabicBadge = "وفر 60$ سنوياً",
        englishBadge = "Save $60/yr"
    );

    companion object {
        fun fromKey(key: String): SubscriptionPlan? =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) }
    }
}

@Keep
@IgnoreExtraProperties
data class SubscriptionStatus(
    @DocumentId val id: String = "",
    val userId: String = "",
    val planTier: String = "",
    val priceUsd: Long = 0L,
    val activatedAt: Timestamp? = null,
    val expiresAt: Timestamp? = null,
    val activatedByEmail: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SubscriptionRequest(
    @DocumentId val id: String = "",
    val userId: String = "",
    val email: String = "",
    val displayName: String = "",
    val requestedPlan: String = "monthly",
    val priceUsd: Long = 15L,
    val status: String = "pending",
    val note: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FreeEmailEntry(
    @DocumentId val id: String = "",
    val email: String = "",
    val addedByEmail: String = "",
    val note: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

sealed interface AccessState {
    data object Loading : AccessState
    data object OwnerFree : AccessState
    data object LifetimeFree : AccessState
    data class ActivePaid(
        val plan: SubscriptionPlan,
        val expiresAtMillis: Long,
        val remainingDays: Long
    ) : AccessState
    data class TrialActive(
        val trialEndsAtMillis: Long,
        val remainingHours: Long,
        val remainingDays: Long
    ) : AccessState
    data class TrialExpired(
        val expiredAtMillis: Long
    ) : AccessState
}

fun isAppOwnerEmail(email: String): Boolean =
    email.trim().equals(OWNER_FREE_EMAIL, ignoreCase = true)

fun evaluateAccessState(
    email: String,
    profile: UserProfile?,
    subscription: SubscriptionStatus?,
    nowMillis: Long = System.currentTimeMillis(),
    isWhitelistedFree: Boolean = false
): AccessState {
    if (isAppOwnerEmail(email)) {
        return AccessState.OwnerFree
    }
    if (isWhitelistedFree) {
        return AccessState.LifetimeFree
    }
    if (profile == null) {
        return AccessState.Loading
    }
    val subExpiry = subscription?.expiresAt?.toDate()?.time
    if (subscription != null && subExpiry != null && subExpiry > nowMillis) {
        val plan = SubscriptionPlan.fromKey(subscription.planTier) ?: SubscriptionPlan.MONTHLY
        val daysLeft = ((subExpiry - nowMillis) / TimeUnit.DAYS.toMillis(1)).coerceAtLeast(0L) + 1L
        return AccessState.ActivePaid(
            plan = plan,
            expiresAtMillis = subExpiry,
            remainingDays = daysLeft
        )
    }
    val createdMillis = profile.createdAt?.toDate()?.time ?: nowMillis
    val trialEnd = createdMillis + TRIAL_DURATION_MILLIS
    return if (nowMillis < trialEnd) {
        val diff = (trialEnd - nowMillis).coerceAtLeast(0L)
        val hoursLeft = TimeUnit.MILLISECONDS.toHours(diff).coerceAtLeast(1L)
        val daysLeft = TimeUnit.MILLISECONDS.toDays(diff)
        AccessState.TrialActive(
            trialEndsAtMillis = trialEnd,
            remainingHours = hoursLeft,
            remainingDays = daysLeft
        )
    } else {
        AccessState.TrialExpired(expiredAtMillis = trialEnd)
    }
}

fun timestampDaysFromNow(days: Long): Timestamp {
    val millis = System.currentTimeMillis() + TimeUnit.DAYS.toMillis(days)
    return Timestamp(Date(millis))
}
