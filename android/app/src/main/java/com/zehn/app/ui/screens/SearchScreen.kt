package com.zehn.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.zehn.app.data.EntityCategory
import com.zehn.app.ui.ZehnUiState
import com.zehn.app.ui.components.SectionHeader
import com.zehn.app.ui.components.StatusPill
import com.zehn.app.ui.components.categoryColor
import com.zehn.app.ui.components.formatCompactTimestamp
import com.zehn.app.ui.theme.ZehnColors

@Composable
fun SearchScreen(
    ui: ZehnUiState,
    onQueryChanged: (String) -> Unit,
    onOpenEntity: (Int) -> Unit,
    onOpenTrace: (Int) -> Unit,
) {
    val res = ui.searchResults
    Column(modifier = Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = ui.searchQuery,
            onValueChange = onQueryChanged,
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = "Search") },
            trailingIcon = {
                if (ui.isSearching) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = ZehnColors.AccentSky,
                    )
                } else if (ui.searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onQueryChanged("") }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Clear")
                    }
                }
            },
            placeholder = {
                Text(
                    "Search people, places, facts, observations… | جستجو",
                    color = ZehnColors.TextMuted,
                )
            },
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = ZehnColors.AccentSky,
                unfocusedBorderColor = ZehnColors.Border,
                focusedContainerColor = ZehnColors.Surface,
                unfocusedContainerColor = ZehnColors.Surface,
            ),
        )

        if (ui.searchQuery.isBlank()) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Bilingual Read-Only Search",
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    text = "Matches Entity names, types, attribute values, Relationships, and raw Observations across English and Persian (normalizing ی/ي, ک/ك, and ZWNJ).",
                    style = MaterialTheme.typography.bodySmall,
                    color = ZehnColors.TextSecondary,
                )
            }
            return
        }

        val total = res.entities.size + res.relationships.size + res.observations.size
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (total == 0 && !ui.isSearching) {
                item {
                    Text(
                        text = "No matches for “${ui.searchQuery}”.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ZehnColors.TextSecondary,
                    )
                }
            }

            if (res.entities.isNotEmpty()) {
                item { SectionHeader("Entities", "${res.entities.size}") }
                items(res.entities, key = { "ent-${it.id}" }) { hit ->
                    val accent = categoryColor(EntityCategory.fromEntityType(hit.entityType))
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenEntity(hit.id) },
                        shape = RoundedCornerShape(14.dp),
                        color = ZehnColors.Surface,
                        border = BorderStroke(1.dp, ZehnColors.Border),
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(hit.name, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "matched in ${hit.matchedIn.joinToString(", ")}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ZehnColors.TextMuted,
                                )
                            }
                            StatusPill(text = hit.entityType, color = accent)
                        }
                    }
                }
            }

            if (res.relationships.isNotEmpty()) {
                item { SectionHeader("Relationships", "${res.relationships.size}") }
                items(res.relationships, key = { "rel-${it.relationshipId}" }) { hit ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenTrace(hit.relationshipId) },
                        shape = RoundedCornerShape(14.dp),
                        color = ZehnColors.Surface,
                        border = BorderStroke(1.dp, ZehnColors.Border),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = "${hit.sourceEntityName} —[${hit.relationType}]→ ${hit.targetEntityName}",
                                style = MaterialTheme.typography.titleSmall,
                                color = ZehnColors.AccentEmerald,
                            )
                            Text(
                                text = "Obs #${hit.observationId}: “${hit.observationText}”",
                                style = MaterialTheme.typography.bodySmall,
                                color = ZehnColors.TextMuted,
                            )
                        }
                    }
                }
            }

            if (res.observations.isNotEmpty()) {
                item { SectionHeader("Observations", "${res.observations.size}") }
                items(res.observations, key = { "obs-${it.id}" }) { hit ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = ZehnColors.Surface,
                        border = BorderStroke(1.dp, ZehnColors.Border),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "Obs #${hit.id}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = ZehnColors.AccentSky,
                                )
                                Text(
                                    text = formatCompactTimestamp(hit.createdAt),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ZehnColors.TextMuted,
                                )
                            }
                            Text(
                                text = "“${hit.rawText}”",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
            }
        }
    }
}
