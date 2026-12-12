package com.filmlens.nicolink.camera

/**
 * 0x9434 GetObjectsMetaData 载荷解析 + 文件头 EXIF 日期兜底（纯逻辑，便于单测）。
 *
 * 这个私有命令没有公开文档，**不同世代/固件的载荷布局并不一致**：
 * - Z30（实测）：`u32 版本, u32 数量`，之后每条 16 字节
 *   `{ u32 handle, u32 size, u8 保留, u8 秒, u8 分, u8 时, u8 日, u8 月, u16 年 }`
 * - 其它机身可能不带版本字段（`u32 数量` 开头），或时间字段顺序不同（年在前）
 *
 * 所以这里不写死一种布局：头部长度 8 / 4 各试一次，时间字段两种排布各算一次，
 * 按「命中已知媒体句柄数 → 有效日期数」打分取最高者。全部不合理则返回 null，
 * 由调用方回退到读文件头 EXIF 日期（[findExifDate]）。
 */
internal data class StaMetaRecord(
    val handle: Int,
    val size: Long,
    /** yyyyMMddTHHmmss；相机没给或字段越界时为空串 */
    val date: String,
)

internal object CameraStaMeta {

    /** 单条记录长度（实测 16 字节） */
    private const val RECORD = 16

    /** 头部候选长度：8（版本+数量）优先，再试 4（仅数量） */
    private val HEADERS = listOf(8, 4)

    /**
     * @param knownHandles 已知媒体句柄（用于给布局打分，可空）
     */
    fun parse(data: ByteArray?, knownHandles: Set<Int> = emptySet()): List<StaMetaRecord>? {
        if (data == null || data.size < HEADERS.last() + RECORD) return null
        var best: List<StaMetaRecord>? = null
        var bestScore = -1L
        for (header in HEADERS) {
            val records = readRecords(data, header) ?: continue
            val valid = records.count { it.date.isNotBlank() }.toLong()
            val hits = if (knownHandles.isEmpty()) 0L else records.count { it.handle in knownHandles }.toLong()
            // 命中句柄是强证据（说明偏移对了），日期合法数用于区分时间字段排布
            val score = hits * 1000L + valid
            if (score > bestScore) {
                bestScore = score
                best = records
            }
        }
        return best
    }

    private fun readRecords(data: ByteArray, header: Int): List<StaMetaRecord>? {
        val count = readU32(data, header - 4)
        if (count <= 0 || count > 100_000) return null
        if (data.size < header + count * RECORD) return null
        val bySeconds = ArrayList<StaMetaRecord>(count)
        val byYear = ArrayList<StaMetaRecord>(count)
        for (i in 0 until count) {
            val p = header + i * RECORD
            val handle = readU32(data, p)
            val size = readU32(data, p + 4).toLong() and 0xFFFFFFFFL
            bySeconds += StaMetaRecord(handle, size, dateSecondsFirst(data, p))
            byYear += StaMetaRecord(handle, size, dateYearFirst(data, p))
        }
        return if (byYear.count { it.date.isNotBlank() } > bySeconds.count { it.date.isNotBlank() }) byYear else bySeconds
    }

    /** 排布 A（Z30 实测）：保留, 秒, 分, 时, 日, 月, 年(u16) */
    private fun dateSecondsFirst(data: ByteArray, p: Int): String = formatDate(
        year = readU16(data, p + 14),
        month = data[p + 13].toInt() and 0xFF,
        day = data[p + 12].toInt() and 0xFF,
        hour = data[p + 11].toInt() and 0xFF,
        minute = data[p + 10].toInt() and 0xFF,
        second = data[p + 9].toInt() and 0xFF,
    )

    /** 排布 B：年(u16), 月, 日, 时, 分, 秒, 保留 */
    private fun dateYearFirst(data: ByteArray, p: Int): String = formatDate(
        year = readU16(data, p + 8),
        month = data[p + 10].toInt() and 0xFF,
        day = data[p + 11].toInt() and 0xFF,
        hour = data[p + 12].toInt() and 0xFF,
        minute = data[p + 13].toInt() and 0xFF,
        second = data[p + 14].toInt() and 0xFF,
    )

    private fun formatDate(year: Int, month: Int, day: Int, hour: Int, minute: Int, second: Int): String {
        if (year !in 1970..2200 || month !in 1..12 || day !in 1..31) return ""
        if (hour !in 0..23 || minute !in 0..59 || second !in 0..59) return ""
        return "%04d%02d%02dT%02d%02d%02d".format(year, month, day, hour, minute, second)
    }

    private fun readU16(b: ByteArray, o: Int): Int =
        (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8)

    private fun readU32(b: ByteArray, o: Int): Int =
        (b[o].toInt() and 0xFF) or
            ((b[o + 1].toInt() and 0xFF) shl 8) or
            ((b[o + 2].toInt() and 0xFF) shl 16) or
            ((b[o + 3].toInt() and 0xFF) shl 24)

    /**
     * 从文件头字节里扫 EXIF 拍摄时间（ASCII `yyyy:MM:dd HH:mm:ss`），返回 PTP 时间串。
     * 用于 0x9434 拿不到时间（布局未知/字段为空）的机型：JPG 的 EXIF 与 NEF 的 TIFF 头
     * 都是明文 ASCII，前 128KB 内基本都能命中，不必依赖机型。
     */
    fun findExifDate(bytes: ByteArray?): String? {
        if (bytes == null || bytes.size < 19) return null
        for (i in 0..bytes.size - 19) {
            if (!isDateAt(bytes, i)) continue
            val s = bytes.decodeToString(i, i + 19)
            val y = s.substring(0, 4).toIntOrNull() ?: continue
            val mo = s.substring(5, 7).toIntOrNull() ?: continue
            val d = s.substring(8, 10).toIntOrNull() ?: continue
            val h = s.substring(11, 13).toIntOrNull() ?: continue
            val mi = s.substring(14, 16).toIntOrNull() ?: continue
            val se = s.substring(17, 19).toIntOrNull() ?: continue
            if (y !in 1970..2200 || mo !in 1..12 || d !in 1..31) continue
            if (h !in 0..23 || mi !in 0..59 || se !in 0..59) continue
            return "%04d%02d%02dT%02d%02d%02d".format(y, mo, d, h, mi, se)
        }
        return null
    }

    private fun isDateAt(b: ByteArray, i: Int): Boolean {
        fun digit(k: Int) = (b[i + k].toInt() and 0xFF) in 0x30..0x39
        fun chr(k: Int, c: Char) = (b[i + k].toInt() and 0xFF) == c.code
        return digit(0) && digit(1) && digit(2) && digit(3) && chr(4, ':') &&
            digit(5) && digit(6) && chr(7, ':') && digit(8) && digit(9) &&
            chr(10, ' ') && digit(11) && digit(12) && chr(13, ':') &&
            digit(14) && digit(15) && chr(16, ':') && digit(17) && digit(18)
    }

    /**
     * 从文件头里找一张完整的内嵌 JPEG（SOI `FFD8FF` → EOI `FFD9`）。
     *
     * 不能只取「首个 SOI → 首个 EOI」：JPG 的第 0 字节就是主图 SOI，
     * 它的 EOI 往往在 128KB 之外；截出来的是「主图 SOI + EXIF 头 + 缩略图 EOI」非法字节流。
     * 这里逐个 SOI 试，谁的 EOI 也在头上且长度够，就返回它：
     * NEF 命中开头的内嵌预览，JPG 跳过主图 SOI 后命中 EXIF 里的那张缩略图。
     */
    fun findEmbeddedJpeg(head: ByteArray, minSize: Int = 1024): ByteArray? {
        if (head.size < 4) return null
        var searchFrom = 0
        while (searchFrom < head.size - 3) {
            var start = -1
            for (i in searchFrom..head.size - 3) {
                if ((head[i].toInt() and 0xFF) == 0xFF &&
                    (head[i + 1].toInt() and 0xFF) == 0xD8 &&
                    (head[i + 2].toInt() and 0xFF) == 0xFF
                ) { start = i; break }
            }
            if (start < 0) return null
            var end = -1
            for (i in start + 2..head.size - 2) {
                if ((head[i].toInt() and 0xFF) == 0xFF && (head[i + 1].toInt() and 0xFF) == 0xD9) {
                    end = i + 2
                    break
                }
            }
            // 关键：主 JPG 的 APP1(EXIF) 段里还嵌着一张缩略图，它的 EOI 会被误当成主图的 EOI。
            // 若 start 与 end 之间还有另一个 SOI，说明这段不是一张独立 JPEG，改从内层 SOI 试。
            var inner = -1
            for (i in start + 2..head.size - 3) {
                if ((head[i].toInt() and 0xFF) == 0xFF &&
                    (head[i + 1].toInt() and 0xFF) == 0xD8 &&
                    (head[i + 2].toInt() and 0xFF) == 0xFF
                ) { inner = i; break }
            }
            if (inner > 0 && (end < 0 || inner < end)) {
                searchFrom = inner
                continue
            }
            if (end > start && end - start >= minSize) return head.copyOfRange(start, end)
            // 这个 SOI 在头部没等到 EOI（主图还没读完），跳过去继续找下一张
            searchFrom = start + 2
        }
        return null
    }
}
