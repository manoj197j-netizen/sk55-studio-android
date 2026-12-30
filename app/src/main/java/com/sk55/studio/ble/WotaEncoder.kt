package com.sk55.studio.ble

import android.graphics.Bitmap
import java.io.ByteArrayOutputStream

data class WotaPackage(
    val dialId: Int,
    val dialHexId: String,
    val fileName: String,
    val bytes: ByteArray,
    val headerLen: Int,
    val headerCrcCcitt: Int,
    val fileCrcXmodem: Int,
    val bgBlobBytes: Int,
    val previewBlobBytes: Int
)

/**
 * Compiles any 360×360 Bitmap (+ 180×180 preview) into a Kalobee SK55 `wotaXXXX`
 * watch-face binary:
 *   [u32_le header_len]
 *   [Protobuf manifest (header_len - 6 bytes)]
 *   [u16_be CRC-16/CCITT-FALSE]
 *   [8×8 odd-row snake-scan tiled RLE blobs (RGB565_LE bg + ARGB8565 preview)]
 */
object WotaEncoder {
    const val DIAL_SIZE = 360
    const val PREVIEW_SIZE = 180
    const val DEFAULT_CUSTOM_DIAL_ID = 0x9102 // /wota9102

    fun compileFromBitmaps(
        bg360: Bitmap,
        preview180: Bitmap,
        dialId: Int = DEFAULT_CUSTOM_DIAL_ID
    ): WotaPackage {
        val bgScaled = if (bg360.width == DIAL_SIZE && bg360.height == DIAL_SIZE) bg360
        else Bitmap.createScaledBitmap(bg360, DIAL_SIZE, DIAL_SIZE, true)
        val pvScaled = if (preview180.width == PREVIEW_SIZE && preview180.height == PREVIEW_SIZE) preview180
        else Bitmap.createScaledBitmap(preview180, PREVIEW_SIZE, PREVIEW_SIZE, true)

        val bgPixels = IntArray(DIAL_SIZE * DIAL_SIZE)
        bgScaled.getPixels(bgPixels, 0, DIAL_SIZE, 0, 0, DIAL_SIZE, DIAL_SIZE)
        val pvPixels = IntArray(PREVIEW_SIZE * PREVIEW_SIZE)
        pvScaled.getPixels(pvPixels, 0, PREVIEW_SIZE, 0, 0, PREVIEW_SIZE, PREVIEW_SIZE)

        return compileFromArgb(bgPixels, DIAL_SIZE, DIAL_SIZE, pvPixels, PREVIEW_SIZE, PREVIEW_SIZE, dialId)
    }

    /** Pure JVM-testable entry point taking ARGB pixel arrays. */
    fun compileFromArgb(
        bgArgb: IntArray,
        bgW: Int,
        bgH: Int,
        pvArgb: IntArray,
        pvW: Int,
        pvH: Int,
        dialId: Int = DEFAULT_CUSTOM_DIAL_ID
    ): WotaPackage {
        val bgBlob = encodeTiledSnakeRle(bgArgb, bgW, bgH, withAlpha = false)
        val pvBlob = encodeTiledSnakeRle(pvArgb, pvW, pvH, withAlpha = true)

        val proto = buildManifestProtobuf(
            dialId = dialId,
            w = bgW,
            h = bgH,
            bgSize = bgBlob.size,
            pvW = pvW,
            pvH = pvH,
            pvSize = pvBlob.size
        )
        val headerCrc = Crc16.ccittFalse(proto)
        val headerLen = proto.size + 6 // 4B len + proto + 2B CRC

        val out = ByteArrayOutputStream(headerLen + bgBlob.size + pvBlob.size)
        writeU32LE(out, headerLen)
        out.write(proto)
        out.write((headerCrc ushr 8) and 0xFF)
        out.write(headerCrc and 0xFF)
        out.write(bgBlob)
        out.write(pvBlob)

        val allBytes = out.toByteArray()
        val fileCrc = Crc16.xmodem(allBytes)
        val hexId = dialId.toString(16).lowercase().padStart(4, '0')
        return WotaPackage(
            dialId = dialId,
            dialHexId = hexId,
            fileName = "/wota$hexId",
            bytes = allBytes,
            headerLen = headerLen,
            headerCrcCcitt = headerCrc,
            fileCrcXmodem = fileCrc,
            bgBlobBytes = bgBlob.size,
            previewBlobBytes = pvBlob.size
        )
    }

    /**
     * 8×8 odd-row snake-scan tiled RLE encoder.
     * Index entry: (offset & 0x3FFFFF) | ((length & 0x1FF) << 22) | ((isRaw & 1) << 31)
     */
    fun encodeTiledSnakeRle(argb: IntArray, w: Int, h: Int, withAlpha: Boolean): ByteArray {
        val bpp = if (withAlpha) 3 else 2
        val tilesX = (w + 7) / 8
        val tilesY = (h + 7) / 8
        val tileCount = tilesX * tilesY
        val indexBytes = tileCount * 4
        val tileData = ByteArrayOutputStream(tileCount * 64)
        val indexEntries = IntArray(tileCount)

        val rawTile = ByteArray(64 * bpp)
        val pixelKey = IntArray(64)

        var idx = 0
        for (ty in 0 until tilesY) {
            for (tx in 0 until tilesX) {
                var p = 0
                for (py in 0 until 8) {
                    val oddRow = (py and 1) == 1
                    for (step in 0 until 8) {
                        val px = if (oddRow) (7 - step) else step
                        val gx = tx * 8 + px
                        val gy = ty * 8 + py
                        val color = if (gx < w && gy < h) argb[gy * w + gx] else 0xFF000000.toInt()
                        val a = (color ushr 24) and 0xFF
                        val r = (color ushr 16) and 0xFF
                        val g = (color ushr 8) and 0xFF
                        val b = color and 0xFF
                        val rgb565 = ((r and 0xF8) shl 8) or ((g and 0xFC) shl 3) or (b ushr 3)
                        val o = p * bpp
                        rawTile[o] = (rgb565 and 0xFF).toByte()
                        rawTile[o + 1] = ((rgb565 ushr 8) and 0xFF).toByte()
                        if (withAlpha) {
                            rawTile[o + 2] = a.toByte()
                            pixelKey[p] = rgb565 or (a shl 16)
                        } else {
                            pixelKey[p] = rgb565
                        }
                        p++
                    }
                }

                val rle = rleEncodeTile(pixelKey, bpp)
                val offset = indexBytes + tileData.size()
                val useRaw = rle.size >= rawTile.size || rle.size > 511
                val chunk = if (useRaw) rawTile else rle
                val isRawBit = if (useRaw) 1 else 0
                indexEntries[idx++] =
                    (offset and 0x3FFFFF) or
                        ((chunk.size and 0x1FF) shl 22) or
                        (isRawBit shl 31)
                tileData.write(chunk)
            }
        }

        val out = ByteArrayOutputStream(indexBytes + tileData.size())
        for (entry in indexEntries) writeU32LE(out, entry)
        out.write(tileData.toByteArray())
        return out.toByteArray()
    }

    /** Round-trip decoder used by unit tests to verify SK55 tile encoding. */
    fun decodeTiledSnakeRle(blob: ByteArray, w: Int, h: Int, withAlpha: Boolean): IntArray {
        val bpp = if (withAlpha) 3 else 2
        val tilesX = (w + 7) / 8
        val tilesY = (h + 7) / 8
        val out = IntArray(w * h)
        var t = 0
        for (ty in 0 until tilesY) {
            for (tx in 0 until tilesX) {
                val entry = readU32LE(blob, t * 4)
                val off = entry and 0x3FFFFF
                val len = (entry ushr 22) and 0x1FF
                val isRaw = (entry ushr 31) and 1
                val pixels = IntArray(64)
                if (isRaw == 1) {
                    for (i in 0 until 64) {
                        val o = off + i * bpp
                        val rgb565 = (blob[o].toInt() and 0xFF) or ((blob[o + 1].toInt() and 0xFF) shl 8)
                        val a = if (withAlpha) (blob[o + 2].toInt() and 0xFF) else 0xFF
                        pixels[i] = argbFrom565(rgb565, a)
                    }
                } else {
                    var cursor = off
                    val end = off + len
                    var p = 0
                    while (cursor < end && p < 64) {
                        val token = blob[cursor++].toInt() and 0xFF
                        if ((token and 0x80) != 0) {
                            val run = token and 0x7F
                            val rgb565 = (blob[cursor].toInt() and 0xFF) or ((blob[cursor + 1].toInt() and 0xFF) shl 8)
                            val a = if (withAlpha) (blob[cursor + 2].toInt() and 0xFF) else 0xFF
                            cursor += bpp
                            val argb = argbFrom565(rgb565, a)
                            repeat(run) { if (p < 64) pixels[p++] = argb }
                        } else {
                            val lit = token
                            repeat(lit) {
                                val rgb565 = (blob[cursor].toInt() and 0xFF) or ((blob[cursor + 1].toInt() and 0xFF) shl 8)
                                val a = if (withAlpha) (blob[cursor + 2].toInt() and 0xFF) else 0xFF
                                cursor += bpp
                                if (p < 64) pixels[p++] = argbFrom565(rgb565, a)
                            }
                        }
                    }
                }
                var p = 0
                for (py in 0 until 8) {
                    val oddRow = (py and 1) == 1
                    for (step in 0 until 8) {
                        val px = if (oddRow) (7 - step) else step
                        val gx = tx * 8 + px
                        val gy = ty * 8 + py
                        if (gx < w && gy < h) out[gy * w + gx] = pixels[p]
                        p++
                    }
                }
                t++
            }
        }
        return out
    }

    private fun rleEncodeTile(keys: IntArray, bpp: Int): ByteArray {
        val out = ByteArrayOutputStream(128)
        var i = 0
        while (i < keys.size) {
            var run = 1
            while (i + run < keys.size && keys[i + run] == keys[i] && run < 127) {
                run++
            }
            if (run >= 2) {
                out.write(0x80 or run)
                writePixel(out, keys[i], bpp)
                i += run
            } else {
                val start = i
                var lit = 0
                while (i < keys.size && lit < 127) {
                    val nextSame = (i + 1 < keys.size && keys[i + 1] == keys[i])
                    if (nextSame && lit > 0) break
                    i++
                    lit++
                    if (nextSame) break
                }
                out.write(lit)
                for (j in start until start + lit) {
                    writePixel(out, keys[j], bpp)
                }
            }
        }
        return out.toByteArray()
    }

    private fun writePixel(out: ByteArrayOutputStream, key: Int, bpp: Int) {
        out.write(key and 0xFF)
        out.write((key ushr 8) and 0xFF)
        if (bpp == 3) out.write((key ushr 16) and 0xFF)
    }

    private fun argbFrom565(rgb565: Int, a: Int): Int {
        val r = ((rgb565 ushr 11) and 0x1F) * 255 / 31
        val g = ((rgb565 ushr 5) and 0x3F) * 255 / 63
        val b = (rgb565 and 0x1F) * 255 / 31
        return ((a and 0xFF) shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun buildManifestProtobuf(
        dialId: Int, w: Int, h: Int, bgSize: Int, pvW: Int, pvH: Int, pvSize: Int
    ): ByteArray {
        val out = ByteArrayOutputStream(128)
        writeVarintField(out, 1, dialId)
        writeVarintField(out, 2, 1) // format version
        writeVarintField(out, 3, w)
        writeVarintField(out, 4, h)

        // Resource 1: 360x360 background at offset 0
        val resBg = ByteArrayOutputStream().apply {
            writeVarintField(this, 1, 1)
            writeVarintField(this, 2, w)
            writeVarintField(this, 3, h)
            writeVarintField(this, 4, 0)
            writeVarintField(this, 5, bgSize)
        }.toByteArray()
        writeBytesField(out, 6, resBg)

        // Resource 2: 180x180 preview immediately following background
        val resPv = ByteArrayOutputStream().apply {
            writeVarintField(this, 1, 2)
            writeVarintField(this, 2, pvW)
            writeVarintField(this, 3, pvH)
            writeVarintField(this, 4, bgSize)
            writeVarintField(this, 5, pvSize)
        }.toByteArray()
        writeBytesField(out, 6, resPv)
        return out.toByteArray()
    }

    private fun writeVarintField(out: ByteArrayOutputStream, fieldNum: Int, value: Int) {
        writeVarint(out, (fieldNum shl 3) or 0)
        writeVarint(out, value)
    }

    private fun writeBytesField(out: ByteArrayOutputStream, fieldNum: Int, data: ByteArray) {
        writeVarint(out, (fieldNum shl 3) or 2)
        writeVarint(out, data.size)
        out.write(data)
    }

    private fun writeVarint(out: ByteArrayOutputStream, value: Int) {
        var v = value
        while ((v and 0x7F.inv()) != 0) {
            out.write((v and 0x7F) or 0x80)
            v = v ushr 7
        }
        out.write(v and 0x7F)
    }

    private fun writeU32LE(out: ByteArrayOutputStream, v: Int) {
        out.write(v and 0xFF)
        out.write((v ushr 8) and 0xFF)
        out.write((v ushr 16) and 0xFF)
        out.write((v ushr 24) and 0xFF)
    }

    private fun readU32LE(data: ByteArray, off: Int): Int =
        (data[off].toInt() and 0xFF) or
            ((data[off + 1].toInt() and 0xFF) shl 8) or
            ((data[off + 2].toInt() and 0xFF) shl 16) or
            ((data[off + 3].toInt() and 0xFF) shl 24)
}
