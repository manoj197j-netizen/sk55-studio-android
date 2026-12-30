package com.sk55.studio

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.sk55.studio.ble.BleConnectionState
import com.sk55.studio.ble.Sk55BleManager
import com.sk55.studio.ble.WotaEncoder
import com.sk55.studio.data.Catalog
import com.sk55.studio.data.StudioPrefs
import com.sk55.studio.model.*
import com.sk55.studio.render.LiveWatchState
import com.sk55.studio.render.WatchFaceRenderer
import com.sk55.studio.ui.components.BleUploadDialog
import com.sk55.studio.ui.screens.*
import com.sk55.studio.ui.theme.Sk55StudioTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val crashPrefs = getSharedPreferences("sk55_crash_log", MODE_PRIVATE)
        val prevHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            val stack = "[${thread.name}] ${android.util.Log.getStackTraceString(throwable)}"
            android.util.Log.e("SK55Crash", stack)
            crashPrefs.edit()
                .putString("last_crash", stack)
                .putInt("last_crash_ver", BuildConfig.VERSION_CODE)
                .commit()
            prevHandler?.uncaughtException(thread, throwable)
        }

        val savedCrashVer = crashPrefs.getInt("last_crash_ver", 0)
        val savedCrash = if (savedCrashVer == BuildConfig.VERSION_CODE) crashPrefs.getString("last_crash", null) else null
        if (savedCrashVer < BuildConfig.VERSION_CODE && crashPrefs.contains("last_crash")) {
            crashPrefs.edit().remove("last_crash").remove("last_crash_ver").apply()
        }
        if (!savedCrash.isNullOrBlank()) {
            setContent {
                var showReport by remember { mutableStateOf(true) }
                if (showReport) {
                    CrashReportScreen(
                        title = "SK55 Design Studio Crash Log",
                        trace = savedCrash,
                        onRetry = {
                            crashPrefs.edit().remove("last_crash").commit()
                            showReport = false
                            recreate()
                        }
                    )
                }
            }
            return
        }

        try {
            val prefs = StudioPrefs(applicationContext)
            val ble = Sk55BleManager(applicationContext)
            setContent {
                Sk55StudioApp(prefs = prefs, ble = ble)
            }
        } catch (t: Throwable) {
            val trace = android.util.Log.getStackTraceString(t)
            crashPrefs.edit().putString("last_crash", trace).commit()
            setContent {
                CrashReportScreen(
                    title = "SK55 Design Studio Startup Error",
                    trace = trace,
                    onRetry = {
                        crashPrefs.edit().remove("last_crash").commit()
                        recreate()
                    }
                )
            }
        }
    }
}

@Composable
private fun CrashReportScreen(title: String, trace: String, onRetry: () -> Unit) {
    val ctx = LocalContext.current
    MaterialTheme {
        Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFFFFFFFF)) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(title, fontWeight = FontWeight.Bold, fontSize = 19.sp, color = Color(0xFFDC2626))
                Text(
                    "Please take a screenshot or tap Copy and share this error so we can fix it immediately.",
                    fontSize = 12.5.sp,
                    color = Color(0xFF334155)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = {
                            val cm = ctx.getSystemService(android.content.ClipboardManager::class.java)
                            cm?.setPrimaryClip(android.content.ClipData.newPlainText("SK55 Crash", trace))
                            Toast.makeText(ctx, "Crash log copied!", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("Copy Log") }
                    OutlinedButton(onClick = onRetry, modifier = Modifier.weight(1f)) {
                        Text("Clear & Retry")
                    }
                }
                Surface(
                    color = Color(0xFF0F172A),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f).fillMaxWidth()
                ) {
                    val scroll = rememberScrollState()
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(12.dp)
                            .verticalScroll(scroll)
                    ) {
                        SelectionContainer {
                            Text(
                                trace,
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                                color = Color(0xFFFCA5A5),
                                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun tabIcon(tab: AppTab): ImageVector = when (tab) {
    AppTab.FACES -> Icons.Outlined.Watch
    AppTab.REPLICATE -> Icons.Outlined.AutoAwesome
    AppTab.STUDIO -> Icons.Outlined.Brush
    AppTab.HEALTH -> Icons.Outlined.MonitorHeart
    AppTab.SK55 -> Icons.Outlined.Settings
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Sk55StudioApp(prefs: StudioPrefs, ble: Sk55BleManager) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var appTheme by remember { mutableStateOf(prefs.loadTheme()) }
    var activeTab by remember { mutableStateOf(AppTab.FACES) }
    var selectedCategory by remember { mutableStateOf("All") }
    var searchQuery by remember { mutableStateOf("") }

    var favorites by remember { mutableStateOf(prefs.loadFavorites()) }
    var customFaces by remember { mutableStateOf<List<WatchFace>>(emptyList()) }
    val allFaces = remember(customFaces) { customFaces + Catalog.WATCH_FACES }

    var activeFaceId by remember { mutableStateOf(prefs.loadActiveFaceId()) }
    val activeFace = remember(allFaces, activeFaceId) {
        allFaces.firstOrNull { it.id == activeFaceId } ?: Catalog.WATCH_FACES.first()
    }
    var studioSeedFace by remember { mutableStateOf<WatchFace?>(null) }

    var battery by remember { mutableStateOf(60) }
    var steps by remember { mutableStateOf(prefs.seedStepsIfFirstLaunch()) }
    var hr by remember { mutableStateOf(73) }
    var stepTarget by remember { mutableStateOf(prefs.loadStepTarget()) }
    var showSecondHand by remember { mutableStateOf(prefs.loadShowSecondHand()) }
    var city by remember { mutableStateOf(Catalog.CITIES.firstOrNull { it.key == prefs.loadCityKey() } ?: Catalog.CITIES.first()) }
    var tempUnit by remember { mutableStateOf(prefs.loadTempUnit()) }
    val solar = remember(city) { Catalog.calcSolarTimes(city) }

    var libFonts by remember { mutableStateOf(prefs.loadLibraryFonts()) }
    var libHands by remember { mutableStateOf(prefs.loadLibraryHands()) }

    val bleState by ble.connectionState.collectAsState()
    val bleLabel by ble.connectedDeviceLabel.collectAsState()
    val bleLogs by ble.debugLogs.collectAsState()
    val uploadProgress by ble.uploadProgress.collectAsState()

    var tickSeconds by remember { mutableStateOf(0L) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000L)
            tickSeconds++
        }
    }

    val liveState = LiveWatchState(
        battery = battery,
        steps = steps,
        hr = hr,
        kcal = (steps * 0.062f).toInt(),
        tempC = city.tempC,
        tempUnit = tempUnit,
        solar = solar,
        showSecondHand = showSecondHand,
        stepTarget = stepTarget
    )

    // Back button from any non-landing tab returns to Landing (Faces)!
    BackHandler(enabled = activeTab != AppTab.FACES) {
        activeTab = AppTab.FACES
    }

    // Request BLE permissions & attempt auto-connect on launch
    val requiredPerms = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        if (granted.values.all { it }) ble.startScanAndConnect()
        else ble.enableDemoSimulation()
    }

    LaunchedEffect(Unit) {
        val allGranted = requiredPerms.all {
            ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED
        }
        if (allGranted) ble.startScanAndConnect()
        else ble.log("Tap 'Scan SK55' to grant BLE permissions or continue in Demo Sim")
    }

    fun pushWatchFace(face: WatchFace) {
        activeFaceId = face.id
        prefs.saveActiveFaceId(face.id)
        if (face.id.startsWith("rep-") || face.id.startsWith("custom-")) {
            if (customFaces.none { it.id == face.id }) customFaces = listOf(face) + customFaces
        }
        scope.launch {
            val pkg = withContext(Dispatchers.Default) {
                val bg360 = WatchFaceRenderer.renderToBitmap(ctx, face, liveState, 360)
                val pv180 = WatchFaceRenderer.renderToBitmap(ctx, face, liveState, 180)
                WotaEncoder.compileFromBitmaps(bg360, pv180)
            }
            ble.uploadWatchFace(face.name, pkg) {
                Toast.makeText(ctx, "Pushed ${face.name} (${pkg.fileName})", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun triggerBleScan() {
        val allGranted = requiredPerms.all {
            ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED
        }
        if (allGranted) ble.startScanAndConnect()
        else permLauncher.launch(requiredPerms)
    }

    Sk55StudioTheme(themeId = appTheme) {
        Scaffold(
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                    navigationIcon = {
                        if (activeTab != AppTab.FACES) {
                            IconButton(onClick = { activeTab = AppTab.FACES }) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to Faces")
                            }
                        }
                    },
                    title = {
                        Column {
                            Text("SK55 Design Studio", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            Text("v${BuildConfig.VERSION_NAME} · 360×360", fontSize = 10.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    },
                    actions = {
                        // Quick theme dots
                        Row(
                            modifier = Modifier.padding(end = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AppThemeId.values().forEach { t ->
                                val active = t == appTheme
                                Box(
                                    modifier = Modifier
                                        .size(if (active) 19.dp else 15.dp)
                                        .clip(CircleShape)
                                        .background(Color(t.primaryHex))
                                        .border(
                                            width = if (active) 2.dp else 1.dp,
                                            color = if (active) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                            shape = CircleShape
                                        )
                                        .clickable {
                                            appTheme = t
                                            prefs.saveTheme(t)
                                        }
                                )
                            }
                        }
                    }
                )
            },
            bottomBar = {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                    AppTab.values().forEach { tab ->
                        NavigationBarItem(
                            selected = activeTab == tab,
                            onClick = { activeTab = tab },
                            icon = { Icon(tabIcon(tab), contentDescription = tab.label) },
                            label = { Text(tab.label, fontSize = 11.sp, maxLines = 1) }
                        )
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .padding(innerPadding)
            ) {
                when (activeTab) {
                    AppTab.FACES -> FacesScreen(
                        allFaces = allFaces,
                        activeFace = activeFace,
                        favorites = favorites,
                        liveState = liveState,
                        tickSeconds = tickSeconds,
                        bleState = bleState,
                        bleLabel = bleLabel,
                        selectedCategory = selectedCategory,
                        onCategoryChange = { selectedCategory = it },
                        searchQuery = searchQuery,
                        onSearchChange = { searchQuery = it },
                        onSelectFace = { f -> activeFaceId = f.id; prefs.saveActiveFaceId(f.id) },
                        onToggleFavorite = { id ->
                            favorites = if (id in favorites) favorites - id else favorites + id
                            prefs.saveFavorites(favorites)
                        },
                        onEditFace = { f -> studioSeedFace = f; activeTab = AppTab.STUDIO },
                        onPushFace = ::pushWatchFace,
                        onToggleSecondHand = {
                            showSecondHand = !showSecondHand
                            prefs.saveShowSecondHand(showSecondHand)
                        },
                        onSyncTime = {
                            ble.sendTimeSync()
                            Toast.makeText(ctx, "Time synced to SK55", Toast.LENGTH_SHORT).show()
                        },
                        onSyncSensors = {
                            steps += 28
                            hr = 69 + (tickSeconds % 11).toInt()
                            prefs.saveStepsToday(steps)
                            Toast.makeText(ctx, "Synced %,d steps · %d BPM".format(steps, hr), Toast.LENGTH_SHORT).show()
                        },
                        onBleAction = {
                            if (bleState == BleConnectionState.DISCONNECTED) triggerBleScan()
                            else ble.disconnect()
                        }
                    )

                    AppTab.REPLICATE -> ReplicateScreen(
                        liveState = liveState,
                        tickSeconds = tickSeconds,
                        libraryFonts = libFonts,
                        libraryHands = libHands,
                        onBatteryTestChange = { battery = it },
                        onToggleSecondHand = {
                            showSecondHand = it
                            prefs.saveShowSecondHand(it)
                        },
                        onSaveExtractedToLibrary = { fAsset, hAsset ->
                            if (libFonts.none { it.name == fAsset.name }) {
                                libFonts = listOf(fAsset) + libFonts
                                prefs.saveLibraryFonts(libFonts)
                            }
                            if (libHands.none { it.name == hAsset.name }) {
                                libHands = listOf(hAsset) + libHands
                                prefs.saveLibraryHands(libHands)
                            }
                            Toast.makeText(ctx, "Saved font & hands to Library", Toast.LENGTH_SHORT).show()
                        },
                        onSaveFace = { f ->
                            customFaces = listOf(f) + customFaces
                            Toast.makeText(ctx, "Saved “${f.name}” → ${f.category}", Toast.LENGTH_SHORT).show()
                        },
                        onPushFace = ::pushWatchFace
                    )

                    AppTab.STUDIO -> StudioScreen(
                        initialFace = studioSeedFace,
                        liveState = liveState,
                        tickSeconds = tickSeconds,
                        onSaveCustomFace = { f ->
                            customFaces = listOf(f) + customFaces
                            Toast.makeText(ctx, "Saved “${f.name}” to Gallery", Toast.LENGTH_SHORT).show()
                        },
                        onPushFace = ::pushWatchFace
                    )

                    AppTab.HEALTH -> HealthScreen(
                        todaySteps = steps,
                        stepTarget = stepTarget,
                        hr = hr,
                        kcal = liveState.kcal,
                        onStepTargetChange = {
                            stepTarget = it
                            prefs.saveStepTarget(it)
                            Toast.makeText(ctx, "Step target updated to %,d".format(it), Toast.LENGTH_SHORT).show()
                        },
                        onSimulateMidnightReset = {
                            steps = 0
                            prefs.saveStepsToday(0)
                            Toast.makeText(ctx, "Midnight reset: steps set to 0", Toast.LENGTH_SHORT).show()
                        }
                    )

                    AppTab.SK55 -> Sk55SettingsScreen(
                        appTheme = appTheme,
                        onThemeChange = {
                            appTheme = it
                            prefs.saveTheme(it)
                        },
                        city = city,
                        onCityChange = {
                            city = it
                            prefs.saveCityKey(it.key)
                        },
                        tempUnit = tempUnit,
                        onTempUnitChange = {
                            tempUnit = it
                            prefs.saveTempUnit(it)
                        },
                        solar = solar,
                        bleState = bleState,
                        bleLogs = bleLogs,
                        onScanBle = ::triggerBleScan,
                        onDisconnectBle = { ble.disconnect() },
                        onDemoSim = { ble.enableDemoSimulation() },
                        onClearLogs = { ble.clearLogs() },
                        onFindWatch = {
                            ble.sendFindWatch()
                            Toast.makeText(ctx, "Sent Find My SK55 ping", Toast.LENGTH_SHORT).show()
                        }
                    )
                }
            }
        }
        BleUploadDialog(progress = uploadProgress, onDismiss = { ble.dismissUploadDialog() })
    }
}
