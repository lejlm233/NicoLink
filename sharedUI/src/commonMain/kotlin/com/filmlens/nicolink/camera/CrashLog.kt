package com.filmlens.nicolink.camera

import android.content.Context
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Kotlin/协程层崩溃落盘（与 SpektraLab 的 native 崩溃处理器互补）。
 *
 * 为什么要它：`CameraSession` 的后台协程（心跳 / 事件监听 / 对账 / 缩略图 / 下载）
 * 数量多、生命周期长，其中任何一个抛出未捕获异常都会直接杀掉进程；此前这类崩溃
 * 只出现在 logcat，用户侧无法取证（真机上表现为「连接成功后闪退」）。
 *
 * 落盘位置：`filesDir/crash_kotlin.log`（App 私有目录，无需权限）。
 * 用户可在「设置 → 关于 → 版本号长按 5 秒 → 调试日志」一键导出，随调试日志一起发出。
 */
object CrashLog {
    private const val FILE_NAME = "crash_kotlin.log"
    private const val MAX_BYTES = 256 * 1024
    private const val TAG = "NicoLinkCrash"

    private val lock = Any()
    private val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)

    @Volatile
    private var appContext: Context? = null

    /** 最近一次崩溃摘要（供调试页提示；null 表示本次运行没崩过） */
    var lastCrash by mutableStateOf<String?>(null)
        private set

    @Volatile
    private var handlerInstalled = false

    fun init(context: Context) {
        appContext = context.applicationContext ?: context
    }

    fun file(context: Context? = appContext): File? {
        val ctx = context ?: appContext ?: return null
        return File(ctx.filesDir, FILE_NAME)
    }

    /** 记录一个异常完整堆栈；任何异常都吞掉，日志失败绝不能二次崩溃 */
    fun record(where: String, t: Throwable) {
        val sw = StringWriter()
        t.printStackTrace(PrintWriter(sw))
        val head = synchronized(lock) { "${fmt.format(Date())} [$where] ${t.javaClass.name}: ${t.message ?: ""}" }
        lastCrash = head
        Log.e(TAG, head, t)
        val f = file() ?: return
        synchronized(lock) {
            runCatching {
                if (f.length() > MAX_BYTES) {
                    // 只保留后半段，避免文件无限增长
                    val text = f.readText()
                    f.writeText(text.substring(text.length / 4))
                }
                f.appendText("$head\n${sw}\n")
            }
        }
    }

    /** 读全部崩溃日志（导出用）；无文件返回空串 */
    fun read(context: Context? = appContext): String {
        val f = file(context) ?: return ""
        return runCatching { if (f.exists()) f.readText() else "" }.getOrDefault("")
    }

    fun clear() {
        val f = file() ?: return
        synchronized(lock) { runCatching { f.delete() } }
        lastCrash = null
    }

    /**
     * 安装全局未捕获异常处理器（主线程 / 任意 Thread）。
     * 记录后交回系统默认处理器，保持原有「崩溃即退出」的行为，不掩盖问题。
     * 幂等：重复调用只装一次，避免链条叠加。
     */
    fun installUncaughtHandler() {
        if (handlerInstalled) return
        handlerInstalled = true
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            runCatching { record("thread:${thread.name}", e) }
            previous?.uncaughtException(thread, e)
        }
    }
}
