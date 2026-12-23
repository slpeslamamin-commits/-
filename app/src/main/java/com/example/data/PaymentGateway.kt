package com.example.data

/**
 * Result of a subscription purchase or restore attempt via a [PaymentGateway].
 */
sealed interface PaymentResult {
    data class Success(val purchaseToken: String, val plan: SubscriptionPlan) : PaymentResult
    data object PendingManualApproval : PaymentResult
    data object Cancelled : PaymentResult
    data class Unavailable(val reason: String) : PaymentResult
    data class Error(val message: String) : PaymentResult
}

/**
 * Decoupled billing contract so Google Play Billing can be plugged in later
 * without rewriting PaywallScreen or SubscriptionViewModel.
 */
interface PaymentGateway {
    val isAutomatedBillingAvailable: Boolean

    suspend fun launchSubscriptionPurchase(
        userId: String,
        userEmail: String,
        plan: SubscriptionPlan
    ): PaymentResult

    suspend fun restorePurchases(userId: String): PaymentResult
}

/**
 * Default stub used while activation requests are confirmed manually by the app owner.
 */
class ManualRequestPaymentGateway : PaymentGateway {
    override val isAutomatedBillingAvailable: Boolean = false

    override suspend fun launchSubscriptionPurchase(
        userId: String,
        userEmail: String,
        plan: SubscriptionPlan
    ): PaymentResult = PaymentResult.PendingManualApproval

    override suspend fun restorePurchases(userId: String): PaymentResult =
        PaymentResult.Unavailable("Manual approval mode is active.")
}
