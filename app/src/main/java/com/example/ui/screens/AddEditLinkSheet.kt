package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.PlatformCatalog
import com.example.data.PlatformPreset
import com.example.data.SocialLink
import com.example.data.isValidDestinationUrl
import com.example.data.normalizeLinkUrl
import com.example.data.parseHexColor
import com.example.ui.components.PlatformBadge
import com.example.ui.theme.JakartaFontFamily

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddEditLinkSheet(
    editingLink: SocialLink?,
    initialPreset: PlatformPreset?,
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onSave: (
        platformKey: String,
        title: String,
        handle: String,
        url: String,
        subtitle: String,
        colorHex: String,
        customPlatform: Boolean,
        active: Boolean,
        featured: Boolean
    ) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val defaultPreset = editingLink?.let { PlatformCatalog.findPreset(it.platformKey) }
        ?: initialPreset
        ?: PlatformCatalog.corePresets.first()

    var selectedPresetKey by remember {
        mutableStateOf(editingLink?.platformKey ?: defaultPreset.key)
    }
    var title by remember {
        mutableStateOf(editingLink?.title ?: defaultPreset.arabicName)
    }
    var handle by remember {
        mutableStateOf(editingLink?.handle ?: "")
    }
    var url by remember {
        mutableStateOf(editingLink?.url ?: "")
    }
    var subtitle by remember {
        mutableStateOf(editingLink?.subtitle ?: "")
    }
    var colorHex by remember {
        mutableStateOf(editingLink?.colorHex ?: defaultPreset.colorHex)
    }
    var isCustomPlatform by remember {
        mutableStateOf(editingLink?.customPlatform ?: (!defaultPreset.isCore))
    }
    var active by remember {
        mutableStateOf(editingLink?.active ?: true)
    }
    var featured by remember {
        mutableStateOf(editingLink?.featured ?: false)
    }
    var validationError by remember { mutableStateOf<String?>(null) }

    val selectedPreset = PlatformCatalog.findPreset(selectedPresetKey)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Sheet Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    PlatformBadge(
                        platformKey = selectedPresetKey,
                        colorHex = colorHex,
                        size = 42.dp
                    )
                    Column {
                        Text(
                            text = if (editingLink == null) stringResource(R.string.add_platform) else stringResource(R.string.edit_platform),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "اختر منصة جاهزة أو أضف أي رابط عرض مخصص",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.cancel)
                    )
                }
            }

            // Platform preset picker
            Text(
                text = "اختر المنصة",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            LazyRow(
                contentPadding = PaddingValues(vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(PlatformCatalog.allPresets, key = { it.key }) { preset ->
                    val isSelected = selectedPresetKey == preset.key
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .clickable {
                                selectedPresetKey = preset.key
                                if (editingLink == null) {
                                    title = if (preset.key == "custom") "" else preset.arabicName
                                    colorHex = preset.colorHex
                                    isCustomPlatform = !preset.isCore
                                } else {
                                    colorHex = preset.colorHex
                                    isCustomPlatform = !preset.isCore
                                }
                                validationError = null
                            }
                            .testTag("preset_chip_${preset.key}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PlatformBadge(
                                platformKey = preset.key,
                                colorHex = preset.colorHex,
                                size = 28.dp
                            )
                            Text(
                                text = preset.arabicName,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            // Display Name
            OutlinedTextField(
                value = title,
                onValueChange = {
                    title = it.take(60)
                    validationError = null
                },
                label = { Text("اسم المنصة المعروض") },
                placeholder = { Text("مثال: يوتيوب، متجري الإلكتروني، البودكاست") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("link_title_input")
            )

            // Handle
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                OutlinedTextField(
                    value = handle,
                    onValueChange = {
                        handle = it.take(80)
                        validationError = null
                    },
                    label = { Text("اسم المستخدم / Handle (اختياري)") },
                    placeholder = { Text("@${selectedPreset?.placeholderHandle ?: "username"}") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("link_handle_input")
                )
            }

            // Direct URL
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                OutlinedTextField(
                    value = url,
                    onValueChange = {
                        url = it.take(500)
                        validationError = null
                    },
                    label = { Text("الرابط الكامل (أو اتركه ليُنشأ من المعرف)") },
                    placeholder = { Text("${selectedPreset?.urlPrefix ?: "https://"}${selectedPreset?.placeholderHandle ?: "example.com"}") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Link,
                            contentDescription = null
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("link_url_input")
                )
            }

            val previewUrl = normalizeLinkUrl(url, selectedPreset, handle)
            if (previewUrl.isNotBlank()) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Text(
                        text = previewUrl,
                        fontFamily = JakartaFontFamily,
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
            }

            // Subtitle / short description
            OutlinedTextField(
                value = subtitle,
                onValueChange = { subtitle = it.take(120) },
                label = { Text("وصف مختصر (اختياري)") },
                placeholder = { Text("مثال: أحدث الفيديوهات الأسبوعية") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("link_subtitle_input")
            )

            // Accent Color Picker
            Text(
                text = "لون التمييز في الرابط والإحصائيات",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(PlatformCatalog.customColorChoices) { hex ->
                    val c = parseHexColor(hex)
                    val selected = colorHex.equals(hex, ignoreCase = true)
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable { colorHex = hex },
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(c)
                                .border(
                                    width = if (selected) 3.dp else 0.dp,
                                    color = if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                    shape = CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Active & Featured toggles
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "إظهار المنصة في الرابط الموحد",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Switch(
                            checked = active,
                            onCheckedChange = { active = it },
                            modifier = Modifier.testTag("link_active_switch")
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "تثبيت في أعلى الرابط الموحد",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Switch(
                            checked = featured,
                            onCheckedChange = { featured = it },
                            modifier = Modifier.testTag("link_featured_switch")
                        )
                    }
                }
            }

            if (validationError != null) {
                Text(
                    text = validationError.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            Button(
                onClick = {
                    val resolvedUrl = normalizeLinkUrl(url, selectedPreset, handle)
                    when {
                        title.trim().isEmpty() -> validationError = "يرجى إدخال اسم المنصة."
                        !isValidDestinationUrl(resolvedUrl) -> validationError = "يرجى إدخال رابط صحيح أو اسم مستخدم لإنشاء الرابط تلقائياً."
                        else -> onSave(
                            selectedPresetKey,
                            title.trim(),
                            handle.trim(),
                            resolvedUrl,
                            subtitle.trim(),
                            colorHex,
                            isCustomPlatform,
                            active,
                            featured
                        )
                    }
                },
                enabled = !isSaving,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("save_link_button")
            ) {
                if (isSaving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp
                    )
                } else {
                    Text(
                        text = if (editingLink == null) "إضافة إلى الرابط الموحد" else "حفظ التعديلات",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            }
        }
    }
}
