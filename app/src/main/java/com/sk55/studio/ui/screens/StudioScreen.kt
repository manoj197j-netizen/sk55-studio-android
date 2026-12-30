package com.sk55.studio.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sk55.studio.data.Catalog
import com.sk55.studio.model.*
import com.sk55.studio.render.LiveWatchState
import com.sk55.studio.ui.components.ColorSwatchRow
import com.sk55.studio.ui.components.WatchDialView

@Composable
fun StudioScreen(
    initialFace: WatchFace?,
    liveState: LiveWatchState,
    tickSeconds: Long,
    onSaveCustomFace: (WatchFace) -> Unit,
    onPushFace: (WatchFace) -> Unit
) {
    val isHdSeed = initialFace?.hdKey != null && initialFace.bgDrawableRes != null
    var name by remember(initialFace) { mutableStateOf(initialFace?.let { "${it.name} Mod" } ?: "My Custom SK55") }
    var cfg by remember(initialFace) {
        mutableStateOf(
            initialFace?.customConfig ?: CustomDialConfig(
                layout = DialLayout.HYBRID,
                bgColorHex = if (initialFace?.isLight == true) 0xFFF3EAD8.toInt() else 0xFF0F172A.toInt(),
                isLight = initialFace?.isLight == true,
                accentColorHex = initialFace?.accentColorHex ?: 0xFF38BDF8.toInt(),
                handStyle = initialFace?.handStyle ?: HandStyle.TITANIUM,
                // Keep exact Gallery HD dial intact when editing!
                useEdges = !isHdSeed,
                hdKey = initialFace?.hdKey,
                bgDrawableRes = initialFace?.bgDrawableRes,
                overrideFontKey = null,
                overrideHandStyle = null,
                timePart = PartStyle(
                    fontKey = initialFace?.fontKey ?: "orbitron_700",
                    colorHex = if (initialFace?.isLight == true) 0xFF0F172A.toInt() else 0xFFF8FAFC.toInt(),
                    sizeSp = 36
                )
            )
        )
    }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            cfg = cfg.copy(photoUriString = uri.toString())
        }
    }

    val previewFace = remember(initialFace, name, cfg) {
        // When editing a non-HD procedural dial (like Express Loop 60 / Ivory Heritage / Cottage Horizon)
        // keep its exact renderer unless the user replaces the background or switches layout!
        val keepBuiltin = initialFace != null && initialFace.hdKey == null && initialFace.customConfig == null && cfg.photoUriString == null
        WatchFace(
            id = "studio-preview",
            name = name.ifBlank { "Custom SK55" },
            category = initialFace?.category ?: "Custom",
            description = if (cfg.hdKey != null) "Edited ${initialFace?.name ?: "HD"} dial" else "Custom ${Catalog.fontByKey(cfg.timePart.fontKey).label} dial",
            tags = listOf("CUSTOM", "3D"),
            renderer = if (keepBuiltin) initialFace!!.renderer else BuiltinRenderer.CUSTOM,
            bgDrawableRes = cfg.bgDrawableRes ?: initialFace?.bgDrawableRes,
            hdKey = cfg.hdKey,
            isLight = cfg.isLight,
            customConfig = if (keepBuiltin) null else cfg
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(20.dp))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    WatchDialView(
                        face = previewFace,
                        liveState = liveState,
                        tickSeconds = tickSeconds,
                        size = 210.dp,
                        renderPx = 360
                    )
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Custom Face Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { photoPicker.launch("image/*") }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) {
                            Text("Set Photo BG", fontSize = 12.sp)
                        }
                        if (cfg.photoUriString != null) {
                            OutlinedButton(onClick = { cfg = cfg.copy(photoUriString = null) }, shape = RoundedCornerShape(12.dp)) {
                                Text("Clear BG", fontSize = 12.sp)
                            }
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { onSaveCustomFace(previewFace.copy(id = "custom-${System.currentTimeMillis()}")) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) { Text("Save to Gallery") }
                        Button(
                            onClick = { onPushFace(previewFace.copy(id = "custom-${System.currentTimeMillis()}")) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) { Text("Push to SK55") }
                    }
                }
            }
        }

        // Typography & Font selection (all 34 local OFL fonts!)
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Typography (34 Local Fonts)", fontWeight = FontWeight.Bold)
                        if (cfg.overrideFontKey != null) {
                            TextButton(onClick = { cfg = cfg.copy(overrideFontKey = null) }) {
                                Text("Reset Default", fontSize = 11.sp)
                            }
                        }
                    }
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Catalog.FONTS.forEach { f ->
                            val curKey = if (cfg.hdKey != null) (cfg.overrideFontKey ?: cfg.timePart.fontKey) else cfg.timePart.fontKey
                            FilterChip(
                                selected = curKey == f.key,
                                onClick = {
                                    cfg = cfg.copy(
                                        overrideFontKey = f.key,
                                        timePart = cfg.timePart.copy(fontKey = f.key)
                                    )
                                },
                                label = { Text(f.label, fontSize = 11.sp) }
                            )
                        }
                    }
                    if (cfg.hdKey == null) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            FilterChip(
                                selected = cfg.timePart.bold,
                                onClick = { cfg = cfg.copy(timePart = cfg.timePart.copy(bold = !cfg.timePart.bold)) },
                                label = { Text("B", fontWeight = FontWeight.Bold) }
                            )
                            FilterChip(
                                selected = cfg.timePart.italic,
                                onClick = { cfg = cfg.copy(timePart = cfg.timePart.copy(italic = !cfg.timePart.italic)) },
                                label = { Text("I", fontStyle = FontStyle.Italic) }
                            )
                            Text("Size ${cfg.timePart.sizeSp}px", fontSize = 12.sp)
                        }
                        val maxSz = if (cfg.layout == DialLayout.HYBRID) 46f else 64f
                        Slider(
                            value = cfg.timePart.sizeSp.toFloat().coerceIn(18f, maxSz),
                            onValueChange = { cfg = cfg.copy(timePart = cfg.timePart.copy(sizeSp = it.toInt())) },
                            valueRange = 18f..maxSz
                        )
                        Text("Background Swatches", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        ColorSwatchRow(
                            selectedColorHex = cfg.bgColorHex,
                            colors = Catalog.BG_SWATCHES,
                            onPick = { hex ->
                                val light = Catalog.isLightColor(hex)
                                cfg = cfg.copy(
                                    bgColorHex = hex,
                                    isLight = light,
                                    timePart = cfg.timePart.copy(colorHex = if (light) 0xFF0F172A.toInt() else 0xFFF8FAFC.toInt()),
                                    datePart = cfg.datePart.copy(colorHex = if (light) 0xFF0369A1.toInt() else 0xFF38BDF8.toInt())
                                )
                            }
                        )
                    } else {
                        Text(
                            "Editing HD face directly — your font, hand, and 4-edge choices apply on top of the exact Gallery dial.",
                            fontSize = 11.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Hands & 4-Edge Complications
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Hands & 4-Edge Slots", fontWeight = FontWeight.Bold)
                    if (cfg.hdKey == null) {
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            DialLayout.values().forEach { l ->
                                FilterChip(selected = cfg.layout == l, onClick = { cfg = cfg.copy(layout = l) }, label = { Text(l.label.substringBefore(" "), fontSize = 11.sp) })
                            }
                        }
                    }
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        HandStyle.values().forEach { h ->
                            val curHand = cfg.overrideHandStyle ?: cfg.handStyle
                            FilterChip(
                                selected = curHand == h,
                                onClick = { cfg = cfg.copy(handStyle = h, overrideHandStyle = h) },
                                label = { Text(h.label, fontSize = 11.sp) }
                            )
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("4-Part Side Edge Complications", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Switch(checked = cfg.useEdges, onCheckedChange = { cfg = cfg.copy(useEdges = it) })
                    }
                    if (cfg.useEdges) {
                        EdgeSlotRow("Top-Left", cfg.edges.tl) { c -> cfg = cfg.copy(edges = cfg.edges.copy(tl = c).deduped(cfg.compType != BatteryCompType.NONE)) }
                        EdgeSlotRow("Top-Right", cfg.edges.tr) { c -> cfg = cfg.copy(edges = cfg.edges.copy(tr = c).deduped(cfg.compType != BatteryCompType.NONE)) }
                        EdgeSlotRow("Bottom-Right", cfg.edges.br) { c -> cfg = cfg.copy(edges = cfg.edges.copy(br = c).deduped(cfg.compType != BatteryCompType.NONE)) }
                        EdgeSlotRow("Bottom-Left", cfg.edges.bl) { c -> cfg = cfg.copy(edges = cfg.edges.copy(bl = c).deduped(cfg.compType != BatteryCompType.NONE)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun EdgeSlotRow(label: String, current: EdgeComp, onPick: (EdgeComp) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("$label: ${current.label}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            EdgeComp.values().forEach { c ->
                FilterChip(
                    selected = current == c,
                    onClick = { onPick(c) },
                    label = { Text(c.shortLabel, fontSize = 10.5.sp) }
                )
            }
        }
    }
}
