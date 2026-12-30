package com.sk55.studio.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.sk55.studio.ble.UploadProgress
import com.sk55.studio.model.WatchFace
import com.sk55.studio.render.LiveWatchState
import com.sk55.studio.render.WatchFaceRenderer
import java.util.Calendar

@Composable
fun WatchDialView(
    face: WatchFace,
    liveState: LiveWatchState,
    tickSeconds: Long,
    modifier: Modifier = Modifier,
    size: Dp = 152.dp,
    renderPx: Int = 360,
    bezelWidth: Dp = 4.dp,
    overridePhoto: Bitmap? = null
) {
    val ctx = LocalContext.current
    val result by remember(face, liveState, tickSeconds, renderPx, overridePhoto) {
        derivedStateOf {
            runCatching {
                WatchFaceRenderer.renderToBitmap(ctx, face, liveState, renderPx, Calendar.getInstance(), overridePhoto)
            }
        }
    }
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(Color(0xFF0F172A))
            .border(bezelWidth, Color(0xFF1E3A5F), CircleShape)
            .padding(2.dp)
            .clip(CircleShape),
        contentAlignment = Alignment.Center
    ) {
        val bmp = result.getOrNull()
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = face.name,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        } else {
            Text(
                result.exceptionOrNull()?.javaClass?.simpleName ?: "Err",
                color = Color(0xFFFCA5A5),
                fontSize = 10.sp
            )
        }
    }
}

@Composable
fun ColorSwatchRow(
    selectedColorHex: Int,
    colors: List<Pair<Int, String>>,
    onPick: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        colors.forEach { (hex, _) ->
            val selected = (selectedColorHex and 0xFFFFFF) == (hex and 0xFFFFFF)
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color(hex))
                    .border(
                        width = if (selected) 3.dp else 1.dp,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                        shape = CircleShape
                    )
                    .clickable { onPick(hex) }
            )
        }
    }
}

@Composable
fun BleUploadDialog(
    progress: UploadProgress,
    onDismiss: () -> Unit
) {
    if (!progress.active) return
    Dialog(onDismissRequest = { if (progress.done) onDismiss() }) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(progress.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    progress.fileName,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.primary
                )
                LinearProgressIndicator(
                    progress = { progress.percent.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        progress.stage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        "${(progress.percent * 100).toInt()}%",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                }
                if (progress.logLine.isNotBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            progress.logLine,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = if (progress.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
                if (progress.done) {
                    Button(
                        onClick = onDismiss,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Done")
                    }
                }
            }
        }
    }
}
