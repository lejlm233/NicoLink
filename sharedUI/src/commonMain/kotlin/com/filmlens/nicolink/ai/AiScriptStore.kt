package com.filmlens.nicolink.ai

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.util.UUID

/** 一条已保存的 AI 引导剧本 */
@Serializable
data class SavedAiScript(
    val id: String = UUID.randomUUID().toString(),
    val createdAt: Long = System.currentTimeMillis(),
    val scene: String = "",
    val steps: List<PhotoDirectionSkill.DirectionStep> = emptyList(),
    val reminder: String = "",
    /** 15 点核心骨架的扁平数组（30 float），null=模型没给 */
    val skeleton: List<Float>? = null,
    val leftHandDepth: String? = null,
    val rightHandDepth: String? = null,
)

/** AI 剧本生成历史：持久化在本机 SharedPreferences，可逐条删除 */
object AiScriptStore {
    private const val PREFS = "nicolink_ai_scripts"
    private const val KEY = "items"
    private const val MAX = 30

    private val json = Json { ignoreUnknownKeys = true }

    fun load(context: Context): List<SavedAiScript> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<SavedAiScript>>(raw) }
            .getOrDefault(emptyList()).sortedByDescending { it.createdAt }
    }

    private fun save(context: Context, items: List<SavedAiScript>) {
        val trimmed = items.take(MAX)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY, json.encodeToString(ListSerializer(SavedAiScript.serializer()), trimmed))
            .apply()
    }

    fun add(context: Context, script: SavedAiScript): List<SavedAiScript> {
        val items = listOf(script) + load(context).filter { it.id != script.id }
        save(context, items)
        return items
    }

    fun remove(context: Context, id: String): List<SavedAiScript> {
        val items = load(context).filterNot { it.id == id }
        save(context, items)
        return items
    }
}
