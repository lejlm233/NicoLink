package com.filmlens.nicolink.ai

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.float
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Skill：拍摄引导剧本。定义输入上下文、输出契约与解析器。
 *
 * 解析策略（模型输出经常不规整）：
 * 1. 剥掉 ```json 代码块与 <think> 推理内容
 * 2. 用平衡括号扫描取出完整 JSON 对象（兼容前后解释文字/嵌套数组）
 * 3. 先完整解析；若字段有非法元素导致失败，降级手工解析 steps/scene/reminder
 */
object PhotoDirectionSkill {

    data class SceneContext(
        val brightness: String,
        val warmth: String,
        val hasPerson: Boolean,
        /** 画面宽高比（frame.width/frame.height）——按画面像素判断，与手机方向无关 */
        val frameAspect: Float = 0.5625f,
    )

    @Serializable
    data class DirectionStep(
        val action: String = "",
        val say: String = "",
        @SerialName("model_hint") val modelHint: String = "",
        @SerialName("camera_tip") val cameraTip: String = "",
    )

    /** 手相对躯干的前后关系（AI 语义；取景器据此画前手实线、后手虚线） */
    enum class HandDepth { FRONT, BEHIND, NEUTRAL }

    fun resolveHandDepth(raw: String?): HandDepth = when (raw?.trim()?.lowercase()) {
        "front", "in_front", "forward", "before", "前", "前面", "身前", "前方" -> HandDepth.FRONT
        "behind", "back", "after", "后", "后面", "身后", "后方" -> HandDepth.BEHIND
        else -> HandDepth.NEUTRAL
    }

    @Serializable
    data class DirectionScript(
        val scene: String = "",
        val steps: List<DirectionStep> = emptyList(),
        val reminder: String = "",
        /** 模型给的目标骨架：15 个 [x,y] 归一化点，空=没给 */
        val skeleton: List<List<Float>> = emptyList(),
        @SerialName("left_hand_depth") val leftHandDepth: String? = null,
        @SerialName("right_hand_depth") val rightHandDepth: String? = null,
    ) {
        val isValid: Boolean get() = steps.isNotEmpty()
        /** 展平成 30 个 float；长度不对回 null */
        fun skeletonPoints(): FloatArray? =
            if (skeleton.size == 15 && skeleton.all { it.size == 2 }) {
                FloatArray(30) { i -> skeleton[i / 2][i % 2] }
            } else null
    }

    private val json = Json { ignoreUnknownKeys = true }

    fun buildPrompt(ctx: SceneContext): String = buildString {
        append("请为当前相机取景场景生成拍摄引导剧本。\n")
        append("人像检测：${if (ctx.hasPerson) "画面中有人" else "暂未检测到人（按常见单人拍摄给通用引导）"}\n")
        append("光线：${ctx.brightness}，${ctx.warmth}\n")
        val orientation = if (ctx.frameAspect >= 1f) "横向画面（宽>高）" else "竖向画面（高>宽）"
        append("画面方向：$orientation，宽高比 ${String.format(java.util.Locale.US, "%.3f", ctx.frameAspect)}\n")
        append("骨架必须按此画面方向生成：竖向画面时人物站姿在画面中偏竖长（头顶靠上、脚靠下、横向收窄）；")
        append("横向画面时人物居中、横向舒展。坐标仍是 0..1 归一化（x 向右、y 向下）。\n")
        append("严格按 system 里的 JSON 结构输出，steps 3~4 步，全部中文。")
    }

    private fun extractJsonObject(raw: String): String {
        var s = raw.trim()
        if (s.startsWith("```")) {
            s = s.removePrefix("```json").removePrefix("```")
            val fenceEnd = s.lastIndexOf("```")
            if (fenceEnd >= 0) s = s.substring(0, fenceEnd)
            s = s.trim()
        }
        s.indexOf("</think>").takeIf { it >= 0 }?.let { s = s.substring(it + 8).trim() }
        val start = s.indexOf('{')
        if (start < 0) return ""
        var depth = 0
        var inString = false
        var escaped = false
        for (i in start until s.length) {
            val c = s[i]
            if (inString) {
                when {
                    escaped -> escaped = false
                    c == '\\' -> escaped = true
                    c == '"' -> inString = false
                }
                continue
            }
            when (c) {
                '"' -> inString = true
                '{', '[' -> depth++
                '}', ']' -> {
                    depth--
                    if (depth == 0) return s.substring(start, i + 1)
                }
            }
        }
        return ""
    }

    private fun textOf(e: JsonElement?): String =
        runCatching { e?.jsonPrimitive?.content }.getOrNull().orEmpty()

    fun parse(raw: String): Result<DirectionScript> = runCatching {
        val objText = extractJsonObject(raw)
        require(objText.isNotBlank()) { "模型输出不完整（JSON 被截断），请重新生成" }
        val full = runCatching { json.decodeFromString<DirectionScript>(objText).also { require(it.isValid) } }
        if (full.isSuccess) return@runCatching full.getOrThrow()

        val obj = runCatching { json.parseToJsonElement(objText).jsonObject }
            .getOrElse { throw IllegalArgumentException("模型返回的 JSON 无法解析，请重新生成") }
        val steps = obj["steps"]?.jsonArray?.mapNotNull { element ->
            runCatching {
                val so = element.jsonObject
                DirectionStep(
                    action = textOf(so["action"]),
                    say = textOf(so["say"]),
                    modelHint = textOf(so["model_hint"] ?: so["modelHint"]),
                    cameraTip = textOf(so["camera_tip"] ?: so["cameraTip"]),
                )
            }.getOrNull()
        }.orEmpty().filter { it.action.isNotBlank() || it.say.isNotBlank() }
        require(steps.isNotEmpty()) { "模型没有给出有效剧本步骤，请重新生成" }
        // 骨架宽容提取：数组里混了 null/字符串时，只要能捞出 15 个合法点就保留
        val lenientSkeleton = obj["skeleton"]?.jsonArray?.mapNotNull { element ->
            runCatching {
                val pair = element.jsonArray
                if (pair.size != 2) return@runCatching null
                listOf(
                    pair[0].jsonPrimitive.float,
                    pair[1].jsonPrimitive.float,
                )
            }.getOrNull()
        }?.takeIf { it.size == 15 } ?: emptyList()
        fun handField(vararg keys: String): String? {
            for (k in keys) {
                val v = textOf(obj[k]).takeIf { it.isNotBlank() }
                if (v != null) return v
            }
            return null
        }
        DirectionScript(
            textOf(obj["scene"]), steps, textOf(obj["reminder"]), lenientSkeleton,
            leftHandDepth = handField("left_hand_depth", "leftHandDepth", "左手前后"),
            rightHandDepth = handField("right_hand_depth", "rightHandDepth", "右手前后"),
        )
    }
}
