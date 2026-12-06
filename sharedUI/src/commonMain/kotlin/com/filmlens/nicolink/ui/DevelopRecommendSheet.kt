package com.filmlens.nicolink.ui

import android.util.Log
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.filmlens.nicolink.ai.AgentRuntime
import com.filmlens.nicolink.ai.AiSettings
import com.filmlens.nicolink.ai.DevelopRecommendSkill
import com.filmlens.nicolink.ui.shared.liquid.LiquidButton
import com.filmlens.nicolink.ui.theme.AppIcons
import com.filmlens.nicolink.ui.theme.LocalLazyFilmColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/**
 * 显影页「AI 推荐」：同款圆形按钮 + 推荐弹窗（对应懒胶片编辑器的胶卷推荐按钮）。
 * 点击后所有组件隐藏、底部弹窗出现；分析中显示加载态，返回后显示结果与「应用」按钮；
 * 应用后弹窗收起、组件恢复。只出可数值化显影参数（排除构图/曲线/颜色轮）。
 */
class DevelopAiState {
    var open by mutableStateOf(false)
    var loading by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var pick by mutableStateOf<DevelopRecommendSkill.DevelopPick?>(null)
    var reason by mutableStateOf("")
    var round by mutableStateOf(0)
    var count by mutableStateOf(0)

    fun begin() {
        round++
        loading = true
        error = null
        pick = null
        reason = ""
        count = 0
    }

    fun reset() {
        round++
        open = false
        loading = false
        error = null
        pick = null
        reason = ""
        count = 0
    }
}

@Composable
fun rememberDevelopAiState(): DevelopAiState = remember { DevelopAiState() }

/**
 * 显影页推荐按钮（同 lazyfilm 胶卷推荐按钮：44dp 圆形 LiquidButton + AutoAwesome 图标）。
 * 放在配置面板上方右侧。
 */
@Composable
fun DevelopAiButton(
    state: DevelopAiState,
    backdrop: com.kyant.backdrop.Backdrop,
    photoUri: android.net.Uri?,
    films: List<Pair<String, String>>,
    papers: List<Pair<String, String>>,
    wireSnapshot: () -> Map<String, Any>,
    onLaunch: () -> Unit,
    scope: kotlinx.coroutines.CoroutineScope,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val colors = LocalLazyFilmColors.current

    fun launch() {
        val cfg = AiSettings.load(context)
        Log.d("NicoAI", "launch: usable=${cfg.isRecommendUsable} loading=${state.loading}")
        if (!cfg.isRecommendUsable || state.loading) return
        state.open = true
        state.begin()
        onLaunch()
        val round = state.round
        scope.launch {
            try {
                val wire = wireSnapshot()
                val candidates = DevelopRecommendSkill.candidates(wire, includeAdvanced = true)
                val base64 = if (cfg.sendImage && photoUri != null) encodeOriginalJpegBase64(context, photoUri.toString()) else null
                val stats = describeWire(wire, candidates)
                val result = AgentRuntime.recommendDevelop(
                    context = context, stats = stats,
                    sceneDescription = "显影调色推荐", films = films, papers = papers,
                    candidates = candidates, frameJpegBase64 = base64,
                )
                if (state.round != round) return@launch
                result.fold(
                    onSuccess = { pick ->
                        Log.d("NicoAI", "success: values=${pick.values.size}")
                        state.pick = pick
                        state.reason = pick.reason
                        state.count = pick.values.size
                    },
                    onFailure = {
                        Log.e("NicoAI", "fail: ${it.message}", it)
                        state.error = it.message ?: "AI 推荐失败"
                    },
                )
            } finally {
                if (state.round == round) state.loading = false
            }
        }
    }

    LiquidButton(
        onClick = { launch() },
        backdrop = backdrop,
        modifier = modifier.size(44.dp),
        height = 44.dp,
        horizontalPadding = 12.dp,
    ) {
        Icon(
            AppIcons.AutoAwesome,
            contentDescription = "AI 推荐",
            tint = colors.brandPrimary,
            modifier = Modifier.size(20.dp),
        )
    }
}

/** 推荐弹窗：放在页面 overlay（Box）里，底部弹出 */
@Composable
fun DevelopAiSheet(
    state: DevelopAiState,
    onApply: (DevelopRecommendSkill.DevelopPick) -> Unit,
    onDismiss: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colors = LocalLazyFilmColors.current
    Box(modifier = Modifier.fillMaxSize()) {
    AnimatedVisibility(
        visible = state.open,
        enter = fadeIn() + slideInVertically { it / 2 },
        exit = fadeOut() + slideOutVertically { it / 2 },
        modifier = modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp).zIndex(100f),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(0.92f)
                .clip(RoundedCornerShape(16.dp)).background(Color(0xF0081B14))
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("AI 推荐", color = colors.brandLight1, fontSize = 14.sp, modifier = Modifier.weight(1f))
                Box(
                    Modifier.size(28.dp).clip(CircleShape).clickable(
                        interactionSource = remember { MutableInteractionSource() }, indication = null,
                    ) { state.reset(); onDismiss() },
                    contentAlignment = Alignment.Center,
                ) { Icon(AppIcons.Close, contentDescription = "关闭", tint = Color.White, modifier = Modifier.size(16.dp)) }
            }
            Spacer(Modifier.height(6.dp))
            when {
                state.loading -> Text("正在分析画面与参数…", color = Color(0xFF999999), fontSize = 12.sp)
                state.error != null -> Text(state.error!!, color = colors.brandDanger, fontSize = 12.sp)
                state.pick != null -> {
                    val pick = state.pick!!
                    Text("建议调整 ${pick.values.size} 项", color = Color.White, fontSize = 13.sp)
                    if (pick.reason.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(pick.reason, color = Color(0xFFB8D9C8), fontSize = 11.sp, maxLines = 3,
                            overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.height(10.dp))
                    Box(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(50))
                            .background(colors.brandLight1)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() }, indication = null,
                            ) { onApply(pick); state.reset() }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("应用", color = Color(0xFF082B1F), fontSize = 12.sp, textAlign = TextAlign.Center)
                    }
                }
                else -> Text("点右上角按钮按画面生成参数", color = Color(0xFF999999), fontSize = 12.sp)
            }
        }
    }
    }
}

private fun describeWire(wire: Map<String, Any>, candidates: List<DevelopRecommendSkill.Candidate>): String =
    candidates.joinToString("，") { c -> "${c.label} ${c.current}" }.take(1200)

private suspend fun encodeOriginalJpegBase64(context: android.content.Context, uri: String): String? = withContext(Dispatchers.IO) {
    runCatching {
        val clean = uri.substringBefore('?')
        val bmp = if (clean.startsWith("content://")) {
            context.contentResolver.openInputStream(android.net.Uri.parse(clean))?.use {
                android.graphics.BitmapFactory.decodeStream(it)
            }
        } else {
            android.graphics.BitmapFactory.decodeFile(clean.removePrefix("file://"))
        } ?: return@runCatching null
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
