package com.filmlens.nicolink.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.filmlens.nicolink.camera.CameraSession
import com.filmlens.nicolink.camera.CrashLog
import com.filmlens.nicolink.data.cloud.FeedbackRepository
import com.filmlens.nicolink.data.cloud.UpdateRepository
import com.filmlens.nicolink.ui.AppNav
import com.filmlens.nicolink.ui.shared.GlassIconButton
import com.filmlens.nicolink.ui.shared.GlassPage
import com.filmlens.nicolink.ui.theme.AppIcons
import com.filmlens.nicolink.ui.theme.LocalLazyFilmColors
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

/**
 * 调试页：设置 → 关于 → 软件版本号长按 5 秒进入。
 *
 * 专门给 AI / 开发者排查用：展示连接与协议日志（[CameraSession.logs]）和能力探测报告
 * （[CameraSession.capabilitiesReport]），并提供：
 * - 输出日志：复制到剪贴板 + 保存一份到外部专属目录 debug/（adb 可直接 pull）
 * - 上传日志：带机型/固件/备注提交到云端反馈（需登录，≤2000 字）
 * - 清空日志：[CameraSession.clearLogs]
 * - 能力探测：[CameraSession.probeCapabilities]（无副作用读取 DeviceInfo 声明）
 *
 * 日志同时由 CameraSession 落盘到 cacheDir/nicolink_debug.log（超 400KB 自动截断）。
 */

/** 云端 feedback 上限 2000 字；头部（机型/固件/版本/备注）必留，日志只塞剩余的尾部 */
private const val FEEDBACK_MAX = 2000

private fun buildFeedbackContent(context: android.content.Context, note: String, crash: String): String {
    val state = CameraSession.state
    val updater = UpdateRepository(context)
    val head = buildString {
        appendLine("【NicoLink 调试日志上传】")
        appendLine("App: ${updater.currentVersionName()} (code ${updater.currentVersionCode()})")
        appendLine("手机: ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL} / Android ${android.os.Build.VERSION.RELEASE}")
        appendLine("相机型号字符串: ${state.model.ifBlank { "未连接/未知" }}")
        appendLine("固件: ${state.firmware.ifBlank { "未知" }}")
        appendLine("序列号: ${state.serial.ifBlank { "未知" }}")
        appendLine("连接状态: ${state.status}")
        if (note.isNotBlank()) appendLine("备注: ${note.take(120)}")
    }
    val persisted = runCatching {
        val file = java.io.File(context.cacheDir, "nicolink_debug.log")
        if (file.exists()) file.readText().takeLast(1000) else ""
    }.getOrDefault("")
    val body = buildString {
        // 落盘镜像里可能有「清过内存日志/重连前」的历史，一并带上便于跨会话排查
        if (persisted.isNotBlank()) {
            appendLine("===== 落盘日志（尾部）=====")
            appendLine(persisted)
        }
        appendLine("===== 调试日志（尾部）=====")
        append(CameraSession.logs.joinToString("\n"))
        if (crash.isNotBlank()) {
            appendLine()
            appendLine("===== 崩溃日志 =====")
            append(crash)
        }
    }
    val room = (FEEDBACK_MAX - head.length).coerceAtLeast(0)
    return head + if (body.length > room) body.takeLast(room) else body
}

@Composable
fun DebugScreen(nav: AppNav) {
    val colors = LocalLazyFilmColors.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val logs = CameraSession.logs
    val capReport = CameraSession.capabilitiesReport
    var toast by mutableStateOf<String?>(null)
    var note by mutableStateOf("")
    var uploading by mutableStateOf(false)
    val scope = rememberCoroutineScope()
    val feedbackRepo = remember { FeedbackRepository(context) }

    // 输出日志：剪贴板 + 外部存储文件（adb pull 可拉）
    val exportLogs: () -> Unit = {
        val crash = CrashLog.read(context)
        val text = buildString {
            append(logs.joinToString("\n"))
            if (crash.isNotBlank()) {
                appendLine()
                appendLine()
                appendLine("===== 崩溃日志（crash_kotlin.log）=====")
                append(crash)
            }
        }
        clipboard.setText(AnnotatedString(text))
        val dir = File(context.getExternalFilesDir(null), "debug").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
        val file = File(dir, "nicolink_debug_$stamp.log")
        runCatching { file.writeText(text) }
        toast = if (file.exists()) {
            "已复制并保存：Android/data/${context.packageName}/files/debug/${file.name}"
        } else {
            "已复制到剪贴板（文件保存失败）"
        }
    }

    // 上传日志：复用云端意见反馈接口（需登录），带机型/固件/备注 + 日志尾部
    val uploadLogs: () -> Unit = {
        if (!feedbackRepo.isLoggedIn) {
            toast = "请先登录（「我的」页）后再上传日志"
        } else if (!uploading) {
            uploading = true
            scope.launch {
                try {
                    val state = CameraSession.state
                    val contact = listOfNotNull(
                        state.model.ifBlank { null },
                        state.firmware.ifBlank { null },
                        state.serial.ifBlank { null },
                    ).joinToString(" / ").take(100)
                    val content = buildFeedbackContent(context, note, CrashLog.read(context))
                    feedbackRepo.submit(content, contact)
                    toast = "日志已上传（${content.length} 字）"
                    note = ""
                } catch (e: Exception) {
                    toast = "上传失败：${e.message ?: "未知错误"}"
                } finally {
                    uploading = false
                }
            }
        }
    }

    GlassPage(
        topBar = { backdrop ->
            Row(
                modifier = Modifier.fillMaxWidth().statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassIconButton(AppIcons.ArrowLeft, "返回", backdrop, onClick = { nav.pop() })
                Spacer(Modifier.width(12.dp))
                Text("调试日志", color = colors.textPrimary, fontSize = 18.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium)
            }
        },
        content = {
            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(top = 80.dp, bottom = 32.dp),
            ) {
                if (toast != null) {
                    Text(toast!!, color = colors.brandLight1, fontSize = 12.sp,
                        modifier = Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.bgCard)
                            .padding(12.dp))
                    Spacer(Modifier.height(10.dp))
                }

                // 操作区
                Text("操作", color = colors.textPrimary, fontSize = 15.sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("输出日志", color = colors.brandLight1, fontSize = 13.sp,
                        modifier = Modifier.clickable(onClick = exportLogs).padding(vertical = 8.dp))
                    Spacer(Modifier.width(16.dp))
                    Text("清空日志", color = colors.textSecondary, fontSize = 13.sp,
                        modifier = Modifier.clickable {
                            CameraSession.clearLogs()
                            toast = "日志已清空"
                        }.padding(vertical = 8.dp))
                    Spacer(Modifier.width(16.dp))
                    Text("能力探测", color = colors.brandLight1, fontSize = 13.sp,
                        modifier = Modifier.clickable {
                            CameraSession.probeCapabilities()
                            toast = "已触发能力探测（需先连接相机）"
                        }.padding(vertical = 8.dp))
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "日志文件：Android/data/${context.packageName}/files/debug/（adb pull 可拉取）\n" +
                        "实时镜像：cacheDir/nicolink_debug.log（run-as 可读，超 400KB 截断）\n" +
                        "崩溃日志：filesDir/crash_kotlin.log（点「输出日志」会一并导出）",
                    color = colors.textTertiary, fontSize = 11.sp,
                )

                // 上传日志（云端反馈接口，需登录）
                Spacer(Modifier.height(16.dp))
                Text("上传日志", color = colors.textPrimary, fontSize = 15.sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                Box(
                    modifier = Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.bgSurface)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    if (note.isEmpty()) {
                        Text("备注（可选）：例如机型识别错误 / 缩略图加载失败", color = colors.textTertiary, fontSize = 12.sp)
                    }
                    BasicTextField(
                        value = note,
                        onValueChange = { if (it.length <= 120) note = it },
                        singleLine = true,
                        textStyle = androidx.compose.ui.text.TextStyle(color = colors.textPrimary, fontSize = 12.sp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    if (uploading) "上传中…" else "上传到云端（需登录，含机型/固件/日志尾部）",
                    color = if (uploading) colors.textTertiary else colors.brandLight1,
                    fontSize = 13.sp,
                    modifier = Modifier.clickable(onClick = uploadLogs).padding(vertical = 8.dp),
                )

                // 崩溃摘要：本次运行捕获到的最后一个未处理异常（没有则不占位）
                CrashLog.lastCrash?.let { crash ->
                    Spacer(Modifier.height(14.dp))
                    Column(
                        modifier = Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.bgCard)
                            .padding(12.dp)
                    ) {
                        Text("最近一次崩溃", color = colors.brandDanger, fontSize = 13.sp,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                        Spacer(Modifier.height(6.dp))
                        Text(crash, color = colors.textSecondary, fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace)
                        Spacer(Modifier.height(8.dp))
                        Text("清空崩溃日志", color = colors.textTertiary, fontSize = 12.sp,
                            modifier = Modifier.clickable {
                                CrashLog.clear()
                                toast = "崩溃日志已清空"
                            }.padding(vertical = 4.dp))
                    }
                }

                Spacer(Modifier.height(18.dp))
                Text("能力探测报告", color = colors.textPrimary, fontSize = 15.sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                Column(
                    modifier = Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.bgCard)
                        .padding(12.dp)
                ) {
                    if (capReport.isEmpty()) {
                        Text("尚未探测，连接相机后点「能力探测」", color = colors.textTertiary, fontSize = 11.sp)
                    } else {
                        capReport.lineSequence().forEach { line ->
                            Text(line, color = colors.textSecondary, fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace, modifier = Modifier.padding(vertical = 1.dp))
                        }
                    }
                }

                Spacer(Modifier.height(18.dp))
                Text("调试日志（${logs.size} 条）", color = colors.textPrimary, fontSize = 15.sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                Column(
                    modifier = Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.bgCard)
                        .padding(12.dp)
                ) {
                    if (logs.isEmpty()) {
                        Text("暂无日志", color = colors.textTertiary, fontSize = 11.sp)
                    } else {
                        logs.forEach { line ->
                            Text(line, color = colors.textSecondary, fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace, modifier = Modifier.padding(vertical = 1.dp))
                        }
                    }
                }
            }
        },
    )
}
