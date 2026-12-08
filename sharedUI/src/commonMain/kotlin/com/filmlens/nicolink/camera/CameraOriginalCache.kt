package com.filmlens.nicolink.camera

import android.content.Context
import java.io.File

/**
 * 相机预览「加载原图」的临时原图缓存。
 *
 * 放在 App 私有 cache/originals：不进相册/文件管理器，系统空间不足时可自动清理；
 * 每次进入大图预览都会清理超过 7 天的文件，避免长期堆积。
 */
object CameraOriginalCache {
    private const val EXPIRE_MS = 7L * 24 * 60 * 60 * 1000

    fun dir(context: Context): File = File(context.cacheDir, "originals")

    /** 按相机 + 文件名派生缓存文件（相机文件名含特殊字符，直接用哈希） */
    fun fileFor(context: Context, cameraKey: String, filename: String): File {
        val ext = filename.substringAfterLast('.', "")
        val suffix = if (ext.isBlank()) "" else ".$ext"
        return File(dir(context), "${"$cameraKey:$filename".hashCode()}$suffix")
    }

    /** 7 天内且文件存在才算有效；过期返回 null，调用方重新下载 */
    fun cached(context: Context, cameraKey: String, filename: String): File? {
        val file = fileFor(context, cameraKey, filename)
        return if (file.isFile && System.currentTimeMillis() - file.lastModified() <= EXPIRE_MS) file else null
    }

    /** 清理过期（>7 天）或损坏的临时原图 */
    fun cleanup(context: Context) {
        val now = System.currentTimeMillis()
        dir(context).listFiles()?.forEach { file ->
            if (!file.isFile || now - file.lastModified() > EXPIRE_MS || file.length() <= 0L) {
                runCatching { file.delete() }
            }
        }
    }
}
