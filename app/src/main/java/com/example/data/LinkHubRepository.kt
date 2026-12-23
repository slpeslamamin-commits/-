package com.example.data

import android.util.Log
import com.example.BuildConfig
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.snapshots
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class LinkHubRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    private fun requireUserId(expectedUserId: String? = null): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("يجب تسجيل الدخول بحساب Google أولاً.")
        if (expectedUserId != null && expectedUserId.isNotBlank() && uid != expectedUserId) {
            throw IllegalStateException("تغير الحساب المسجل، أعد المحاولة.")
        }
        return uid
    }

    private val validHandleRegex = Regex("^[a-z0-9._-]+$")

    private fun normalizePublicHandle(raw: String): String {
        return raw.trim().removePrefix("@").lowercase(Locale.ROOT)
    }

    private suspend fun ensureHubHandleAvailableForUser(uid: String, cleanHandle: String) {
        val targetDoc = db.collection("publicHubs").document(cleanHandle).get().await()
        if (targetDoc.exists()) {
            val ownerId = targetDoc.getString("userId")
            if (!ownerId.isNullOrBlank() && ownerId != uid) {
                throw IllegalStateException("هذا المعرف مستخدم بالفعل لحساب آخر، يرجى اختيار معرف مختلف.")
            }
        }
    }

    private suspend fun syncPublicHub(uid: String, previousHandle: String? = null): Result<Unit> {
        return try {
            val userRef = db.collection("users").document(uid)
            val profileSnapshot = userRef.get().await()
            if (!profileSnapshot.exists()) {
                return Result.failure(IllegalStateException("ملف المستخدم غير موجود للمزامنة."))
            }

            val cleanHandle = normalizePublicHandle(profileSnapshot.getString("hubHandle").orEmpty())
            if (cleanHandle.length !in 2..40 || !validHandleRegex.matches(cleanHandle)) {
                if (BuildConfig.DEBUG) {
                    Log.w("LinkHubRepo", "Skipping publicHub sync: invalid handle '$cleanHandle'")
                }
                return Result.failure(IllegalArgumentException("معرف الرابط الموحد غير صالح للمزامنة."))
            }

            ensureHubHandleAvailableForUser(uid, cleanHandle)

            val cleanName = profileSnapshot.getString("displayName").orEmpty().trim()
                .ifBlank { "حساب رابطي" }
                .take(80)
            val cleanBio = profileSnapshot.getString("bio").orEmpty().trim().take(280)
            val cleanPhoto = profileSnapshot.getString("photoUrl").orEmpty().trim().take(500)

            val linksSnapshot = userRef.collection("links")
                .orderBy("sortOrder", Query.Direction.ASCENDING)
                .get()
                .await()

            val activeLinks = linksSnapshot.documents
                .mapNotNull { doc ->
                    val isActive = doc.getBoolean("active") ?: false
                    if (!isActive) return@mapNotNull null
                    val url = doc.getString("url").orEmpty().trim()
                    if (url.isBlank()) return@mapNotNull null
                    val rawColor = doc.getString("colorHex").orEmpty().trim()
                    val safeColor = if (Regex("^#[0-9A-Fa-f]{6}$").matches(rawColor)) rawColor.uppercase(Locale.ROOT) else "#5B5CE6"
                    mapOf(
                        "id" to doc.id.take(128),
                        "platformKey" to doc.getString("platformKey").orEmpty().ifBlank { "custom" }.take(40),
                        "title" to doc.getString("title").orEmpty().ifBlank { "رابط" }.take(60),
                        "handle" to doc.getString("handle").orEmpty().take(80),
                        "url" to url.take(500),
                        "subtitle" to doc.getString("subtitle").orEmpty().take(120),
                        "colorHex" to safeColor,
                        "featured" to (doc.getBoolean("featured") ?: false),
                        "sortOrder" to (doc.getLong("sortOrder") ?: 0L).coerceIn(0L, 10000L),
                        "active" to true
                    )
                }
                .take(50)

            val payload = mutableMapOf<String, Any>(
                "userId" to uid,
                "displayName" to cleanName,
                "hubHandle" to cleanHandle,
                "bio" to cleanBio,
                "links" to activeLinks,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (cleanPhoto.isNotBlank()) {
                payload["photoUrl"] = cleanPhoto
            }

            // Write new publicHub FIRST (SetOptions.merge preserves any existing publicViews count).
            // Never include email, subscription, or private account data.
            db.collection("publicHubs").document(cleanHandle)
                .set(payload, SetOptions.merge())
                .await()

            // Only remove the old handle AFTER the new hub write succeeds and only if owned by uid.
            val oldHandle = previousHandle?.let { normalizePublicHandle(it) }.orEmpty()
            if (oldHandle.length in 2..40 && validHandleRegex.matches(oldHandle) && oldHandle != cleanHandle) {
                try {
                    val oldRef = db.collection("publicHubs").document(oldHandle)
                    val oldDoc = oldRef.get().await()
                    if (oldDoc.exists() && oldDoc.getString("userId") == uid) {
                        oldRef.delete().await()
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (err: Exception) {
                    if (BuildConfig.DEBUG) {
                        Log.w("LinkHubRepo", "Could not remove old publicHub '$oldHandle': ${err.message}")
                    } else {
                        Log.w("LinkHubRepo", "Could not remove previous publicHub (${err::class.java.simpleName})")
                    }
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (BuildConfig.DEBUG) {
                Log.w("LinkHubRepo", "Public hub sync failed: ${e.message}")
            } else {
                Log.w("LinkHubRepo", "Public hub sync failed (${e::class.java.simpleName})")
            }
            Result.failure(e)
        }
    }

    fun observeProfile(userId: String): Flow<UserProfile?> = flow {
        val path = "users/$userId"
        emitAll(
            db.collection("users").document(userId)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            UserProfile::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else {
                        null
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    fun observeLinks(userId: String): Flow<List<SocialLink>> = flow {
        val path = "users/$userId/links"
        emitAll(
            db.collection("users").document(userId).collection("links")
                .orderBy("sortOrder", Query.Direction.ASCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        SocialLink::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeVisitEvents(userId: String): Flow<List<VisitEvent>> = flow {
        val path = "users/$userId/visitEvents"
        emitAll(
            db.collection("users").document(userId).collection("visitEvents")
                .orderBy("visitedAt", Query.Direction.DESCENDING)
                .limit(200)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        VisitEvent::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun ensureUserProfile(
        userId: String,
        preferredTheme: String
    ): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId(userId)
            val userRef = db.collection("users").document(uid)
            val snapshot = userRef.get().await()
            val firebaseUser = auth.currentUser
            val safeEmail = (firebaseUser?.email ?: "").take(200)
            val safeName = (firebaseUser?.displayName?.trim().takeUnless { it.isNullOrBlank() }
                ?: safeEmail.substringBefore("@").ifBlank { "حساب رابطي" }).take(80)
            val safeHandle = sanitizeHubHandle("", safeEmail.ifBlank { safeName })
            val safePhoto = firebaseUser?.photoUrl?.toString()?.take(500).orEmpty()
            val safeTheme = if (preferredTheme in listOf("system", "light", "dark")) preferredTheme else "system"

            if (!snapshot.exists()) {
                val payload = mutableMapOf<String, Any>(
                    "userId" to uid,
                    "email" to safeEmail,
                    "displayName" to safeName,
                    "hubHandle" to safeHandle,
                    "bio" to "جميع حساباتي ومنصاتي الرسمية في رابط واحد",
                    "themeMode" to safeTheme,
                    "totalVisits" to 0L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (safePhoto.isNotBlank()) {
                    payload["photoUrl"] = safePhoto
                }
                userRef.set(payload).await()
            } else {
                val currentEmail = snapshot.getString("email").orEmpty()
                if (safeEmail.isNotBlank() && currentEmail != safeEmail) {
                    val updates = mutableMapOf<String, Any>(
                        "email" to safeEmail,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    if (safePhoto.isNotBlank()) {
                        updates["photoUrl"] = safePhoto
                    }
                    userRef.update(updates).await()
                }
            }
            // Best-effort sync on sign-in so an expired trial or transient sync issue never blocks login.
            syncPublicHub(uid)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updateProfile(
        userId: String,
        displayName: String,
        hubHandle: String,
        bio: String
    ): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId(userId)
            val cleanName = displayName.trim().take(80)
            require(cleanName.isNotEmpty()) { "يرجى إدخال الاسم المعروض." }
            val cleanHandle = sanitizeHubHandle(hubHandle)
            require(cleanHandle.length in 2..40) { "المعرف يجب أن يحتوي على حرفين إنجليزيين على الأقل." }
            val cleanBio = bio.trim().take(280)

            val userRef = db.collection("users").document(uid)
            val previousHandle = runCatching { userRef.get().await().getString("hubHandle") }.getOrNull()
            val normalizedPrevious = previousHandle?.let { normalizePublicHandle(it) }.orEmpty()
            val handleChanged = normalizedPrevious != cleanHandle

            // Guard against hijacking or overwriting a handle already owned by another account
            // BEFORE modifying users/{uid}.
            if (handleChanged) {
                ensureHubHandleAvailableForUser(uid, cleanHandle)
            }

            userRef.update(
                mapOf(
                    "displayName" to cleanName,
                    "hubHandle" to cleanHandle,
                    "bio" to cleanBio,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            val syncResult = syncPublicHub(uid, previousHandle = previousHandle)
            if (syncResult.isFailure) {
                val syncError = syncResult.exceptionOrNull()
                if (handleChanged && normalizedPrevious.length in 2..40 && validHandleRegex.matches(normalizedPrevious)) {
                    // Restore previous hubHandle so users/{uid} and publicHubs/{oldHandle} stay consistent.
                    runCatching {
                        userRef.update(
                            mapOf(
                                "hubHandle" to normalizedPrevious,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                    }.onFailure { rollbackErr ->
                        if (BuildConfig.DEBUG) {
                            Log.w("LinkHubRepo", "Rollback of hubHandle failed: ${rollbackErr.message}")
                        } else {
                            Log.w("LinkHubRepo", "Rollback of hubHandle failed (${rollbackErr::class.java.simpleName})")
                        }
                    }
                }
                return Result.failure(
                    syncError ?: IllegalStateException("تم حفظ بياناتك ولكن تعذرت مزامنة الرابط العام، أعد المحاولة.")
                )
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateThemeMode(userId: String, mode: String): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId(userId)
            val safeMode = if (mode in listOf("system", "light", "dark")) mode else "system"
            db.collection("users").document(uid).update(
                mapOf(
                    "themeMode" to safeMode,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun saveLink(
        userId: String,
        existingLinkId: String?,
        platformKey: String,
        title: String,
        handle: String,
        url: String,
        subtitle: String,
        colorHex: String,
        customPlatform: Boolean,
        active: Boolean,
        featured: Boolean,
        sortOrder: Long
    ): Result<Unit> {
        val collectionPath = "users/$userId/links"
        return try {
            val uid = requireUserId(userId)
            val cleanKey = platformKey.lowercase()
                .replace(Regex("[^a-z0-9_-]"), "_")
                .trim('_')
                .ifBlank { "custom" }
                .take(40)
            val cleanTitle = title.trim().take(60)
            require(cleanTitle.isNotEmpty()) { "يرجى إدخال اسم المنصة." }
            val cleanHandle = handle.trim().take(80)
            val preset = PlatformCatalog.findPreset(cleanKey)
            val normalizedUrl = normalizeLinkUrl(url, preset, cleanHandle)
            require(isValidDestinationUrl(normalizedUrl)) {
                "يرجى إدخال رابط صحيح يبدأ بـ https:// أو اسم المستخدم."
            }
            val cleanSubtitle = subtitle.trim().take(120)
            val cleanColor = if (Regex("^#[0-9A-Fa-f]{6}$").matches(colorHex.trim())) {
                colorHex.trim().uppercase()
            } else {
                "#5B5CE6"
            }
            val safeSortOrder = sortOrder.coerceIn(0L, 10000L)

            val linksRef = db.collection("users").document(uid).collection("links")
            if (existingLinkId.isNullOrBlank()) {
                val docRef = linksRef.document()
                val payload = mapOf<String, Any>(
                    "userId" to uid,
                    "platformKey" to cleanKey,
                    "title" to cleanTitle,
                    "handle" to cleanHandle,
                    "url" to normalizedUrl,
                    "subtitle" to cleanSubtitle,
                    "colorHex" to cleanColor,
                    "customPlatform" to customPlatform,
                    "active" to active,
                    "featured" to featured,
                    "sortOrder" to safeSortOrder,
                    "visitCount" to 0L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            } else {
                linksRef.document(existingLinkId).update(
                    mapOf(
                        "platformKey" to cleanKey,
                        "title" to cleanTitle,
                        "handle" to cleanHandle,
                        "url" to normalizedUrl,
                        "subtitle" to cleanSubtitle,
                        "colorHex" to cleanColor,
                        "customPlatform" to customPlatform,
                        "active" to active,
                        "featured" to featured,
                        "sortOrder" to safeSortOrder,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            val syncResult = syncPublicHub(uid)
            if (syncResult.isFailure) {
                return Result.failure(
                    IllegalStateException("تم حفظ الرابط في حسابك، لكن تعذرت مزامنة الرابط العام مؤقتاً.", syncResult.exceptionOrNull())
                )
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(
                e,
                if (existingLinkId.isNullOrBlank()) OperationType.CREATE else OperationType.UPDATE,
                if (existingLinkId.isNullOrBlank()) collectionPath else "$collectionPath/$existingLinkId"
            )
            Result.failure(e)
        }
    }

    suspend fun toggleActive(userId: String, linkId: String, active: Boolean): Result<Unit> {
        val path = "users/$userId/links/$linkId"
        return try {
            val uid = requireUserId(userId)
            require(linkId.isNotBlank())
            db.collection("users").document(uid).collection("links").document(linkId)
                .update(
                    mapOf(
                        "active" to active,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            val syncResult = syncPublicHub(uid)
            if (syncResult.isFailure) {
                return Result.failure(
                    IllegalStateException("تم تحديث حالة الرابط، لكن تعذرت مزامنة الرابط العام مؤقتاً.", syncResult.exceptionOrNull())
                )
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleFeatured(userId: String, linkId: String, featured: Boolean): Result<Unit> {
        val path = "users/$userId/links/$linkId"
        return try {
            val uid = requireUserId(userId)
            require(linkId.isNotBlank())
            db.collection("users").document(uid).collection("links").document(linkId)
                .update(
                    mapOf(
                        "featured" to featured,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            val syncResult = syncPublicHub(uid)
            if (syncResult.isFailure) {
                return Result.failure(
                    IllegalStateException("تم تحديث تمييز الرابط، لكن تعذرت مزامنة الرابط العام مؤقتاً.", syncResult.exceptionOrNull())
                )
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun swapLinkOrder(
        userId: String,
        first: SocialLink,
        second: SocialLink
    ): Result<Unit> {
        val path = "users/$userId/links"
        return try {
            val uid = requireUserId(userId)
            val linksRef = db.collection("users").document(uid).collection("links")
            val firstOrder = first.sortOrder
            val secondOrder = if (second.sortOrder == firstOrder) firstOrder + 1L else second.sortOrder
            val batch = db.batch()
            batch.update(
                linksRef.document(first.id),
                mapOf(
                    "sortOrder" to secondOrder.coerceIn(0L, 10000L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                linksRef.document(second.id),
                mapOf(
                    "sortOrder" to firstOrder.coerceIn(0L, 10000L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            val syncResult = syncPublicHub(uid)
            if (syncResult.isFailure) {
                return Result.failure(
                    IllegalStateException("تم تحديث الترتيب، لكن تعذرت مزامنة الرابط العام مؤقتاً.", syncResult.exceptionOrNull())
                )
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteLink(userId: String, linkId: String): Result<Unit> {
        val path = "users/$userId/links/$linkId"
        return try {
            val uid = requireUserId(userId)
            require(linkId.isNotBlank())
            db.collection("users").document(uid).collection("links").document(linkId)
                .delete().await()
            val syncResult = syncPublicHub(uid)
            if (syncResult.isFailure) {
                return Result.failure(
                    IllegalStateException("تم حذف الرابط من حسابك، لكن تعذرت مزامنة الرابط العام مؤقتاً.", syncResult.exceptionOrNull())
                )
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun recordVisit(
        userId: String,
        link: SocialLink,
        source: String = "hub_tap"
    ): Result<Unit> {
        val path = "users/$userId/links/${link.id}"
        return try {
            val uid = requireUserId(userId)
            val safeSource = if (source in listOf("hub_tap", "preview_tap", "share_copy")) source else "hub_tap"
            val userRef = db.collection("users").document(uid)
            val linkRef = userRef.collection("links").document(link.id)
            val eventRef = userRef.collection("visitEvents").document()

            val batch = db.batch()
            batch.update(
                linkRef,
                mapOf(
                    "visitCount" to FieldValue.increment(1L),
                    "lastVisitedAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                userRef,
                mapOf(
                    "totalVisits" to FieldValue.increment(1L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                eventRef,
                mapOf(
                    "userId" to uid,
                    "linkId" to link.id.take(128),
                    "platformKey" to link.platformKey.take(40).ifBlank { "custom" },
                    "platformTitle" to link.title.take(60).ifBlank { "رابط" },
                    "source" to safeSource,
                    "dayKey" to currentDayKey(),
                    "visitedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun resetAnalytics(userId: String, links: List<SocialLink>): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId(userId)
            val userRef = db.collection("users").document(uid)
            val eventsSnapshot = userRef.collection("visitEvents").limit(300).get().await()

            val batch = db.batch()
            batch.update(
                userRef,
                mapOf(
                    "totalVisits" to 0L,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            links.forEach { link ->
                if (link.id.isNotBlank()) {
                    batch.update(
                        userRef.collection("links").document(link.id),
                        mapOf(
                            "visitCount" to 0L,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            }
            eventsSnapshot.documents.forEach { doc ->
                batch.delete(doc.reference)
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }
}
