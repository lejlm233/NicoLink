package com.filmlens.nicolink.camera

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.IOException
import java.io.OutputStream

/**
 * 把相机传来的照片落到 App 专属目录（getExternalFilesDir/Pictures/NicoLink）：
 * 落在 Android/data/<包名>/files 下，读写都不需要任何存储权限，
 * 且与"本机"Tab 的数据源（PhotoRepository.appPictureDir）保持一致。
 *
 * 分两步（create → 写入 → commit/abort），因为 PTP 下载是挂起函数，
 * 不能塞进一个同步 write 回调里。
 */
object CameraMedia {
    fun create(context: Context, filename: String, mime: String): PendingMedia {
        val safe = sanitize(filename)
        val dir = File(
            context.getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: context.filesDir,
            "NicoLink",
        )
        if (!dir.exists() && !dir.mkdirs()) throw IOException("无法创建目录 ${dir.absolutePath}")
        val file = File(dir, safe)
        return PendingMedia(context, file, file.absolutePath, mime)
    }

    /**
     * 把已落盘的原文件复制一份到公共相册 Pictures/NicoLink（不经显影、不编辑）。
     * Android 10+ 走 MediaStore，无需存储权限；Android 9- 无 RELATIVE_PATH/sdk 权限限制时
     * 退回 App 专属目录（与导出逻辑一致），返回可见路径。
     */
    fun saveToGallery(context: Context, source: java.io.File, filename: String, mime: String): String? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, filename)
                put(MediaStore.Images.Media.MIME_TYPE, mime)
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/NicoLink")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw java.io.IOException("MediaStore insert failed")
            try {
                resolver.openOutputStream(uri)?.use { out -> source.inputStream().use { it.copyTo(out) } }
                    ?: throw java.io.IOException("openOutputStream failed")
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            } catch (t: Throwable) {
                resolver.delete(uri, null, null)
                throw t
            }
            "${Environment.DIRECTORY_PICTURES}/NicoLink/$filename"
        } else {
            val dir = java.io.File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES), "NicoLink")
            if (!dir.exists() && !dir.mkdirs()) throw java.io.IOException("无法创建目录 ${dir.absolutePath}")
            val dest = java.io.File(dir, sanitize(filename))
            source.copyTo(dest, overwrite = true)
            dest.absolutePath
        }
    }.getOrNull()

    /** 本机 App 专属目录里是否已有这张相机原图（自动显影 / 已下载 / 已自动保存的情况） */
    fun localOriginal(context: Context, filename: String): java.io.File? {
        val dir = java.io.File(
            context.getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: context.filesDir,
            "NicoLink",
        )
        val file = java.io.File(dir, sanitize(filename))
        return if (file.isFile && file.length() > 0L) file else null
    }

    /** 相机文件名是不可信输入：只保留文件名部分并去掉控制字符 */
    private fun sanitize(name: String): String {
        val base = name.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[\\u0000-\\u001F]"), "_")
            .trim()
        return base.ifBlank { "IMG_${System.currentTimeMillis()}.jpg" }
    }
}

/** 一条待落盘的照片；commit 后即可在"本机"Tab 看到 */
class PendingMedia internal constructor(
    private val context: Context,
    private val file: File,
    val displayPath: String,
    private val mime: String,
) {
    fun openOutput(): OutputStream = file.outputStream()

    /** App 私有目录即时可见，无需 MediaScanner / IS_PENDING */
    fun commit() { /* no-op */ }

    fun abort() { runCatching { file.delete() } }
}
