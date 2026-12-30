package com.sk55.studio.ble

import java.io.ByteArrayOutputStream
import java.util.Calendar

data class RcspFrame(
    val flag: Int,
    val opcode: Int,
    val payload: ByteArray
)

/**
 * JieLi RCSP framing (0xAE00) + RDFit NUS sync (6e40ab01-...) decoded from
 * SK55 btsnoop_hci.log (10,734 HCI records).
 */
object RcspProtocol {
    const val FRAME_HEADER_0 = 0xFE.toByte()
    const val FRAME_HEADER_1 = 0xDC.toByte()
    const val FRAME_HEADER_2 = 0xBA.toByte()
    const val FRAME_TAIL = 0xEF.toByte()

    const val FLAG_CMD_NEED_RESP = 0xC0
    const val FLAG_DATA_OR_RESP = 0x80

    const val OP_DATA_CHUNK = 0x01
    const val OP_LIST_STORAGE = 0x0C
    const val OP_FILE_CTRL = 0x1A
    const val OP_FILE_START = 0x1B
    const val OP_FILE_END = 0x1C
    const val OP_FILE_PULL = 0x1D
    const val OP_FILE_RENAME = 0x20
    const val OP_FLASH_PREP = 0x21
    const val OP_SELECT_PART = 0x27

    const val DEFAULT_MTU_CHUNK = 200

    fun encodeFrame(flag: Int, opcode: Int, payload: ByteArray): ByteArray {
        val len = payload.size
        val out = ByteArray(8 + len)
        out[0] = FRAME_HEADER_0
        out[1] = FRAME_HEADER_1
        out[2] = FRAME_HEADER_2
        out[3] = (flag and 0xFF).toByte()
        out[4] = (opcode and 0xFF).toByte()
        out[5] = ((len ushr 8) and 0xFF).toByte()
        out[6] = (len and 0xFF).toByte()
        System.arraycopy(payload, 0, out, 7, len)
        out[7 + len] = FRAME_TAIL
        return out
    }

    fun splitForBle(frame: ByteArray, chunkSize: Int = DEFAULT_MTU_CHUNK): List<ByteArray> {
        if (frame.size <= chunkSize) return listOf(frame)
        val out = ArrayList<ByteArray>((frame.size + chunkSize - 1) / chunkSize)
        var off = 0
        while (off < frame.size) {
            val end = minOf(frame.size, off + chunkSize)
            out.add(frame.copyOfRange(off, end))
            off = end
        }
        return out
    }

    /** 1. TX 0x1A: Reserve/delete target slot "/wota<hex>" */
    fun buildReserveDial(sn: Int, fileSize: Int, dialHexId: String): ByteArray {
        val path = "/wota${dialHexId.lowercase()}".toByteArray(Charsets.US_ASCII)
        val baos = ByteArrayOutputStream()
        baos.write(sn and 0xFF)
        baos.write(0x02)
        baos.write(0x01)
        writeU32BE(baos, fileSize)
        baos.write(path)
        return encodeFrame(FLAG_CMD_NEED_RESP, OP_FILE_CTRL, baos.toByteArray())
    }

    /** 2. TX 0x21: Prepare flash */
    fun buildPrepareFlash(sn: Int): ByteArray =
        encodeFrame(FLAG_CMD_NEED_RESP, OP_FLASH_PREP, byteArrayOf((sn and 0xFF).toByte(), 0x00))

    /** 3. TX 0x27: Select storage partition */
    fun buildSelectPartition(sn: Int): ByteArray =
        encodeFrame(
            FLAG_CMD_NEED_RESP,
            OP_SELECT_PART,
            byteArrayOf((sn and 0xFF).toByte(), 0x00, 0x00, 0x00, 0x00, 0x03, 0x01)
        )

    /** 4. TX 0x1B: Begin transfer with CRC-16/XMODEM & "<8hex>.tmp\0" */
    fun buildStartTransfer(sn: Int, fileSize: Int, crc16Xmodem: Int, tempHexName: String): ByteArray {
        val baos = ByteArrayOutputStream()
        baos.write(sn and 0xFF)
        baos.write(0x00)
        writeU32BE(baos, fileSize)
        writeU16BE(baos, crc16Xmodem)
        baos.write("${tempHexName.take(8).padStart(8, '0')}.tmp".toByteArray(Charsets.US_ASCII))
        baos.write(0x00)
        return encodeFrame(FLAG_CMD_NEED_RESP, OP_FILE_START, baos.toByteArray())
    }

    /** 6. TX 0x01: Reply chunk to RX 0x1D 4 KB pull request (up to 8 × 512B chunks) */
    fun buildDataChunk(sn: Int, subSeq: Int, data: ByteArray, offset: Int, length: Int): ByteArray {
        val crc = Crc16.xmodem(data, offset, length)
        val baos = ByteArrayOutputStream(4 + length)
        baos.write(sn and 0xFF)
        baos.write(OP_FILE_PULL)
        baos.write(subSeq and 0xFF)
        writeU16BE(baos, crc)
        baos.write(data, offset, length)
        return encodeFrame(FLAG_DATA_OR_RESP, OP_DATA_CHUNK, baos.toByteArray())
    }

    /** 7. TX 0x20: Finalize & rename ".tmp" -> "wota<hex>\0\0" */
    fun buildRenameAck(rxSn: Int, dialHexId: String): ByteArray {
        val baos = ByteArrayOutputStream()
        baos.write(0x00)
        baos.write(rxSn and 0xFF)
        baos.write("wota${dialHexId.lowercase()}".toByteArray(Charsets.US_ASCII))
        baos.write(0x00)
        baos.write(0x00)
        return encodeFrame(FLAG_DATA_OR_RESP, OP_FILE_RENAME, baos.toByteArray())
    }

    /** 8. TX 0x1C: Transfer completion ACK */
    fun buildTransferEndAck(rxSn: Int): ByteArray =
        encodeFrame(FLAG_DATA_OR_RESP, OP_FILE_END, byteArrayOf(0x00, (rxSn and 0xFF).toByte()))

    /** 9. TX 0x0C: List watch storage */
    fun buildListStorage(sn: Int): ByteArray =
        encodeFrame(FLAG_CMD_NEED_RESP, OP_LIST_STORAGE, byteArrayOf((sn and 0xFF).toByte(), 0x00))

    /** 10. TX 0x1A: Activate installed watch face "/WOTA<HEX>" */
    fun buildActivateDial(sn: Int, dialHexId: String): ByteArray {
        val path = "/WOTA${dialHexId.uppercase()}".toByteArray(Charsets.US_ASCII)
        val baos = ByteArrayOutputStream()
        baos.write(sn and 0xFF)
        baos.write(0x03)
        baos.write(0x01)
        baos.write(path)
        return encodeFrame(FLAG_CMD_NEED_RESP, OP_FILE_CTRL, baos.toByteArray())
    }

    /** Custom NUS (6e40ab01) time-sync command packet (ED 40 format) */
    fun buildNusTimeSync(calendar: Calendar = Calendar.getInstance()): ByteArray {
        val year = calendar.get(Calendar.YEAR) - 2000
        val month = calendar.get(Calendar.MONTH) + 1
        val day = calendar.get(Calendar.DAY_OF_MONTH)
        val hour = calendar.get(Calendar.HOUR_OF_DAY)
        val min = calendar.get(Calendar.MINUTE)
        val sec = calendar.get(Calendar.SECOND)
        return byteArrayOf(
            0xED.toByte(), 0x40, 0x01, 0x06,
            (year and 0xFF).toByte(),
            (month and 0xFF).toByte(),
            (day and 0xFF).toByte(),
            (hour and 0xFF).toByte(),
            (min and 0xFF).toByte(),
            (sec and 0xFF).toByte()
        )
    }

    /** Custom NUS Find-My-Watch alert packet */
    fun buildNusFindWatch(): ByteArray =
        byteArrayOf(0xED.toByte(), 0x40, 0x0B, 0x01, 0x01)

    /** Parses complete RCSP frames from a rolling BLE notification buffer. */
    class FrameParser {
        private val buffer = ByteArrayOutputStream()

        fun feed(bytes: ByteArray): List<RcspFrame> {
            buffer.write(bytes)
            val data = buffer.toByteArray()
            val frames = mutableListOf<RcspFrame>()
            var pos = 0
            while (pos + 8 <= data.size) {
                if (data[pos] == FRAME_HEADER_0 &&
                    data[pos + 1] == FRAME_HEADER_1 &&
                    data[pos + 2] == FRAME_HEADER_2
                ) {
                    val flag = data[pos + 3].toInt() and 0xFF
                    val opcode = data[pos + 4].toInt() and 0xFF
                    val len = ((data[pos + 5].toInt() and 0xFF) shl 8) or (data[pos + 6].toInt() and 0xFF)
                    val total = 8 + len
                    if (pos + total > data.size) break // Wait for remaining BLE packets
                    if (data[pos + 7 + len] == FRAME_TAIL) {
                        frames.add(RcspFrame(flag, opcode, data.copyOfRange(pos + 7, pos + 7 + len)))
                        pos += total
                    } else {
                        pos++
                    }
                } else {
                    pos++
                }
            }
            buffer.reset()
            if (pos < data.size) {
                buffer.write(data, pos, data.size - pos)
            }
            return frames
        }
    }

    fun toHex(bytes: ByteArray, maxBytes: Int = 24): String {
        val n = minOf(bytes.size, maxBytes)
        val sb = StringBuilder(n * 3)
        for (i in 0 until n) {
            if (i > 0) sb.append(' ')
            sb.append("%02X".format(bytes[i].toInt() and 0xFF))
        }
        if (bytes.size > maxBytes) sb.append(" …(+${bytes.size - maxBytes}B)")
        return sb.toString()
    }

    private fun writeU16BE(out: ByteArrayOutputStream, v: Int) {
        out.write((v ushr 8) and 0xFF)
        out.write(v and 0xFF)
    }

    private fun writeU32BE(out: ByteArrayOutputStream, v: Int) {
        out.write((v ushr 24) and 0xFF)
        out.write((v ushr 16) and 0xFF)
        out.write((v ushr 8) and 0xFF)
        out.write(v and 0xFF)
    }
}
