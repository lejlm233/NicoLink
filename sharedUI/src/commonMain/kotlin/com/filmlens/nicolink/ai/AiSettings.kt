package com.filmlens.nicolink.ai

import android.content.Context

/**
 * BYOK（Bring Your Own Key）AI 配置。密钥只写本机 SharedPreferences，
 * 不上传、不入库、不进日志；用户可随时清空。
 *
 * 与懒胶片保持同一套口径：总开关 + Base URL / Key / 模型 / 发送图片，
 * 另有两个独立功能开关——拍摄引导剧本、显影参数推荐。
 */
data class AiConfig(
    val enabled: Boolean = false,
    val baseUrl: String = "",
    val apiKey: String = "",
    val model: String = "gpt-4o-mini",
    val sendImage: Boolean = true,
    /** 显影推荐：显影页推荐弹窗里的「AI 推荐」栏 */
    val recommendEnabled: Boolean = false,
) {
    val isUsable: Boolean get() = enabled && baseUrl.isNotBlank() && apiKey.isNotBlank() && model.isNotBlank()

    /** 显影推荐可用：需要完整的 BYOK 配置 + 单独开启推荐开关 */
    val isRecommendUsable: Boolean
        get() = recommendEnabled && baseUrl.isNotBlank() && apiKey.isNotBlank() && model.isNotBlank()
}

object AiSettings {
    private const val PREFS = "nicolink_ai"
    private const val K_ENABLED = "enabled"
    private const val K_BASE = "base_url"
    private const val K_KEY = "api_key"
    private const val K_MODEL = "model"
    private const val K_IMAGE = "send_image"
    private const val K_RECOMMEND = "recommend_enabled"

    fun load(context: Context): AiConfig {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return AiConfig(
            enabled = p.getBoolean(K_ENABLED, false),
            baseUrl = p.getString(K_BASE, "").orEmpty(),
            apiKey = p.getString(K_KEY, "").orEmpty(),
            model = p.getString(K_MODEL, "gpt-4o-mini").orEmpty().ifBlank { "gpt-4o-mini" },
            sendImage = p.getBoolean(K_IMAGE, true),
            recommendEnabled = p.getBoolean(K_RECOMMEND, false),
        )
    }

    fun save(context: Context, config: AiConfig) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(K_ENABLED, config.enabled)
            .putString(K_BASE, config.baseUrl.trim().trimEnd('/'))
            .putString(K_KEY, config.apiKey.trim())
            .putString(K_MODEL, config.model.trim())
            .putBoolean(K_IMAGE, config.sendImage)
            .putBoolean(K_RECOMMEND, config.recommendEnabled)
            .apply()
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
    }
}
