# 调试日志与能力探测指南（给 AI / 开发者）

用户中心陈列架改造后，连接页不再直接展示调试日志与能力探测入口。调试能力集中到一个隐藏页面，方便 AI 通过 adb 取日志、定位问题。

## 入口

设置 → 关于 → **长按「软件版本号」行 5 秒**（中途松手视为普通点击，无动作），进入「调试日志」页。

## 调试页功能

| 操作 | 作用 |
| --- | --- |
| 输出日志 | 把当前全部调试日志 + Kotlin 崩溃日志（`crash_kotlin.log`）复制到剪贴板，同时保存一份文件到手机外部存储 |
| 上传日志 | 带机型/固件/序列号/版本 + 备注 + 日志尾部提交到云端意见反馈（≤2000 字，需先登录，未登录提示到「我的」页登录） |
| 清空日志 | 清空内存中的日志列表（`CameraSession.logs`） |
| 能力探测 | 触发 `CameraSession.probeCapabilities()`，需先连接相机；未连接时写入一条提示日志 |

页面还展示：能力探测报告（`CameraSession.capabilitiesReport`，未探测时提示）、最近一次崩溃摘要（本次运行捕获到未处理异常时出现，可单独清空）、调试日志列表（等宽字体，实时条数）。

## 上传日志（云端反馈）

调试页「上传日志」复用 lazyfilm 的 `biz/submitFeedback`（`lazyfilm-biz` 云对象），
用 `X-App-Id: nicolink` 写到 `app_feedback`，可在 uni-admin 后台查看。

- 需要登录：云端 `requireUid` 强制校验 token；未登录时 UI 提示先到「我的」页登录。
- 内容上限 2000 字：头部（版本、手机、相机型号字符串、固件、序列号、备注）保留，
  调试日志只取尾部，超出部分丢弃；备注限 120 字。
- `contact` 放「型号 / 固件 / 序列号」（≤100 字），便于定位无法匹配机型图的真实型号字符串。

## 崩溃日志（Kotlin / 协程层）

`CrashLog`（`sharedUI/.../camera/CrashLog.kt`）在 `MainActivity.onCreate` 最早安装全局 `UncaughtExceptionHandler`，
同时 `CameraSession` 的后台协程 scope 挂了 `CoroutineExceptionHandler`。两者都写 `filesDir/crash_kotlin.log`（超 256KB 截断），
记录后仍交回系统默认处理器，不掩盖崩溃。

为什么需要：`CameraSession` 的心跳 / 事件监听 / 对账 / 缩略图 / 下载都是长生命周期协程，
此前未捕获异常只出现在 logcat，用户侧无法取证（真机表现为「连接成功后闪退」）。

拉取：
```bash
adb shell run-as com.filmlens.nicolink cat files/crash_kotlin.log
```
或让用户走「输出日志」导出（会追加到同一份文件末尾）。

## 日志获取路径（AI 通过 adb 拉取）

1. **输出日志按钮生成的文件**（推荐，带时间戳、每次点击一份）：
   ```
   /sdcard/Android/data/com.filmlens.nicolink/files/debug/nicolink_debug_<yyyyMMdd_HHmmss>.log
   ```
   拉取：
   ```bash
   adb pull /sdcard/Android/data/com.filmlens.nicolink/files/debug/ ./debug_logs/
   ```
2. **实时镜像文件**（App 持续写入，超 400KB 自动截断）：
   ```
   cacheDir/nicolink_debug.log
   ```
   需 `run-as` 读取（debug 包）：
   ```bash
   adb shell run-as com.filmlens.nicolink cat cacheDir/nicolink_debug.log
   ```
3. **剪贴板**：点「输出日志」后可直接 `mobile_clipboard` 读取，适合快速查看最近日志。

## 数据来源

- 日志：`CameraSession.logs`（`mutableStateListOf`，超过 `MAX_LOG_LINES` 截断），同时经 `persistLog` 落盘到 `cacheDir/nicolink_debug.log`。
- 能力报告：`CameraSession.capabilitiesReport`，由 `probeCapabilities()` 在连接相机后生成（PTP DeviceInfo 等）。
- 调试页实现：`sharedUI/src/commonMain/kotlin/com/filmlens/nicolink/ui/screen/DebugScreen.kt`。
- 路由：`App.kt` 的 `Route.DEBUG`，由设置页关于区块版本号行长按 5 秒进入（`Screens2.kt`）。

## 相关清理

连接页（CameraScreens.kt）已移除：主页相机 Tab 的「正在寻找上次连接的相机」副标题、STA 会话说明段、连接页内嵌的「显示调试日志 / 能力探测」入口，以及「添加相机」卡片的 STA 副标题。调试统一走上面的隐藏入口。
