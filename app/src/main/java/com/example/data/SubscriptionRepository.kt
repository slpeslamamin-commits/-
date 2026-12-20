package com.example.data

import com.google.firebase.firestore.DocumentSnapshot.ServerTimestampBehavior
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class SubscriptionRepository(
    private val db: FirebaseFirestore
) {
    private fun statusDoc(userId: String) =
        db.collection("users").document(userId).collection("subscription").document("status")

    private fun requestsCol() = db.collection("subscriptionRequests")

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
                }.sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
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
        return try {
            val data = hashMapOf(
                "userId" to userId,
                "email" to email.trim().take(200).ifBlank { "user@gmail.com" },
                "displayName" to displayName.trim().take(80).ifBlank { "User" },
                "requestedPlan" to plan.key,
                "priceUsd" to plan.priceUsd,
                "status" to "pending",
                "note" to note.trim().take(300),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            requestsCol().add(data).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "subscriptionRequests")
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
        return try {
            val plan = SubscriptionPlan.fromKey(request.requestedPlan) ?: SubscriptionPlan.MONTHLY
            val statusRef = statusDoc(request.userId)
            val requestRef = requestsCol().document(request.id)
            val batch = db.batch()
            batch.set(
                statusRef,
                mapOf(
                    "userId" to request.userId,
                    "planTier" to plan.key,
                    "priceUsd" to plan.priceUsd,
                    "activatedAt" to FieldValue.serverTimestamp(),
                    "expiresAt" to timestampDaysFromNow(plan.durationDays),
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
        return try {
            requestsCol().document(request.id).update(
                mapOf(
                    "status" to "rejected",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "subscriptionRequests/${request.id}")
            Result.failure(e)
        }
    }
}
