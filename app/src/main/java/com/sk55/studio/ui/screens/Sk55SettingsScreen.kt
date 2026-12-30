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
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sk55.studio.BuildConfig
import com.sk55.studio.ble.BleConnectionState
import com.sk55.studio.data.Catalog
import com.sk55.studio.model.AppThemeId
import com.sk55.studio.model.CityInfo
import com.sk55.studio.model.SolarInfo

@Composable
fun Sk55SettingsScreen(
    appTheme: AppThemeId,
    onThemeChange: (AppThemeId) -> Unit,
    city: CityInfo,
    onCityChange: (CityInfo) -> Unit,
    tempUnit: String,
    onTempUnitChange: (String) -> Unit,
    solar: SolarInfo,
    bleState: BleConnectionState,
    bleLogs: List<String>,
    onScanBle: () -> Unit,
    onDisconnectBle: () -> Unit,
    onDemoSim: () -> Unit,
    onClearLogs: () -> Unit,
    onFindWatch: () -> Unit
) {
    val uriHandler = LocalUriHandler.current
    val tempDisplay = if (tempUnit == "F") "${(city.tempC * 9 / 5) + 32}°F" else "${city.tempC}°C"

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // App Colour Theme (Midnight Dark is optional!)
        item {
            CardBox {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("App Colour Theme", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Text("Midnight Dark is optional.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Surface(
                        shape = RoundedCornerShape(99.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Text(
                            appTheme.label,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
                val rows = AppThemeId.values().toList().chunked(2)
                rows.forEach { pair ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { t ->
                            val selected = t == appTheme
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surface,
                                modifier = Modifier
                                    .weight(1f)
                                    .border(
                                        width = if (selected) 2.dp else 1.dp,
                                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .clickable { onThemeChange(t) }
                            ) {
                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Box(Modifier.size(16.dp).clip(CircleShape).background(Color(t.bgHex)).border(1.dp, MaterialTheme.colorScheme.outline, CircleShape))
                                        Box(Modifier.size(16.dp).clip(CircleShape).background(Color(t.primaryHex)))
                                    }
                                    Text(t.label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }

        // Watch Identity — ONLY Find My SK55 (NO Remote Shutter button!)
        item {
            CardBox {
                Text("Watch Identity", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                IdRow("Model", "Kalobee SK55 (360×360)")
                IdRow("MAC", "35:5A:9A:10:5C:2F")
                IdRow("Firmware", "RDJ726_HY_SK55_A_B1K1_R0001_V1.00_H1.0_251211")
                IdRow("Protocol", "RCSP 0xAE00 + NUS 6e40ab01")
                Spacer(Modifier.height(2.dp))
                OutlinedButton(
                    onClick = onFindWatch,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Find My SK55", fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // Location Weather & Sun Times
        item {
            CardBox {
                Text("Location Weather & Sun Times", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Catalog.CITIES.forEach { c ->
                        FilterChip(selected = c.key == city.key, onClick = { onCityChange(c) }, label = { Text(c.name, fontSize = 11.5.sp) })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = tempUnit == "C", onClick = { onTempUnitChange("C") }, label = { Text("°C") })
                    FilterChip(selected = tempUnit == "F", onClick = { onTempUnitChange("F") }, label = { Text("°F") })
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatMini("Sunrise", solar.sunrise, Modifier.weight(1f))
                    StatMini("Sunset", solar.sunset, Modifier.weight(1f))
                    StatMini("Temp", tempDisplay, Modifier.weight(1f))
                }
            }
        }

        // Live BLE Debug Console (great for v0.1 testing on real SK55!)
        if (BuildConfig.SHOW_BLE_DEBUG) {
            item {
                CardBox {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("BLE Debug Console", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Text(bleState.name, fontSize = 10.5.sp, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.primary)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button(onClick = onScanBle, modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp), contentPadding = PaddingValues(6.dp)) {
                            Text("Scan SK55", fontSize = 11.5.sp)
                        }
                        OutlinedButton(onClick = onDisconnectBle, modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp), contentPadding = PaddingValues(6.dp)) {
                            Text("Disconnect", fontSize = 11.5.sp)
                        }
                        OutlinedButton(onClick = onDemoSim, shape = RoundedCornerShape(10.dp), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)) {
                            Text("Sim", fontSize = 11.5.sp)
                        }
                        OutlinedButton(onClick = onClearLogs, shape = RoundedCornerShape(10.dp), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)) {
                            Text("Clear", fontSize = 11.5.sp)
                        }
                    }
                    Surface(
                        color = Color(0xFF090D14),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 100.dp, max = 210.dp)
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            bleLogs.takeLast(14).forEach { line ->
                                Text(line, fontFamily = FontFamily.Monospace, fontSize = 10.sp, color = Color(0xFF86EFAC), lineHeight = 13.sp)
                            }
                        }
                    }
                }
            }
        }

        // Samsung vs Huawei vs SK55 Design Studio
        item {
            CardBox {
                Text("Samsung vs. Huawei vs. SK55 Design Studio", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Catalog.COMPARISON_ROWS.forEach { (feat, other, sk55) ->
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(feat, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Others: $other", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("SK55: $sk55", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                    }
                }
            }
        }

        // About SK55 Design Studio Card
        item {
            CardBox {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("About SK55 Design Studio", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Text("Built by Manoj Kumar Das using Antigravity", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Surface(shape = RoundedCornerShape(99.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                        Text("v${BuildConfig.VERSION_NAME}", fontSize = 10.5.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                Text("How It Started", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Text(
                    "This project began with a simple frustration: the Kalobee SK55 has a crisp, large 360×360 round dial, yet the native RDFit companion app offers limited, dated watch faces and restricted customization. The discussion started by exploring whether the watch OS could be upgraded, and evolved into building this standalone watch manager.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 17.sp
                )
                Text("From Bluetooth Log to Working App", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                StepCard("1. Watch & GATT Discovery", "Recorded the SK55 firmware, MAC (35:5A:9A:10:5C:2F), and 360×360 display from RDFit, then scanned BLE services using nRF Connect.")
                StepCard("2. Bluetooth HCI Snoop Capture", "Enabled Developer Options & Bluetooth HCI Snoop Logging on the vivo X200 Pro, recorded two watch-face installs, and shared btsnoop_hci.log (hcl2-01hsrp.zip, 10,734 HCI records).")
                StepCard("3. Protocol Reverse Engineering", "Decoded the unencrypted JieLi RCSP (0xAE00) upload flow (CRC-16/XMODEM, 4 KB pull blocks, wotaXXXX dial files) and NUS (6e40ab01) sync channel.")
                StepCard("4. Iterative App Building", "Built the interactive preview and now this standalone Kotlin + Jetpack Compose v0.1-debug Android app with 34 local OFL fonts, 13 HD clean backgrounds, Analog/Digital Replicator, health charts, and 5 colour themes.")

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Creator & Contact", fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
                        Text("Name: Manoj Kumar Das", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Email: manoj197j@gmail.com",
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.clickable { uriHandler.openUri("mailto:manoj197j@gmail.com") }
                        )
                        Text(
                            "Contact: +91-9586631923",
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.clickable { uriHandler.openUri("tel:+919586631923") }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CardBox(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable
private fun IdRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(12.dp))
        Text(value, fontSize = 11.5.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun StatMini(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, fontSize = 10.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, fontSize = 13.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
        }
    }
}

@Composable
private fun StepCard(title: String, body: String) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
            Text(body, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, lineHeight = 16.sp)
        }
    }
}
