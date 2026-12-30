package com.sk55.studio.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sk55.studio.data.Catalog
import com.sk55.studio.model.*
import com.sk55.studio.render.LiveWatchState
import com.sk55.studio.render.SampleRefKind
import com.sk55.studio.render.WatchFaceReplicator
import com.sk55.studio.ui.components.ColorSwatchRow
import com.sk55.studio.ui.components.WatchDialView
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class RepPhase { IDLE, PROCESSING, DONE }

private val REP_PART_LIST = listOf(
    "time" to "Main Time",
    "date" to "Date",
    "hr" to "Heart Rate",
    "steps" to "Steps",
    "battery" to "Battery",
    "sun" to "Sun Times",
    "bg" to "Background",
    "hands" to "Watch Hands"
)

private val ACCENT_SWATCHES = listOf(
    0xFFF8FAFC.toInt() to "White",
    0xFF0F172A.toInt() to "Ink",
    0xFF38BDF8.toInt() to "Sky",
    0xFF22C55E.toInt() to "Green",
    0xFFF59E0B.toInt() to "Amber",
    0xFFEF4444.toInt() to "Red",
    0xFFA855F7.toInt() to "Violet",
    0xFFFACC15.toInt() to "Gold"
)

@Composable
fun ReplicateScreen(
    liveState: LiveWatchState,
    tickSeconds: Long,
    libraryFonts: List<ExtractedAsset>,
    libraryHands: List<ExtractedAsset>,
    onBatteryTestChange: (Int) -> Unit,
    onToggleSecondHand: (Boolean) -> Unit,
    onSaveExtractedToLibrary: (ExtractedAsset, ExtractedAsset) -> Unit,
    onSaveFace: (WatchFace) -> Unit,
    onPushFace: (WatchFace) -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var phase by remember { mutableStateOf(RepPhase.IDLE) }
    var stagePct by remember { mutableStateOf(0f) }
    var stageText by remember { mutableStateOf("") }
    var sourceBmp by remember { mutableStateOf<Bitmap?>(null) }
    var lastSampleKind by remember { mutableStateOf<SampleRefKind?>(null) }
    var config by remember { mutableStateOf(CustomDialConfig()) }
    var faceName by remember { mutableStateOf("Custom Replica") }
    var category by remember { mutableStateOf("Replicated") }
    var passCount by remember { mutableStateOf(0) } // 0..2 re-extractions (max 2)
    var accuracy by remember { mutableStateOf(85) }
    var selectedPart by remember { mutableStateOf("time") }

    val saveCategories = remember { Catalog.CATEGORIES.filter { it != "All" && it != "Favorites" } }

    fun runPipeline(reExtract: Boolean, uploadedBmp: Bitmap? = null, sampleKind: SampleRefKind? = null, nameHint: String = "Uploaded Replica") {
        val nextPass = if (reExtract) (passCount + 1).coerceAtMost(2) else 0
        passCount = nextPass
        phase = RepPhase.PROCESSING
        stagePct = 0.05f
        scope.launch {
            WatchFaceReplicator.PIPELINE_STAGES.forEachIndexed { idx, label ->
                stageText = label
                stagePct = (idx + 1).toFloat() / WatchFaceReplicator.PIPELINE_STAGES.size
                delay(240)
            }
            val result = when {
                sampleKind != null -> WatchFaceReplicator.buildSample(ctx, sampleKind, nextPass)
                uploadedBmp != null -> WatchFaceReplicator.analyzeUploadedImage(uploadedBmp, nameHint, nextPass)
                lastSampleKind != null -> WatchFaceReplicator.buildSample(ctx, lastSampleKind!!, nextPass)
                sourceBmp != null -> WatchFaceReplicator.analyzeUploadedImage(sourceBmp!!, faceName, nextPass)
                else -> WatchFaceReplicator.buildSample(ctx, SampleRefKind.SPEEDO, nextPass)
            }
            sourceBmp = result.sourceBitmap
            config = result.config
            if (!reExtract) faceName = result.suggestedName
            accuracy = result.baseAccuracy
            phase = RepPhase.DONE
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            runCatching {
                ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
            }.getOrNull()?.let { bmp ->
                lastSampleKind = null
                runPipeline(reExtract = false, uploadedBmp = bmp, nameHint = "Photo Replica")
            }
        }
    }

    val previewFace = remember(faceName, category, config, accuracy, passCount) {
        WatchFace(
            id = "rep-preview",
            name = faceName.ifBlank { "Custom Replica" },
            category = category,
            description = "Pass ${passCount + 1}/3 ($accuracy%) · ${config.compType.label}",
            tags = listOf("REPLICA", config.compType.name),
            renderer = BuiltinRenderer.CUSTOM,
            isLight = config.isLight,
            customConfig = config
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Upload-first card at top only
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Watch Face Replicator", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "Upload any Analog, Hybrid, or Digital watch face image. Extracts clean background, hands, fonts & complications (bar / speedometer / % / none).",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = { picker.launch("image/*") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Upload Reference Image")
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SampleRefKind.values().forEach { kind ->
                            OutlinedButton(
                                onClick = {
                                    lastSampleKind = kind
                                    runPipeline(reExtract = false, sampleKind = kind)
                                },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(kind.label, fontSize = 11.5.sp)
                            }
                        }
                    }
                }
            }
        }

        // Progress-bar-only processing state!
        if (phase == RepPhase.PROCESSING) {
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(18.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("Replicating Watch Face…", fontWeight = FontWeight.Bold)
                        LinearProgressIndicator(
                            progress = { stagePct },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(10.dp)
                                .clip(RoundedCornerShape(5.dp))
                        )
                        Text(
                            "${(stagePct * 100).toInt()}% · $stageText",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        if (phase == RepPhase.DONE && sourceBmp != null) {
            // Side-by-side preview card + Re-Extract / Delete
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text("Side-by-Side Replication Preview", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Text(
                                "Pass ${passCount + 1}/3 · Accuracy: $accuracy% · ${config.compType.label}",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            val left = 2 - passCount
                            OutlinedButton(
                                onClick = { runPipeline(reExtract = true) },
                                enabled = left > 0,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text(if (left > 0) "Re-Extract ($left left)" else "Max 2/2", fontSize = 12.sp)
                            }
                            OutlinedButton(
                                onClick = {
                                    sourceBmp = null; passCount = 0; phase = RepPhase.IDLE
                                },
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text("Delete Face", fontSize = 12.sp)
                            }
                        }

                        // Original vs Reconstructed Live Preview
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(190.dp)
                                    .clip(CircleShape)
                                    .border(2.dp, MaterialTheme.colorScheme.outline, CircleShape)
                            ) {
                                Image(
                                    bitmap = sourceBmp!!.asImageBitmap(),
                                    contentDescription = "Original Reference",
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop
                                )
                            }
                            Text("Original Uploaded Reference", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            WatchDialView(
                                face = previewFace,
                                liveState = liveState,
                                tickSeconds = tickSeconds,
                                size = 200.dp,
                                renderPx = 360
                            )
                            Text("Reconstructed Live Watch (Pre-Push Preview)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF16A34A))
                        }
                    }
                }
            }

            // Customize Specific Watch Part (includes Background & Watch Hands!)
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Customize Specific Watch Part", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            REP_PART_LIST.forEach { (key, label) ->
                                FilterChip(
                                    selected = selectedPart == key,
                                    onClick = { selectedPart = key },
                                    label = { Text(label, fontSize = 11.5.sp) },
                                    shape = RoundedCornerShape(10.dp)
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                when (selectedPart) {
                                    "bg" -> {
                                        Text("Dial Color (#%06X)".format(config.bgColorHex and 0xFFFFFF), fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                        ColorSwatchRow(
                                            selectedColorHex = config.bgColorHex,
                                            colors = Catalog.BG_SWATCHES,
                                            onPick = { hex ->
                                                val light = Catalog.isLightColor(hex)
                                                config = config.copy(
                                                    bgColorHex = hex,
                                                    isLight = light,
                                                    timePart = config.timePart.copy(colorHex = if (light) 0xFF0F172A.toInt() else 0xFFF8FAFC.toInt()),
                                                    datePart = config.datePart.copy(colorHex = if (light) 0xFF0369A1.toInt() else 0xFF38BDF8.toInt())
                                                )
                                            }
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            FilterChip(
                                                selected = !config.isLight,
                                                onClick = {
                                                    config = config.copy(
                                                        isLight = false,
                                                        timePart = config.timePart.copy(colorHex = 0xFFF8FAFC.toInt()),
                                                        datePart = config.datePart.copy(colorHex = 0xFF38BDF8.toInt())
                                                    )
                                                },
                                                label = { Text("Dark Dial") }
                                            )
                                            FilterChip(
                                                selected = config.isLight,
                                                onClick = {
                                                    config = config.copy(
                                                        isLight = true,
                                                        timePart = config.timePart.copy(colorHex = 0xFF0F172A.toInt()),
                                                        datePart = config.datePart.copy(colorHex = 0xFF0369A1.toInt())
                                                    )
                                                },
                                                label = { Text("Light Dial") }
                                            )
                                        }
                                        Text("Scale / Tick Marks", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            ScaleStyle.values().forEach { s ->
                                                FilterChip(
                                                    selected = config.scaleStyle == s,
                                                    onClick = { config = config.copy(scaleStyle = s) },
                                                    label = { Text(s.label, fontSize = 11.sp) }
                                                )
                                            }
                                        }
                                    }

                                    "hands" -> {
                                        Text("Hand Style", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            HandStyle.values().forEach { h ->
                                                FilterChip(
                                                    selected = config.handStyle == h,
                                                    onClick = { config = config.copy(handStyle = h) },
                                                    label = { Text(h.label, fontSize = 11.sp) }
                                                )
                                            }
                                        }
                                        Text("Hour & Minute Hand Color", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                        ColorSwatchRow(
                                            selectedColorHex = config.handColorHex ?: (if (config.isLight) 0xFF0F172A.toInt() else 0xFFF8FAFC.toInt()),
                                            colors = ACCENT_SWATCHES,
                                            onPick = { hex -> config = config.copy(handColorHex = hex) }
                                        )
                                        Text("Second Hand Color", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                        ColorSwatchRow(
                                            selectedColorHex = config.secColorHex ?: config.accentColorHex,
                                            colors = ACCENT_SWATCHES,
                                            onPick = { hex -> config = config.copy(secColorHex = hex) }
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Checkbox(checked = liveState.showSecondHand, onCheckedChange = onToggleSecondHand)
                                                Text("Display Second Hand", fontSize = 12.sp)
                                            }
                                            if (config.layout == DialLayout.DIGITAL) {
                                                TextButton(onClick = { config = config.copy(layout = DialLayout.HYBRID) }) {
                                                    Text("Show Hands", fontSize = 11.sp)
                                                }
                                            } else {
                                                TextButton(onClick = { config = config.copy(handColorHex = null, secColorHex = null) }) {
                                                    Text("Reset colors", fontSize = 11.sp)
                                                }
                                            }
                                        }
                                    }

                                    else -> {
                                        val curPart = when (selectedPart) {
                                            "date" -> config.datePart
                                            "hr" -> config.hrPart
                                            "steps" -> config.stepsPart
                                            "battery" -> config.batPart
                                            "sun" -> config.sunPart
                                            else -> config.timePart
                                        }
                                        fun updatePart(newP: PartStyle) {
                                            config = when (selectedPart) {
                                                "date" -> config.copy(datePart = newP)
                                                "hr" -> config.copy(hrPart = newP)
                                                "steps" -> config.copy(stepsPart = newP)
                                                "battery" -> config.copy(batPart = newP)
                                                "sun" -> config.copy(sunPart = newP)
                                                else -> config.copy(timePart = newP)
                                            }
                                        }
                                        val maxSz = if (selectedPart == "time") (if (config.layout == DialLayout.HYBRID) 46 else 64) else 20

                                        Text("Font", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Catalog.FONTS.take(16).forEach { f ->
                                                FilterChip(
                                                    selected = curPart.fontKey == f.key,
                                                    onClick = { updatePart(curPart.copy(fontKey = f.key)) },
                                                    label = { Text(f.label, fontSize = 11.sp) }
                                                )
                                            }
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                            FilterChip(
                                                selected = curPart.bold,
                                                onClick = { updatePart(curPart.copy(bold = !curPart.bold)) },
                                                label = { Text("B", fontWeight = FontWeight.Bold) }
                                            )
                                            FilterChip(
                                                selected = curPart.italic,
                                                onClick = { updatePart(curPart.copy(italic = !curPart.italic)) },
                                                label = { Text("I", fontStyle = FontStyle.Italic) }
                                            )
                                            Spacer(Modifier.width(4.dp))
                                            Text("Size ${curPart.sizeSp} / max $maxSz", fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                                        }
                                        Slider(
                                            value = curPart.sizeSp.coerceIn(9, maxSz).toFloat(),
                                            onValueChange = { updatePart(curPart.copy(sizeSp = it.toInt())) },
                                            valueRange = 9f..maxSz.toFloat()
                                        )
                                        ColorSwatchRow(
                                            selectedColorHex = curPart.colorHex,
                                            colors = ACCENT_SWATCHES,
                                            onPick = { hex -> updatePart(curPart.copy(colorHex = hex)) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Battery complication mode + live test slider + Layout + Save/Push
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Extracted Battery Complication", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text(WatchFaceReplicator.summaryFor(config), fontSize = 11.5.sp, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            BatteryCompType.values().forEach { ct ->
                                FilterChip(
                                    selected = config.compType == ct,
                                    onClick = {
                                        config = config.copy(
                                            compType = ct,
                                            edges = config.edges.deduped(excludeBattery = ct != BatteryCompType.NONE)
                                        )
                                    },
                                    label = { Text(ct.label.substringBefore(" "), fontSize = 11.sp) }
                                )
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Test Bat:", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            Slider(
                                value = liveState.battery.toFloat(),
                                onValueChange = { onBatteryTestChange(it.toInt()) },
                                valueRange = 0f..100f,
                                modifier = Modifier.weight(1f)
                            )
                            Text("${liveState.battery}%", fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                        }

                        Text("Dial Layout", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            DialLayout.values().forEach { l ->
                                FilterChip(
                                    selected = config.layout == l,
                                    onClick = { config = config.copy(layout = l) },
                                    label = { Text(l.label.substringBefore(" "), fontSize = 11.sp) }
                                )
                            }
                        }

                        OutlinedTextField(
                            value = faceName,
                            onValueChange = { faceName = it },
                            label = { Text("Watch Face Name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text("Assign Category", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            saveCategories.forEach { cat ->
                                FilterChip(
                                    selected = category == cat,
                                    onClick = { category = cat },
                                    label = { Text(cat, fontSize = 11.sp) }
                                )
                            }
                        }

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    val prefix = faceName.split(" ").take(2).joinToString(" ")
                                    val fAsset = ExtractedAsset("$prefix Font", Catalog.fontByKey(config.timePart.fontKey).label, config.timePart.fontKey)
                                    val hAsset = ExtractedAsset("$prefix Hands", config.handStyle.label, config.handStyle.name)
                                    onSaveExtractedToLibrary(fAsset, hAsset)
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp)
                            ) { Text("Save Parts", fontSize = 12.sp) }
                            OutlinedButton(
                                onClick = {
                                    onSaveFace(previewFace.copy(id = "rep-${System.currentTimeMillis()}"))
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp)
                            ) { Text("Save Face", fontSize = 12.sp) }
                            Button(
                                onClick = { onPushFace(previewFace.copy(id = "rep-${System.currentTimeMillis()}")) },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp)
                            ) { Text("Push", fontSize = 12.sp) }
                        }
                    }
                }
            }
        }

        // Persistent Extracted Font & Hand Library
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Extracted Font & Hand Library (${libraryFonts.size + libraryHands.size})", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    if (libraryFonts.isEmpty() && libraryHands.isEmpty()) {
                        Text("Tap 'Save Parts' after replicating to store extracted fonts and hands here.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        libraryFonts.forEach { a ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0xFF090D14))
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(a.name, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                Text(a.detail, color = Color(0xFF38BDF8), fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                            }
                        }
                        libraryHands.forEach { a ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(a.name, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                Text(a.detail, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}
