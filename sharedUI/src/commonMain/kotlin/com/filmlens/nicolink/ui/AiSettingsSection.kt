package com.filmlens.nicolink.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.filmlens.nicolink.ai.AiConfig
import com.filmlens.nicolink.ai.AiProviderPresets
import com.filmlens.nicolink.ai.AiSettings
import com.filmlens.nicolink.ui.shared.liquid.LiquidToggle
import com.filmlens.nicolink.ui.theme.LocalLazyFilmColors
import com.kyant.backdrop.backdrops.rememberCanvasBackdrop

/**
 * 设置页「AI 助手（自带 Key）」区：BYOK 配置 OpenAI 兼容端点。
 * 密钥只存本机 SharedPreferences，不上传、不写日志；用户可随时清空。
 * 两个独立开关：拍摄引导剧本（监看页）、AI 显影推荐（显影页）。
 */
@Composable
fun AiSettingsSection() {
    val context = LocalContext.current
    val colors = LocalLazyFilmColors.current
    var config by remember { mutableStateOf(AiSettings.load(context)) }
    var expanded by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(false) }

    Column(modifier = Modifier.padding(top = 8.dp)) {
        Text(
            "AI 助手（自带 Key）",
            fontSize = 12.sp,
            color = colors.textTertiary,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .background(colors.bgSurface, RoundedCornerShape(12.dp))
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("拍摄引导剧本", fontSize = 14.sp, color = colors.textPrimary)
                    Text(
                        if (config.isUsable) "已配置 · ${config.model} · 点开改配置"
                        else "填自己的 API Key · 点开配置",
                        fontSize = 11.sp, color = colors.textTertiary,
                    )
                }
                AiToggle(
                    selected = { config.enabled },
                    onSelect = {
                        config = config.copy(enabled = it)
                        AiSettings.save(context, config)
                    },
                )
            }
            Row(modifier = Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("AI 显影推荐", fontSize = 14.sp, color = colors.textPrimary)
                    Text(
                        if (config.isRecommendUsable) "已开启 · 显影页增加 AI 推荐栏"
                        else "在显影推荐里按画面给出 AI 参数",
                        fontSize = 11.sp, color = colors.textTertiary,
                    )
                }
                AiToggle(
                    selected = { config.recommendEnabled },
                    onSelect = {
                        config = config.copy(recommendEnabled = it)
                        AiSettings.save(context, config)
                    },
                )
            }

            if (expanded) {
                val matched = AiProviderPresets.match(config.baseUrl)
                Text("服务商（点选自动填入地址与推荐模型）", fontSize = 11.sp, color = colors.textTertiary,
                    modifier = Modifier.padding(top = 8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 6.dp),
                ) {
                    AiProviderPresets.presets.forEach { preset ->
                        val active = config.baseUrl.equals(preset.baseUrl, ignoreCase = true)
                        Text(
                            preset.name, fontSize = 11.sp,
                            color = if (active) colors.textInverse else colors.textSecondary,
                            modifier = Modifier.padding(end = 6.dp)
                                .clip(RoundedCornerShape(50))
                                .background(if (active) colors.brandPrimary else colors.bgControl)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() }, indication = null,
                                ) {
                                    config = config.copy(baseUrl = preset.baseUrl, model = preset.defaultModel)
                                    saved = false
                                }
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                }
                AiField("Base URL", "https://api.openai.com/v1", config.baseUrl) {
                    config = config.copy(baseUrl = it); saved = false
                }
                AiField("API Key", "sk-...", config.apiKey, password = true) {
                    config = config.copy(apiKey = it); saved = false
                }
                if (matched != null) {
                    Text("常用模型 · ${matched.name}", fontSize = 11.sp, color = colors.textTertiary,
                        modifier = Modifier.padding(top = 8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 6.dp),
                    ) {
                        matched.models.forEach { model ->
                            val active = config.model.equals(model, ignoreCase = true)
                            Text(
                                model, fontSize = 11.sp,
                                color = if (active) colors.textInverse else colors.textSecondary,
                                modifier = Modifier.padding(end = 6.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(if (active) colors.brandPrimary else colors.bgControl)
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() }, indication = null,
                                    ) { config = config.copy(model = model); saved = false }
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                            )
                        }
                    }
                }
                AiField("模型名", "gpt-4o-mini", config.model) {
                    config = config.copy(model = it); saved = false
                }
                Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("发送低分辨率画面（让模型看懂场景）", fontSize = 12.sp, color = colors.textSecondary,
                        modifier = Modifier.weight(1f))
                    AiToggle(
                        selected = { config.sendImage },
                        onSelect = { config = config.copy(sendImage = it) },
                    )
                }
                Text(
                    "支持 OpenAI 兼容 /v1/chat/completions 的服务（DeepSeek、OpenAI、通义百炼等）。密钥只存本机，App 不上传、不记录；费用按你的服务商计。",
                    fontSize = 11.sp, color = colors.textTertiary, modifier = Modifier.padding(top = 8.dp),
                )
                Row(modifier = Modifier.padding(top = 10.dp)) {
                    Text(
                        "保存", fontSize = 13.sp, color = colors.textInverse,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(colors.brandPrimary)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() }, indication = null,
                            ) { AiSettings.save(context, config); saved = true }
                            .padding(horizontal = 18.dp, vertical = 6.dp),
                    )
                    Text(
                        "清空", fontSize = 13.sp, color = colors.brandDanger,
                        modifier = Modifier.padding(start = 12.dp).clip(RoundedCornerShape(50))
                            .background(colors.bgControl)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() }, indication = null,
                            ) {
                                AiSettings.clear(context)
                                config = AiConfig()
                                saved = false
                            }
                            .padding(horizontal = 18.dp, vertical = 6.dp),
                    )
                    if (saved) {
                        Text("已保存", fontSize = 11.sp, color = colors.brandLight1,
                            modifier = Modifier.padding(start = 12.dp, top = 6.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun AiToggle(selected: () -> Boolean, onSelect: (Boolean) -> Unit) {
    val colors = LocalLazyFilmColors.current
    // 与设置页其它开关同款液态玻璃开关；每个实例独立 backdrop，避免复用带来的测量问题
    val backdrop = rememberCanvasBackdrop { drawRect(colors.bgSurface) }
    LiquidToggle(
        selected = selected,
        onSelect = onSelect,
        backdrop = backdrop,
        accentColor = colors.brandPrimary,
    )
}

@Composable
private fun AiField(label: String, placeholder: String, value: String, password: Boolean = false, onChange: (String) -> Unit) {
    val colors = LocalLazyFilmColors.current
    // 用 BasicTextField：OutlinedTextField 的 decoration Box 在 shared-transition lookahead 下会 NPE
    Column(modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
        Text(label, fontSize = 11.sp, color = colors.textTertiary)
        androidx.compose.foundation.text.BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            visualTransformation = if (password) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
            modifier = Modifier.fillMaxWidth()
                .background(colors.bgPrimary, RoundedCornerShape(8.dp))
                .border(1.dp, colors.bgDivider, RoundedCornerShape(8.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 13.sp, color = colors.textPrimary),
            decorationBox = { inner ->
                if (value.isEmpty()) Text(placeholder, fontSize = 12.sp, color = colors.textDisabled)
                inner()
            },
        )
    }
}
