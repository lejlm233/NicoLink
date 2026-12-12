package com.filmlens.nicolink

import com.filmlens.nicolink.camera.CameraStaMeta
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 0x9434 元数据载荷自适应解析 + 文件头 EXIF 日期 / 内嵌 JPEG 提取。
 *
 * Z30 实测是「8 字节头 + 16 字节记录，秒在前」；Z50 等机身可能换布局，
 * 所以解析器按「命中已知句柄数 × 1000 + 有效日期数」打分选最高者，
 * 不写死一种型号（项目约定：不做机型白名单）。
 */
class CameraStaMetaTest {

    private fun u32(v: Int) = byteArrayOf(
        (v and 0xFF).toByte(), ((v ushr 8) and 0xFF).toByte(),
        ((v ushr 16) and 0xFF).toByte(), ((v ushr 24) and 0xFF).toByte(),
    )
    private fun u16(v: Int) = byteArrayOf((v and 0xFF).toByte(), ((v ushr 8) and 0xFF).toByte())

    /** Z30 实测布局：u32 版本, u32 数量, 每 16 字节 { handle, size, 保留, 秒, 分, 时, 日, 月, 年 } */
    private fun recordSecondsFirst(handle: Int, size: Int, date: IntArray): ByteArray {
        return u32(handle) + u32(size) + byteArrayOf(
            0, date[5].toByte(), date[4].toByte(), date[3].toByte(), date[2].toByte(), date[1].toByte(),
        ) + u16(date[0])
    }

    @Test
    fun `Z30 布局 8 字节头 秒在前`() {
        val data = u32(1) + u32(2) +
            recordSecondsFirst(0x2A0001, 1234, intArrayOf(2026, 12, 10, 18, 30, 45)) +
            recordSecondsFirst(0x2A0002, 5678, intArrayOf(2026, 12, 9, 9, 5, 1))
        val parsed = CameraStaMeta.parse(data, setOf(0x2A0001, 0x2A0002))!!
        assertEquals(2, parsed.size)
        assertEquals("20261210T183045", parsed[0].date)
        assertEquals(1234L, parsed[0].size)
        assertEquals("20261209T090501", parsed[1].date)
    }

    /** 年在前布局：{ handle, size, 年(u16), 月, 日, 时, 分, 秒, 保留 } */
    private fun recordYearFirst(handle: Int, size: Int, date: IntArray): ByteArray {
        return u32(handle) + u32(size) + u16(date[0]) + byteArrayOf(
            date[1].toByte(), date[2].toByte(), date[3].toByte(), date[4].toByte(), date[5].toByte(), 0,
        )
    }

    @Test
    fun `年在前布局也能命中`() {
        val data = u32(1) + u32(1) +
            recordYearFirst(0x2A0001, 10, intArrayOf(2025, 7, 4, 6, 7, 8))
        val parsed = CameraStaMeta.parse(data, setOf(0x2A0001))!!
        assertEquals("20250704T060708", parsed[0].date)
    }

    @Test
    fun `无版本头 4 字节布局也能命中`() {
        val data = u32(1) +
            recordSecondsFirst(0x2A0001, 10, intArrayOf(2024, 1, 2, 3, 4, 5))
        val parsed = CameraStaMeta.parse(data, setOf(0x2A0001))!!
        assertEquals("20240102T030405", parsed[0].date)
    }

    @Test
    fun `字段越界时日期为空串不返回假时间`() {
        val data = u32(1) + u32(2) +
            recordSecondsFirst(0x2A0001, 10, intArrayOf(2026, 13, 10, 18, 30, 45)) +
            recordSecondsFirst(0x2A0002, 10, intArrayOf(2026, 12, 10, 18, 30, 45))
        val parsed = CameraStaMeta.parse(data, setOf(0x2A0001, 0x2A0002))!!
        assertEquals("", parsed[0].date)
        assertEquals("20261210T183045", parsed[1].date)
    }

    @Test
    fun `垃圾数据返回 null 让调用方回退文件头`() {
        assertNull(CameraStaMeta.parse(null))
        assertNull(CameraStaMeta.parse(byteArrayOf(1, 2, 3)))
        // 数量字段明显不合理（负数/超大）也应拒绝
        assertNull(CameraStaMeta.parse(u32(-1) + u32(-1) + ByteArray(16)))
    }

    @Test
    fun `文件头 EXIF 日期提取`() {
        val head = (
            byteArrayOf(0xFF.toByte(), 0xD8.toByte()) +
                byteArrayOf(0x45, 0x78, 0x69, 0x66, 0, 0) +
                "2023:08:09 14:15:16".encodeToByteArray() + ByteArray(32)
            )
        assertEquals("20230809T141516", CameraStaMeta.findExifDate(head))
        assertNull(CameraStaMeta.findExifDate("没有日期".encodeToByteArray()))
    }

    @Test
    fun `JPG 主图 SOI 在前时跳到 EXIF 内嵌缩略图`() {
        // 主图 SOI 开头，但 EOI 不在 128KB 头里；EXIF 段里有一张 2KB 缩略图
        val thumb = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte()) +
            ByteArray(2040) + byteArrayOf(0xFF.toByte(), 0xD9.toByte())
        val head = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE1.toByte()) +
            ByteArray(200) + thumb + ByteArray(500)
        val found = CameraStaMeta.findEmbeddedJpeg(head, 1024)!!
        assertEquals(thumb.size, found.size)
        assertTrue(found.contentEquals(thumb), "不能把主图 SOI + EXIF 段 + 缩略图 EOI 这种非法字节流当缩略图")
    }

    @Test
    fun `NEF 开头的内嵌预览直接命中`() {
        val thumb = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE1.toByte()) +
            ByteArray(1500) + byteArrayOf(0xFF.toByte(), 0xD9.toByte())
        val head = thumb + ByteArray(1024)
        val found = CameraStaMeta.findEmbeddedJpeg(head, 1024)!!
        assertEquals(thumb.size, found.size)
    }

    @Test
    fun `没有 EOI 或太短的内嵌图不返回`() {
        val head = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE1.toByte()) + ByteArray(100)
        assertNull(CameraStaMeta.findEmbeddedJpeg(head, 1024))
    }
}
