package com.filmlens.nicolink.ai

/** 模型提供方抽象。BYOK 实现与未来的内置云端实现共用此接口。 */
interface AiProvider {
    suspend fun chat(
        system: String,
        userText: String,
        imageBase64: String?,
        maxTokens: Int = 900,
        /** 要求服务端关闭思考/推理（DeepSeek 等默认开思考的模型会吃掉 max_tokens 导致 JSON 截断） */
        disableThinking: Boolean = false,
    ): Result<String>
}
