package com.filmlens.nicolink.data.pose

import kotlin.math.hypot

/**
 * AI 目标骨架 → 真人的吸附（肩/髋相似变换）。
 *
 * 取「肩中点 + 髋中点」两段做 2 点 Procrustes：把 AI 目标骨架的髋中点平移到真人髋中点，
 * 旋转让肩线对齐真人肩线，等比缩放到真人的躯干长度——
 * 于是目标姿势落在真人所在的位置、朝向和大小上。画面没人时调用方画原始目标骨架。
 *
 * 输入为 MediaPipe 拓扑的 33 点归一化图像坐标（0..1），输出为 66 个显示像素坐标，
 * 调用方可直接用于 Canvas 绘制。纯几何、零第三方依赖。
 */
object SkeletonFit {
    private const val SHOULDER_L = 11
    private const val SHOULDER_R = 12
    private const val HIP_L = 23
    private const val HIP_R = 24

    /**
     * @param target AI 目标骨架 33 点（归一化 0..1）
     * @param detected 端侧检测到的真人骨架 33 点（归一化 0..1）
     * @param width 显示宽（px）
     * @param height 显示高（px）
     * @param visibility 真人各点可见度；给定时四个锚点均需 >= 0.5，否则视为不可靠
     * @return 66 个像素坐标；锚点退化 / 尺寸非法 / 可见度不足返回 null
     */
    fun fitToPerson(
        target: FloatArray,
        detected: FloatArray,
        width: Float,
        height: Float,
        visibility: FloatArray? = null,
    ): FloatArray? {
        if (target.size < 66 || detected.size < 66) return null
        if (width <= 0f || height <= 0f) return null
        if (visibility != null && visibility.size > HIP_R &&
            minOf(
                visibility[SHOULDER_L], visibility[SHOULDER_R],
                visibility[HIP_L], visibility[HIP_R],
            ) < 0.5f
        ) return null

        fun midX(p: FloatArray, a: Int, b: Int) = (p[a * 2] + p[b * 2]) * 0.5f * width
        fun midY(p: FloatArray, a: Int, b: Int) = (p[a * 2 + 1] + p[b * 2 + 1]) * 0.5f * height

        val sHipX = midX(target, HIP_L, HIP_R)
        val sHipY = midY(target, HIP_L, HIP_R)
        val vsx = midX(target, SHOULDER_L, SHOULDER_R) - sHipX
        val vsy = midY(target, SHOULDER_L, SHOULDER_R) - sHipY
        val dHipX = midX(detected, HIP_L, HIP_R)
        val dHipY = midY(detected, HIP_L, HIP_R)
        val vtx = midX(detected, SHOULDER_L, SHOULDER_R) - dHipX
        val vty = midY(detected, SHOULDER_L, SHOULDER_R) - dHipY

        val lenS = hypot(vsx, vsy)
        val lenT = hypot(vtx, vty)
        if (lenS < 1f || lenT < 1f) return null

        // 把源肩线旋转到目标肩线：cos/sin 由点积与叉积得到（等比相似，不含镜像）
        val cosA = (vsx * vtx + vsy * vty) / (lenS * lenT)
        val sinA = (vsx * vty - vsy * vtx) / (lenS * lenT)
        val scale = (lenT / lenS).coerceIn(0.25f, 4f)

        val out = FloatArray(66)
        for (i in 0 until 33) {
            val dx = target[i * 2] * width - sHipX
            val dy = target[i * 2 + 1] * height - sHipY
            out[i * 2] = dHipX + scale * (cosA * dx - sinA * dy)
            out[i * 2 + 1] = dHipY + scale * (sinA * dx + cosA * dy)
        }
        return out
    }
}
