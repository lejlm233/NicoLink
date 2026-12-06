package com.filmlens.nicolink.ai

/** 常用 OpenAI 兼容服务商预设：点选后自动填 Base URL 与推荐模型，用户仍可手改。 */
data class AiProviderPreset(
    val name: String,
    val baseUrl: String,
    val defaultModel: String,
    val models: List<String>,
)

object AiProviderPresets {
    val presets: List<AiProviderPreset> = listOf(
        AiProviderPreset(
            "DeepSeek", "https://api.deepseek.com/v1", "deepseek-flash",
            listOf("deepseek-flash", "deepseek-v4-pro", "deepseek-v4.1-flash"),
        ),
        AiProviderPreset(
            "OpenAI", "https://api.openai.com/v1", "gpt-4o-mini",
            listOf("gpt-4o-mini", "gpt-4o", "o4-mini"),
        ),
        AiProviderPreset(
            "通义百炼", "https://dashscope.aliyuncs.com/compatible-mode/v1", "qwen3-vl-plus",
            listOf("qwen3-vl-plus", "qwen-vl-max"),
        ),
        AiProviderPreset(
            "豆包方舟", "https://ark.cn-beijing.volces.com/api/v3", "doubao-seed-evolving",
            listOf("doubao-seed-evolving", "doubao-seed-2.1-pro"),
        ),
        AiProviderPreset(
            "智谱 GLM", "https://open.bigmodel.cn/api/paas/v4", "glm-5.3-flash",
            listOf("glm-5.3-flash", "glm-5v-turbo"),
        ),
        AiProviderPreset(
            "Kimi", "https://api.moonshot.cn/v1", "kimi-k3.1-pro",
            listOf("kimi-k3.1-pro", "kimi-k3.1-pro-highspeed"),
        ),
    )

    fun match(baseUrl: String): AiProviderPreset? {
        val u = baseUrl.trim().trimEnd('/')
        if (u.isBlank()) return null
        return presets.firstOrNull { u.equals(it.baseUrl, ignoreCase = true) || u.startsWith(it.baseUrl, ignoreCase = true) }
    }
}
