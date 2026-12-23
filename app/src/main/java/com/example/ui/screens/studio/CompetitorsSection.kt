package com.example.ui.screens.studio

import android.net.Uri
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.data.CompetitorInsight
import com.example.data.PlatformCatalog
import com.example.data.isAiDiscovered
import com.example.i18n.StudioStrings
import com.example.ui.components.PlatformBadge
import com.example.ui.components.hardwareKeyboardSupport

private data class DetectedCompetitorProfile(
    val platformKey: String,
    val cleanHandle: String,
    val cleanName: String
)

private fun detectCompetitorProfileUrl(rawInput: String): DetectedCompetitorProfile? {
    val trimmed = rawInput.trim()
    if (trimmed.isEmpty()) return null
    val looksLikeUrl = trimmed.startsWith("http://", ignoreCase = true) ||
        trimmed.startsWith("https://", ignoreCase = true) ||
        trimmed.startsWith("www.", ignoreCase = true) ||
        listOf(
            "youtube.com/", "youtu.be/",
            "facebook.com/", "fb.com/",
            "threads.net/",
            "x.com/", "twitter.com/",
            "instagram.com/",
            "tiktok.com/"
        ).any { trimmed.contains(it, ignoreCase = true) }
    if (!looksLikeUrl) return null

    val normalized = if (trimmed.startsWith("http://", ignoreCase = true) ||
        trimmed.startsWith("https://", ignoreCase = true)
    ) trimmed else "https://$trimmed"

    val uri = runCatching { Uri.parse(normalized) }.getOrNull() ?: return null
    val host = uri.host?.lowercase()?.removePrefix("www.")?.removePrefix("m.") ?: return null
    val segments = uri.pathSegments.filter { it.isNotBlank() }

    val platformKey = when {
        host == "youtube.com" || host.endsWith(".youtube.com") || host == "youtu.be" -> "youtube"
        host == "facebook.com" || host.endsWith(".facebook.com") || host == "fb.com" -> "facebook"
        host == "threads.net" || host.endsWith(".threads.net") -> "threads"
        host == "x.com" || host.endsWith(".x.com") || host == "twitter.com" || host.endsWith(".twitter.com") -> "x"
        host == "instagram.com" || host.endsWith(".instagram.com") -> "instagram"
        host == "tiktok.com" || host.endsWith(".tiktok.com") -> "tiktok"
        else -> return null
    }

    val skipSegments = setOf(
        "watch", "shorts", "playlist", "feed", "results",
        "share", "reel", "reels", "p", "tv", "stories",
        "explore", "home", "i", "intent", "status", "video", "hashtag"
    )

    val rawSegment = when (platformKey) {
        "youtube" -> {
            val atSeg = segments.firstOrNull { it.startsWith("@") }
            when {
                atSeg != null -> atSeg
                segments.size >= 2 && segments[0].lowercase() in setOf("c", "channel", "user") -> segments[1]
                else -> segments.firstOrNull { it.lowercase() !in skipSegments }
            }
        }
        "threads", "tiktok" -> {
            segments.firstOrNull { it.startsWith("@") }
                ?: segments.firstOrNull { it.lowercase() !in skipSegments }
        }
        "facebook" -> {
            if (segments.firstOrNull()?.equals("profile.php", ignoreCase = true) == true) {
                uri.getQueryParameter("id")?.takeIf { it.isNotBlank() }
            } else {
                segments.firstOrNull { it.lowercase() !in skipSegments }
            }
        }
        else -> segments.firstOrNull { it.lowercase() !in skipSegments }
    }?.trim()?.removePrefix("@")?.takeIf { it.isNotBlank() } ?: return null

    return DetectedCompetitorProfile(
        platformKey = platformKey,
        cleanHandle = "@$rawSegment",
        cleanName = rawSegment
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CompetitorsSection(
    competitors: List<CompetitorInsight>,
    defaultNiche: String,
    defaultRegion: String,
    isAnalyzing: Boolean,
    isDiscovering: Boolean,
    studio: StudioStrings,
    onAnalyze: (name: String, platformKey: String, region: String, niche: String, handle: String) -> Unit,
    onAutoDiscover: (niche: String, platformKey: String, region: String) -> Unit,
    onSendToIdeas: (CompetitorInsight) -> Unit,
    onDelete: (String) -> Unit
) {
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val regions = remember(studio) {
        listOf(
            "Global" to studio.regionGlobal,
            "Middle East" to studio.regionMena,
            "Gulf" to studio.regionGulf,
            "Egypt" to studio.regionEgypt,
            "Europe" to studio.regionEurope,
            "Americas" to studio.regionAmericas,
            "Asia" to studio.regionAsia
        )
    }
    var name by remember { mutableStateOf("") }
    var handle by remember { mutableStateOf("") }
    var niche by remember(defaultNiche) { mutableStateOf(defaultNiche) }
    var selectedRegion by remember(defaultRegion) { mutableStateOf(defaultRegion.ifBlank { "Global" }) }
    var selectedPlatform by remember { mutableStateOf("youtube") }

    val canAnalyze = !isAnalyzing && !isDiscovering && name.isNotBlank() && niche.isNotBlank()
    val textFieldColors = OutlinedTextFieldDefaults.colors(
        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f)
    )
    val platformRows = remember {
        PlatformCatalog.corePresets.take(6).chunked(3)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Public,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = studio.tabCompetitors,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    // Prominent Auto-Discover & Analyze secondary action
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        FilledTonalButton(
                            onClick = {
                                focusManager.clearFocus()
                                keyboardController?.hide()
                                onAutoDiscover(niche.trim(), selectedPlatform, selectedRegion)
                            },
                            enabled = !isDiscovering && !isAnalyzing,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(
                                width = 1.dp,
                                color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.6f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("auto_discover_competitors_button")
                        ) {
                            if (isDiscovering) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = studio.compAutoDiscovering,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.TravelExplore,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = studio.compAutoDiscoverBtn,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Text(
                            text = studio.compAutoDiscoverSub,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                    OutlinedTextField(
                        value = name,
                        onValueChange = { input ->
                            val detected = detectCompetitorProfileUrl(input)
                            if (detected != null) {
                                selectedPlatform = detected.platformKey
                                handle = detected.cleanHandle
                                name = detected.cleanName
                            } else {
                                name = input
                            }
                        },
                        label = {
                            Text(
                                text = studio.compNameLabel,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        textStyle = LocalTextStyle.current.copy(textDirection = TextDirection.Content),
                        singleLine = true,
                        maxLines = 1,
                        colors = textFieldColors,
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
                                onEnterAction = { focusManager.moveFocus(FocusDirection.Down) },
                                moveToNextOnTab = true
                            )
                            .testTag("competitor_name_input")
                    )

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        OutlinedTextField(
                            value = niche,
                            onValueChange = { niche = it },
                            label = {
                                Text(
                                    text = studio.nicheLabel,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            placeholder = {
                                Text(
                                    text = studio.nicheHint,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            textStyle = LocalTextStyle.current.copy(textDirection = TextDirection.Content),
                            singleLine = true,
                            maxLines = 1,
                            colors = textFieldColors,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Text,
                                imeAction = ImeAction.Next
                            ),
                            keyboardActions = KeyboardActions(
                                onNext = { focusManager.moveFocus(FocusDirection.Next) }
                            ),
                            modifier = Modifier
                                .weight(1.25f)
                                .hardwareKeyboardSupport(
                                    onEnterAction = { focusManager.moveFocus(FocusDirection.Next) },
                                    moveToNextOnTab = true
                                )
                                .testTag("competitor_niche_input")
                        )
                        OutlinedTextField(
                            value = handle,
                            onValueChange = { input ->
                                val detected = detectCompetitorProfileUrl(input)
                                if (detected != null) {
                                    selectedPlatform = detected.platformKey
                                    handle = detected.cleanHandle
                                } else {
                                    handle = input
                                }
                            },
                            label = {
                                Text(
                                    text = studio.compHandleLabel,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            placeholder = {
                                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                    Text(
                                        text = "@handle",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            },
                            textStyle = LocalTextStyle.current.copy(textDirection = TextDirection.Ltr),
                            singleLine = true,
                            maxLines = 1,
                            colors = textFieldColors,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Text,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(
                                onDone = {
                                    focusManager.clearFocus()
                                    keyboardController?.hide()
                                }
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .hardwareKeyboardSupport(
                                    onEnterAction = {
                                        focusManager.clearFocus()
                                        keyboardController?.hide()
                                        if (canAnalyze) {
                                            onAnalyze(name.trim(), selectedPlatform, selectedRegion, niche.trim(), handle.trim())
                                        }
                                    },
                                    moveToNextOnTab = true
                                )
                        )
                    }

                    Text(
                        text = studio.compPlatformLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        platformRows.forEach { rowPresets ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                rowPresets.forEach { preset ->
                                    val isSelected = selectedPlatform == preset.key
                                    Surface(
                                        onClick = { selectedPlatform = preset.key },
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.secondaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.surface
                                        },
                                        border = BorderStroke(
                                            width = 1.dp,
                                            color = if (isSelected) {
                                                MaterialTheme.colorScheme.secondary.copy(alpha = 0.7f)
                                            } else {
                                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f)
                                            }
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .padding(horizontal = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.Center
                                        ) {
                                            PlatformBadge(
                                                platformKey = preset.key,
                                                colorHex = preset.colorHex,
                                                size = 16.dp
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = preset.englishName,
                                                style = MaterialTheme.typography.labelMedium.copy(
                                                    fontSize = 11.5.sp,
                                                    letterSpacing = (-0.1).sp
                                                ),
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                color = if (isSelected) {
                                                    MaterialTheme.colorScheme.onSecondaryContainer
                                                } else {
                                                    MaterialTheme.colorScheme.onSurface
                                                },
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Text(
                        text = studio.regionLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        regions.forEach { (key, label) ->
                            val isSelected = selectedRegion == key
                            FilterChip(
                                selected = isSelected,
                                onClick = { selectedRegion = key },
                                label = { Text(label, maxLines = 1) },
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = isSelected,
                                    borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f),
                                    selectedBorderColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.7f),
                                    borderWidth = 1.dp,
                                    selectedBorderWidth = 1.dp
                                )
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Button(
                            onClick = {
                                onAnalyze(name.trim(), selectedPlatform, selectedRegion, niche.trim(), handle.trim())
                            },
                            enabled = canAnalyze,
                            colors = ButtonDefaults.buttonColors(
                                disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("analyze_competitor_button")
                        ) {
                            if (isAnalyzing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(studio.compAnalyzing, maxLines = 1)
                            } else {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(studio.compAnalyzeBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }

                        if (!isAnalyzing && !canAnalyze) {
                            Text(
                                text = studio.compAnalyzeHint,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        if (competitors.isEmpty()) {
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Insights,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(36.dp)
                        )
                        Text(
                            text = studio.compEmptyTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = studio.compEmptySubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(competitors, key = { it.id }) { comp ->
                CompetitorCard(
                    competitor = comp,
                    studio = studio,
                    onSendToIdeas = { onSendToIdeas(comp) },
                    onDelete = { onDelete(comp.id) }
                )
            }
        }
    }
}

@Composable
private fun CompetitorCard(
    competitor: CompetitorInsight,
    studio: StudioStrings,
    onSendToIdeas: () -> Unit,
    onDelete: () -> Unit
) {
    val preset = PlatformCatalog.findPreset(competitor.platformKey)
    val isDiscovered = competitor.isAiDiscovered()
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PlatformBadge(
                    platformKey = competitor.platformKey,
                    colorHex = preset?.colorHex ?: "#5B5CE6",
                    size = 42.dp
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = competitor.name,
                        style = MaterialTheme.typography.titleMedium.copy(
                            textDirection = TextDirection.Content
                        ),
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = listOfNotNull(
                            competitor.niche.takeIf { it.isNotBlank() },
                            competitor.region.takeIf { it.isNotBlank() },
                            competitor.handle.takeIf { it.isNotBlank() }
                        ).joinToString(" • "),
                        style = MaterialTheme.typography.bodySmall.copy(
                            textDirection = TextDirection.Content
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Outlined.Delete,
                        contentDescription = studio.dismiss,
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }

            if (isDiscovered) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                    border = BorderStroke(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = studio.compAiBadge,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricPill(
                    label = if (isDiscovered) studio.compAiTierLabel else studio.compFollowers,
                    value = competitor.followersEstimate.ifBlank { "—" },
                    modifier = Modifier.weight(1f)
                )
                MetricPill(
                    label = if (isDiscovered) studio.compBestWindowLabel else studio.compFrequency,
                    value = competitor.postingFrequency.ifBlank { "—" },
                    modifier = Modifier.weight(1f)
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            if (isDiscovered) {
                KpiInsightBlock(
                    icon = Icons.Rounded.TrendingUp,
                    title = studio.compKpiViews,
                    subtitle = studio.compKpiViewsSub,
                    body = competitor.viralHooks
                )
                KpiInsightBlock(
                    icon = Icons.Rounded.Forum,
                    title = studio.compKpiEngagement,
                    subtitle = studio.compKpiEngagementSub,
                    body = competitor.strengths
                )
                KpiInsightBlock(
                    icon = Icons.Rounded.Lightbulb,
                    title = studio.compKpiGaps,
                    subtitle = studio.compKpiGapsSub,
                    body = competitor.contentGaps
                )
                KpiInsightBlock(
                    icon = Icons.Rounded.Public,
                    title = studio.compKpiGlobal,
                    subtitle = studio.compKpiGlobalSub,
                    body = competitor.recommendedStrategy
                )
            } else {
                InsightBlock(title = studio.compStrengths, body = competitor.strengths)
                InsightBlock(title = studio.compGaps, body = competitor.contentGaps)
                InsightBlock(title = studio.compHooks, body = competitor.viralHooks)
                InsightBlock(title = studio.compStrategy, body = competitor.recommendedStrategy)
            }

            FilledTonalButton(
                onClick = onSendToIdeas,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("competitor_send_to_ideas_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lightbulb,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = studio.compSendToIdeasBtn,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun MetricPill(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f)
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall.copy(
                    textDirection = TextDirection.Content
                ),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun KpiInsightBlock(
    icon: ImageVector,
    title: String,
    subtitle: String,
    body: String
) {
    if (body.isBlank()) return
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall.copy(
                    textDirection = TextDirection.Content
                ),
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun InsightBlock(title: String, body: String) {
    if (body.isBlank()) return
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodySmall.copy(
                textDirection = TextDirection.Content
            ),
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
