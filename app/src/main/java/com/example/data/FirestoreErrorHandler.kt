package com.example.data

import android.util.Log
import com.example.BuildConfig
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

enum class OperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write"),
}

private val EMAIL_PATH_REGEX = Regex("[^/\\s]+@[^/\\s]+")
private val USER_PATH_REGEX = Regex("(users/)([^/]+)")
private val REQUEST_PATH_REGEX = Regex("(subscriptionRequests/)([^/]+)")

private fun sanitizePathForRelease(path: String?): String {
    if (path.isNullOrBlank()) return "unknown"
    return path
        .replace(EMAIL_PATH_REGEX, "<redacted-email>")
        .replace(USER_PATH_REGEX, "$1<redacted-id>")
        .replace(REQUEST_PATH_REGEX, "$1<redacted-id>")
        .take(120)
}

fun handleFirestoreError(
    exception: Throwable,
    operationType: OperationType,
    path: String?
): String {
    val causes = generateSequence(exception) { it.cause }
    val rootError = causes.firstOrNull { it is FirebaseFirestoreException }
        ?: causes.firstOrNull { it !is CancellationException }
        ?: exception

    if (!BuildConfig.DEBUG) {
        val codeLabel = (rootError as? FirebaseFirestoreException)?.code?.name
            ?: rootError::class.java.simpleName.ifBlank { "UNKNOWN" }
        val isSignedIn = try {
            FirebaseAuth.getInstance().currentUser != null
        } catch (_: Exception) {
            false
        }
        val safeJson = JSONObject().apply {
            put("errorCode", codeLabel)
            put("operationType", operationType.value)
            put("path", sanitizePathForRelease(path))
            put("authenticated", isSignedIn)
        }.toString()
        Log.e("FirestoreError", "Firestore Error: $safeJson")
        return safeJson
    }

    val currentUser = try {
        FirebaseAuth.getInstance().currentUser
    } catch (_: Exception) {
        null
    }

    val providerInfoList = currentUser?.providerData?.map { provider ->
        JSONObject().apply {
            put("providerId", provider.providerId)
            put("email", provider.email)
        }
    } ?: emptyList()

    val authInfoJson = JSONObject().apply {
        put("userId", currentUser?.uid)
        put("email", currentUser?.email)
        put("emailVerified", currentUser?.isEmailVerified)
        put("tenantId", currentUser?.tenantId)
        put("providerInfo", JSONArray(providerInfoList))
    }

    val errorInfoJson = JSONObject().apply {
        put("error", rootError.message ?: rootError.toString())
        put("operationType", operationType.value)
        put("path", path)
        put("authInfo", authInfoJson)
    }

    val jsonString = errorInfoJson.toString()
    Log.e("FirestoreError", "Firestore Error: $jsonString")
    return jsonString
}
