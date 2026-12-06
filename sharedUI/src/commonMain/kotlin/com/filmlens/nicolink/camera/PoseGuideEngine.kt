package com.filmlens.nicolink.camera

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import com.filmlens.nicolink.data.pose.PoseCatalog

/**
 * 端侧姿态检测（MediaPipe Tasks Vision PoseLandmarker，纯本地推理、无网络）。
 *
 * 模型：pose_landmarker_lite（Google 官方，Apache-2.0，~5.5MB，随 App 打包）。
 * 只在姿势引导面板打开时按需推理；懒加载单例，离相机页即释放，避免常驻内存。
 *
 * 输入为 GlLutRenderer 按需回读的取景帧（与取景器同旋转/镜像/裁剪语义），
 * 输出 33 点归一化坐标与可见度，供 PoseCatalog 做贴合度打分。
 */
object PoseGuideEngine {

    private const val TAG = "PoseGuide"
    private const val MODEL_PATH = "models/pose_landmarker_lite.task"

    @Volatile
    private var landmarker: PoseLandmarker? = null
    private val lock = Any()

    private fun obtain(context: Context): PoseLandmarker = synchronized(lock) {
        landmarker?.let { return@synchronized it }
        val base = BaseOptions.builder()
            .setModelAssetPath(MODEL_PATH)
            .build()
        val options = PoseLandmarker.PoseLandmarkerOptions.builder()
            .setBaseOptions(base)
            .setRunningMode(RunningMode.IMAGE)
            .setNumPoses(1)
            .setMinPoseDetectionConfidence(0.5f)
            .setMinPosePresenceConfidence(0.5f)
            .setMinTrackingConfidence(0.5f)
            .build()
        PoseLandmarker.createFromOptions(context, options).also {
            landmarker = it
            Log.d(TAG, "PoseLandmarker ready")
        }
    }

    /**
     * 从 ARGB 像素检测单人姿态。调用方负责在后台线程执行。
     * @return null = 画面里没有人 / 置信度不足
     */
    fun detect(context: Context, pixels: IntArray, width: Int, height: Int): PoseCatalog.PoseFrame? {
        if (width <= 0 || height <= 0 || pixels.size < width * height) return null
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bmp.setPixels(pixels, 0, width, 0, 0, width, height)
        val image = BitmapImageBuilder(bmp).build()
        val result = try {
            obtain(context).detect(image)
        } finally {
            bmp.recycle()
        }
        val pose = result.landmarks().firstOrNull() ?: return null
        if (pose.size < 33) return null
        val pts = FloatArray(66)
        val vis = FloatArray(33)
        val dep = FloatArray(33)
        for (i in 0 until 33) {
            val lm = pose[i]
            pts[i * 2] = lm.x()
            pts[i * 2 + 1] = lm.y()
            vis[i] = lm.visibility().orElse(1f)
            // z：以髋为中心的相对深度（越小越靠近相机），用于骨架 3D 层次渲染
            dep[i] = lm.z()
        }
        return PoseCatalog.PoseFrame(pts, vis, dep)
    }

    /** 离开相机页时释放 native 资源；下次进入重新懒加载 */
    fun close() {
        synchronized(lock) {
            landmarker?.close()
            landmarker = null
        }
    }
}
