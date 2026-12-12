package com.filmlens.nicolink.data.cloud

import android.content.Context
import kotlinx.serialization.encodeToString

// ============================================================
// FeedbackRepository —— 调试日志上传（复用 lazyfilm-biz 的 biz/submitFeedback）
//
// 云端 requireUid 强制登录，未登录直接返回错误；UI 层需先引导登录。
// 用 X-App-Id: nicolink 隔离到 NicoLink 应用数据域。
// ============================================================
class FeedbackRepository(private val context: Context) {

    private val account = AccountRepository(context)

    val isLoggedIn: Boolean get() = account.isLoggedIn

    /**
     * 提交反馈。
     * @throws IllegalStateException 失败时消息可直接展示给用户（含未登录）
     */
    suspend fun submit(content: String, contact: String) {
        val res = ApiClient.post(
            context,
            "biz/submitFeedback",
            ApiClient.json.encodeToString(FeedbackRequest(content = content, contact = contact)),
            token = account.token,
        ).getOrThrow().let { ApiClient.json.decodeFromString<FeedbackResponse>(it) }
        if (res.errCode != 0) throw IllegalStateException(res.errMsg.ifBlank { "上传失败，请重试" })
    }
}
