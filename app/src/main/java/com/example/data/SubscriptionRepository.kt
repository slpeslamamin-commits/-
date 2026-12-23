package com.example.data

import com.google.firebase.firestore.DocumentSnapshot.ServerTimestampBehavior
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class SubscriptionRepository(
    private val db: FirebaseFirestore
) {
    private fun statusDoc(userId: String) =
        db.collection("users").document(userId).collection("subscription").document("status")

    private fun requestsCol() = db.collection("subscriptionRequests")

    private fun freeEmailsCol() = db.collection("freeEmails")

    fun observeSubscriptionStatus(userId: String): Flow<SubscriptionStatus?> =
        statusDoc(userId)
            .snapshots()
            .map { snapshot ->
                if (snapshot.exists()) {
                    snapshot.toObject(SubscriptionStatus::class.java, ServerTimestampBehavior.ESTIMATE)
                } else {
                    null
                }
            }

    fun observeOwnRequests(userId: String): Flow<List<SubscriptionRequest>> =
        requestsCol()
            .whereEqualTo("userId", userId)
            .limit(20)
            .snapshots()
            .map { snapshot ->
                snapshot.documents.mapNotNull { doc ->
                    doc.toObject(SubscriptionRequest::class.java, ServerTimestampBehavior.ESTIMATE)
                }.sortedByDescending {
                    it.updatedAt?.toDate()?.time ?: it.createdAt?.toDate()?.time ?: 0L
                }
            }

    fun observeAllRequestsForOwner(): Flow<List<SubscriptionRequest>> =
        requestsCol()
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(100)
            .snapshots()
            .map { snapshot ->
                snapshot.documents.mapNotNull { doc ->
                    doc.toObject(SubscriptionRequest::class.java, ServerTimestampBehavior.ESTIMATE)
                }
            }

    suspend fun submitUpgradeRequest(
        userId: String,
        email: String,
        displayName: String,
        plan: SubscriptionPlan,
        note: String = ""
    ): Result<Unit> {
        val cleanUid = userId.trim()
        val cleanEmail = email.trim().take(200)
        if (cleanUid.isEmpty()) {
            return Result.failure(IllegalArgumentException("يجب تسجيل الدخول أولاً."))
        }
        if (cleanEmail.isEmpty()) {
            return Result.failure(IllegalArgumentException("البريد الإلكتروني مطلوب لإرسال طلب التفعيل."))
        }
        val requestId = pendingRequestId(cleanUid)
        val requestRef = requestsCol().document(requestId)
        val data = hashMapOf(
            "userId" to cleanUid,
            "email" to cleanEmail,
            "displayName" to displayName.trim().take(80).ifBlank { "User" },
            "requestedPlan" to plan.key,
            "priceUsd" to plan.priceUsd,
            "status" to "pending",
            "note" to note.trim().take(300),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        return try {
            // Atomic check prevents duplicate pending requests under double-taps or multiple devices.
            // Re-submission is allowed only after a previous request has been approved or rejected.
            db.runTransaction { transaction ->
                val existing = transaction.get(requestRef)
                if (existing.exists() && existing.getString("status") == "pending") {
                    throw IllegalStateException("لديك طلب تفعيل قيد المراجعة بالفعل.")
                }
                transaction.set(requestRef, data)
                null
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "subscriptionRequests/$requestId")
            Result.failure(e)
        }
    }

    /**
     * Owner-only (slpeslamamin@gmail.com): Approves a request and writes the active
     * subscription period directly into the user's protected subscription document.
     */
    suspend fun approveRequest(
        ownerEmail: String,
        request: SubscriptionRequest
    ): Result<Unit> {
        val requestId = request.id.ifBlank { pendingRequestId(request.userId) }
        return try {
            require(request.userId.isNotBlank()) { "معرف المستخدم غير صالح." }
            val plan = SubscriptionPlan.fromKey(request.requestedPlan) ?: SubscriptionPlan.MONTHLY
            val statusRef = statusDoc(request.userId)
            val requestRef = requestsCol().document(requestId)

            // Preserve any remaining active paid days when renewing or upgrading
            val nowMillis = System.currentTimeMillis()
            val existingExpiryMillis = runCatching {
                statusRef.get().await().getTimestamp("expiresAt")?.toDate()?.time
            }.getOrNull() ?: 0L
            val baseMillis = maxOf(nowMillis, existingExpiryMillis)
            val newExpiryTimestamp = com.google.firebase.Timestamp(
                java.util.Date(baseMillis + java.util.concurrent.TimeUnit.DAYS.toMillis(plan.durationDays))
            )

            val batch = db.batch()
            batch.set(
                statusRef,
                mapOf(
                    "userId" to request.userId,
                    "planTier" to plan.key,
                    "priceUsd" to plan.priceUsd,
                    "activatedAt" to FieldValue.serverTimestamp(),
                    "expiresAt" to newExpiryTimestamp,
                    "activatedByEmail" to ownerEmail.trim().take(200),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                requestRef,
                mapOf(
                    "status" to "approved",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "subscriptionRequests/${request.id}")
            Result.failure(e)
        }
    }

    suspend fun rejectRequest(request: SubscriptionRequest): Result<Unit> {
        val requestId = request.id.ifBlank { pendingRequestId(request.userId) }
        return try {
            require(request.userId.isNotBlank()) { "معرف المستخدم غير صالح." }
            requestsCol().document(requestId).update(
                mapOf(
                    "status" to "rejected",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "subscriptionRequests/$requestId")
            Result.failure(e)
        }
    }

    /**
     * Owner-only (guarded by firestore.rules): Streams all whitelisted free emails.
     */
    fun observeFreeEmails(): Flow<List<FreeEmailEntry>> =
        freeEmailsCol()
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(200)
            .snapshots()
            .map { snapshot ->
                snapshot.documents.mapNotNull { doc ->
                    doc.toObject(FreeEmailEntry::class.java, ServerTimestampBehavior.ESTIMATE)
                }
            }

    /**
     * Checks whether the signed-in user's own email is present in /freeEmails/{lowercaseEmail}.
     */
    fun checkIsEmailWhitelisted(email: String): Flow<Boolean> {
        val cleanEmail = email.trim().lowercase()
        if (cleanEmail.isBlank() || !FREE_EMAIL_REGEX.matches(cleanEmail)) {
            return flowOf(false)
        }
        return freeEmailsCol()
            .document(cleanEmail)
            .snapshots()
            .map { snapshot -> snapshot.exists() }
    }

    /**
     * Owner-only: Grants lifetime free access to an email address.
     */
    suspend fun addFreeEmail(
        email: String,
        note: String = "",
        addedByEmail: String = OWNER_FREE_EMAIL
    ): Result<Unit> {
        val cleanEmail = email.trim().lowercase()
        if (!FREE_EMAIL_REGEX.matches(cleanEmail)) {
            return Result.failure(IllegalArgumentException("يرجى إدخال بريد إلكتروني صحيح."))
        }
        return try {
            val data = mapOf(
                "email" to cleanEmail.take(200),
                "addedByEmail" to addedByEmail.trim().lowercase().take(200),
                "note" to note.trim().take(200),
                "createdAt" to FieldValue.serverTimestamp()
            )
            freeEmailsCol().document(cleanEmail).set(data).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "freeEmails/$cleanEmail")
            Result.failure(e)
        }
    }

    /**
     * Owner-only: Revokes lifetime free access for an email address.
     */
    suspend fun removeFreeEmail(email: String): Result<Unit> {
        val cleanEmail = email.trim().lowercase()
        if (cleanEmail.isBlank()) {
            return Result.failure(IllegalArgumentException("البريد الإلكتروني غير صالح."))
        }
        return try {
            freeEmailsCol().document(cleanEmail).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "freeEmails/$cleanEmail")
            Result.failure(e)
        }
    }

    companion object {
        private val FREE_EMAIL_REGEX = Regex("^[a-z0-9._%+\\-]+@[a-z0-9.\\-]+\\.[a-z]{2,}$")

        fun pendingRequestId(userId: String): String = "${userId.trim()}_pending"
    }
}
