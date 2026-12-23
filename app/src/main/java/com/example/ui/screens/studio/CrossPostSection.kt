package com.example.ui.screens.studio

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.ScheduleSend
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Webhook
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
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
import coil.compose.AsyncImage
import com.example.data.AutomationConfig
import com.example.data.PlatformCatalog
import com.example.data.currentDayKey
import com.example.i18n.StudioStrings
import com.example.ui.components.PlatformBadge
import com.example.ui.components.hardwareKeyboardSupport

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CrossPostSection(
    connectedPlatformKeys: List<String>,
    automationConfig: AutomationConfig?,
    adaptedCaptions: Map<String, String>,
    isAdapting: Boolean,
    isSendingWebhook: Boolean,
    studio: StudioStrings,
    onAdaptForPlatforms: (caption: String, mediaType: String, source: String, targets: List<String>) -> Unit,
    onQueuePost: (
        title: String,
        caption: String,
        mediaType: String,
        mediaUri: String,
        source: String,
        targets: List<String>,
        dateKey: String,
        timeLabel: String,
        sendWebhook: Boolean
    ) -> Unit,
    onShareToExternal: (text: String, mediaUri: String?) -> Unit,
    onCopyText: (String) -> Unit,
    onSaveAutomation: (autoCrossPost: Boolean, webhookUrl: String, defaultRegion: String, defaultNiche: String, targets: List<String>) -> Unit
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val captionFocusRequester = remember { FocusRequester() }
    val availablePlatforms = remember(connectedPlatformKeys) {
        (connectedPlatformKeys + PlatformCatalog.corePresets.map { it.key }).distinct()
    }
    var title by remember { mutableStateOf("") }
    var caption by remember { mutableStateOf("") }
    var mediaType by remember { mutableStateOf("short_video") }
    var pickedMediaUri by remember { mutableStateOf<Uri?>(null) }
    var sourcePlatform by remember {
        mutableStateOf(connectedPlatformKeys.firstOrNull() ?: "youtube")
    }
    val selectedTargets = remember(availablePlatforms) {
        mutableStateListOf<String>().apply {
            addAll(connectedPlatformKeys.ifEmpty { PlatformCatalog.corePresets.map { it.key } })
        }
    }

    var showWebhookConfig by remember { mutableStateOf(false) }
    var webhookUrl by remember(automationConfig?.webhookUrl) {
        mutableStateOf(automationConfig?.webhookUrl.orEmpty())
    }
    var autoSendWebhook by remember(automationConfig?.autoCrossPost) {
        mutableStateOf(automationConfig?.autoCrossPost ?: true)
    }

    val mediaPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            pickedMediaUri = uri
            val mime = context.contentResolver.getType(uri).orEmpty()
            mediaType = if (mime.startsWith("video/")) "short_video" else "image"
        }
    }

    val mediaOptions = remember(studio) {
        listOf(
            "image" to studio.mediaImage,
            "carousel" to studio.mediaCarousel,
            "short_video" to studio.mediaShortVideo,
            "long_video" to studio.mediaLongVideo,
            "text" to studio.mediaText
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Transparency note explaining real OAuth / Webhook requirements
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = studio.crossTransparencyNote,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
        }

        // Composer card
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Sync,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = studio.crossTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(
                            onClick = {
                                captionFocusRequester.requestFocus()
                                keyboardController?.show()
                            },
                            modifier = Modifier.testTag("crosspost_show_keyboard_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Keyboard,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text(studio.crossPostTitleLabel) },
                        textStyle = LocalTextStyle.current.copy(textDirection = TextDirection.Content),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Text,
                            imeAction = ImeAction.Next
                        ),
                        keyboardActions = KeyboardActions(
                            onNext = { focusManager.moveFocus(FocusDirection.Down) }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .hardwareKeyboardSupport(
                                onEnterAction = { captionFocusRequester.requestFocus() },
                                moveToNextOnTab = true
                            )
                            .testTag("crosspost_title_input")
                    )

                    OutlinedTextField(
                        value = caption,
                        onValueChange = { caption = it },
                        label = { Text(studio.crossCaptionLabel) },
                        placeholder = { Text(studio.crossCaptionHint) },
                        textStyle = LocalTextStyle.current.copy(textDirection = TextDirection.Content),
                        minLines = 3,
                        maxLines = 6,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Text,
                            imeAction = ImeAction.Default
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(captionFocusRequester)
                            .hardwareKeyboardSupport(
                                onEnterAction = {
                                    focusManager.clearFocus()
                                    keyboardController?.hide()
                                },
                                moveToNextOnTab = true,
                                singleLine = false
                            )
                            .testTag("crosspost_caption_input")
                    )

                    // Zero-permission Photo Picker preview
                    if (pickedMediaUri != null) {
                        AsyncImage(
                            model = pickedMediaUri,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp)
                                .clip(RoundedCornerShape(14.dp))
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            mediaPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                            )
                        },
                        modifier = Modifier.fillMaxWidth().testTag("pick_media_button")
                    ) {
                        Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(if (pickedMediaUri == null) studio.crossPickMedia else studio.crossChangeMedia)
                    }

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(mediaOptions, key = { it.first }) { (key, label) ->
                            FilterChip(
                                selected = mediaType == key,
                                onClick = { mediaType = key },
                                label = { Text(label) }
                            )
                        }
                    }

                    Text(
                        text = studio.crossSourceLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(availablePlatforms, key = { "src_$it" }) { key ->
                            val preset = PlatformCatalog.findPreset(key)
                            FilterChip(
                                selected = sourcePlatform == key,
                                onClick = { sourcePlatform = key },
                                label = { Text(preset?.englishName ?: key) },
                                leadingIcon = {
                                    PlatformBadge(
                                        platformKey = key,
                                        colorHex = preset?.colorHex ?: "#5B5CE6",
                                        size = 18.dp
                                    )
                                }
                            )
                        }
                    }

                    Text(
                        text = studio.crossTargetsLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        availablePlatforms.forEach { key ->
                            val preset = PlatformCatalog.findPreset(key)
                            val selected = key in selectedTargets
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    if (selected) selectedTargets.remove(key) else selectedTargets.add(key)
                                },
                                label = { Text(preset?.englishName ?: key) },
                                leadingIcon = {
                                    if (selected) {
                                        Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                    } else {
                                        PlatformBadge(
                                            platformKey = key,
                                            colorHex = preset?.colorHex ?: "#5B5CE6",
                                            size = 18.dp
                                        )
                                    }
                                }
                            )
                        }
                    }

                    FilledTonalButton(
                        onClick = {
                            onAdaptForPlatforms(
                                caption.trim(),
                                mediaType,
                                sourcePlatform,
                                selectedTargets.toList()
                            )
                        },
                        enabled = !isAdapting && caption.isNotBlank() && selectedTargets.isNotEmpty(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("adapt_crosspost_button")
                    ) {
                        if (isAdapting) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(studio.crossAdapting)
                        } else {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(studio.crossAdaptBtn)
                        }
                    }

                    Button(
                        onClick = {
                            onQueuePost(
                                title.ifBlank { caption.take(40) },
                                caption.trim(),
                                mediaType,
                                pickedMediaUri?.toString().orEmpty(),
                                sourcePlatform,
                                selectedTargets.toList(),
                                currentDayKey(),
                                "19:00",
                                autoSendWebhook
                            )
                        },
                        enabled = !isSendingWebhook && caption.isNotBlank() && selectedTargets.isNotEmpty(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("queue_crosspost_button")
                    ) {
                        if (isSendingWebhook) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        } else {
                            Icon(Icons.Rounded.ScheduleSend, contentDescription = null)
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(studio.crossQueueBtn)
                    }
                }
            }
        }

        // Adapted platform previews
        if (adaptedCaptions.isNotEmpty()) {
            item {
                Text(
                    text = studio.crossAdaptedTitle,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            items(adaptedCaptions.entries.toList(), key = { it.key }) { (platformKey, adaptedText) ->
                val preset = PlatformCatalog.findPreset(platformKey)
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            PlatformBadge(
                                platformKey = platformKey,
                                colorHex = preset?.colorHex ?: "#5B5CE6",
                                size = 28.dp
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = preset?.englishName ?: platformKey,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = adaptedText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { onCopyText(adaptedText) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(studio.crossCopyCaption)
                            }
                            Button(
                                onClick = { onShareToExternal(adaptedText, pickedMediaUri?.toString()) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(studio.crossDispatchNow)
                            }
                        }
                    }
                }
            }
        }

        // Collapsible Webhook Automation Bridge
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    TextButton(
                        onClick = { showWebhookConfig = !showWebhookConfig },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Webhook, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = studio.crossWebhookTitle,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = if (showWebhookConfig) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null
                        )
                    }

                    AnimatedVisibility(visible = showWebhookConfig) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            HorizontalDivider()
                            Text(
                                text = studio.crossWebhookHint,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                OutlinedTextField(
                                    value = webhookUrl,
                                    onValueChange = { webhookUrl = it },
                                    label = { Text(studio.crossWebhookUrlLabel) },
                                    textStyle = LocalTextStyle.current.copy(textDirection = TextDirection.Ltr),
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType = KeyboardType.Uri,
                                        imeAction = ImeAction.Done
                                    ),
                                    keyboardActions = KeyboardActions(
                                        onDone = {
                                            focusManager.clearFocus()
                                            keyboardController?.hide()
                                        }
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .hardwareKeyboardSupport(
                                            onEnterAction = {
                                                focusManager.clearFocus()
                                                keyboardController?.hide()
                                                onSaveAutomation(
                                                    autoSendWebhook,
                                                    webhookUrl.trim(),
                                                    automationConfig?.defaultRegion ?: "Global",
                                                    automationConfig?.defaultNiche.orEmpty(),
                                                    selectedTargets.toList()
                                                )
                                            },
                                            moveToNextOnTab = true
                                        )
                                        .testTag("webhook_url_input")
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = studio.crossWebhookAutoToggle,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f)
                                )
                                Switch(
                                    checked = autoSendWebhook,
                                    onCheckedChange = { autoSendWebhook = it }
                                )
                            }
                            Button(
                                onClick = {
                                    onSaveAutomation(
                                        autoSendWebhook,
                                        webhookUrl.trim(),
                                        automationConfig?.defaultRegion ?: "Global",
                                        automationConfig?.defaultNiche.orEmpty(),
                                        selectedTargets.toList()
                                    )
                                },
                                modifier = Modifier.fillMaxWidth().height(48.dp)
                            ) {
                                Text(studio.crossWebhookSave)
                            }
                        }
                    }
                }
            }
        }
    }
}
