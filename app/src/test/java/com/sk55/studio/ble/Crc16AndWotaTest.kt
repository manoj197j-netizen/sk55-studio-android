package com.sk55.studio.ble

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Crc16AndWotaTest {
    @Test
    fun crc16_standardVectorsMatch() {
        val sample = "123456789".toByteArray(Charsets.US_ASCII)
        assertEquals(0x31C3, Crc16.xmodem(sample))
        assertEquals(0x29B1, Crc16.ccittFalse(sample))
    }

    @Test
    fun rcsp_frameRoundTripMatchesSpec() {
        val frame = RcspProtocol.buildPrepareFlash(sn = 0x07)
        val parser = RcspProtocol.FrameParser()
        // Feed in fragmented 3-byte chunks to simulate BLE MTU splitting
        val parsed = mutableListOf<RcspFrame>()
        var off = 0
        while (off < frame.size) {
            val end = minOf(frame.size, off + 3)
            parsed.addAll(parser.feed(frame.copyOfRange(off, end)))
            off = end
        }
        assertEquals(1, parsed.size)
        assertEquals(RcspProtocol.FLAG_CMD_NEED_RESP, parsed[0].flag)
        assertEquals(RcspProtocol.OP_FLASH_PREP, parsed[0].opcode)
        assertArrayEquals(byteArrayOf(0x07, 0x00), parsed[0].payload)
    }

    @Test
    fun wota_tiledSnakeRleRoundTripsAndHeaderCrcMatches() {
        val w = 16
        val h = 16
        val pixels = IntArray(w * h) { i ->
            val x = i % w
            val y = i / w
            if ((x + y) % 4 == 0) 0xFF0000FF.toInt() else 0xFFFF0000.toInt()
        }
        val pkg = WotaEncoder.compileFromArgb(pixels, w, h, pixels, w, h, dialId = 0x9102)
        assertEquals("9102", pkg.dialHexId)
        assertEquals("/wota9102", pkg.fileName)
        assertTrue(pkg.bytes.size > pkg.headerLen)

        // Verify header CRC-16/CCITT-FALSE
        val hdrLen = (pkg.bytes[0].toInt() and 0xFF) or
            ((pkg.bytes[1].toInt() and 0xFF) shl 8) or
            ((pkg.bytes[2].toInt() and 0xFF) shl 16) or
            ((pkg.bytes[3].toInt() and 0xFF) shl 24)
        val storedCrc = ((pkg.bytes[hdrLen - 2].toInt() and 0xFF) shl 8) or
            (pkg.bytes[hdrLen - 1].toInt() and 0xFF)
        assertEquals(Crc16.ccittFalse(pkg.bytes, 4, hdrLen - 6), storedCrc)

        // Verify whole-file CRC-16/XMODEM
        assertEquals(Crc16.xmodem(pkg.bytes), pkg.fileCrcXmodem)

        // Verify snake-scan RLE decode matches RGB565 quantized input
        val bgBlob = pkg.bytes.copyOfRange(hdrLen, hdrLen + pkg.bgBlobBytes)
        val decoded = WotaEncoder.decodeTiledSnakeRle(bgBlob, w, h, withAlpha = false)
        assertEquals(pixels.size, decoded.size)
        for (i in pixels.indices) {
            assertEquals("pixel $i mismatch", pixels[i], decoded[i])
        }
    }
}
