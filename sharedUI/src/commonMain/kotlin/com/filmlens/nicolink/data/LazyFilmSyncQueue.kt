package com.filmlens.nicolink.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * 待同步到 LazyFilm 的照片队列（拍照只入队，不跳转，连拍零打断）。
 *
 * LazyFilm 通过本 App 的 SyncProvider（content://<applicationId>.lazyfilmsync）
 * 拉取任务、读取原图、套预设，最后 delete /done/<id> 确认。
 * 用 SharedPreferences + JSON 持久化，进程被杀后队列仍在。
 */
object LazyFilmSyncQueue {
    private const val PREFS = "nicolink_lazyfilm_sync"
    private const val KEY_TASKS = "tasks"

    /** 队列条目：契约见 lazyfilm/docs/nicolink-interop-plan.md §2.2 */
    data class Task(
        val id: String,           // 数字字符串（毫秒时间戳+序号），同时作 Provider 的 _id
        val filename: String,
        val filePath: String,     // App 专属目录绝对路径
        val presetId: String,     // LazyFilm 用户预设 id（空=不套 LUT）
        val filmId: String,       // 兼容：NicoLink 胶片 id
        val paperId: String,      // 兼容：NicoLink 相纸 id
        val wireJson: String,     // 兼容：NicoLink wire 参数 JSON
        val addedAt: Long,
    )

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun list(context: Context): List<Task> {
        val raw = prefs(context).getString(KEY_TASKS, null) ?: return emptyList()
        val arr = runCatching { JSONArray(raw) }.getOrDefault(JSONArray())
        return (0 until arr.length()).mapNotNull { i ->
            runCatching {
                val o = arr.getJSONObject(i)
                Task(
                    id = o.getString("id"),
                    filename = o.getString("filename"),
                    filePath = o.getString("file_path"),
                    presetId = o.optString("preset_id", ""),
                    filmId = o.optString("film_id", ""),
                    paperId = o.optString("paper_id", ""),
                    wireJson = o.optString("wire_json", "{}"),
                    addedAt = o.optLong("added_at", 0L),
                )
            }.getOrNull()
        }
    }

    fun find(context: Context, id: String): Task? = list(context).firstOrNull { it.id == id }

    /** 入队；同文件名（重拍覆盖同名）的新任务替换旧的同名任务，避免重复同步 */
    fun enqueue(
        context: Context,
        filename: String,
        filePath: String,
        presetId: String,
        filmId: String,
        paperId: String,
        wireJson: String,
    ) {
        val tasks = list(context).filterNot { it.filename == filename }.toMutableList()
        var seq = System.currentTimeMillis()
        while (tasks.any { it.id == seq.toString() }) seq++
        val id = seq.toString()
        tasks.add(Task(id, filename, filePath, presetId, filmId, paperId, wireJson, System.currentTimeMillis()))
        persist(context, tasks)
    }

    fun remove(context: Context, id: String) {
        persist(context, list(context).filterNot { it.id == id })
    }

    fun clear(context: Context) = persist(context, emptyList())

    private fun persist(context: Context, tasks: List<Task>) {
        val arr = JSONArray()
        tasks.forEach { t ->
            arr.put(JSONObject().apply {
                put("id", t.id)
                put("filename", t.filename)
                put("file_path", t.filePath)
                put("preset_id", t.presetId)
                put("film_id", t.filmId)
                put("paper_id", t.paperId)
                put("wire_json", t.wireJson)
                put("added_at", t.addedAt)
            })
        }
        prefs(context).edit().putString(KEY_TASKS, arr.toString()).apply()
    }
}
