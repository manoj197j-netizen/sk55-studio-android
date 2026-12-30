package com.sk55.studio.ui.screens

import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.sk55.studio.data.Catalog
import com.sk55.studio.model.HealthRange
import java.io.File
import kotlin.math.roundToInt

@Composable
fun HealthScreen(
    todaySteps: Int,
    stepTarget: Int,
    hr: Int,
    kcal: Int,
    onStepTargetChange: (Int) -> Unit,
    onSimulateMidnightReset: () -> Unit
) {
    val ctx = LocalContext.current
    var range by remember { mutableStateOf(HealthRange.WEEK) }
    var targetInput by remember(stepTarget) { mutableStateOf(stepTarget.toString()) }
    val dataset = remember(range, todaySteps) { Catalog.healthData(range, todaySteps) }
    val progress = (todaySteps.toFloat() / maxOf(1, stepTarget)).coerceIn(0f, 1f)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Health & Activity Trends", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("Auto-resets daily at 12:00 midnight", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                OutlinedButton(
                    onClick = {
                        val csv = buildString {
                            appendLine("label,steps,hrMin,hrAvg,hrMax,kcal,spo2")
                            dataset.labels.forEachIndexed { i, lbl ->
                                appendLine("$lbl,${dataset.steps[i]},${dataset.hrMin[i]},${dataset.hrAvg[i]},${dataset.hrMax[i]},${dataset.kcal[i]},${dataset.spo2[i]}")
                            }
                        }
                        val file = File(ctx.cacheDir, "sk55_health_${range.name.lowercase()}.csv")
                        file.writeText(csv)
                        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/csv"
                            putExtra(Intent.EXTRA_STREAM, uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        ctx.startActivity(Intent.createChooser(intent, "Export Health CSV"))
                    },
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) { Text("CSV", fontSize = 12.sp) }
            }
        }

        // Editable daily step target + midnight reset test
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("%,d / %,d steps".format(todaySteps, stepTarget), fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            Text("${(progress * 100).roundToInt()}% of goal · $kcal kcal · ♥ $hr BPM", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        TextButton(onClick = onSimulateMidnightReset) {
                            Text("Test Midnight", fontSize = 11.sp)
                        }
                    }
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = targetInput,
                            onValueChange = { targetInput = it.filter(Char::isDigit).take(5) },
                            label = { Text("Daily Step Target", fontSize = 12.sp) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                targetInput.toIntOrNull()?.let { onStepTargetChange(it.coerceIn(1000, 50000)) }
                            },
                            shape = RoundedCornerShape(12.dp)
                        ) { Text("Update") }
                    }
                }
            }
        }

        // Range selector
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HealthRange.values().forEach { r ->
                    FilterChip(
                        selected = range == r,
                        onClick = { range = r },
                        label = { Text(r.label) },
                        shape = RoundedCornerShape(99.dp)
                    )
                }
            }
        }

        item {
            BarMetricCard(
                title = "Steps Trend",
                labels = dataset.labels,
                values = dataset.steps.map { it.toFloat() },
                color = MaterialTheme.colorScheme.primary,
                unit = "steps"
            )
        }
        item {
            LineMetricCard(
                title = "Heart Rate Variation (Avg / Max BPM)",
                labels = dataset.labels,
                primary = dataset.hrAvg.map { it.toFloat() },
                secondary = dataset.hrMax.map { it.toFloat() },
                colorPrimary = Color(0xFFEF4444),
                colorSecondary = Color(0xFFF59E0B)
            )
        }
        item {
            BarMetricCard(
                title = "Calories Burned (kcal)",
                labels = dataset.labels,
                values = dataset.kcal.map { it.toFloat() },
                color = Color(0xFFEA580C),
                unit = "kcal"
            )
        }
        item {
            LineMetricCard(
                title = "SpO₂ Blood Oxygen (%)",
                labels = dataset.labels,
                primary = dataset.spo2.map { it.toFloat() },
                secondary = null,
                colorPrimary = Color(0xFF059669),
                colorSecondary = Color.Transparent,
                minVal = 92f,
                maxVal = 100f
            )
        }
    }
}

@Composable
private fun BarMetricCard(
    title: String,
    labels: List<String>,
    values: List<Float>,
    color: Color,
    unit: String
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(title, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text("Peak ${values.maxOrNull()?.roundToInt() ?: 0} $unit", fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val maxV = (values.maxOrNull() ?: 1f).coerceAtLeast(1f)
            Canvas(modifier = Modifier.fillMaxWidth().height(120.dp)) {
                val n = values.size.coerceAtLeast(1)
                val slot = size.width / n
                val bw = slot * 0.54f
                values.forEachIndexed { i, v ->
                    val h = (v / maxV) * (size.height - 10f)
                    drawRoundRect(
                        color = color,
                        topLeft = Offset(i * slot + (slot - bw) / 2f, size.height - h),
                        size = Size(bw, h.coerceAtLeast(4f)),
                        cornerRadius = CornerRadius(6f, 6f)
                    )
                }
            }
            // Dates on X-axis!
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                labels.forEach { lbl ->
                    Text(lbl, fontSize = 9.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun LineMetricCard(
    title: String,
    labels: List<String>,
    primary: List<Float>,
    secondary: List<Float>?,
    colorPrimary: Color,
    colorSecondary: Color,
    minVal: Float? = null,
    maxVal: Float? = null
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            val lo = minVal ?: ((primary.minOrNull() ?: 40f) - 10f)
            val hi = maxVal ?: ((secondary?.maxOrNull() ?: primary.maxOrNull() ?: 120f) + 10f)
            val span = (hi - lo).coerceAtLeast(1f)
            Canvas(modifier = Modifier.fillMaxWidth().height(110.dp)) {
                fun plot(series: List<Float>, col: Color) {
                    if (series.size < 2) return
                    val path = Path()
                    series.forEachIndexed { i, v ->
                        val x = (i.toFloat() / (series.size - 1)) * size.width
                        val y = size.height - ((v - lo) / span) * (size.height - 12f) - 6f
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        drawCircle(col, radius = 4f, center = Offset(x, y))
                    }
                    drawPath(path, col, style = Stroke(width = 3.5f))
                }
                secondary?.let { plot(it, colorSecondary) }
                plot(primary, colorPrimary)
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                labels.forEach { lbl ->
                    Text(lbl, fontSize = 9.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
            }
        }
    }
}
