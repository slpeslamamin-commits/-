package com.example.ui.screens

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.AutomationConfig
import com.example.data.CompetitorInsight
import com.example.data.ContentSuggestion
import com.example.data.ScheduledPost
import com.example.data.SocialLink
import com.example.i18n.studioStringsFor
import com.example.ui.screens.studio.CompetitorsSection
import com.example.ui.screens.studio.CrossPostSection
import com.example.ui.screens.studio.ScheduleSection
import com.example.ui.screens.studio.SuggestionsSection

@Composable
fun StudioScreen(
    languageCode: String,
    linkedPlatforms: List<SocialLink>,
    competitors: List<CompetitorInsight>,
    suggestions: List<ContentSuggestion>,
    scheduledPosts: List<ScheduledPost>,
    automationConfig: AutomationConfig?,
    adaptedCaptions: Map<String, String>,
    isAnalyzingCompetitor: Boolean,
    isDiscoveringCompetitors: Boolean,
    isGeneratingIdeas: Boolean,
    isGeneratingSchedule: Boolean,
    isAdaptingPost: Boolean,
    isSendingWebhook: Boolean,
    aiError: String?,
    onDismissError: () -> Unit,
    onAnalyzeCompetitor: (name: String, platformKey: String, region: String, niche: String, handle: String) -> Unit,
    onAutoDiscoverCompetitors: (niche: String, platformKey: String, region: String) -> Unit,
    onSendCompetitorToIdeas: (CompetitorInsight) -> Unit,
    onDeleteCompetitor: (String) -> Unit,
    onGenerateIdeas: (niche: String, region: String) -> Unit,
    onScheduleSuggestion: (ContentSuggestion) -> Unit,
    onDeleteSuggestion: (String) -> Unit,
    onGenerateWeeklySchedule: (niche: String, region: String) -> Unit,
    onShareScheduledPost: (ScheduledPost) -> Unit,
    onMarkPlatformDone: (ScheduledPost, String) -> Unit,
    onTogglePostStatus: (ScheduledPost) -> Unit,
    onDeleteScheduledPost: (String) -> Unit,
    onAdaptPost: (caption: String, mediaType: String, source: String, targets: List<String>) -> Unit,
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
    onShareExternal: (text: String, mediaUri: String?) -> Unit,
    onCopyText: (String) -> Unit,
    onSaveAutomation: (autoCrossPost: Boolean, webhookUrl: String, defaultRegion: String, defaultNiche: String, targets: List<String>) -> Unit
) {
    val studio = studioStringsFor(languageCode)
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    val tabs = listOf(
        studio.tabCompetitors,
        studio.tabIdeas,
        studio.tabSchedule,
        studio.tabCrossPost
    )
    val connectedKeys = linkedPlatforms.filter { it.active }.map { it.platformKey }.distinct()
    val defaultNiche = automationConfig?.defaultNiche.orEmpty()
    val defaultRegion = automationConfig?.defaultRegion.orEmpty().ifBlank { "Global" }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = studio.title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = studio.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            SingleChoiceSegmentedButtonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("studio_tab_bar")
            ) {
                tabs.forEachIndexed { index, label ->
                    SegmentedButton(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = tabs.size),
                        icon = {},
                        label = {
                            Text(
                                text = label,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    )
                }
            }

            if (!aiError.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.errorContainer
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = aiError,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = onDismissError) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = studio.dismiss,
                                tint = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }
            }
        }

        Crossfade(
            targetState = selectedTab,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            label = "studio_section"
        ) { tab ->
            when (tab) {
                0 -> CompetitorsSection(
                    competitors = competitors,
                    defaultNiche = defaultNiche,
                    defaultRegion = defaultRegion,
                    isAnalyzing = isAnalyzingCompetitor,
                    isDiscovering = isDiscoveringCompetitors,
                    studio = studio,
                    onAnalyze = onAnalyzeCompetitor,
                    onAutoDiscover = onAutoDiscoverCompetitors,
                    onSendToIdeas = onSendCompetitorToIdeas,
                    onDelete = onDeleteCompetitor
                )

                1 -> SuggestionsSection(
                    suggestions = suggestions,
                    defaultNiche = defaultNiche,
                    defaultRegion = defaultRegion,
                    isGenerating = isGeneratingIdeas,
                    studio = studio,
                    onGenerate = onGenerateIdeas,
                    onSchedule = onScheduleSuggestion,
                    onCopyText = onCopyText,
                    onDelete = onDeleteSuggestion
                )

                2 -> ScheduleSection(
                    posts = scheduledPosts,
                    defaultNiche = defaultNiche,
                    defaultRegion = defaultRegion,
                    isGenerating = isGeneratingSchedule,
                    languageCode = languageCode,
                    studio = studio,
                    onGenerateWeek = onGenerateWeeklySchedule,
                    onSharePost = onShareScheduledPost,
                    onMarkPlatformDone = onMarkPlatformDone,
                    onToggleStatus = onTogglePostStatus,
                    onDeletePost = onDeleteScheduledPost
                )

                else -> CrossPostSection(
                    connectedPlatformKeys = connectedKeys,
                    automationConfig = automationConfig,
                    adaptedCaptions = adaptedCaptions,
                    isAdapting = isAdaptingPost,
                    isSendingWebhook = isSendingWebhook,
                    studio = studio,
                    onAdaptForPlatforms = onAdaptPost,
                    onQueuePost = onQueuePost,
                    onShareToExternal = onShareExternal,
                    onCopyText = onCopyText,
                    onSaveAutomation = onSaveAutomation
                )
            }
        }
    }
}
