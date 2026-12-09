package com.filmlens.nicolink.ui

import android.content.Context

/** 轻量 UI 偏好（主页 Tab 记忆等），跨 App 重启持久化 */
object UiPrefs {
    private const val PREFS = "nicolink_ui"
    private const val KEY_LAST_TAB = "last_tab"
    private const val KEY_CONNECT_MODE = "connect_mode"
    private const val KEY_EXPORT_FORMAT = "export_format"
    private const val KEY_EXPORT_QUALITY = "export_quality"
    private const val KEY_AUTO_CONNECT = "auto_connect_camera"
    private const val KEY_AUTO_DEVELOP_ENABLED = "auto_develop_enabled"
    private const val KEY_AUTO_DEVELOP_PRESET = "auto_develop_preset"
    private const val KEY_AUTO_DEVELOP_JPG = "auto_develop_jpg"
    private const val KEY_AUTO_DEVELOP_RAW = "auto_develop_raw"
    private const val KEY_KEEP_ALIVE = "keep_alive_enabled"
    private const val KEY_LIQUID_GLASS = "liquid_glass_enabled"
    private const val KEY_CAMERA_CLOUD_SYNC = "camera_cloud_sync_enabled"
    private const val KEY_LAZYFILM_SYNC = "lazyfilm_sync_enabled"
    private const val KEY_LAZYFILM_PRESET = "lazyfilm_preset_id"
    /** 主页分组格式筛选（前缀 + tab scope + 分组 key）：位掩码 1=JPG(含MP4)，2=RAW(含MOV) */
    private const val KEY_FORMAT_FILTER = "photo_format_filter"
    /** 监看页本地开关（与相机无关，跨会话记住上次状态） */
    private const val KEY_MONITOR_ROTATE = "monitor_rotate"
    private const val KEY_MONITOR_GRID = "monitor_grid"
    private const val KEY_MONITOR_LEVEL = "monitor_level"
    private const val KEY_MONITOR_TIMER = "monitor_timer"
    /** 相机下载后自动把原图保存到公共相册（Pictures/NicoLink），默认关闭 */
    private const val KEY_AUTO_TRANSFER = "auto_transfer_enabled"
    private const val KEY_AUTO_SAVE_GALLERY = "auto_save_gallery"
    private var context: Context? = null

    fun init(context: Context) {
        this.context = context.applicationContext
    }

    var lastTab: Int
        get() = context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            ?.getInt(KEY_LAST_TAB, 0) ?: 0
        set(value) {
            context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                ?.edit()?.putInt(KEY_LAST_TAB, value)?.apply()
        }

    /**
     * 相机陈列架云端同步授权：默认关闭（false）。
     * 用户明确同意后才上传相机信息到云端；未授权时 App 不做任何相机数据上报。
     */
    var cameraCloudSyncEnabled: Boolean
        get() = context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            ?.getBoolean(KEY_CAMERA_CLOUD_SYNC, false) ?: false
        set(value) {
            context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                ?.edit()?.putBoolean(KEY_CAMERA_CLOUD_SYNC, value)?.apply()
        }

    /** 连接模式：ap = 相机开热点（浏览照片推荐）；sta = 相机连手机热点 */
    var connectMode: String
        get() = context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            ?.getString(KEY_CONNECT_MODE, null) ?: "sta"
        set(value) {
            context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                ?.edit()?.putString(KEY_CONNECT_MODE, value)?.apply()
        }

    /** 上次导出格式：jpg / tiff / dng */
    var exportFormat: String
        get() = context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            ?.getString(KEY_EXPORT_FORMAT, null) ?: "jpg"
        set(value) {
            context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                ?.edit()?.putString(KEY_EXPORT_FORMAT, value)?.apply()
        }

    /** 上次导出 JPG 质量（1-100，默认95） */
    var exportQuality: Int
        get() = context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            ?.getInt(KEY_EXPORT_QUALITY, 95) ?: 95
        set(value) {
            context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                ?.edit()?.putInt(KEY_EXPORT_QUALITY, value)?.apply()
        }

    /** 自动连接上次相机：默认开（与原有行为一致），关闭后连接页不再自动重连 */
    var autoConnectCamera: Boolean
        get() = context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            ?.getBoolean(KEY_AUTO_CONNECT, true) ?: true
        set(value) {
            context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                ?.edit()?.putBoolean(KEY_AUTO_CONNECT, value)?.apply()
        }

    /** 自动显影总开关：开启后新落盘的 JPG/RAW 自动应用选定预设 */
    var autoDevelopEnabled: Boolean
        get() = context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            ?.getBoolean(KEY_AUTO_DEVELOP_ENABLED, false) ?: false
        set(value) {
            context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                ?.edit()?.putBoolean(KEY_AUTO_DEVELOP_ENABLED, value)?.apply()
        }

    /** 自动显影选用的预设名（FilmPresets 中的 name） */
    var autoDevelopPreset: String
        get() = context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            ?.getString(KEY_AUTO_DEVELOP_PRESET, "") ?: ""
        set(value) {
            context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                ?.edit()?.putString(KEY_AUTO_DEVELOP_PRESET, value)?.apply()
        }

    /** 自动显影是否处理 JPG（默认 true） */
    var autoDevelopJpg: Boolean
        get() = context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            ?.getBoolean(KEY_AUTO_DEVELOP_JPG, true) ?: true
        set(value) {
            context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                ?.edit()?.putBoolean(KEY_AUTO_DEVELOP_JPG, value)?.apply()
        }

    /** 自动显影是否处理 RAW（默认 false，RAW 渲染较慢） */
    var autoDevelopRaw: Boolean
        get() = context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            ?.getBoolean(KEY_AUTO_DEVELOP_RAW, false) ?: false
        set(value) {
            context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                ?.edit()?.putBoolean(KEY_AUTO_DEVELOP_RAW, value)?.apply()
        }

    /** 液态玻璃总开关（默认 true）：关闭后控件不再折射内容，退化为实色界面 */
    var liquidGlassEnabled: Boolean
        get() = context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            ?.getBoolean(KEY_LIQUID_GLASS, true) ?: true
        set(value) {
            context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                ?.edit()?.putBoolean(KEY_LIQUID_GLASS, value)?.apply()
        }

    /** 保活通知开关（默认 true）：前台服务常驻通知，防止后台断开相机连接 */
    var keepAliveEnabled: Boolean
        get() = context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            ?.getBoolean(KEY_KEEP_ALIVE, true) ?: true
        set(value) {
            context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                ?.edit()?.putBoolean(KEY_KEEP_ALIVE, value)?.apply()
        }

    /**
     * 拍照自动传 LazyFilm：默认关闭（用户明确同意才传）。
     * 开启后照片落盘只入队（不跳转、不打断连拍），由 LazyFilm 启动时主动拉取。
     */
    var lazyFilmSyncEnabled: Boolean
        get() = context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            ?.getBoolean(KEY_LAZYFILM_SYNC, false) ?: false
        set(value) {
            context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                ?.edit()?.putBoolean(KEY_LAZYFILM_SYNC, value)?.apply()
        }

    /** LazyFilm 默认预设 id（拍照入队时写入 preset_id；空串表示不套 LUT） */
    var lazyFilmPresetId: String
        get() = context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            ?.getString(KEY_LAZYFILM_PRESET, "") ?: ""
        set(value) {
            context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                ?.edit()?.putString(KEY_LAZYFILM_PRESET, value)?.apply()
        }

    /**
     * 主页某个分组的格式筛选掩码：bit0=JPG（含 MP4 等普通格式），bit1=RAW（含 MOV）。
     * 按 tab scope + 分组 key 独立存储，默认 3（全部显示）。两个 bit 都为 0 表示该组不显示任何内容。
     */
    fun photoFormatFilter(scope: String, groupKey: String): Int =
        context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            ?.getInt("${KEY_FORMAT_FILTER}_${scope}_${groupKey}", 3) ?: 3

    fun setPhotoFormatFilter(scope: String, groupKey: String, mask: Int) {
        context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            ?.edit()?.putInt("${KEY_FORMAT_FILTER}_${scope}_${groupKey}", mask)?.apply()
    }

    /** 旋转预览角度：0 / 90 / 180 / 270，每次点击顺时针 90° 循环 */
    var monitorRotation: Int
        get() = context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            ?.getInt(KEY_MONITOR_ROTATE, 0) ?: 0
        set(value) {
            context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                ?.edit()?.putInt(KEY_MONITOR_ROTATE, value)?.apply()
        }

    /** 取景器网格模式：0=关 1=九宫格 2=黄金 */
    var monitorGrid: Int
        get() = context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            ?.getInt(KEY_MONITOR_GRID, 0) ?: 0
        set(value) {
            context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                ?.edit()?.putInt(KEY_MONITOR_GRID, value)?.apply()
        }

    /** 电子水平仪开关 */
    var monitorLevel: Boolean
        get() = context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            ?.getBoolean(KEY_MONITOR_LEVEL, false) ?: false
        set(value) {
            context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                ?.edit()?.putBoolean(KEY_MONITOR_LEVEL, value)?.apply()
        }

    /** 自动传输总开关：相机新照片自动拉到本机；关闭时三个子开关都不生效（默认开，保持既有行为） */
    var autoTransferEnabled: Boolean
        get() = context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            ?.getBoolean(KEY_AUTO_TRANSFER, true) ?: true
        set(value) {
            context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                ?.edit()?.putBoolean(KEY_AUTO_TRANSFER, value)?.apply()
        }

    /** 自动保存原图到手机相册（Pictures/NicoLink），默认关闭；只影响开关打开后新下载的照片 */
    var autoSaveGallery: Boolean
        get() = context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            ?.getBoolean(KEY_AUTO_SAVE_GALLERY, false) ?: false
        set(value) {
            context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                ?.edit()?.putBoolean(KEY_AUTO_SAVE_GALLERY, value)?.apply()
        }

    /** 定时拍摄秒数（0=关闭） */
    var monitorTimer: Int
        get() = context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            ?.getInt(KEY_MONITOR_TIMER, 0) ?: 0
        set(value) {
            context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                ?.edit()?.putInt(KEY_MONITOR_TIMER, value)?.apply()
        }
}
