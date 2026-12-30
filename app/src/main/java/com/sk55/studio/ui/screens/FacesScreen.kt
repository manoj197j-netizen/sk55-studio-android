package com.sk55.studio.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sk55.studio.ble.BleConnectionState
import com.sk55.studio.data.Catalog
import com.sk55.studio.model.WatchFace
import com.sk55.studio.render.LiveWatchState
import com.sk55.studio.ui.components.WatchDialView
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun FacesScreen(
    allFaces: List<WatchFace>,
    activeFace: WatchFace,
    favorites: Set<String>,
    liveState: LiveWatchState,
    tickSeconds: Long,
    bleState: BleConnectionState,
    bleLabel: String,
    selectedCategory: String,
    onCategoryChange: (String) -> Unit,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    onSelectFace: (WatchFace) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onEditFace: (WatchFace) -> Unit,
    onPushFace: (WatchFace) -> Unit,
    onToggleSecondHand: () -> Unit,
    onSyncTime: () -> Unit,
    onSyncSensors: () -> Unit,
    onBleAction: () -> Unit
) {
    val timeStr = remember(tickSeconds) { SimpleDateFormat("HH:mm:ss", Locale.US).format(Date()) }
    val filtered = remember(allFaces, favorites, selectedCategory, searchQuery) {
        val q = searchQuery.trim().lowercase()
        allFaces.filter { f ->
            val catOk = when (selectedCategory) {
                "All" -> true
                "Favorites" -> f.id in favorites
                else -> f.category == selectedCategory
            }
            val qOk = q.isEmpty() || f.name.lowercase().contains(q) ||
                f.category.lowercase().contains(q) || f.description.lowercase().contains(q) ||
                f.tags.any { it.lowercase().contains(q) }
            catOk && qOk
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Hero SK55 Preview Card — LANDING TAB ONLY, NO Bat/Steps sliders!
        item(key = "hero") {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(20.dp))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        WatchDialView(
                            face = activeFace,
                            liveState = liveState,
                            tickSeconds = tickSeconds,
                            size = 140.dp,
                            renderPx = 360,
                            bezelWidth = 4.dp
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Kalobee SK55", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            val dotCol = when (bleState) {
                                BleConnectionState.CONNECTED -> Color(0xFF16A34A)
                                BleConnectionState.DEMO_SIMULATION -> Color(0xFF2563EB)
                                BleConnectionState.SCANNING, BleConnectionState.CONNECTING -> Color(0xFFF59E0B)
                                BleConnectionState.DISCONNECTED -> Color(0xFFEF4444)
                            }
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(99.dp))
                                    .background(dotCol.copy(alpha = 0.12f))
                                    .border(1.dp, dotCol.copy(alpha = 0.4f), RoundedCornerShape(99.dp))
                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(Modifier.size(7.dp).clip(CircleShape).background(dotCol))
                                Text(bleLabel, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = dotCol, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text(
                                "Active: ${activeFace.name}",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                "Bat: ${liveState.battery}%  Steps: ${java.text.NumberFormat.getIntegerInstance(Locale.US).format(liveState.steps)}",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                "Time: $timeStr  ↑${liveState.solar.sunrise} ↓${liveState.solar.sunset}",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // Clean action row — NO battery or steps adjust sliders!
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onToggleSecondHand,
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text("Sec Hand: ${if (liveState.showSecondHand) "ON" else "OFF"}", fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = onSyncTime,
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text("Sync Time", fontSize = 12.sp)
                        }
                        Button(
                            onClick = onSyncSensors,
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text("Sync Sensors", fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = onBleAction,
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                if (bleState == BleConnectionState.CONNECTED) "Disconnect"
                                else if (bleState == BleConnectionState.DISCONNECTED) "Connect"
                                else "Disconnect",
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }
        }

        // Search & Categories ('All' first, 'Favorites' always second!)
        item(key = "filters") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchChange,
                    placeholder = { Text("Search daylight, train, titanium, ivory…", fontSize = 13.sp) },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Catalog.CATEGORIES.forEach { cat ->
                        val selected = selectedCategory == cat
                        val label = if (cat == "Favorites") "♥ Favorites (${favorites.size})" else cat
                        FilterChip(
                            selected = selected,
                            onClick = { onCategoryChange(cat) },
                            label = { Text(label, fontSize = 12.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium) },
                            shape = RoundedCornerShape(99.dp)
                        )
                    }
                }
            }
        }

        // 2-column responsive watch face grid
        val rows = filtered.chunked(2)
        items(rows.size) { rowIdx ->
            val pair = rows[rowIdx]
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                pair.forEach { face ->
                    WatchFaceCard(
                        face = face,
                        isActive = face.id == activeFace.id,
                        isFav = face.id in favorites,
                        liveState = liveState,
                        tickSeconds = tickSeconds,
                        onSelect = { onSelectFace(face) },
                        onToggleFav = { onToggleFavorite(face.id) },
                        onEdit = { onEditFace(face) },
                        onPush = { onPushFace(face) },
                        modifier = Modifier.weight(1f)
                    )
                }
                if (pair.size == 1) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "No watch faces match this filter.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun WatchFaceCard(
    face: WatchFace,
    isActive: Boolean,
    isFav: Boolean,
    liveState: LiveWatchState,
    tickSeconds: Long,
    onSelect: () -> Unit,
    onToggleFav: () -> Unit,
    onEdit: () -> Unit,
    onPush: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier
            .border(
                width = if (isActive) 2.dp else 1.dp,
                color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                shape = RoundedCornerShape(18.dp)
            )
            .clickable { onSelect() }
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                WatchDialView(
                    face = face,
                    liveState = liveState,
                    tickSeconds = tickSeconds,
                    size = 132.dp,
                    renderPx = 240,
                    bezelWidth = 3.dp,
                    modifier = Modifier.align(Alignment.Center)
                )
                IconButton(
                    onClick = onToggleFav,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.9f))
                        .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                ) {
                    Icon(
                        imageVector = if (isFav) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                        contentDescription = "Favorite",
                        tint = if (isFav) Color(0xFFEF4444) else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        face.name,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (isActive) {
                        Text(
                            "Active",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF16A34A)
                        )
                    }
                }
                Text(
                    face.description,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 14.sp
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedButton(
                    onClick = onEdit,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)
                ) {
                    Text("Edit", fontSize = 11.sp)
                }
                Button(
                    onClick = onPush,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)
                ) {
                    Text(if (isActive) "Active" else "Push", fontSize = 11.sp)
                }
            }
        }
    }
}
