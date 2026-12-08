package com.filmlens.nicolink.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import coil3.BitmapImage
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile

/**
 * EXIF 转正的大图解码（lazyfilm 方案：旋转在解码阶段一次性做进像素，下游只有一种坐标系）。
 *
 * - JPG/PNG：BitmapFactory 按 maxDimension 采样，再按 EXIF orientation 物理旋转像素
 * - RAW(.nef 等)：Coil 解文件头内嵌 JPEG（本体无法直接解码），再按 RAW 的 EXIF 旋转
 *
 * 返回已转正的 bitmap，宽高即显示方向宽高。调用方用 ContentScale.Fit + 纯缩放平移显示，
 * 不再叠加第二张局部解码图——从根本上避免竖屏照片放大后旋转错位。
 */
object ExifAwareImage {

    private val RAW_EXTS = listOf(
        ".dng", ".nef", ".nrw", ".arw", ".srf", ".sr2",
        ".cr2", ".cr3", ".crw", ".raf", ".orf", ".rw2", ".pef",
    )

    /** RAW 缩略图 LRU 缓存：滚动出屏再回来不必重新解 NEF 内嵌图（约 16MB 上限） */
    private val thumbCache = object : java.util.LinkedHashMap<String, Bitmap>(48, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>?): Boolean = size > 40
    }
    @Synchronized
    fun cachedThumb(key: String): Bitmap? = thumbCache[key]
    @Synchronized
    fun putThumb(key: String, bmp: Bitmap) { thumbCache[key] = bmp }

    suspend fun decode(
        context: android.content.Context,
        uri: Uri,
        displayName: String,
        maxDimension: Int,
    ): Bitmap? = withContext(Dispatchers.IO) {
        // 优先解码传入的 uri（可能是显影后的 editThumb file:// Uri），而不是固定读原图。
        // 详情页传 liveThumb 时这里必须解缩略图，否则显影效果丢失。
        val file = when {
            uri.scheme == "file" && uri.path != null -> File(uri.path!!)
            else -> File(PhotoRepository.appPictureDir(context), displayName)
        }
        if (!file.exists()) return@withContext null
        // 按实际要解码的文件扩展名判断：传进来可能是 cacheDir/edits/*.jpg（显影缩略图），
        // 即便 displayName 是 .nef 也要按 JPG 处理，否则会误读 RAW orientation 再旋转一次。
        val isRaw = RAW_EXTS.any { file.name.lowercase().endsWith(it) }

        val rawBitmap = if (isRaw) {
            // RAW：Coil 解内嵌 JPEG（allowHardware=false 才能拿像素）
            runCatching {
                val req = ImageRequest.Builder(context)
                    .data(uri)
                    .size(maxDimension, maxDimension)
                    .allowHardware(false)
                    .build()
                val image = (context.imageLoader.execute(req) as? SuccessResult)?.image
                (image as? BitmapImage)?.bitmap
            }.getOrNull()
        } else {
            // JPG/PNG：按 maxDimension 算 inSampleSize，解码后交 EXIF 旋转
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.absolutePath, bounds)
                val maxSide = maxOf(bounds.outWidth, bounds.outHeight)
                val sample = if (maxSide > maxDimension && maxDimension > 0)
                    maxOf(1, maxSide / maxDimension) else 1
                BitmapFactory.decodeFile(
                    file.absolutePath,
                    BitmapFactory.Options().apply { inSampleSize = sample },
                )
            }.getOrNull()
        } ?: return@withContext null

        // EXIF 转正：JPG 用 ExifInterface；RAW(NEF) 的 ExifInterface 实测返回 0(UNDEFINED)，
        // 需直接从 TIFF 头 IFD0 的 tag 0x0112 读 orientation。
        val orientation = if (isRaw) readRawOrientation(file) else runCatching {
            ExifInterface(file).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        rotate(rawBitmap, orientation)
    }

    /** 解码本机/临时原图并按 EXIF 转正（RAW 走 TIFF 头解析，不用 ExifInterface） */
    suspend fun decodeFileWithExif(file: java.io.File, maxDimension: Int = 2048): Bitmap? = withContext(Dispatchers.IO) {
        if (!file.isFile) return@withContext null
        val isRaw = RAW_EXTS.any { file.name.lowercase().endsWith(it) }
        val raw = runCatching {
            if (isRaw) {
                BitmapFactory.decodeFile(file.absolutePath)
            } else {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.absolutePath, bounds)
                val maxSide = maxOf(bounds.outWidth, bounds.outHeight)
                val sample = if (maxSide > maxDimension && maxDimension > 0) maxOf(1, maxSide / maxDimension) else 1
                BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
            }
        }.getOrNull() ?: return@withContext null
        val orientation = if (isRaw) {
            readRawOrientation(file)
        } else {
            runCatching {
                ExifInterface(file).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        }
        rotate(raw, orientation)
    }

    /**
     * 直接从 NEF(DNG/TIFF) 文件头读 IFD0 的 Orientation(tag 0x0112)。
     * Android ExifInterface 对尼康 NEF 读不到该值（实测返回 0=UNDEFINED），必须自己解析 TIFF 头。
     * 返回 1/3/6/8（对应 ExifInterface 的 NORMAL/ROTATE_180/ROTATE_90/ROTATE_270）。
     */
    private fun readRawOrientation(file: File): Int = runCatching {
        RandomAccessFile(file, "r").use { raf ->
            val hdr = ByteArray(8)
            if (raf.read(hdr) < 8) return@use ExifInterface.ORIENTATION_NORMAL
            // TIFF 头：'II'=小端, 'MM'=大端；offset 字段在 byte 4..7
            val little = hdr[0] == 0x49.toByte() && hdr[1] == 0x49.toByte()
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
            if (raf.read(offBytes) < 4) return@use ExifInterface.ORIENTATION_NORMAL
            val ifdOff = u32(offBytes)
            if (ifdOff <= 0 || ifdOff >= file.length()) return@use ExifInterface.ORIENTATION_NORMAL
            raf.seek(ifdOff.toLong())
            val cntBytes = ByteArray(2)
            if (raf.read(cntBytes) < 2) return@use ExifInterface.ORIENTATION_NORMAL
            val count = u16(cntBytes).coerceAtMost(512)
            for (i in 0 until count) {
                val entry = ByteArray(12)
                if (raf.read(entry) < 12) break
                if (u16(entry.copyOfRange(0, 2)) == 0x0112) {
                    val v = u16(entry.copyOfRange(8, 10))
                    return@use if (v in 1..8) v else ExifInterface.ORIENTATION_NORMAL
                }
            }
            ExifInterface.ORIENTATION_NORMAL
        }
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

    /** 物理旋转像素（不是 Modifier.rotate），让下游坐标系统一为显示方向 */
    private fun rotate(bitmap: Bitmap, orientation: Int): Bitmap {
        val degrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> return bitmap
        }
        val m = Matrix().apply { postRotate(degrees) }
        // 不 recycle 原图：RAW 分支的 bitmap 来自 Coil 内存缓存（共享），回收会破坏缓存导致切换图片时崩溃
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, m, true)
    }
}
