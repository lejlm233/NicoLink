package com.filmlens.nicolink.ai

import com.filmlens.nicolink.film.PARAM_TABS
import com.filmlens.nicolink.film.ParamKind
import com.filmlens.nicolink.film.ParamSpec
import com.filmlens.nicolink.film.isAdvanced
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.float
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.roundToInt

/**
 * Skill：显影参数推荐（对应懒胶片的「AI 胶卷推荐」，这里落在显影页）。
 *
 * 候选直接从 [PARAM_TABS] 动态生成——排除构图 tab（裁切/尺幅/旋转是几何操作，
 * 交给 AI 容易触发引擎拒渲染），其余胶片/冲印/光学/边框全部可推荐：
 * - SLIDER：模型给 UI 值（spec.min..max），落地时 × scale 写 wire；
 * - TOGGLE：布尔；
 * - CHOICE：choiceValues 里的合法值；
 * - CURVE / COLOR_WHEEL：结构复杂且属专业项，不进 AI 输出，保持现值。
 *
 * 解析沿用宽容策略：剥 fence/think、平衡括号取 JSON、坏字段单独丢弃不影响其他项、
 * 越界钳制、数字字符串兼容。
 */
object DevelopRecommendSkill {

    /** 一条可推荐参数（给 prompt 用） */
    data class Candidate(
        val key: String,
        val label: String,
        val kind: ParamKind,
        val min: Float,
        val max: Float,
        val step: Float,
        val scale: Float,
        val choices: List<String>,
        val choiceValues: List<String>,
        val note: String,
        val current: String,
    )

    /**
     * 模型选中的值：key → 已校验的 wire 值（Float / Boolean / String）。
     * film/paper 为模型选的胶片/相纸 id（已校验在候选目录内；空串=保持当前）。
     */
    data class DevelopPick(
        val reason: String = "",
        val film: String = "",
        val paper: String = "",
        val values: Map<String, Any> = emptyMap(),
    ) {
        val isValid: Boolean get() = film.isNotBlank() || paper.isNotBlank() || values.isNotEmpty()
    }

    private val json = Json { ignoreUnknownKeys = true }

    /** 构图 tab 的 index（PARAM_TABS 里 label="构图"），整页排除 */
    private const val COMPOSITION_TAB = 3

    /** 构造候选列表：排除构图 tab 与非数值控件（曲线/颜色轮等结构项） */
    fun candidates(
        wire: Map<String, Any>,
        includeAdvanced: Boolean = true,
    ): List<Candidate> = PARAM_TABS
        .filterNot { it.index == COMPOSITION_TAB }
        .flatMap { it.params }
        .filter { spec ->
            when (spec.kind) {
                ParamKind.SLIDER, ParamKind.TOGGLE, ParamKind.CHOICE -> true
                else -> false
            }
        }
        .filter { includeAdvanced || !it.isAdvanced() }
        .map { spec -> spec.toCandidate(wire) }

    private fun ParamSpec.toCandidate(wire: Map<String, Any>): Candidate {
        val current = when (kind) {
            ParamKind.TOGGLE -> (wire[key] as? Boolean ?: def as? Boolean ?: false).toString()
            ParamKind.CHOICE -> {
                val v = wire[key]?.toString().orEmpty()
                val idx = choiceValues.indexOfFirst { it.toString() == v }
                if (idx >= 0) choices.getOrNull(idx) ?: v else v
            }
            else -> {
                val ui = ((wire[key] as? Number)?.toFloat() ?: (def as? Number)?.toFloat() ?: 0f) / scale
                String.format(java.util.Locale.US, format, ui)
            }
        }
        return Candidate(
            key = key, label = label, kind = kind, min = min, max = max, step = step, scale = scale,
            choices = choices, choiceValues = choiceValues.map { it.toString() },
            note = note, current = current,
        )
    }

    /** 编辑器 prompt：只让模型输出可数值化的参数，并给出当前值与合法范围 */
    fun buildPrompt(
        stats: String,
        sceneDescription: String,
        films: List<Pair<String, String>>,
        papers: List<Pair<String, String>>,
        candidates: List<Candidate>,
    ): String = buildString {
        append("你是资深胶片显影师。根据照片内容给出一套完整、克制、可执行的显影参数。\n")
        append("画面特征：$stats\n")
        append("画面内容：$sceneDescription\n")
        append("可选胶片（id: 名称）：\n")
        films.forEach { (id, name) -> append("- $id: $name\n") }
        append("可选相纸（id: 名称）：\n")
        papers.forEach { (id, name) -> append("- $id: $name\n") }
        append("\n只输出一个 JSON 对象，不要 markdown、不要解释：\n")
        append("""{"reason":"一句话思路","film":"候选胶片id或留空","paper":"候选相纸id或留空","values":{"参数key":数值或布尔或字符串}}""")
        append("\n【硬性约束，违反会导致显影引擎拒渲染或画面异常】")
        append("\n1. film 和 paper 必须原样复制上面候选里的 id，不准编造、不准写名称、不准写中文；不确定就留空字符串。")
        append("\n2. 换胶片时优先用该卷标注的推荐相纸；不确定的项宁可不写，保持原值。")
        append("\n3. 不要输出构图类参数（裁切/尺幅/旋转/翻转）、曲线、颜色轮、片边片门形状与张号种子。")
        append("\n可调整参数（key: 名称，类型，范围 / 选项，当前值）：\n")
        candidates.forEach { c ->
            val range = when (c.kind) {
                ParamKind.SLIDER -> "${c.min}~${c.max}"
                ParamKind.TOGGLE -> "true/false"
                ParamKind.CHOICE -> c.choiceValues.joinToString("/")
                else -> ""
            }
            val note = if (c.note.isNotBlank()) "，说明：${c.note}" else ""
            append("- ${c.key}: ${c.label}（${range}，当前 ${c.current}）$note\n")
        }
        append("\n约束：values 里只写上面列出的 key；滑块写 UI 值（在范围内），开关写 true/false，枚举写选项值；")
        append("不确定的项不要写（会保持原值）。不要输出构图类参数、曲线、颜色轮。参数要贴合画面，不要极端值。")
    }

    /** 宽容解析：产出只含合法 key 的 wire 值映射 */
    fun parse(
        raw: String,
        candidates: List<Candidate>,
        filmIds: Set<String> = emptySet(),
        paperIds: Set<String> = emptySet(),
    ): Result<DevelopPick> = runCatching {
        val obj = extractObject(raw)
        val valid = candidates.associateBy { it.key }
        val valuesObj = obj["values"] as? JsonObject ?: JsonObject(emptyMap())
        val values = mutableMapOf<String, Any>()
        valuesObj.forEach { (key, element) ->
            val c = valid[key] ?: return@forEach  // 不在候选里的 key 直接丢弃（含构图/曲线等）
            val value = when (c.kind) {
                ParamKind.SLIDER -> runCatching {
                    val num = element.jsonPrimitive.float
                    if (!num.isFinite()) return@runCatching null
                    // UI 值钳制到范围后换算成 wire 值
                    val ui = num.coerceIn(c.min, c.max)
                    val snapped = (ui / c.step).roundToInt() * c.step
                    snapped.coerceIn(c.min, c.max) * c.scale
                }.getOrNull()
                ParamKind.TOGGLE -> runCatching {
                    when (element) {
                        is kotlinx.serialization.json.JsonPrimitive -> when (element.content.lowercase()) {
                            "true", "1", "yes", "on" -> true
                            "false", "0", "no", "off" -> false
                            else -> null
                        }
                        else -> null
                    }
                }.getOrNull()
                ParamKind.CHOICE -> runCatching {
                    val v = element.jsonPrimitive.content.trim()
                    if (v in c.choiceValues) v else null
                }.getOrNull()
                else -> null
            }
            if (value != null) values[key] = value
        }
        // film/paper 必须是引擎目录里的合法 id；不合法就留空（保持当前卷），绝不把坏 id 写进引擎
        val rawFilm = str(obj, "film", "film_id", "胶片")
        val rawPaper = str(obj, "paper", "paper_id", "相纸")
        val film = if (rawFilm.isNotBlank() && (filmIds.isEmpty() || rawFilm in filmIds)) rawFilm else ""
        val paper = if (rawPaper.isNotBlank() && (paperIds.isEmpty() || rawPaper in paperIds)) rawPaper else ""

        require(values.isNotEmpty() || film.isNotBlank() || paper.isNotBlank()) { "模型没有给出有效显影参数" }
        DevelopPick(
            reason = str(obj, "reason", "why", "理由"),
            film = film, paper = paper, values = values,
        )
    }

    private fun extractObject(raw: String): JsonObject {
        var s = raw.trim()
        if (s.startsWith("```")) {
            s = s.removePrefix("```json").removePrefix("```").let {
                val end = it.lastIndexOf("```")
                if (end >= 0) it.substring(0, end) else it
            }.trim()
        }
        s.indexOf("</think>").takeIf { it >= 0 }?.let { s = s.substring(it + 8).trim() }
        val start = s.indexOf('{')
        require(start >= 0) { "模型输出不完整，请重试" }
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
                    if (depth == 0) return s.substring(start, i + 1).let {
                        json.parseToJsonElement(it).jsonObject
                    }
                }
            }
        }
        throw IllegalArgumentException("模型输出不完整，请重试")
    }

    private fun str(obj: JsonObject, vararg keys: String): String {
        for (k in keys) {
            val v = obj[k] ?: continue
            runCatching { v.jsonPrimitive.content }.getOrNull()?.takeIf { it.isNotBlank() }?.let { return it.trim() }
        }
        return ""
    }
}
