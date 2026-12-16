package com.example.memonow.data

import android.content.Context

/**
 * 隐私政策同意状态的持久化（只存本机）。
 *
 * 【设计决定 · 勿回退】用 SharedPreferences 同步读，而不是 DataStore：
 * 首次启动门禁必须在首次组合时同步判定，用户点「同意」之前不能申请任何运行时权限、
 * 不能读取任何短信 / 通知 / 截图内容。DataStore 需要协程异步取首值，会留出空窗。
 *
 * 参考 GitHub 上的合规实践（2026-11-15 检索）：
 *  - cookie-information/android-release 的 showPrivacyPopUpIfNeeded：本地保存同意状态，
 *    政策版本变化时重新征求同意；同意后才初始化后续能力。
 *  - samdney/android-user-consent-dialog：首次运行出现、未同意前每次启动都出现、
 *    菜单里也能再次打开。
 *  - EasyWatermark 隐私政策：政策变更要以「弹框或同等显著方式」重新通知并取得同意。
 */
object PrivacyPrefs {
    private const val NAME = "memonow_privacy"
    private const val KEY_AGREED = "agreed"
    private const val KEY_VERSION = "policy_version"
    private const val KEY_TIME = "agreed_at"

    /** 政策版本：正文实质变更时 +1，老用户下次启动会重新看到同意弹窗。 */
    const val POLICY_VERSION = 1

    private fun sp(ctx: Context) = ctx.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    /** 是否已主动同意「当前版本」的政策。版本不一致视为未同意。 */
    fun hasAgreed(ctx: Context): Boolean {
        val p = sp(ctx)
        return p.getBoolean(KEY_AGREED, false) &&
            p.getInt(KEY_VERSION, 0) == POLICY_VERSION
    }

    /** 记录主动同意（版本 + 时间），仅本机。 */
    fun setAgreed(ctx: Context) {
        sp(ctx).edit()
            .putBoolean(KEY_AGREED, true)
            .putInt(KEY_VERSION, POLICY_VERSION)
            .putLong(KEY_TIME, System.currentTimeMillis())
            .apply()
    }

    /** 撤回同意：下次启动重新征求。供设置页 / 原型预览使用。 */
    fun clearAgreed(ctx: Context) {
        sp(ctx).edit().clear().apply()
    }
}
