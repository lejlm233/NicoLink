package com.filmlens.nicolink

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.filmlens.nicolink.data.LazyFilmSyncQueue
import java.io.File

/**
 * 待同步到 LazyFilm 的照片队列 Provider（契约见 lazyfilm/docs/nicolink-interop-plan.md §2.2）。
 *
 * authority = ${applicationId}.lazyfilmsync（随 flavor 自动变，正式/canary 隔离）。
 * - query(/tasks)       列出未完成任务
 * - openFile(/file/id)  读原图字节（LazyFilm 用 openInputStream 复制到私有目录）
 * - delete(/done/id)    标记完成（从队列移除，幂等）
 *
 * 注意：这里发的是文件句柄，LazyFilm 拿不到真实路径，不能直接用 BitmapFactory.decodeFile。
 */
class LazyFilmSyncProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun query(
        uri: Uri,
        projection: Array<String>?,
        selection: String?,
        selectionArgs: Array<String>?,
        sortOrder: String?,
    ): Cursor? {
        val ctx = context ?: return null
        if (uri.path != "/tasks") return null
        val cursor = MatrixCursor(COLUMNS)
        LazyFilmSyncQueue.list(ctx).forEach { t ->
            cursor.addRow(
                arrayOf<Any>(
                    t.id.toLongOrNull() ?: 0L,
                    t.filename,
                    t.presetId,
                    t.filePath,
                    t.filmId,
                    t.paperId,
                    t.wireJson,
                    t.addedAt,
                )
            )
        }
        return cursor
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        val ctx = context ?: return null
        if (uri.path?.startsWith("/file/") != true) return null
        val id = uri.lastPathSegment ?: return null
        val task = LazyFilmSyncQueue.find(ctx, id) ?: return null
        val file = File(task.filePath)
        if (!file.exists()) return null
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?): Int {
        val ctx = context ?: return 0
        if (uri.path?.startsWith("/done/") != true) return 0
        val id = uri.lastPathSegment ?: return 0
        if (LazyFilmSyncQueue.find(ctx, id) == null) return 0 // 幂等：已删过
        LazyFilmSyncQueue.remove(ctx, id)
        return 1
    }

    override fun getType(uri: Uri): String? = when (uri.path) {
        "/tasks" -> "vnd.android.cursor.dir/vnd.com.filmlens.nicolink.task"
        else -> null
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<String>?): Int = 0

    companion object {
        /** 列名契约：file_path 供客户端 read，但真正取图用 openFile（不暴露真实路径给外部直接 decode） */
        val COLUMNS = arrayOf(
            "_id", "filename", "preset_id", "file_path", "film_id", "paper_id", "wire_json", "added_at"
        )
    }
}
