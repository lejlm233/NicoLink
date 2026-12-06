package com.filmlens.nicolink.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.filmlens.nicolink.ai.PhotoDirectionSkill
import com.filmlens.nicolink.data.pose.PoseCatalog
import com.filmlens.nicolink.data.pose.PoseDepth
import com.filmlens.nicolink.data.pose.SkeletonFit

/**
 * AI 骨架叠加层——完全照抄 lazyfilm PoseGuideOverlay 的骨架绘制（含吸附）：
 * 检测到真人时，SkeletonFit.fitToPerson 把「AI 目标骨架」吸附到人身上（位置/朝向/大小贴合）；
 * 没真人/吸附失败时画原始目标骨架 target * w/h（与 lazyfilm 一致，不做额外等比居中）。
 */
@Composable
fun AiSkeletonOverlay(
    target33: FloatArray?,
    detected: PoseCatalog.PoseFrame?,
    leftHandDepth: String?,
    rightHandDepth: String?,
    skeletonColor: Color,
    modifier: Modifier = Modifier,
) {
    if (target33 == null || target33.size < 66) return
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val fitted = detected?.let {
            SkeletonFit.fitToPerson(target33, it.points, w, h, it.visibility)
        }
        fun px(i: Int) = fitted?.get(i * 2) ?: (target33[i * 2] * w)
        fun py(i: Int) = fitted?.get(i * 2 + 1) ?: (target33[i * 2 + 1] * h)

        val near = detected?.depth?.let { PoseDepth.nearness(it) } ?: FloatArray(33) { 0.5f }
        val leftDepth = PhotoDirectionSkill.resolveHandDepth(leftHandDepth)
        val rightDepth = PhotoDirectionSkill.resolveHandDepth(rightHandDepth)
        fun isLeftArm(a: Int, b: Int) = (a == 11 && b == 13) || (a == 13 && b == 15)
        fun isRightArm(a: Int, b: Int) = (a == 12 && b == 14) || (a == 14 && b == 16)

        fun drawEdges(include: (Int, Int) -> Boolean, alpha: Float, dashed: Boolean, width: Float) {
            val edges = PoseCatalog.EDGES
                .filter { include(it[0], it[1]) }
                .sortedBy { PoseDepth.edgeNearness(near, it[0], it[1]) }
            for (edge in edges) {
                val a = edge[0]; val b = edge[1]
                val factor = 0.6f + 0.8f * PoseDepth.edgeNearness(near, a, b)
                drawLine(
                    color = skeletonColor.copy(alpha = (alpha * factor).coerceIn(0f, 1f)),
                    start = Offset(px(a), py(a)),
                    end = Offset(px(b), py(b)),
                    strokeWidth = (width * factor).dp.toPx(),
                    cap = StrokeCap.Round,
                    pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 6.dp.toPx()), 0f) else null,
                )
            }
        }

        drawEdges(
            { a, b -> (isLeftArm(a, b) && leftDepth == PhotoDirectionSkill.HandDepth.BEHIND) ||
                (isRightArm(a, b) && rightDepth == PhotoDirectionSkill.HandDepth.BEHIND) },
            alpha = 0.35f, dashed = true, width = 2f,
        )
        drawEdges(
            { a, b ->
                (!isLeftArm(a, b) && !isRightArm(a, b)) ||
                    (isLeftArm(a, b) && leftDepth == PhotoDirectionSkill.HandDepth.NEUTRAL) ||
                    (isRightArm(a, b) && rightDepth == PhotoDirectionSkill.HandDepth.NEUTRAL)
            },
            alpha = 0.75f, dashed = false, width = 2.5f,
        )
        val headFactor = 0.75f + 0.5f * near[0]
        drawCircle(
            color = skeletonColor.copy(alpha = (0.75f * (0.6f + 0.8f * near[0])).coerceIn(0f, 1f)),
            radius = 13.dp.toPx() * headFactor,
            center = Offset(px(0), py(0)),
            style = Stroke(width = (2.5f * headFactor).dp.toPx()),
        )
        drawEdges(
            { a, b -> (isLeftArm(a, b) && leftDepth == PhotoDirectionSkill.HandDepth.FRONT) ||
                (isRightArm(a, b) && rightDepth == PhotoDirectionSkill.HandDepth.FRONT) },
            alpha = 1f, dashed = false, width = 3f,
        )
    }
}
