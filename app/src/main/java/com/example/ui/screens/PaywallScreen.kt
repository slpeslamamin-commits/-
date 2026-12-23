package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LockClock
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.AccessState
import com.example.data.SubscriptionPlan
import com.example.data.SubscriptionRequest
import com.example.ui.components.IntellectualPropertyCard
import com.example.ui.components.SubscriptionStatusCard
import com.example.ui.theme.BrandWhatsApp
import com.example.ui.theme.JakartaFontFamily

@Composable
fun PaywallScreen(
    userEmail: String,
    languageCode: String,
    isExpired: Boolean,
    isSubmitting: Boolean,
    ownRequests: List<SubscriptionRequest>,
    onSubmitRequest: (SubscriptionPlan, String) -> Unit,
    onSignOut: () -> Unit,
    onDismiss: (() -> Unit)? = null,
    accessState: AccessState? = null
) {
    val context = LocalContext.current
    val isArabic = languageCode.lowercase() == "ar"
    var selectedPlan by remember { mutableStateOf(SubscriptionPlan.MONTHLY) }
    val pendingRequest = ownRequests.firstOrNull { it.status == "pending" }

    fun openWhatsAppForPlan(numberDigits: String) {
        val msg = if (isArabic) {
            "مرحباً، أريد ترقية حسابي ($userEmail) إلى ${selectedPlan.arabicName} بسعر $${selectedPlan.priceUsd}."
        } else {
            "Hello, I would like to upgrade my account ($userEmail) to ${selectedPlan.englishName} ($${selectedPlan.priceUsd})."
        }
        val uri = Uri.parse("https://wa.me/$numberDigits?text=${Uri.encode(msg)}")
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (_: Exception) {
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (onDismiss != null) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        IconButton(onClick = onDismiss) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = if (isArabic) "إغلاق" else "Close"
                            )
                        }
                    }
                }
            }

            // Hero header
            item {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(
                                    listOf(
                                        MaterialTheme.colorScheme.primary,
                                        MaterialTheme.colorScheme.secondary
                                    )
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isExpired) Icons.Rounded.LockClock else Icons.Rounded.WorkspacePremium,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(36.dp)
                        )
                    }

                    Text(
                        text = when {
                            isExpired && isArabic -> "انتهت الفترة التجريبية (3 أيام)"
                            isExpired -> "Your 3-Day Free Trial Has Ended"
                            isArabic -> "اختر خطة الترقية المناسبة لك"
                            else -> "Choose Your Subscription Plan"
                        },
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )

                    Text(
                        text = when {
                            isExpired && isArabic -> "جميع روابطك وبياناتك محفوظة بأمان ولن تُحذف. جدّد اشتراكك الآن للمتابعة في استخدام رابطي الموحد، الإحصائيات، والذكاء الاصطناعي."
                            isExpired -> "All your links and data are safely preserved. Renew your subscription now to continue using your hub, analytics, and AI tools."
                            isArabic -> "استمر في استخدام رابطي الموحد، لوحة الإحصائيات، تحليل المنافسين بالذكاء الاصطناعي، جدولة المنشورات، والنشر التلقائي."
                            else -> "Keep unlimited access to your unified link hub, live analytics, AI competitor intelligence, scheduling, and cross-posting."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )

                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Surface(
                            shape = RoundedCornerShape(100.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = userEmail,
                                fontFamily = JakartaFontFamily,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                            )
                        }
                    }

                    if (accessState != null && accessState !is AccessState.Loading && accessState !is AccessState.TrialExpired) {
                        SubscriptionStatusCard(
                            accessState = accessState,
                            languageCode = languageCode,
                            onOpenUpgrade = {},
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }
            }

            // Plan cards ($5 / $15 / $120)
            SubscriptionPlan.entries.forEach { plan ->
                item(key = plan.key) {
                    PlanOptionCard(
                        plan = plan,
                        selected = selectedPlan == plan,
                        isArabic = isArabic,
                        onSelect = { selectedPlan = plan }
                    )
                }
            }

            // Features included
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val features = if (isArabic) {
                            listOf(
                                "ربط غير محدود لكل منصات السوشيال ميديا والمواقع",
                                "لوحة تحكم وإحصائيات زيارات لحظية",
                                "تحليل المنافسين عالمياً بالذكاء الاصطناعي",
                                "اقتراحات صور وفيديوهات مستقبلية وجدولة أسبوعية",
                                "تكييف المنشورات والنشر التلقائي عبر Webhook"
                            )
                        } else {
                            listOf(
                                "Unlimited social platforms & custom display links",
                                "Real-time visit analytics dashboard",
                                "Global AI competitor intelligence",
                                "Future image/video ideas & 7-day auto-scheduling",
                                "Cross-platform caption adaptation & webhook bridge"
                            )
                        }
                        features.forEach { feat ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = feat,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }

            // Live request status banner (pending / approved / rejected)
            val latestRequest = ownRequests.firstOrNull()
            if (latestRequest != null) {
                item {
                    val reqPlan = SubscriptionPlan.fromKey(latestRequest.requestedPlan)
                    val planName = if (isArabic) reqPlan?.arabicName ?: latestRequest.requestedPlan else reqPlan?.englishName ?: latestRequest.requestedPlan
                    val (bgColor, fgColor, msg) = when (latestRequest.status) {
                        "approved" -> Triple(
                            MaterialTheme.colorScheme.tertiaryContainer,
                            MaterialTheme.colorScheme.onTertiaryContainer,
                            if (isArabic) "تمت الموافقة على طلبك: $planName ($${latestRequest.priceUsd}) ✓"
                            else "Approved: $planName ($${latestRequest.priceUsd}) ✓"
                        )
                        "rejected" -> Triple(
                            MaterialTheme.colorScheme.errorContainer,
                            MaterialTheme.colorScheme.onErrorContainer,
                            if (isArabic) "تم رفض طلبك السابق: $planName. يمكنك إرسال طلب جديد أو التواصل عبر واتساب."
                            else "Previous request rejected: $planName. You can submit a new request or contact us on WhatsApp."
                        )
                        else -> Triple(
                            MaterialTheme.colorScheme.secondaryContainer,
                            MaterialTheme.colorScheme.onSecondaryContainer,
                            if (isArabic) "طلب التفعيل قيد المراجعة: $planName ($${latestRequest.priceUsd}). سيتم التفعيل فور تأكيد الإدارة."
                            else "Activation request pending review: $planName ($${latestRequest.priceUsd}). Access activates once approved."
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = bgColor
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = if (latestRequest.status == "rejected") Icons.Rounded.Info else Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = fgColor
                            )
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.bodySmall,
                                color = fgColor
                            )
                        }
                    }
                }
            }

            // Primary action: Submit Upgrade Request
            item {
                val hasPendingRequest = pendingRequest != null
                Button(
                    onClick = {
                        if (!hasPendingRequest) {
                            onSubmitRequest(selectedPlan, "")
                        }
                    },
                    enabled = !isSubmitting && !hasPendingRequest,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("submit_upgrade_request_button")
                ) {
                    if (isSubmitting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = if (hasPendingRequest) Icons.Rounded.LockClock else Icons.Rounded.WorkspacePremium,
                            contentDescription = null
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = when {
                                hasPendingRequest && isArabic -> "طلب التفعيل قيد المراجعة"
                                hasPendingRequest -> "Activation Request Pending"
                                isArabic -> "إرسال طلب التفعيل — ${selectedPlan.arabicName} ($${selectedPlan.priceUsd})"
                                else -> "Send Activation Request — ${selectedPlan.englishName} ($${selectedPlan.priceUsd})"
                            },
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Quick WhatsApp activation contact
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { openWhatsAppForPlan("201554941382") },
                        border = BorderStroke(1.dp, BrandWhatsApp),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Text(
                            text = if (isArabic) "واتساب مصر" else "WhatsApp EG",
                            color = BrandWhatsApp,
                            maxLines = 1
                        )
                    }
                    OutlinedButton(
                        onClick = { openWhatsAppForPlan("96876421708") },
                        border = BorderStroke(1.dp, BrandWhatsApp),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Text(
                            text = if (isArabic) "واتساب دولي" else "WhatsApp Intl",
                            color = BrandWhatsApp,
                            maxLines = 1
                        )
                    }
                }
            }

            // Transparency note about Google Play Billing
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = if (isArabic) {
                                "ملاحظة: الخصم التلقائي داخل التطبيق يتطلب تفعيل منتجات الاشتراك (Google Play Billing) بعد نشر التطبيق على متجر Google Play. حالياً يمكنك إرسال طلب الترقية ليتم تفعيل حسابك مباشرة من قِبل الإدارة."
                            } else {
                                "Note: Automated in-app charging requires activating Google Play Billing SKUs after publishing to Google Play. Right now you can submit an upgrade request for direct activation by the owner."
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Sign out button
            item {
                OutlinedButton(
                    onClick = onSignOut,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("paywall_sign_out_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (isArabic) "تسجيل الخروج / تبديل الحساب" else "Sign Out / Switch Account")
                }
            }

            item { IntellectualPropertyCard() }
            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }
}

@Composable
private fun PlanOptionCard(
    plan: SubscriptionPlan,
    selected: Boolean,
    isArabic: Boolean,
    onSelect: () -> Unit
) {
    val badge = if (isArabic) plan.arabicBadge else plan.englishBadge
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onSelect)
            .testTag("plan_card_${plan.key}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (isArabic) plan.arabicName else plan.englishName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    if (!badge.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primary
                        ) {
                            Text(
                                text = badge,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                Text(
                    text = if (isArabic) plan.arabicPeriod else plan.englishPeriod,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(
                    text = "$${plan.priceUsd}",
                    fontFamily = JakartaFontFamily,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}
