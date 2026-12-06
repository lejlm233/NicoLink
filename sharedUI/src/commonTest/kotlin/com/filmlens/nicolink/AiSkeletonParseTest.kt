package com.filmlens.nicolink

import com.filmlens.nicolink.ai.PhotoDirectionSkill
import com.filmlens.nicolink.data.pose.PoseCatalog
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.test.assertFalse

class AiSkeletonParseTest {

    private val apiJson = """{"scene":"暖光","steps":[{"action":"站稳","say":"先站好","model_hint":"肩下沉","camera_tip":"低机位"}],"reminder":"放松","skeleton":[[0.50,0.30],[0.42,0.28],[0.58,0.28],[0.38,0.42],[0.62,0.42],[0.36,0.55],[0.64,0.55],[0.44,0.62],[0.56,0.62],[0.44,0.66],[0.56,0.66],[0.45,0.82],[0.55,0.82],[0.45,0.96],[0.55,0.96]],"left_hand_depth":"front","right_hand_depth":"neutral"}"""

    @Test
    fun `parse extracts 15-point skeleton`() {
        val r = PhotoDirectionSkill.parse(apiJson)
        assertTrue(r.isSuccess)
        val script = r.getOrThrow()
        assertTrue(script.skeleton.size == 15, "skeleton size=${script.skeleton.size}")
        val pts = script.skeletonPoints()
        assertTrue(pts != null && pts.size == 30, "skeletonPoints=${pts?.size}")
    }

    @Test
    fun `expand 15 core points to 33-point pose`() {
        val script = PhotoDirectionSkill.parse(apiJson).getOrThrow()
        val pose = PoseCatalog.expandFromCore(*script.skeletonPoints()!!)
        assertTrue(pose.size == 66, "pose size=${pose.size}")
        // 鼻点应在核心映射位置
        assertTrue(pose[0] > 0f && pose[0] < 1f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `expandFromCore rejects fewer than 30 coordinates`() {
        PoseCatalog.expandFromCore(0.5f, 0.5f, 0.4f, 0.4f, 0.6f, 0.6f)
    }

    @Test
    fun `parse rejects truncated json`() {
        val r = PhotoDirectionSkill.parse("""{"scene":"x","steps":[{"action":"a","say":"b"}],"skeleton":[[0.5""")
        assertFalse(r.isSuccess)
    }
}
