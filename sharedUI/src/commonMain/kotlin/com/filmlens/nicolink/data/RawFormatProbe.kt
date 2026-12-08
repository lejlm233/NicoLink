package com.filmlens.nicolink.data

import java.io.File
import java.io.RandomAccessFile
import kotlin.math.min

/**
 * RAW 压缩格式探测：不依赖机型白名单，直接读 TIFF IFD0 的 Compression(tag 0x0103)。
 *
 * 尼康新机型（如 NIKON Z50_2）的部分 NEF 用 JPEG 压缩（Compression=6），
 * 显影引擎/LibRaw 对这类文件的线性解码会偏暗；老机型的无损/未压缩 NEF 通常是 1 或 34712。
 */
object RawFormatProbe {
    private const val TAG_COMPRESSION = 0x0103
    private const val TYPE_SHORT = 3

    /** @return TIFF Compression 值；不是 TIFF/读取失败返回 null */
    fun compression(file: File): Int? = runCatching {
        RandomAccessFile(file, "r").use { raf ->
            val hdr = ByteArray(8)
            if (raf.read(hdr) < 8) return@use null
            val little = hdr[0] == 0x49.toByte() && hdr[1] == 0x49.toByte()
            if (!little && !(hdr[0] == 0x4D.toByte() && hdr[1] == 0x4D.toByte())) return@use null
            fun u16(b: ByteArray): Int = if (little)
                (b[0].toInt() and 0xff) or ((b[1].toInt() and 0xff) shl 8)
            else
                ((b[0].toInt() and 0xff) shl 8) or (b[1].toInt() and 0xff)
            fun u32(b: ByteArray): Int {
                val p = { i: Int -> b[i].toInt() and 0xff }
                return if (little)
                    p(0) or (p(1) shl 8) or (p(2) shl 16) or (p(3) shl 24)
                else
                    (p(0) shl 24) or (p(1) shl 16) or (p(2) shl 8) or p(3)
            }
            val offBytes = ByteArray(4)
            raf.seek(4)
            if (raf.read(offBytes) < 4) return@use null
            val ifdOff = u32(offBytes)
            if (ifdOff <= 0 || ifdOff >= file.length()) return@use null
            raf.seek(ifdOff.toLong())
            val cnt = ByteArray(2)
            if (raf.read(cnt) < 2) return@use null
            val count = min(u16(cnt), 512)
            for (i in 0 until count) {
                val entry = ByteArray(12)
                if (raf.read(entry) < 12) break
                if (u16(entry.copyOfRange(0, 2)) == TAG_COMPRESSION && u16(entry.copyOfRange(2, 4)) == TYPE_SHORT) {
                    return@use u16(entry.copyOfRange(8, 10))
                }
            }
            null
        }
    }.getOrNull()

    /** JPEG 压缩 NEF（尼康新机型常见）：显影需补偿曝光 */
    fun isJpegCompressedRaw(file: File): Boolean = compression(file) == 6
}
