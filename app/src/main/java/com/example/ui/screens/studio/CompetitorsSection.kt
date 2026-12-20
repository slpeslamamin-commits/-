package com.example.ui.screens.studio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.CompetitorInsight
import com.example.data.PlatformCatalog
import com.example.i18n.StudioStrings
import com.example.ui.components.PlatformBadge

@Composable
fun CompetitorsSection(
    competitors: List<CompetitorInsight>,
    defaultNiche: String,
    defaultRegion: String,
    isAnalyzing: Boolean,
    studio: StudioStrings,
    onAnalyze: (name: String, platformKey: String, region: String, niche: String, handle: String) -> Unit,
    onDelete: (String) -> Unit
) {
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

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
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

                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(studio.compNameLabel) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("competitor_name_input")
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = niche,
                            onValueChange = { niche = it },
                            label = { Text(studio.nicheLabel) },
                            placeholder = { Text(studio.nicheHint, maxLines = 1) },
                            singleLine = true,
                            modifier = Modifier.weight(1.3f).testTag("competitor_niche_input")
                        )
                        OutlinedTextField(
                            value = handle,
                            onValueChange = { handle = it },
                            label = { Text(studio.compHandleLabel) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Text(
                        text = studio.compPlatformLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(PlatformCatalog.corePresets, key = { it.key }) { preset ->
                            FilterChip(
                                selected = selectedPlatform == preset.key,
                                onClick = { selectedPlatform = preset.key },
                                label = { Text(preset.englishName) },
                                leadingIcon = {
                                    PlatformBadge(
                                        platformKey = preset.key,
                                        colorHex = preset.colorHex,
                                        size = 20.dp
                                    )
                                }
                            )
                        }
                    }

                    Text(
                        text = studio.regionLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(regions, key = { it.first }) { (key, label) ->
                            FilterChip(
                                selected = selectedRegion == key,
                                onClick = { selectedRegion = key },
                                label = { Text(label) }
                            )
                        }
                    }

                    Button(
                        onClick = {
                            onAnalyze(name.trim(), selectedPlatform, selectedRegion, niche.trim(), handle.trim())
                        },
                        enabled = !isAnalyzing && name.isNotBlank() && niche.isNotBlank(),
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
                            Text(studio.compAnalyzing)
                        } else {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(studio.compAnalyzeBtn)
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
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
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
    onDelete: () -> Unit
) {
    val preset = PlatformCatalog.findPreset(competitor.platformKey)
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
                        style = MaterialTheme.typography.titleMedium,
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
                        style = MaterialTheme.typography.bodySmall,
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

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricPill(
                    label = studio.compFollowers,
                    value = competitor.followersEstimate.ifBlank { "—" },
                    modifier = Modifier.weight(1f)
                )
                MetricPill(
                    label = studio.compFrequency,
                    value = competitor.postingFrequency.ifBlank { "—" },
                    modifier = Modifier.weight(1f)
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            InsightBlock(title = studio.compStrengths, body = competitor.strengths)
            InsightBlock(title = studio.compGaps, body = competitor.contentGaps)
            InsightBlock(title = studio.compHooks, body = competitor.viralHooks)
            InsightBlock(title = studio.compStrategy, body = competitor.recommendedStrategy)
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
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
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
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
