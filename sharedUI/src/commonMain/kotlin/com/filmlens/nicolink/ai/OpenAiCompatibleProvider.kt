package com.filmlens.nicolink.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * OpenAI 兼容 /v1/chat/completions 的 BYOK 实现。
 * 图片以 data URL 放在 user content 的 image_url 项里（低分辨率 JPEG）。
 */
class OpenAiCompatibleProvider(private val config: AiConfig) : AiProvider {

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .callTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    override suspend fun chat(
        system: String,
        userText: String,
        imageBase64: String?,
        maxTokens: Int,
        disableThinking: Boolean,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val messages = JSONArray()
            messages.put(JSONObject().put("role", "system").put("content", system))
            val content = JSONArray()
            content.put(JSONObject().put("type", "text").put("text", userText))
            if (!imageBase64.isNullOrBlank()) {
                content.put(
                    JSONObject()
                        .put("type", "image_url")
                        .put("image_url", JSONObject().put("url", "data:image/jpeg;base64,$imageBase64")),
                )
            }
            messages.put(JSONObject().put("role", "user").put("content", content))

            val body = JSONObject()
                .put("model", config.model)
                .put("messages", messages)
                .put("temperature", 0.7)
                .put("max_tokens", maxTokens)
            // DeepSeek 默认开思考且 reasoning 计入 max_tokens，容易把 JSON 截断；
            // 其他服务商不认这个字段，所以只对 DeepSeek 下发。
            if (disableThinking && config.baseUrl.contains("deepseek", ignoreCase = true)) {
                body.put("thinking", JSONObject().put("type", "disabled"))
                body.put("response_format", JSONObject().put("type", "json_object"))
            }

            val request = Request.Builder()
                .url("${config.baseUrl.trim().trimEnd('/')}/chat/completions")
                .header("Authorization", "Bearer ${config.apiKey}")
                .post(body.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            client.newCall(request).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException("AI 服务返回 HTTP ${resp.code}：${text.take(200)}")
                }
                val choices = JSONObject(text).optJSONArray("choices")
                val choice = choices?.optJSONObject(0)
                    ?: throw IllegalStateException("AI 响应缺少 choices[0]")
                val msg = choice.optJSONObject("message")
                    ?: throw IllegalStateException("AI 响应缺少 choices[0].message")
                val contentText = msg.optString("content")
                if (contentText.isBlank()) {
                    val reasoning = msg.optString("reasoning_content")
                    val truncated = choice.optString("finish_reason") == "length" || reasoning.length > 200
                    throw IllegalStateException(
                        if (truncated) "AI 输出被截断（超出 max_tokens），请重试"
                        else "AI 响应内容为空",
                    )
                }
                contentText
            }
        }
    }
}
