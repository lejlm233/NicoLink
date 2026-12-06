package com.filmlens.nicolink.data.pose

/**
 * MediaPipe z → 渲染层次权重（骨架真 3D 感）。
 *
 * PoseLandmarker 输出的 z 是「以髋为中心的相对深度，值越小越靠近相机」，
 * 单位约等于图像宽度比例。这里把它映射成 0..1 的 nearness（1=最近），
 * 供 Canvas 做近大远小、明暗与前后遮挡——纯几何、零第三方依赖。
 */
object PoseDepth {

    /** 髋点索引（作为深度基准） */
    private const val HIP = 23

    /**
     * @param depth 33 点相对深度（z，越小越近）
     * @param strength 灵敏度，默认 6：0.1 的深度差 → 0.6 的 nearness 差
     * @return 33 个 0..1 的 nearness；depth 长度不足时全 0.5（无 3D 层次）
     */
    fun nearness(depth: FloatArray, strength: Float = 6f): FloatArray {
        val out = FloatArray(33) { 0.5f }
        if (depth.size <= HIP) return out
        val ref = depth[HIP]
        for (i in 0 until 33) {
            // z 越小越近 → ref - z 越大越近
            val rel = (ref - depth[i]) * strength
            out[i] = (0.5f + rel).coerceIn(0f, 1f)
        }
        return out
    }

    /** 一条边两端点的平均 nearness，用于决定该边的层次（远的先画、近的后画覆盖） */
    fun edgeNearness(nearness: FloatArray, a: Int, b: Int): Float =
        (nearness[a] + nearness[b]) * 0.5f
}
