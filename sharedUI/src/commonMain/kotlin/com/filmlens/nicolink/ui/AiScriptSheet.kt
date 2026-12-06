package com.filmlens.nicolink.ui

import android.graphics.Matrix
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.filmlens.nicolink.ai.AgentRuntime
import com.filmlens.nicolink.ai.AiScriptStore
import com.filmlens.nicolink.ai.PhotoDirectionSkill
import com.filmlens.nicolink.ai.SavedAiScript
import com.filmlens.nicolink.ui.shared.liquid.LiquidButton
import com.filmlens.nicolink.ui.theme.AppIcons
import com.filmlens.nicolink.ui.theme.LocalHapticEnabled
import com.filmlens.nicolink.ui.theme.LocalLazyFilmColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 监看页「AI 剧本」：取景画面右下角同款按钮 + 剧本弹窗。
 * 状态与逻辑自包含，避免把已很大的 MonitorScreen 再撑大（ART verifier 上限）。
 *
 * @param frameProvider 返回当前取景帧（用于编码低分辨率 JPEG 给模型），null=没有画面
 */
class AiScriptState(
    initialOpen: Boolean = false,
    initialLoading: Boolean = false,
    initialError: String? = null,
    initialHistory: List<SavedAiScript> = emptyList(),
    initialSelectedId: String? = null,
    initialSkeletonVisible: Boolean = false,
    initialDetectedFrame: com.filmlens.nicolink.data.pose.PoseCatalog.PoseFrame? = null,
) {
    // 必须用 mutableStateOf：否则生成剧本后 history/selectedId/skeletonVisible 更新不会触发重组，骨架画不出来
    var open by mutableStateOf(initialOpen)
    var loading by mutableStateOf(initialLoading)
    var error by mutableStateOf(initialError)
    var history by mutableStateOf(initialHistory)
    var selectedId by mutableStateOf(initialSelectedId)
    var skeletonVisible by mutableStateOf(initialSkeletonVisible)
    var detectedFrame by mutableStateOf(initialDetectedFrame)
    /** 当前选中的骨架（15 点 → 33 点拓扑），无则 null */
    val skeleton33: FloatArray?
        get() = (history.firstOrNull { it.id == selectedId }?.skeleton
            ?: history.firstOrNull()?.skeleton)
            ?.takeIf { it.size == 30 }
            ?.let { com.filmlens.nicolink.data.pose.PoseCatalog.expandFromCore(*it.toFloatArray()) }
            ?: DEFAULT_SKELETON
    /** 是否已生成过剧本（决定骨架开关图标是否出现；lazyfilm 同款：有剧本才有骨架开关） */
    val hasScript: Boolean get() = history.isNotEmpty()
    /** 是否有可显示的骨架（始终有：AI 骨架或兜底默认骨架） */
    val hasSkeleton: Boolean get() = skeleton33 != null

    companion object {
        /** AI 省略骨架时的兜底：标准站立姿态 15 点（鼻/耳/肩/肘/腕/髋/膝/踝） */
        private val DEFAULT_SKELETON: FloatArray = com.filmlens.nicolink.data.pose.PoseCatalog.expandFromCore(
            // 鼻、左耳、右耳
            0.50f, 0.18f,  0.46f, 0.16f,  0.54f, 0.16f,
            // 左肩、右肩
            0.42f, 0.32f,  0.58f, 0.32f,
            // 左肘、右肘
            0.37f, 0.48f,  0.63f, 0.48f,
            // 左腕、右腕
            0.34f, 0.62f,  0.66f, 0.62f,
            // 左髋、右髋
            0.44f, 0.58f,  0.56f, 0.58f,
            // 左膝、右膝
            0.44f, 0.76f,  0.56f, 0.76f,
            // 左踝、右踝
            0.43f, 0.94f,  0.57f, 0.94f,
        )
    }

    val leftHandDepth: String?
        get() = history.firstOrNull { it.id == selectedId }?.leftHandDepth
    val rightHandDepth: String?
        get() = history.firstOrNull { it.id == selectedId }?.rightHandDepth
}

@Composable
fun rememberAiScriptState(): AiScriptState {
    val context = LocalContext.current
    return remember { AiScriptState(initialHistory = AiScriptStore.load(context)) }
}

/**
 * 取景画面右下角引导浮层（完全复刻 lazyfilm PoseGuideOverlay 的按钮样式与语义）：
 * - 骨架开关：有 AI 骨架才出现，Eye/EyeOff，位于引导按钮上方；
 * - 引导按钮：只有图标无圆形背景，开=烫金 0xFFFFF143、关=白色；再点一次关闭弹窗；
 * - AI 骨架 Canvas：检测到真人时吸附到人身上，否则画原始目标骨架。
 */
@Composable
fun BoxScope.AiGuideOverlay(
    state: AiScriptState,
    frameProvider: () -> androidx.compose.ui.graphics.ImageBitmap?,
    modifier: Modifier = Modifier,
    /** 竖屏取景时按钮由外部放在未旋转的取景框上，这里只画骨架 */
    includeButtons: Boolean = true,
) {
    val context = LocalContext.current
    val haptic = LocalHapticEnabled.current
    val colors = LocalLazyFilmColors.current
    val cfg = remember { com.filmlens.nicolink.ai.AiSettings.load(context) }
    if (!cfg.enabled) return

    fun tap() {
        if (!haptic) return
        try {
            val v = context.getSystemService(android.content.Context.VIBRATOR_SERVICE) as Vibrator
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v.vibrate(VibrationEffect.createOneShot(20, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION") v.vibrate(20)
            }
        } catch (_: Exception) {}
    }

    // 按钮默认随内容一起；竖屏取景时由调用方放到未旋转的取景框右下角
    if (includeButtons) AiGuideButtons(state)

    // AI 骨架 Canvas：独立于弹窗/引导开关，只要骨架可见就一直画
    if (state.skeletonVisible && state.hasSkeleton) {
        com.filmlens.nicolink.ui.AiSkeletonOverlay(
            target33 = state.skeleton33,
            detected = state.detectedFrame,
            leftHandDepth = state.leftHandDepth,
            rightHandDepth = state.rightHandDepth,
            skeletonColor = colors.brandLight1,
            modifier = Modifier.matchParentSize(),
        )
    }
}

/** AI 引导按钮：固定在父 Box 右下角，不随取景画面旋转。 */
@Composable
fun BoxScope.AiGuideButtons(state: AiScriptState) {
    val context = LocalContext.current
    val haptic = LocalHapticEnabled.current
    val colors = LocalLazyFilmColors.current
    val cfg = remember { com.filmlens.nicolink.ai.AiSettings.load(context) }

    fun tap() {
        if (!haptic) return
        try {
            val v = context.getSystemService(android.content.Context.VIBRATOR_SERVICE) as Vibrator
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v.vibrate(VibrationEffect.createOneShot(20, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION") v.vibrate(20)
            }
        } catch (_: Exception) {}
    }

    // 骨架开关：有剧本才出现，位于引导按钮上方
    if (state.hasScript) {
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 14.dp, bottom = 52.dp)
                .size(32.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) {
                    tap()
                    state.skeletonVisible = !state.skeletonVisible
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (state.skeletonVisible) AppIcons.Eye else AppIcons.EyeOff,
                contentDescription = if (state.skeletonVisible) "隐藏 AI 骨架" else "显示 AI 骨架",
                tint = if (state.skeletonVisible) colors.brandLight1 else Color.White,
                modifier = Modifier.size(22.dp),
            )
        }
    }

    Box(
        modifier = Modifier
            .align(Alignment.BottomEnd)
            .padding(12.dp)
            .size(32.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                tap()
                if (state.open) {
                    state.open = false
                } else {
                    state.selectedId = null
                    state.open = true
                    state.history = com.filmlens.nicolink.ai.AiScriptStore.load(context)
                    if (!cfg.isUsable) state.error = "请先在设置里配置 AI Key"
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            AppIcons.AutoAwesome,
            contentDescription = if (state.open) "关闭 AI 剧本" else "打开 AI 剧本",
            tint = if (state.open) Color(0xFFFFF143) else Color.White,
            modifier = Modifier.size(22.dp),
        )
    }
}

/** 剧本弹窗。放在页面 overlay（Box）里，align(BottomCenter)；横屏改为右侧滑出。 */
@Composable
fun BoxScope.AiScriptSheet(
    state: AiScriptState,
    frameProvider: () -> androidx.compose.ui.graphics.ImageBitmap?,
    modifier: Modifier = Modifier,
    /** 当前取景旋转角（0/90/180/270）：发给 AI 的图按它旋转，返回的骨架再反向旋回原始帧坐标 */
    rotationProvider: () -> Int = { 0 },
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colors = LocalLazyFilmColors.current
    val landscape = LocalConfiguration.current.screenWidthDp > LocalConfiguration.current.screenHeightDp
    val haptic = LocalHapticEnabled.current

    fun tap() {
        if (!haptic) return
        try {
            val v = context.getSystemService(android.content.Context.VIBRATOR_SERVICE) as Vibrator
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v.vibrate(VibrationEffect.createOneShot(20, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION") v.vibrate(20)
            }
        } catch (_: Exception) {}
    }

    fun generate() {
        val cfg = com.filmlens.nicolink.ai.AiSettings.load(context)
        if (!cfg.isUsable) { state.error = "请先在设置里配置 AI Key"; return }
        state.loading = true
        state.error = null
        scope.launch {
            try {
                val rotation = ((rotationProvider() % 360) + 360) % 360
                val raw = if (cfg.sendImage) frameProvider() else null
                // 发给 AI 的画面与用户看到的取景方向一致；AI 返回的骨架再反向旋回原始帧坐标系
                val bitmap = raw?.let { rotateBitmap(it, rotation) }
                val base64 = bitmap?.let { encodeJpegBase64(it) }
                // 取景帧的亮度/色温粗估（纯 Kotlin，不依赖相机算法）
                val (brightness, warmth) = estimateLight(bitmap)
                val scene = PhotoDirectionSkill.SceneContext(
                    brightness = brightness, warmth = warmth, hasPerson = true,
                    frameAspect = (bitmap?.let { it.width.toFloat() / it.height.coerceAtLeast(1) }
                        ?: 0.5625f),
                )
                val result = AgentRuntime.generateDirection(context, scene, base64)
                result.fold(
                    onSuccess = { script ->
                        val pts = script.skeletonPoints()?.let { rotateCorePoints(it, rotation) }
                        android.util.Log.e("NicoSkel", "generated skeleton raw=${script.skeleton.size} points=${pts?.size ?: -1} rotation=$rotation")
                        val saved = SavedAiScript(
                            scene = script.scene, steps = script.steps, reminder = script.reminder,
                            skeleton = pts?.toList(),
                            leftHandDepth = script.leftHandDepth,
                            rightHandDepth = script.rightHandDepth,
                        )
                        state.history = AiScriptStore.add(context, saved)
                        state.selectedId = saved.id
                        if (state.hasSkeleton) state.skeletonVisible = true
                    },
                    onFailure = { state.error = it.message ?: "生成失败，请重试" },
                )
            } finally {
                state.loading = false
            }
        }
    }

    AnimatedVisibility(
        visible = state.open,
        enter = fadeIn() + if (landscape) androidx.compose.animation.slideInHorizontally { it } else slideInVertically { it },
        exit = fadeOut() + if (landscape) androidx.compose.animation.slideOutHorizontally { it } else slideOutVertically { it },
        modifier = modifier
            .align(if (landscape) Alignment.CenterEnd else Alignment.BottomCenter)
            .zIndex(100f),
    ) {
        val height = if (landscape) 260.dp else 300.dp
        val width = if (landscape) 220.dp else 0.dp
        val shape = if (landscape) RoundedCornerShape(topStart = 16.dp, bottomStart = 16.dp)
                    else RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
        val sizeMod = if (landscape) Modifier.width(width).fillMaxHeight() else Modifier.fillMaxWidth().height(height)
        Column(
            modifier = Modifier.then(sizeMod).clip(shape).background(Color(0xF00A0908))
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(30.dp).clip(CircleShape).clickable(
                        interactionSource = remember { MutableInteractionSource() }, indication = null,
                    ) {
                        tap()
                        if (state.selectedId != null) state.selectedId = null else state.open = false
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (state.selectedId != null) AppIcons.ArrowLeft else AppIcons.Close,
                        contentDescription = if (state.selectedId != null) "返回剧本列表" else "关闭 AI 剧本",
                        tint = Color.White, modifier = Modifier.size(18.dp),
                    )
                }
                Text("AI 剧本", color = colors.brandLight1, fontSize = 14.sp,
                    modifier = Modifier.weight(1f).padding(start = 6.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                val label = if (state.loading) "生成中…" else "生成"
                Text(
                    label, color = Color(0xFF082B1F), fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(colors.brandLight1)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() }, indication = null,
                        ) { if (!state.loading) { tap(); generate() } }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
            state.error?.let { err ->
                Text(err, color = colors.brandDanger, fontSize = 11.sp, maxLines = 2,
                    modifier = Modifier.padding(top = 4.dp))
            }
            val selected = state.selectedId?.let { id -> state.history.firstOrNull { it.id == id } }
            if (selected != null) {
                Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(top = 4.dp)) {
                    Text(selected.scene.ifBlank { "未命名剧本" }, color = Color(0xFFFFF143), fontSize = 12.sp)
                    selected.steps.forEachIndexed { i, step ->
                        Text("${i + 1}. ${step.action}", color = Color.White, fontSize = 11.sp)
                        Text("台词：${step.say}", color = Color(0xFFB8D9C8), fontSize = 10.sp)
                        Text("模特：${step.modelHint}", color = Color(0xFF9BC5B4), fontSize = 10.sp)
                        Text("你：${step.cameraTip}", color = Color(0xFFB8D9C8), fontSize = 10.sp)
                    }
                    if (selected.reminder.isNotBlank()) {
                        Text("提醒：${selected.reminder}", color = Color(0xFFFFB4A8), fontSize = 10.sp,
                            modifier = Modifier.padding(bottom = 8.dp))
                    }
                }
            } else {
                Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(top = 6.dp)) {
                    if (state.history.isEmpty()) Text("还没有剧本，点右上角生成", color = Color(0xFF999999), fontSize = 11.sp)
                    state.history.forEach { item ->
                        Row(
                            Modifier.fillMaxWidth().clickable(
                                interactionSource = remember { MutableInteractionSource() }, indication = null,
                            ) { tap(); state.selectedId = item.id }.padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(item.scene.ifBlank { "未命名剧本" }, color = Color.White, fontSize = 11.sp,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val fmt = remember { SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()) }
                                Text(fmt.format(Date(item.createdAt)), color = Color(0xFF999999), fontSize = 10.sp)
                            }
                            Box(
                                Modifier.size(28.dp).clip(CircleShape).clickable(
                                    interactionSource = remember { MutableInteractionSource() }, indication = null,
                                ) { tap(); state.history = AiScriptStore.remove(context, item.id) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(AppIcons.Close, contentDescription = "删除剧本", tint = Color(0xFFFFB4A8),
                                    modifier = Modifier.size(14.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 取景帧（Compose ImageBitmap）→ JPEG base64。Android 侧用 asAndroidBitmap 取像素。 */
private suspend fun encodeJpegBase64(bitmap: androidx.compose.ui.graphics.ImageBitmap): String? = withContext(Dispatchers.IO) {
    runCatching {
        val bmp = android.graphics.Bitmap.createBitmap(bitmap.width, bitmap.height, android.graphics.Bitmap.Config.ARGB_8888)
        @Suppress("DEPRECATION")
        bitmap.asAndroidBitmap().let { src ->
            val px = IntArray(src.width * src.height)
            src.getPixels(px, 0, src.width, 0, 0, src.width, src.height)
            bmp.setPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        }
        val longEdge = maxOf(bmp.width, bmp.height)
        val scaled = if (longEdge > 768) {
            val s = 768f / longEdge
            android.graphics.Bitmap.createScaledBitmap(bmp, (bmp.width * s).toInt().coerceAtLeast(1),
                (bmp.height * s).toInt().coerceAtLeast(1), true)
        } else bmp
        val out = ByteArrayOutputStream()
        scaled.compress(android.graphics.Bitmap.CompressFormat.JPEG, 78, out)
        if (scaled !== bmp && !scaled.isRecycled) scaled.recycle()
        if (!bmp.isRecycled) bmp.recycle()
        android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP)
    }.getOrNull()
}

/** 把取景帧按当前预览角度物理旋转，发给 AI 的图与用户看到的方向一致 */
private fun rotateBitmap(bitmap: androidx.compose.ui.graphics.ImageBitmap, degrees: Int): androidx.compose.ui.graphics.ImageBitmap {
    if (degrees % 360 == 0) return bitmap
    return runCatching {
        val src = bitmap.asAndroidBitmap()
        val matrix = Matrix().apply { postRotate(degrees.toFloat()) }
        android.graphics.Bitmap.createBitmap(src, 0, 0, src.width, src.height, matrix, true).asImageBitmap()
    }.getOrDefault(bitmap)
}

/**
 * AI 骨架坐标反向旋回原始取景帧坐标系（0..1 归一化，核心 15 点 = 30 个 float）。
 * 生成时发给 AI 的图已按 rotation 旋转，所以这里做逆变换；保存后无论当前取景怎么转，
 * 叠加层（在未旋转的取景帧坐标系里绘制）都能正确吸附。
 */
private fun rotateCorePoints(points: FloatArray, rotation: Int): FloatArray = when (rotation) {
    0, 360 -> points
    90 -> FloatArray(points.size).also { out ->
        for (i in points.indices step 2) {
            out[i] = points[i + 1]
            out[i + 1] = 1f - points[i]
        }
    }
    180 -> FloatArray(points.size).also { out ->
        for (i in points.indices step 2) {
            out[i] = 1f - points[i]
            out[i + 1] = 1f - points[i + 1]
        }
    }
    270 -> FloatArray(points.size).also { out ->
        for (i in points.indices step 2) {
            out[i] = 1f - points[i + 1]
            out[i + 1] = points[i]
        }
    }
    else -> points
}

/** 用取景帧粗估亮度与冷暖（无帧时给中性描述） */
private fun estimateLight(bitmap: androidx.compose.ui.graphics.ImageBitmap?): Pair<String, String> {
    if (bitmap == null) return "光线中等" to "色温中性"
    return runCatching {
        val w = 16
        val h = 16
        val small = android.graphics.Bitmap.createScaledBitmap(bitmap.asAndroidBitmap(), w, h, true)
        val px = IntArray(w * h)
        small.getPixels(px, 0, w, 0, 0, w, h)
        if (!small.isRecycled) small.recycle()
        var lum = 0f
        var warm = 0f
        for (argb in px) {
            val r = (argb shr 16) and 0xFF
            val g = (argb shr 8) and 0xFF
            val b = argb and 0xFF
            lum += (0.2126f * r + 0.7152f * g + 0.0722f * b) / 255f
            warm += (r - b) / 255f
        }
        val n = px.size
        val avgLum = lum / n
        val avgWarm = warm / n
        val brightness = when {
            avgLum < 0.3f -> "光线偏暗"
            avgLum > 0.7f -> "光线明亮"
            else -> "光线中等"
        }
        val warmth = when {
            avgWarm > 0.08f -> "暖光偏黄"
            avgWarm < -0.08f -> "冷光偏蓝"
            else -> "色温中性"
        }
        brightness to warmth
    }.getOrDefault("光线中等" to "色温中性")
}
