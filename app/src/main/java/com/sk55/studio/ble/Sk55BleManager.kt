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
 * Includes a safe Demo/Debug simulation mode when no physical SK55 is in range
 * so every UI workflow and wotaXXXX compiler output can be tested on any phone.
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

    private val rcspParser = RcspProtocol.FrameParser()
    private var activeUploadPkg: WotaPackage? = null
    private var uploadSeq = 1
    private var uploadDoneSignal: CompletableDeferred<Boolean>? = null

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
            _debugLogs.value = (_debugLogs.value + line).takeLast(120)
        }
    }

    fun clearLogs() {
        synchronized(_debugLogs) {
            _debugLogs.value = listOf(stamp("Debug log cleared"))
        }
    }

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
                percent = 0.08f,
                logLine = "wota${pkg.dialHexId} · ${pkg.bytes.size / 1024} KB · CRC-16/XMODEM 0x%04X".format(pkg.fileCrcXmodem)
            )

            if (!isLive) {
                // Realistic step-by-step protocol simulation for debugging without hardware
                val stages = listOf(
                    0.15f to "TX 0x1A reserve ${pkg.fileName}",
                    0.26f to "TX 0x21 prepare flash + TX 0x27 partition",
                    0.35f to "TX 0x1B start (${pkg.bytes.size}B, CRC 0x%04X)".format(pkg.fileCrcXmodem),
                    0.55f to "RX 0x1D → TX 0x01 (4 KB blocks, 25%)",
                    0.72f to "RX 0x1D → TX 0x01 (4 KB blocks, 60%)",
                    0.88f to "RX 0x1D → TX 0x01 (4 KB blocks, 100%)",
                    0.95f to "RX/TX 0x20 rename → RX/TX 0x1C ACK",
                    1.00f to "TX 0x1A activate /WOTA${pkg.dialHexId.uppercase()}"
                )
                for ((pct, msg) in stages) {
                    delay(260)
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
                    logLine = "Ready to test live once SK55 is paired & in range."
                )
                withContext(Dispatchers.Main) { onComplete() }
                return@launch
            }

            // Live BLE upload over 0xAE00 RCSP
            try {
                activeUploadPkg = pkg
                val doneDeferred = CompletableDeferred<Boolean>()
                uploadDoneSignal = doneDeferred

                val tx = rcspTxChar ?: throw IllegalStateException("RCSP TX characteristic missing")
                sendRcsp(tx, RcspProtocol.buildReserveDial(nextSn(), pkg.bytes.size, pkg.dialHexId), "TX 0x1A reserve")
                delay(120)
                sendRcsp(tx, RcspProtocol.buildPrepareFlash(nextSn()), "TX 0x21 prepare")
                delay(100)
                sendRcsp(tx, RcspProtocol.buildSelectPartition(nextSn()), "TX 0x27 partition")
                delay(100)
                sendRcsp(tx, RcspProtocol.buildStartTransfer(nextSn(), pkg.bytes.size, pkg.fileCrcXmodem, pkg.dialHexId), "TX 0x1B start")

                _uploadProgress.value = _uploadProgress.value.copy(
                    stage = "Waiting for watch 0x1D pull requests…",
                    percent = 0.2f
                )

                val ok = withTimeoutOrNull(60_000L) { doneDeferred.await() } ?: false
                if (!ok) {
                    throw IllegalStateException("Upload timed out waiting for RX 0x1C completion")
                }
                sendRcsp(tx, RcspProtocol.buildActivateDial(nextSn(), pkg.dialHexId), "TX 0x1A activate")
                delay(150)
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
            }
        }
    }

    private fun nextSn(): Int = (uploadSeq++ and 0xFF)

    private suspend fun sendRcsp(ch: BluetoothGattCharacteristic, frame: ByteArray, label: String) {
        log("$label (${frame.size}B): ${RcspProtocol.toHex(frame, 18)}")
        for (chunk in RcspProtocol.splitForBle(frame)) {
            writeBle(ch, chunk)
            delay(14)
        }
    }

    @SuppressLint("MissingPermission")
    private fun writeBle(ch: BluetoothGattCharacteristic, data: ByteArray) {
        val g = gatt ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            g.writeCharacteristic(ch, data, BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE)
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
        val pkg = activeUploadPkg
        val tx = rcspTxChar
        when (frame.opcode) {
            RcspProtocol.OP_FILE_PULL -> {
                if (pkg == null || tx == null || frame.payload.size < 8) return
                val rxSn = frame.payload[0].toInt() and 0xFF
                val reqLen = ((frame.payload[2].toInt() and 0xFF) shl 8) or (frame.payload[3].toInt() and 0xFF)
                val offset = ((frame.payload[4].toInt() and 0xFF) shl 24) or
                    ((frame.payload[5].toInt() and 0xFF) shl 16) or
                    ((frame.payload[6].toInt() and 0xFF) shl 8) or
                    (frame.payload[7].toInt() and 0xFF)
                val end = minOf(pkg.bytes.size, offset + reqLen)
                val pct = 0.2f + 0.72f * (end.toFloat() / maxOf(1, pkg.bytes.size))
                _uploadProgress.value = _uploadProgress.value.copy(
                    stage = "Sending ${end / 1024}/${pkg.bytes.size / 1024} KB…",
                    percent = pct.coerceIn(0.2f, 0.94f),
                    logLine = "RX 0x1D offset=$offset len=$reqLen"
                )
                scope.launch {
                    var cursor = offset
                    var sub = 0
                    while (cursor < end) {
                        val sz = minOf(512, end - cursor)
                        val chunkFrame = RcspProtocol.buildDataChunk(rxSn, sub++, pkg.bytes, cursor, sz)
                        for (pkt in RcspProtocol.splitForBle(chunkFrame)) {
                            writeBle(tx, pkt)
                            delay(8)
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
                log("RX op=0x%02X fl=0x%02X len=${frame.payload.size}: ${RcspProtocol.toHex(frame.payload, 14)}"
                    .format(frame.opcode, frame.flag))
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
                log("GATT connected (status=$status) — discovering services…")
                g.requestMtu(247)
                g.discoverServices()
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                log("GATT disconnected (status=$status)")
                _connectionState.value = BleConnectionState.DISCONNECTED
                _connectedDeviceLabel.value = "Disconnected"
            }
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
                nusRxChar?.let { enableNotify(g, it) }
                log("Found NUS service: tx=${nusTxChar?.uuid} rx=${nusRxChar?.uuid}")
            }
            _connectionState.value = BleConnectionState.CONNECTED
            _connectedDeviceLabel.value = "SK55 · ${g.device.address}"
            sendTimeSync()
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
