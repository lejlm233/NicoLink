package com.filmlens.nicolink.data

import android.net.Uri
import androidx.compose.runtime.mutableStateOf

/**
 * 懒胶片「前往 NicoLink 编辑」传入的请求（单例 State，跨 MainActivity/App 观察）。
 */
object LazyFilmOpenRequest {
    data class Request(val uri: Uri, val displayName: String, val seq: Long)

    private var _current = mutableStateOf<Request?>(null)
    val current get() = _current.value

    fun submit(uri: Uri, displayName: String) {
        _current.value = Request(uri, displayName, System.currentTimeMillis())
    }

    fun consume() {
        _current.value = null
    }
}
