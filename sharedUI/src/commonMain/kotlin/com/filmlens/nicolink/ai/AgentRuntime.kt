package com.filmlens.nicolink.ai

import android.content.Context

/**
 * 轻量 Agent Harness：收集上下文 → 组装 prompt → 调 provider → 解析校验 → 交给 UI。
 * 任何一步失败都返回 Result.failure，UI 保留可用功能，不影响拍摄/显影。
 */
object AgentRuntime {

    /** 监看页：AI 拍摄引导剧本 */
    suspend fun generateDirection(
        context: Context,
        scene: PhotoDirectionSkill.SceneContext,
        frameJpegBase64: String?,
    ): Result<PhotoDirectionSkill.DirectionScript> {
        val config = AiSettings.load(context)
        if (!config.isUsable) {
            return Result.failure(IllegalStateException("未配置 AI 助手，请在设置中填写 API Key"))
        }
        val provider = OpenAiCompatibleProvider(config)
        val image = if (config.sendImage) frameJpegBase64 else null
        return askWithRetry(
            provider = provider,
            system = AgentSoul.SYSTEM,
            userText = PhotoDirectionSkill.buildPrompt(scene),
            imageBase64 = image,
            maxTokens = 2048,
            parse = { PhotoDirectionSkill.parse(it) },
        )
    }

    /** 显影页：AI 显影参数推荐（胶片/冲印/光学/边框，排除构图） */
    suspend fun recommendDevelop(
        context: Context,
        stats: String,
        sceneDescription: String,
        films: List<Pair<String, String>>,
        papers: List<Pair<String, String>>,
        candidates: List<DevelopRecommendSkill.Candidate>,
        frameJpegBase64: String?,
    ): Result<DevelopRecommendSkill.DevelopPick> {
        val config = AiSettings.load(context)
        if (!config.isRecommendUsable) {
            return Result.failure(IllegalStateException("未开启 AI 显影推荐"))
        }
        val provider = OpenAiCompatibleProvider(config)
        val image = if (config.sendImage) frameJpegBase64 else null
        return askWithRetry(
            provider = provider,
            system = DEVELOP_RECOMMEND_SOUL,
            userText = DevelopRecommendSkill.buildPrompt(stats, sceneDescription, films, papers, candidates),
            imageBase64 = image,
            maxTokens = 1600,
            parse = { raw -> DevelopRecommendSkill.parse(
                raw, candidates,
                filmIds = films.map { it.first }.toSet(),
                paperIds = papers.map { it.first }.toSet(),
            ) },
        )
    }

    /**
     * 调一次模型并解析；失败换策略重试，最多三次：
     * 正常（含图+关思考）→ 加大额度 → 去掉图片。HTTP 4xx 不重试。
     */
    private suspend fun <T> askWithRetry(
        provider: AiProvider,
        system: String,
        userText: String,
        imageBase64: String?,
        maxTokens: Int,
        parse: (String) -> Result<T>,
    ): Result<T> {
        suspend fun attempt(image: String?, tokens: Int): Result<T> = provider.chat(
            system = system,
            userText = userText,
            imageBase64 = image,
            maxTokens = tokens,
            disableThinking = true,
        ).fold(
            onSuccess = { raw -> parse(raw) },
            onFailure = { Result.failure(it) },
        )

        val first = attempt(imageBase64, maxTokens)
        if (first.isSuccess) return first
        val msg = first.exceptionOrNull()?.message.orEmpty()
        if (msg.contains("HTTP 4") || msg.contains("未开启 AI 显影推荐")) return first
        val second = attempt(imageBase64, maxTokens * 2)
        if (second.isSuccess) return second
        val third = attempt(null, maxTokens * 2)
        return if (third.isSuccess) third else first
    }

    private val DEVELOP_RECOMMEND_SOUL = """
你是资深胶片显影师。按照片给出一套完整、克制、可执行的显影参数。
先用胶片/相纸奠定基调，再用冲印与光学微调；参数要贴合画面，不要极端值。
风景不要美颜虚化，人像适度。只输出一个 JSON 对象，不要 markdown、不要解释。
""".trimIndent()
}
