package com.filmlens.nicolink.data.pose

import kotlin.math.hypot
import kotlin.math.min

/**
 * 拍照姿势库（v1，纯端侧，自绘骨架、零图片资产）。
 *
 * 姿势以 MediaPipe BlazePose 的 33 点拓扑中的 15 个核心点参数化，
 * 坐标为归一化图像坐标（x 向右、y 向下，0..1）。全部为项目自绘，
 * 不使用任何第三方姿势图片，因此无授权/分发风险。
 *
 * 运行时只带这份数据 + Compose Canvas 画骨架，关键点在手还能直接算
 * 「用户姿态 vs 目标姿态」的贴合度得分——这是图片参考做不到的。
 */
object PoseCatalog {

    /** 参与匹配/绘制的 15 个核心关键点（MediaPipe 索引） */
    val CORE = intArrayOf(
        0,   // 鼻
        7, 8,   // 左右耳
        11, 12, // 左右肩
        13, 14, // 左右肘
        15, 16, // 左右腕
        23, 24, // 左右髋
        25, 26, // 左右膝
        27, 28, // 左右踝
    )

    /** 核心点在匹配中的权重：手/肩最敏感，腿最低（取景器常裁到膝盖以下） */
    val WEIGHTS = floatArrayOf(
        0.6f, 0.4f, 0.4f,   // 鼻、耳
        1.0f, 1.0f,        // 肩
        0.9f, 0.9f,        // 肘
        1.2f, 1.2f,        // 腕
        1.0f, 1.0f,        // 髋
        0.7f, 0.7f,        // 膝
        0.5f, 0.5f,        // 踝
    )

    /** 骨架连线（MediaPipe 索引对），绘制目标/当前骨架共用 */
    val EDGES: List<IntArray> = listOf(
        intArrayOf(11, 12),
        intArrayOf(11, 13), intArrayOf(13, 15),
        intArrayOf(12, 14), intArrayOf(14, 16),
        intArrayOf(11, 23), intArrayOf(12, 24), intArrayOf(23, 24),
        intArrayOf(23, 25), intArrayOf(25, 27),
        intArrayOf(24, 26), intArrayOf(26, 28),
    )

    enum class Scene(val label: String) {
        SELFIE("自拍"),
        TRAVEL("旅行打卡"),
    }

    data class PosePreset(
        val id: String,
        val name: String,
        val scene: Scene,
        val tip: String,
        /** 33*2 个归一化坐标（展开自 15 个核心点） */
        val points: FloatArray,
    )

    /**
     * 检测引擎输出：33 点归一化坐标 + 各点可见度 + 相对深度。
     *
     * depth 为 MediaPipe 的 z（以髋为中心，值越小越靠近相机，单位约等于图像宽度比例）；
     * 缺省全 0 表示深度未知，渲染时退化为无 3D 层次。
     */
    data class PoseFrame(
        val points: FloatArray,
        val visibility: FloatArray,
        val depth: FloatArray = FloatArray(33),
    )

    /** 依据 15 个核心点（顺序见 CORE）展开成完整 33 点，附属点按邻近点插值占位 */
    private fun build(vararg core: Float): FloatArray {
        require(core.size == CORE.size * 2) { "需要 ${CORE.size * 2} 个坐标，实际 ${core.size}" }
        val p = FloatArray(33 * 2)
        for (i in CORE.indices) {
            p[CORE[i] * 2] = core[i * 2]
            p[CORE[i] * 2 + 1] = core[i * 2 + 1]
        }
        val noseX = p[0 * 2]; val noseY = p[0 * 2 + 1]
        // 面部附属点围绕鼻尖排布（绘制时只用鼻画头圈，这里补齐以便将来扩展）
        for ((idx, dx) in listOf(1 to -0.018f, 2 to -0.030f, 3 to -0.042f,
                                 4 to 0.018f, 5 to 0.030f, 6 to 0.042f)) {
            p[idx * 2] = noseX + dx
            p[idx * 2 + 1] = noseY - 0.004f
        }
        p[9 * 2] = noseX - 0.018f; p[9 * 2 + 1] = noseY + 0.026f
        p[10 * 2] = noseX + 0.018f; p[10 * 2 + 1] = noseY + 0.026f
        // 手部附属点围绕腕部
        for ((wrist, trio) in listOf(15 to listOf(17, 19, 21), 16 to listOf(18, 20, 22))) {
            val wx = p[wrist * 2]; val wy = p[wrist * 2 + 1]
            for ((k, idx) in trio.withIndex()) {
                p[idx * 2] = wx + (k - 1) * 0.014f
                p[idx * 2 + 1] = wy + 0.022f
            }
        }
        // 足部附属点围绕踝部
        for ((ankle, heel, toe) in listOf(Triple(27, 29, 31), Triple(28, 30, 32))) {
            val ax = p[ankle * 2]; val ay = p[ankle * 2 + 1]
            p[heel * 2] = ax; p[heel * 2 + 1] = ay + 0.018f
            p[toe * 2] = ax + 0.026f; p[toe * 2 + 1] = ay + 0.036f
        }
        return p
    }

    /** 把 15 个核心点展开为 33 点骨架（AI 生成的骨架关键点复用同一套拓扑） */
    fun expandFromCore(vararg core: Float): FloatArray = build(*core)

    private fun pose(
        id: String, name: String, scene: Scene, tip: String,
        vararg core: Float,
    ) = PosePreset(id, name, scene, tip, build(*core))

    /** v1 姿势库：自拍 6 套 + 旅行打卡 6 套，可按场景筛选 */
    val poses: List<PosePreset> = listOf(
        // ── 自拍 / 单人像 ──
        pose("selfie_chin", "托腮自拍", Scene.SELFIE, "手背轻托下巴，肩膀放松下沉",
            0.50f, 0.20f, 0.46f, 0.21f, 0.54f, 0.21f,
            0.42f, 0.33f, 0.58f, 0.33f,
            0.36f, 0.50f, 0.66f, 0.50f,
            0.47f, 0.28f, 0.68f, 0.66f,
            0.44f, 0.58f, 0.56f, 0.58f,
            0.45f, 0.76f, 0.55f, 0.76f,
            0.46f, 0.94f, 0.54f, 0.94f),
        pose("selfie_v", "经典比 V", Scene.SELFIE, "双指比 V 贴脸侧，头微微偏一点",
            0.50f, 0.19f, 0.46f, 0.20f, 0.54f, 0.20f,
            0.42f, 0.32f, 0.58f, 0.32f,
            0.33f, 0.45f, 0.67f, 0.45f,
            0.41f, 0.24f, 0.59f, 0.24f,
            0.44f, 0.57f, 0.56f, 0.57f,
            0.45f, 0.76f, 0.55f, 0.76f,
            0.46f, 0.94f, 0.54f, 0.94f),
        pose("selfie_side", "侧身回眸", Scene.SELFIE, "身体侧 45°，回头看镜头",
            0.55f, 0.19f, 0.51f, 0.20f, 0.59f, 0.20f,
            0.46f, 0.33f, 0.60f, 0.34f,
            0.40f, 0.50f, 0.66f, 0.48f,
            0.38f, 0.62f, 0.62f, 0.36f,
            0.46f, 0.58f, 0.56f, 0.58f,
            0.45f, 0.76f, 0.56f, 0.76f,
            0.46f, 0.94f, 0.57f, 0.94f),
        pose("selfie_arm", "伸臂自拍", Scene.SELFIE, "手臂自然伸出，手机略高于视线",
            0.50f, 0.19f, 0.46f, 0.20f, 0.54f, 0.20f,
            0.43f, 0.32f, 0.57f, 0.32f,
            0.34f, 0.48f, 0.68f, 0.40f,
            0.30f, 0.60f, 0.84f, 0.34f,
            0.44f, 0.57f, 0.56f, 0.57f,
            0.45f, 0.76f, 0.55f, 0.76f,
            0.46f, 0.94f, 0.54f, 0.94f),
        pose("selfie_heart", "双手比心", Scene.SELFIE, "双手在胸前比心，肩膀别耸",
            0.50f, 0.19f, 0.46f, 0.20f, 0.54f, 0.20f,
            0.42f, 0.32f, 0.58f, 0.32f,
            0.34f, 0.50f, 0.66f, 0.50f,
            0.46f, 0.40f, 0.54f, 0.40f,
            0.44f, 0.57f, 0.56f, 0.57f,
            0.45f, 0.76f, 0.55f, 0.76f,
            0.46f, 0.94f, 0.54f, 0.94f),
        pose("selfie_lean", "倚墙自拍", Scene.SELFIE, "肩靠墙、一腿微屈，重心放后脚",
            0.47f, 0.20f, 0.43f, 0.21f, 0.51f, 0.21f,
            0.40f, 0.34f, 0.56f, 0.32f,
            0.32f, 0.50f, 0.64f, 0.44f,
            0.28f, 0.68f, 0.60f, 0.26f,
            0.43f, 0.58f, 0.55f, 0.58f,
            0.44f, 0.76f, 0.56f, 0.78f,
            0.44f, 0.94f, 0.58f, 0.94f),

        // ── 旅行打卡 ──
        pose("travel_open", "张开双臂", Scene.TRAVEL, "手臂打开与肩同宽，抬头看远方",
            0.50f, 0.18f, 0.46f, 0.19f, 0.54f, 0.19f,
            0.42f, 0.30f, 0.58f, 0.30f,
            0.28f, 0.32f, 0.72f, 0.32f,
            0.14f, 0.26f, 0.86f, 0.26f,
            0.44f, 0.56f, 0.56f, 0.56f,
            0.45f, 0.75f, 0.55f, 0.75f,
            0.46f, 0.94f, 0.54f, 0.94f),
        pose("travel_lookfar", "侧身望远方", Scene.TRAVEL, "身体侧对镜头，视线看向地平线",
            0.55f, 0.18f, 0.51f, 0.19f, 0.59f, 0.19f,
            0.44f, 0.30f, 0.58f, 0.31f,
            0.36f, 0.46f, 0.66f, 0.44f,
            0.32f, 0.58f, 0.70f, 0.34f,
            0.45f, 0.56f, 0.55f, 0.56f,
            0.46f, 0.75f, 0.56f, 0.75f,
            0.47f, 0.93f, 0.57f, 0.93f),
        pose("travel_walk", "边走边拍", Scene.TRAVEL, "迈步瞬间抓拍，手臂反向摆动",
            0.50f, 0.19f, 0.46f, 0.20f, 0.54f, 0.20f,
            0.43f, 0.31f, 0.57f, 0.31f,
            0.36f, 0.48f, 0.64f, 0.48f,
            0.34f, 0.62f, 0.66f, 0.60f,
            0.44f, 0.56f, 0.56f, 0.56f,
            0.40f, 0.74f, 0.60f, 0.76f,
            0.38f, 0.92f, 0.64f, 0.92f),
        pose("travel_sun", "手遮阳光", Scene.TRAVEL, "手背挡在额头上方，眼睛看向远处",
            0.50f, 0.20f, 0.46f, 0.21f, 0.54f, 0.21f,
            0.43f, 0.32f, 0.57f, 0.32f,
            0.34f, 0.50f, 0.66f, 0.30f,
            0.30f, 0.64f, 0.58f, 0.12f,
            0.44f, 0.57f, 0.56f, 0.57f,
            0.45f, 0.76f, 0.55f, 0.76f,
            0.46f, 0.94f, 0.54f, 0.94f),
        pose("travel_railing", "倚栏杆", Scene.TRAVEL, "一手搭栏杆，重心微前倾",
            0.50f, 0.20f, 0.46f, 0.21f, 0.54f, 0.21f,
            0.42f, 0.32f, 0.58f, 0.32f,
            0.32f, 0.50f, 0.66f, 0.48f,
            0.30f, 0.56f, 0.60f, 0.56f,
            0.43f, 0.57f, 0.55f, 0.57f,
            0.44f, 0.75f, 0.56f, 0.75f,
            0.45f, 0.93f, 0.55f, 0.93f),
        pose("travel_jump", "跃起瞬间", Scene.TRAVEL, "起跳最高点抓拍，膝盖微弯",
            0.50f, 0.16f, 0.46f, 0.17f, 0.54f, 0.17f,
            0.43f, 0.28f, 0.57f, 0.28f,
            0.32f, 0.18f, 0.68f, 0.18f,
            0.24f, 0.10f, 0.76f, 0.10f,
            0.44f, 0.54f, 0.56f, 0.54f,
            0.40f, 0.70f, 0.60f, 0.70f,
            0.42f, 0.82f, 0.58f, 0.82f),
    )

    /**
     * 姿态贴合度 0..100。对平移与缩放不敏感：两侧都先以髋中心平移、
     * 以肩宽归一化，再按权重比较核心点距离；低可见度点直接跳过。
     * 纯函数，便于 JVM 单测。
     */
    fun scorePoseMatch(frame: PoseFrame, preset: PosePreset): Float {
        fun centerScale(p: FloatArray): Pair<FloatArray, Float> {
            val lx = p[11 * 2]; val ly = p[11 * 2 + 1]
            val rx = p[12 * 2]; val ry = p[12 * 2 + 1]
            var cx = (p[23 * 2] + p[24 * 2]) / 2f
            var cy = (p[23 * 2 + 1] + p[24 * 2 + 1]) / 2f
            var s = hypot(lx - rx, ly - ry)
            if (s < 0.02f) {
                cx = (lx + rx) / 2f; cy = (ly + ry) / 2f
                s = hypot(p[23 * 2] - p[24 * 2], p[23 * 2 + 1] - p[24 * 2 + 1])
            }
            if (s < 0.02f) s = 0.1f
            return floatArrayOf(cx, cy) to s
        }
        val (fc, fs) = centerScale(frame.points)
        val (tc, ts) = centerScale(preset.points)
        var weighted = 0f
        var total = 0f
        for (i in CORE.indices) {
            val idx = CORE[i]
            if (frame.visibility[idx] < 0.5f) continue
            val fx = (frame.points[idx * 2] - fc[0]) / fs
            val fy = (frame.points[idx * 2 + 1] - fc[1]) / fs
            val tx = (preset.points[idx * 2] - tc[0]) / ts
            val ty = (preset.points[idx * 2 + 1] - tc[1]) / ts
            val d = min(hypot(fx - tx, fy - ty), 1.2f)
            weighted += WEIGHTS[i] * d
            total += WEIGHTS[i]
        }
        if (total <= 0f) return -1f
        val avg = weighted / total
        return ((1f - (avg / 0.75f).coerceIn(0f, 1f)) * 100f).coerceIn(0f, 100f)
    }
}
