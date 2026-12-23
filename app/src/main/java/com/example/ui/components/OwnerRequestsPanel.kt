package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.CardGiftcard
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.FreeEmailEntry
import com.example.data.SubscriptionPlan
import com.example.data.SubscriptionRequest
import com.example.ui.theme.JakartaFontFamily

private val EMAIL_VALIDATION_REGEX = Regex("^[a-zA-Z0-9._%+\\-]+@[a-zA-Z0-9.\\-]+\\.[a-zA-Z]{2,}$")

/**
 * Rendered ONLY for slpeslamamin@gmail.com (and strictly guarded in firestore.rules).
 */
@Composable
fun OwnerRequestsPanel(
    requests: List<SubscriptionRequest>,
    languageCode: String,
    onApprove: (SubscriptionRequest) -> Unit,
    onReject: (SubscriptionRequest) -> Unit,
    freeEmails: List<FreeEmailEntry> = emptyList(),
    onAddFreeEmail: (email: String, note: String) -> Unit = { _, _ -> },
    onRemoveFreeEmail: (email: String) -> Unit = {},
    busyRequestId: String? = null,
    isBusyFreeEmails: Boolean = false,
    modifier: Modifier = Modifier
) {
    val isArabic = languageCode.lowercase() == "ar"
    val pending = requests.filter { it.status == "pending" }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    var freeEmailInput by remember { mutableStateOf("") }
    var freeNoteInput by remember { mutableStateOf("") }
    var emailError by remember { mutableStateOf<String?>(null) }

    fun submitFreeEmail() {
        val cleanEmail = freeEmailInput.trim().lowercase()
        if (!EMAIL_VALIDATION_REGEX.matches(cleanEmail)) {
            emailError = if (isArabic) {
                "يرجى إدخال بريد إلكتروني صحيح (مثال: name@gmail.com)"
            } else {
                "Please enter a valid email address (e.g. name@gmail.com)"
            }
            return
        }
        emailError = null
        onAddFreeEmail(cleanEmail, freeNoteInput.trim())
        freeEmailInput = ""
        freeNoteInput = ""
        focusManager.clearFocus()
        keyboardController?.hide()
    }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.AdminPanelSettings,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isArabic) "لوحة المالك · طلبات الترقية" else "Owner Panel · Upgrade Requests",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (isArabic) {
                            "مرئية لحساب slpeslamamin@gmail.com فقط (${pending.size} قيد الانتظار)"
                        } else {
                            "Visible only to slpeslamamin@gmail.com (${pending.size} pending)"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (requests.isEmpty()) {
                Text(
                    text = if (isArabic) "لا توجد طلبات اشتراك حالياً." else "No subscription requests yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                requests.take(10).forEach { req ->
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    val plan = SubscriptionPlan.fromKey(req.requestedPlan)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = req.displayName.ifBlank { "User" },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                    Text(
                                        text = req.email,
                                        fontFamily = JakartaFontFamily,
                                        fontSize = 11.5.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = when (req.status) {
                                    "approved" -> MaterialTheme.colorScheme.tertiaryContainer
                                    "rejected" -> MaterialTheme.colorScheme.errorContainer
                                    else -> MaterialTheme.colorScheme.secondaryContainer
                                }
                            ) {
                                Text(
                                    text = "${if (isArabic) plan?.arabicName ?: req.requestedPlan else plan?.englishName ?: req.requestedPlan} · $${req.priceUsd}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }

                        if (req.status == "pending") {
                            val isBusy = busyRequestId == req.id
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { onReject(req) },
                                    enabled = !isBusy && busyRequestId == null,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(if (isArabic) "رفض" else "Reject")
                                }
                                Button(
                                    onClick = { onApprove(req) },
                                    enabled = !isBusy && busyRequestId == null,
                                    modifier = Modifier.weight(1.3f)
                                ) {
                                    if (isBusy) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            color = MaterialTheme.colorScheme.onPrimary,
                                            strokeWidth = 2.dp
                                        )
                                    } else {
                                        Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(if (isArabic) "تفعيل" else "Activate")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Owner-only Free Whitelisted Emails Section
            HorizontalDivider(
                modifier = Modifier.padding(vertical = 4.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.CardGiftcard,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isArabic) "إضافة إيميل مجاني (Gmail)" else "Add Free Email (Gmail)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (isArabic) {
                            "قائمة الإيميلات المجانية مدى الحياة (${freeEmails.size})"
                        } else {
                            "Lifetime free whitelist (${freeEmails.size})"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                OutlinedTextField(
                    value = freeEmailInput,
                    onValueChange = {
                        freeEmailInput = it.take(200)
                        if (emailError != null) emailError = null
                    },
                    label = { Text(if (isArabic) "البريد الإلكتروني" else "Email address") },
                    placeholder = { Text("friend@gmail.com") },
                    isError = emailError != null,
                    supportingText = emailError?.let { err -> { Text(err) } },
                    singleLine = true,
                    textStyle = LocalTextStyle.current.copy(textDirection = TextDirection.Ltr),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Email,
                        imeAction = ImeAction.Next
                    ),
                    keyboardActions = KeyboardActions(
                        onNext = { focusManager.moveFocus(FocusDirection.Down) }
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .hardwareKeyboardSupport(
                            onEnterAction = { focusManager.moveFocus(FocusDirection.Down) },
                            moveToNextOnTab = true
                        )
                        .testTag("free_email_input")
                )
            }

            OutlinedTextField(
                value = freeNoteInput,
                onValueChange = { freeNoteInput = it.take(200) },
                label = { Text(if (isArabic) "ملاحظة (اختياري)" else "Note (optional)") },
                placeholder = {
                    Text(if (isArabic) "فريق العمل / صديق / عميل" else "Team / Friend / Client")
                },
                singleLine = true,
                textStyle = LocalTextStyle.current.copy(textDirection = TextDirection.Content),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Text,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(
                    onDone = { submitFreeEmail() }
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .hardwareKeyboardSupport(
                        onEnterAction = { submitFreeEmail() },
                        moveToNextOnTab = true
                    )
                    .testTag("free_email_note_input")
            )

            Button(
                onClick = { submitFreeEmail() },
                enabled = !isBusyFreeEmails && freeEmailInput.trim().isNotEmpty(),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("add_free_email_button")
            ) {
                if (isBusyFreeEmails) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.PersonAdd,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (isArabic) "إضافة للقائمة المجانية" else "Add to Free List")
                }
            }

            if (freeEmails.isEmpty()) {
                Text(
                    text = if (isArabic) {
                        "لا توجد إيميلات مضافة حالياً في القائمة المجانية."
                    } else {
                        "No whitelisted free emails yet."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                freeEmails.forEach { entry ->
                    val resolvedEmail = entry.email.ifBlank { entry.id }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                    Text(
                                        text = resolvedEmail,
                                        fontFamily = JakartaFontFamily,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (entry.note.isNotBlank()) {
                                    Text(
                                        text = entry.note,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            OutlinedButton(
                                onClick = { onRemoveFreeEmail(resolvedEmail) },
                                enabled = !isBusyFreeEmails,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = MaterialTheme.colorScheme.error
                                ),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.height(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (isArabic) "إلغاء المجانية" else "Revoke",
                                    maxLines = 1,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
