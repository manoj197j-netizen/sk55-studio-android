package com.sk55.studio.ble

import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.ConcurrentHashMap

enum class BleConnectionState { DISCONNECTED, SCANNING, CONNECTING, CONNECTED, DEMO_SIMULATION }

data class UploadProgress(
    val active: Boolean = false,
    val title: String = "",
    val fileName: String = "",
    val stage: String = "",
    val percent: Float = 0f,
    val logLine: String = "",
    val done: Boolean = false,
    val error: String? = null
)

/**
 * Standalone Kalobee SK55 BLE Manager targeting:
 * - Service 0xAE00 (JieLi RCSP unencrypted watch-face upload)
 * - Service 6e40ab01-b5a3-f393-e0a9-e50e24dcca9e (Custom NUS sync)
 *
 * Uses strict ACK-gated RCSP sequencing verified byte-for-byte against the real
 * SK55 btsnoop_hci.log capture (TX 0x1A -> RX 0x1A -> TX 0x21 -> RX 0x21 [~335ms]
 * -> TX 0x27 -> RX 0x27 -> TX 0x1B -> RX 0x1B -> 0x1D/0x01 pull loop -> 0x20 -> 0x1C
 * -> 0x0C -> TX 0x1A activate).
 */
class Sk55BleManager(private val context: Context) {
    companion object {
        const val TARGET_NAME = "SK55"
        const val TARGET_MAC = "35:5A:9A:10:5C:2F"

        val UUID_RCSP_SERVICE: UUID = UUID.fromString("0000ae00-0000-1000-8000-00805f9b34fb")
        val UUID_RCSP_TX: UUID = UUID.fromString("0000ae01-0000-1000-8000-00805f9b34fb")
        val UUID_RCSP_RX: UUID = UUID.fromString("0000ae02-0000-1000-8000-00805f9b34fb")

        val UUID_NUS_SERVICE: UUID = UUID.fromString("6e40ab01-b5a3-f393-e0a9-e50e24dcca9e")
        val UUID_NUS_TX: UUID = UUID.fromString("6e40ab02-b5a3-f393-e0a9-e50e24dcca9e")
        val UUID_NUS_RX: UUID = UUID.fromString("6e40ab03-b5a3-f393-e0a9-e50e24dcca9e")

        val UUID_CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val adapter: BluetoothAdapter? get() = btManager?.adapter

    private var gatt: BluetoothGatt? = null
    private var rcspTxChar: BluetoothGattCharacteristic? = null
    private var rcspRxChar: BluetoothGattCharacteristic? = null
    private var nusTxChar: BluetoothGattCharacteristic? = null
    private var nusRxChar: BluetoothGattCharacteristic? = null
    private var negotiatedMtu: Int = 203 // 200B payload default until MTU negotiated

    private val rcspParser = RcspProtocol.FrameParser()
    private val pendingAcks = ConcurrentHashMap<Int, CompletableDeferred<RcspFrame>>()
    private var activeUploadPkg: WotaPackage? = null
    private var uploadSeq = 1
    private var totalPullBytes = 0
    private var uploadDoneSignal: CompletableDeferred<Boolean>? = null
    private var writeReadySignal: CompletableDeferred<Boolean>? = null

    private val _connectionState = MutableStateFlow(BleConnectionState.DEMO_SIMULATION)
    val connectionState: StateFlow<BleConnectionState> = _connectionState.asStateFlow()

    private val _connectedDeviceLabel = MutableStateFlow("SK55 (Demo Sim)")
    val connectedDeviceLabel: StateFlow<String> = _connectedDeviceLabel.asStateFlow()

    private val _debugLogs = MutableStateFlow(
        listOf(stamp("Init SK55 Design Studio BLE Engine · Target $TARGET_MAC · 0xAE00 RCSP + NUS"))
    )
    val debugLogs: StateFlow<List<String>> = _debugLogs.asStateFlow()

    private val _uploadProgress = MutableStateFlow(UploadProgress())
    val uploadProgress: StateFlow<UploadProgress> = _uploadProgress.asStateFlow()

    private fun stamp(msg: String): String {
        val ts = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        return "[$ts] $msg"
    }

    fun log(msg: String) {
        val line = stamp(msg)
        synchronized(_debugLogs) {
            _debugLogs.value = (_debugLogs.value + line).takeLast(160)
        }
    }

    fun clearLogs() {
        synchronized(_debugLogs) {
            _debugLogs.value = listOf(stamp("Debug log cleared"))
        }
    }

    fun logsAsText(): String = _debugLogs.value.joinToString("\n")

    fun dismissUploadDialog() {
        _uploadProgress.value = UploadProgress()
    }

    @SuppressLint("MissingPermission")
    fun startScanAndConnect() {
        val bt = adapter
        if (bt == null || !bt.isEnabled) {
            log("Bluetooth unavailable or OFF — staying in Demo Simulation mode")
            _connectionState.value = BleConnectionState.DEMO_SIMULATION
            _connectedDeviceLabel.value = "SK55 (Demo Sim)"
            return
        }
        val scanner = bt.bluetoothLeScanner
        if (scanner == null) {
            log("BLE scanner unavailable — using Demo Simulation")
            _connectionState.value = BleConnectionState.DEMO_SIMULATION
            return
        }
        _connectionState.value = BleConnectionState.SCANNING
        _connectedDeviceLabel.value = "Scanning for SK55…"
        log("Scanning BLE for name='$TARGET_NAME' or MAC='$TARGET_MAC' (8s timeout)")

        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()
        try {
            scanner.startScan(null, settings, scanCallback)
        } catch (se: SecurityException) {
            log("Missing BLE permission: ${se.message}")
            _connectionState.value = BleConnectionState.DISCONNECTED
            return
        }

        scope.launch {
            delay(8000)
            if (_connectionState.value == BleConnectionState.SCANNING) {
                try { scanner.stopScan(scanCallback) } catch (_: Exception) {}
                log("SK55 not found nearby — fell back to Demo Simulation mode")
                _connectionState.value = BleConnectionState.DEMO_SIMULATION
                _connectedDeviceLabel.value = "SK55 (Demo Sim)"
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun disconnect() {
        try {
            adapter?.bluetoothLeScanner?.stopScan(scanCallback)
            gatt?.disconnect()
            gatt?.close()
        } catch (_: Exception) {}
        gatt = null
        rcspTxChar = null; rcspRxChar = null; nusTxChar = null; nusRxChar = null
        pendingAcks.clear()
        _connectionState.value = BleConnectionState.DISCONNECTED
        _connectedDeviceLabel.value = "Disconnected"
        log("Disconnected from SK55")
    }

    fun enableDemoSimulation() {
        _connectionState.value = BleConnectionState.DEMO_SIMULATION
        _connectedDeviceLabel.value = "SK55 (Demo Sim)"
        log("Switched to Demo Simulation mode")
    }

    fun sendTimeSync() {
        val pkt = RcspProtocol.buildNusTimeSync()
        val tx = nusTxChar
        if (_connectionState.value == BleConnectionState.CONNECTED && tx != null) {
            writeBle(tx, pkt)
            log("TX NUS Time Sync: ${RcspProtocol.toHex(pkt)}")
        } else {
            log("[SIM] TX NUS Time Sync: ${RcspProtocol.toHex(pkt)}")
        }
    }

    fun sendFindWatch() {
        val pkt = RcspProtocol.buildNusFindWatch()
        val tx = nusTxChar
        if (_connectionState.value == BleConnectionState.CONNECTED && tx != null) {
            writeBle(tx, pkt)
            log("TX NUS Find My SK55: ${RcspProtocol.toHex(pkt)}")
        } else {
            log("[SIM] TX NUS Find My SK55: ${RcspProtocol.toHex(pkt)}")
        }
    }

    fun uploadWatchFace(faceName: String, pkg: WotaPackage, onComplete: () -> Unit = {}) {
        scope.launch {
            val isLive = _connectionState.value == BleConnectionState.CONNECTED && rcspTxChar != null
            log(
                "Compiled ${pkg.fileName}: ${pkg.bytes.size}B " +
                    "(hdr=${pkg.headerLen}B crc=0x%04X, fileCrc=0x%04X)"
                        .format(pkg.headerCrcCcitt, pkg.fileCrcXmodem)
            )
            _uploadProgress.value = UploadProgress(
                active = true,
                title = "Uploading $faceName",
                fileName = pkg.fileName,
                stage = if (isLive) "Reserving flash slot…" else "Simulating RCSP 0xAE00…",
                percent = 0.05f,
                logLine = "wota${pkg.dialHexId} · ${pkg.bytes.size / 1024} KB · CRC-16/XMODEM 0x%04X".format(pkg.fileCrcXmodem)
            )

            if (!isLive) {
                val stages = listOf(
                    0.15f to "TX 0x1A reserve ${pkg.fileName} -> RX OK",
                    0.26f to "TX 0x21 prepare flash -> RX OK",
                    0.32f to "TX 0x27 select partition -> RX OK",
                    0.38f to "TX 0x1B start (${pkg.bytes.size}B, CRC 0x%04X) -> RX OK".format(pkg.fileCrcXmodem),
                    0.58f to "RX 0x1D -> TX 0x01 (4 KB blocks, 35%)",
                    0.78f to "RX 0x1D -> TX 0x01 (4 KB blocks, 75%)",
                    0.92f to "RX 0x1D -> TX 0x01 (header 0..511 last)",
                    0.96f to "RX/TX 0x20 rename -> RX/TX 0x1C ACK",
                    1.00f to "TX 0x1A activate /WOTA${pkg.dialHexId.uppercase()}"
                )
                for ((pct, msg) in stages) {
                    delay(230)
                    log("[SIM] $msg")
                    _uploadProgress.value = _uploadProgress.value.copy(
                        stage = msg,
                        percent = pct,
                        logLine = msg
                    )
                }
                _uploadProgress.value = _uploadProgress.value.copy(
                    done = true,
                    stage = "Watch face active (Simulated)",
                    logLine = "Ready to push live over 0xAE00 when SK55 is connected."
                )
                withContext(Dispatchers.Main) { onComplete() }
                return@launch
            }

            // LIVE BLE upload over 0xAE00 RCSP — strict ACK-gated sequence matching btsnoop_hci.log!
            try {
                pendingAcks.clear()
                activeUploadPkg = pkg
                totalPullBytes = 0
                val doneDeferred = CompletableDeferred<Boolean>()
                uploadDoneSignal = doneDeferred

                val tx = rcspTxChar ?: throw IllegalStateException("RCSP TX characteristic missing")

                // Step 1: Reserve / delete slot (wait for RX 0x1A)
                setStage("Step 1/5: Reserving ${pkg.fileName}…", 0.08f)
                val ack1A = sendAndAwaitAck(tx, RcspProtocol.OP_FILE_CTRL, RcspProtocol.buildReserveDial(nextSn(), pkg.bytes.size, pkg.dialHexId), "TX 0x1A reserve", 5000L)
                checkStatus(ack1A, "0x1A reserve")

                // Step 2: Prepare flash (wait for RX 0x21 — watch takes ~335ms!)
                setStage("Step 2/5: Preparing watch flash…", 0.12f)
                val ack21 = sendAndAwaitAck(tx, RcspProtocol.OP_FLASH_PREP, RcspProtocol.buildPrepareFlash(nextSn()), "TX 0x21 prepare", 6000L)
                checkStatus(ack21, "0x21 prepare")

                // Step 3: Select storage partition (wait for RX 0x27)
                setStage("Step 3/5: Selecting storage partition…", 0.16f)
                val ack27 = sendAndAwaitAck(tx, RcspProtocol.OP_SELECT_PART, RcspProtocol.buildSelectPartition(nextSn()), "TX 0x27 partition", 5000L)
                checkStatus(ack27, "0x27 partition")

                // Step 4: Start file transfer (wait for RX 0x1B)
                val tmpHex = "%08x".format(pkg.fileCrcXmodem xor (System.currentTimeMillis() and 0xFFFF).toInt())
                setStage("Step 4/5: Starting transfer ($tmpHex.tmp)…", 0.20f)
                val ack1B = sendAndAwaitAck(
                    tx,
                    RcspProtocol.OP_FILE_START,
                    RcspProtocol.buildStartTransfer(nextSn(), pkg.bytes.size, pkg.fileCrcXmodem, tmpHex),
                    "TX 0x1B start",
                    6000L
                )
                checkStatus(ack1B, "0x1B start")

                setStage("Streaming 4 KB blocks to SK55…", 0.22f)

                // Step 5: Wait for RX 0x1D pulls -> TX 0x01 replies -> RX/TX 0x20 rename -> RX/TX 0x1C end
                val ok = withTimeoutOrNull(90_000L) { doneDeferred.await() } ?: false
                if (!ok) {
                    throw IllegalStateException("Upload timed out waiting for RX 0x1C completion")
                }

                // Exact RDFit post-transfer sequence: TX 0x0C storage sync + TX 0x1A activate
                delay(40)
                val listFrame = RcspProtocol.encodeFrame(
                    RcspProtocol.FLAG_CMD_NEED_RESP,
                    RcspProtocol.OP_LIST_STORAGE,
                    byteArrayOf(nextSn().toByte(), 0x00, 0x0A, 0x00, 0x01, 0x00, 0x00, 0x00, 0x03, 0x00, 0x04, 0x00, 0x00, 0x00, 0x00)
                )
                runCatching { sendAndAwaitAck(tx, RcspProtocol.OP_LIST_STORAGE, listFrame, "TX 0x0C list", 2500L) }
                delay(40)
                setStage("Activating /WOTA${pkg.dialHexId.uppercase()}…", 0.97f)
                val ackAct = sendAndAwaitAck(tx, RcspProtocol.OP_FILE_CTRL, RcspProtocol.buildActivateDial(nextSn(), pkg.dialHexId), "TX 0x1A activate", 5000L)
                checkStatus(ackAct, "0x1A activate")

                _uploadProgress.value = _uploadProgress.value.copy(
                    done = true,
                    percent = 1f,
                    stage = "Installed & Activated!",
                    logLine = "Activated /WOTA${pkg.dialHexId.uppercase()} on SK55"
                )
                withContext(Dispatchers.Main) { onComplete() }
            } catch (e: Exception) {
                log("Upload ERROR: ${e.message}")
                _uploadProgress.value = _uploadProgress.value.copy(
                    done = true,
                    error = e.message ?: "BLE transfer failed",
                    stage = "Transfer failed"
                )
            } finally {
                activeUploadPkg = null
                uploadDoneSignal = null
                pendingAcks.clear()
            }
        }
    }

    private fun setStage(stage: String, pct: Float) {
        _uploadProgress.value = _uploadProgress.value.copy(stage = stage, percent = pct, logLine = stage)
    }

    private fun checkStatus(frame: RcspFrame?, label: String) {
        if (frame == null) {
            throw IllegalStateException("No ACK from watch for $label")
        }
        val status = if (frame.payload.isNotEmpty()) frame.payload[0].toInt() and 0xFF else 0xFF
        log("ACK $label: status=0x%02X len=${frame.payload.size} (${RcspProtocol.toHex(frame.payload, 12)})".format(status))
        if (status != 0x00) {
            throw IllegalStateException("Watch rejected $label (status=0x%02X)".format(status))
        }
    }

    private suspend fun sendAndAwaitAck(
        ch: BluetoothGattCharacteristic,
        opcode: Int,
        frame: ByteArray,
        label: String,
        timeoutMs: Long
    ): RcspFrame? {
        val deferred = CompletableDeferred<RcspFrame>()
        pendingAcks[opcode] = deferred
        sendRcsp(ch, frame, label)
        val res = withTimeoutOrNull(timeoutMs) { deferred.await() }
        pendingAcks.remove(opcode, deferred)
        return res
    }

    private fun nextSn(): Int {
        val v = uploadSeq and 0xFF
        uploadSeq = (uploadSeq + 1) and 0xFF
        return v
    }

    private suspend fun sendRcsp(ch: BluetoothGattCharacteristic, frame: ByteArray, label: String) {
        log("$label (${frame.size}B): ${RcspProtocol.toHex(frame, 20)}")
        val chunkSize = (negotiatedMtu - 3).coerceIn(20, 200)
        for (chunk in RcspProtocol.splitForBle(frame, chunkSize)) {
            writeBleWait(ch, chunk)
        }
    }

    private suspend fun writeBleWait(ch: BluetoothGattCharacteristic, data: ByteArray) {
        val ready = CompletableDeferred<Boolean>()
        writeReadySignal = ready
        val started = writeBle(ch, data)
        if (started) {
            withTimeoutOrNull(800L) { ready.await() }
        }
        delay(6)
    }

    @SuppressLint("MissingPermission")
    private fun writeBle(ch: BluetoothGattCharacteristic, data: ByteArray): Boolean {
        val g = gatt ?: return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            g.writeCharacteristic(ch, data, BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE) == BluetoothStatusCodes.SUCCESS
        } else {
            @Suppress("DEPRECATION")
            ch.writeType = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
            @Suppress("DEPRECATION")
            ch.value = data
            @Suppress("DEPRECATION")
            g.writeCharacteristic(ch)
        }
    }

    private fun handleRcspRx(frame: RcspFrame) {
        // Resolve any pending command ACK immediately!
        if (frame.flag == 0x00) {
            val waiter = pendingAcks[frame.opcode]
            if (waiter != null && !waiter.isCompleted) {
                waiter.complete(frame)
                return
            }
        }

        val pkg = activeUploadPkg
        val tx = rcspTxChar
        when (frame.opcode) {
            RcspProtocol.OP_FILE_PULL -> {
                if (pkg == null || tx == null || frame.payload.size < 8) return
                val reqLen = ((frame.payload[2].toInt() and 0xFF) shl 8) or (frame.payload[3].toInt() and 0xFF)
                val offset = ((frame.payload[4].toInt() and 0xFF) shl 24) or
                    ((frame.payload[5].toInt() and 0xFF) shl 16) or
                    ((frame.payload[6].toInt() and 0xFF) shl 8) or
                    (frame.payload[7].toInt() and 0xFF)
                val end = minOf(pkg.bytes.size, offset + reqLen)
                totalPullBytes += (end - offset).coerceAtLeast(0)
                val pct = (0.22f + 0.72f * (totalPullBytes.toFloat() / maxOf(1, pkg.bytes.size))).coerceIn(0.22f, 0.94f)
                _uploadProgress.value = _uploadProgress.value.copy(
                    stage = "Sending ${minOf(totalPullBytes, pkg.bytes.size) / 1024}/${pkg.bytes.size / 1024} KB…",
                    percent = pct,
                    logLine = "RX 0x1D off=$offset len=$reqLen"
                )
                scope.launch {
                    val chunkSize = (negotiatedMtu - 3).coerceIn(20, 200)
                    var cursor = offset
                    var sub = 0
                    while (cursor < end) {
                        val sz = minOf(512, end - cursor)
                        // Exact capture match: TX 0x01 uses phone's own incrementing sn!
                        val chunkFrame = RcspProtocol.buildDataChunk(nextSn(), sub++, pkg.bytes, cursor, sz)
                        for (pkt in RcspProtocol.splitForBle(chunkFrame, chunkSize)) {
                            writeBleWait(tx, pkt)
                        }
                        cursor += sz
                    }
                }
            }
            RcspProtocol.OP_FILE_RENAME -> {
                if (pkg == null || tx == null || frame.payload.isEmpty()) return
                val rxSn = frame.payload[0].toInt() and 0xFF
                log("RX 0x20 rename → TX 0x20 wota${pkg.dialHexId}")
                scope.launch {
                    sendRcsp(tx, RcspProtocol.buildRenameAck(rxSn, pkg.dialHexId), "TX 0x20 rename ACK")
                }
            }
            RcspProtocol.OP_FILE_END -> {
                if (tx == null || frame.payload.isEmpty()) return
                val rxSn = frame.payload[0].toInt() and 0xFF
                log("RX 0x1C transfer end → TX 0x1C ACK")
                scope.launch {
                    sendRcsp(tx, RcspProtocol.buildTransferEndAck(rxSn), "TX 0x1C end ACK")
                    uploadDoneSignal?.complete(true)
                }
            }
            else -> {
                log(
                    "RX op=0x%02X fl=0x%02X len=${frame.payload.size}: ${RcspProtocol.toHex(frame.payload, 14)}"
                        .format(frame.opcode, frame.flag)
                )
            }
        }
    }

    private val scanCallback = object : ScanCallback() {
        @SuppressLint("MissingPermission")
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val dev = result.device ?: return
            val name = dev.name ?: ""
            val addr = dev.address ?: ""
            if (name.equals(TARGET_NAME, ignoreCase = true) || addr.equals(TARGET_MAC, ignoreCase = true)) {
                log("Found SK55: name='$name' mac=$addr rssi=${result.rssi}")
                try { adapter?.bluetoothLeScanner?.stopScan(this) } catch (_: Exception) {}
                _connectionState.value = BleConnectionState.CONNECTING
                _connectedDeviceLabel.value = "Connecting $addr…"
                gatt = dev.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
            }
        }
    }

    private val gattCallback = object : BluetoothGattCallback() {
        @SuppressLint("MissingPermission")
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                log("GATT connected (status=$status) — requesting MTU 517…")
                g.requestMtu(517)
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                log("GATT disconnected (status=$status)")
                _connectionState.value = BleConnectionState.DISCONNECTED
                _connectedDeviceLabel.value = "Disconnected"
            }
        }

        @SuppressLint("MissingPermission")
        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) {
            negotiatedMtu = if (status == BluetoothGatt.GATT_SUCCESS && mtu >= 23) mtu else 203
            log("MTU negotiated: $negotiatedMtu (status=$status) — discovering services…")
            g.discoverServices()
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, ch: BluetoothGattCharacteristic, status: Int) {
            writeReadySignal?.complete(status == BluetoothGatt.GATT_SUCCESS)
        }

        @SuppressLint("MissingPermission")
        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            log("Services discovered (status=$status, count=${g.services.size})")
            val rcspSvc = g.getService(UUID_RCSP_SERVICE)
            if (rcspSvc != null) {
                rcspTxChar = rcspSvc.getCharacteristic(UUID_RCSP_TX)
                    ?: rcspSvc.characteristics.firstOrNull { (it.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0 }
                rcspRxChar = rcspSvc.getCharacteristic(UUID_RCSP_RX)
                    ?: rcspSvc.characteristics.firstOrNull { (it.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0 }
                rcspRxChar?.let { enableNotify(g, it) }
                log("Found 0xAE00 RCSP: tx=${rcspTxChar?.uuid} rx=${rcspRxChar?.uuid}")
            }
            val nusSvc = g.getService(UUID_NUS_SERVICE)
            if (nusSvc != null) {
                nusTxChar = nusSvc.getCharacteristic(UUID_NUS_TX)
                nusRxChar = nusSvc.getCharacteristic(UUID_NUS_RX)
                scope.launch {
                    delay(250)
                    nusRxChar?.let { enableNotify(g, it) }
                }
                log("Found NUS service: tx=${nusTxChar?.uuid} rx=${nusRxChar?.uuid}")
            }
            _connectionState.value = BleConnectionState.CONNECTED
            _connectedDeviceLabel.value = "SK55 · ${g.device.address}"
            scope.launch {
                delay(400)
                sendTimeSync()
            }
        }

        @Deprecated("Deprecated in Java")
        override fun onCharacteristicChanged(g: BluetoothGatt, ch: BluetoothGattCharacteristic) {
            @Suppress("DEPRECATION")
            val data = ch.value ?: return
            handleNotify(ch.uuid, data)
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, ch: BluetoothGattCharacteristic, value: ByteArray) {
            handleNotify(ch.uuid, value)
        }

        private fun handleNotify(uuid: UUID, data: ByteArray) {
            when (uuid) {
                rcspRxChar?.uuid -> rcspParser.feed(data).forEach(::handleRcspRx)
                nusRxChar?.uuid -> log("RX NUS: ${RcspProtocol.toHex(data)}")
            }
        }

        @SuppressLint("MissingPermission")
        private fun enableNotify(g: BluetoothGatt, ch: BluetoothGattCharacteristic) {
            g.setCharacteristicNotification(ch, true)
            val cccd = ch.getDescriptor(UUID_CCCD) ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                g.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
            } else {
                @Suppress("DEPRECATION")
                cccd.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                @Suppress("DEPRECATION")
                g.writeDescriptor(cccd)
            }
        }
    }
}
