package com.filmlens.nicolink

import com.filmlens.nicolink.ai.DevelopRecommendSkill
import com.filmlens.nicolink.film.ParamKind
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.test.assertFalse

class DevelopRecommendSkillTest {

    // grain_amount：UI 0..2、step 0.05、scale 0.05（wire = ui * scale）
    private val candidates = listOf(
        DevelopRecommendSkill.Candidate("grain_amount", "颗粒", ParamKind.SLIDER, 0f, 2f, 0.05f, 0.05f,
            emptyList(), emptyList(), "", "1.00"),
        DevelopRecommendSkill.Candidate("antihalation_removed", "去抗光晕", ParamKind.TOGGLE, 0f, 1f, 0.01f, 1f,
            emptyList(), emptyList(), "", "false"),
        DevelopRecommendSkill.Candidate("scene_latitude_norm", "保护基准", ParamKind.CHOICE, 0f, 1f, 0.01f, 1f,
            listOf("幂律 power", "y", "max"), listOf("power", "y", "max"), "", "power"),
    )

    @Test
    fun `parse clean full values`() {
        val raw = """{"reason":"颗粒更明显","values":{"grain_amount":1.5,"antihalation_removed":true,"scene_latitude_norm":"y"}}"""
        val r = DevelopRecommendSkill.parse(raw, candidates)
        assertTrue(r.isSuccess)
        val pick = r.getOrThrow()
        assertTrue(pick.isValid)
        // 1.5 UI × 0.05 scale = 0.075 wire
        assertTrue((pick.values["grain_amount"] as? Float)?.let { it > 0.07f && it < 0.08f } == true)
        assertTrue(pick.values["antihalation_removed"] == true)
        assertTrue(pick.values["scene_latitude_norm"] == "y")
    }

    @Test
    fun `parse strips markdown fence and think`() {
        val raw = """<think>思考</think>
```json
{"reason":"x","values":{"grain_amount":0.8}}
```
"""
        val r = DevelopRecommendSkill.parse(raw, candidates)
        assertTrue(r.isSuccess)
        assertTrue(r.getOrThrow().values.containsKey("grain_amount"))
    }

    @Test
    fun `parse clamps out-of-range slider`() {
        val r = DevelopRecommendSkill.parse("""{"values":{"grain_amount":99}}""", candidates)
        assertTrue(r.isSuccess)
        // 99 被钳到 max=2，×0.05=0.1
        assertTrue((r.getOrThrow().values["grain_amount"] as? Float)?.let { it <= 0.1001f } == true)
    }

    @Test
    fun `parse drops unknown and bad fields`() {
        val raw = """{"values":{"geometry_rotation_deg":10,"grain_amount":"1.2","scene_latitude_norm":"bad","antihalation_removed":"yes"}}"""
        val r = DevelopRecommendSkill.parse(raw, candidates)
        assertTrue(r.isSuccess)
        val v = r.getOrThrow().values
        assertFalse(v.containsKey("geometry_rotation_deg")) // 不在候选里的 key（构图类）直接丢弃
        assertTrue(v.containsKey("grain_amount"))            // 数字字符串兼容
        assertFalse(v.containsKey("scene_latitude_norm"))   // 非法枚举丢弃
        assertTrue(v["antihalation_removed"] == true)        // yes → true
    }

    @Test
    fun `parse keeps only valid film and paper ids`() {
        val raw = """{"reason":"x","film":"kodak_portra_400","paper":"invented_paper","values":{"grain_amount":1}}"""
        val r = DevelopRecommendSkill.parse(
            raw, candidates,
            filmIds = setOf("kodak_portra_400", "fuji_c200"),
            paperIds = setOf("kodak_endura", "fuji_paper"),
        )
        assertTrue(r.isSuccess)
        val pick = r.getOrThrow()
        assertTrue(pick.film == "kodak_portra_400")
        assertTrue(pick.paper.isEmpty()) // 编造的相纸 id 被丢弃，保持当前
    }

    @Test
    fun `parse rejects empty values`() {
        assertTrue(DevelopRecommendSkill.parse("""{"reason":"x","values":{}}""", candidates).isFailure)
        assertTrue(DevelopRecommendSkill.parse("截断的 JSON", candidates).isFailure)
    }

    @Test
    fun `candidates exclude composition tab special controls`() {
        val all = DevelopRecommendSkill.candidates(emptyMap(), includeAdvanced = true)
        val keys = all.map { it.key }.toSet()
        assertFalse("geometry_rotation_deg" in keys) // 构图 tab
        assertFalse("viewCurves" in keys)             // 曲线结构项
        assertFalse("viewColorWheels" in keys)        // 颜色轮结构项
        assertTrue("grain_amount" in keys)
        assertTrue("viewExposure" in keys)            // 光学 tab 的滑块可推荐
        assertTrue("overscan_active" in keys)         // 边框 tab 可推荐
    }

    @Test
    fun `prompt carries candidate keys`() {
        val p = DevelopRecommendSkill.buildPrompt(
            stats = "亮度 50%", sceneDescription = "人像",
            films = listOf("f1" to "胶片1"), papers = listOf("p1" to "相纸1"),
            candidates = candidates,
        )
        assertTrue(p.contains("grain_amount"))
        assertTrue(p.contains("antihalation_removed"))
        assertTrue(p.contains("scene_latitude_norm"))
        assertTrue(p.contains("胶片1"))
        assertTrue(p.contains("相纸1"))
    }
}
