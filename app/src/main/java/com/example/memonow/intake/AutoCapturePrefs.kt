package com.example.memonow.intake

import android.content.Context

/**
 * 自动捕获偏好。用 SharedPreferences 而非 DataStore，是因为通知监听服务需要在
 * 普通回调线程里同步判断是否放行；这里只存开关与包名集合，不涉及敏感内容。
 */
object AutoCapturePrefs {
    private const val NAME = "memonow_auto_capture"
    private const val KEY_DRAFT = "auto_draft"
    private const val KEY_ALLOWED = "allowed_pkgs"
    // 只接收白名单：开启后非白名单来源的通知在入库前就被丢弃，不进收件箱。
    // （历史上曾有单独的「只对白名单自动识别」开关，因与本开关语义重复，已合并删除。）
    private const val KEY_CAPTURE_ONLY = "capture_only_allowed"
    // 已知来源清单：包名 -> 应用名。只存标签、不存任何通知正文，避免「被拦掉的 App 无法勾选」的死循环
    private const val KEY_KNOWN = "known_sources"

    private fun sp(ctx: Context) = ctx.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    /** 捕获后是否自动在本机识别成草稿（默认开） */
    fun isAutoDraft(ctx: Context): Boolean = sp(ctx).getBoolean(KEY_DRAFT, true)
    fun setAutoDraft(ctx: Context, value: Boolean) {
        sp(ctx).edit().putBoolean(KEY_DRAFT, value).apply()
    }

    /**
     * 是否只接收白名单来源的通知（默认关 = 所有来源都进收件箱）。
     * 开启后，非白名单来源的通知在入库前被丢弃，根本不进收件箱，省去逐条忽略。
     * 快递取件码走 SmsReceiver 广播直接入库，不经过这里，故开启本开关不影响取件卡片。
     * 截屏通知没有来源包名，始终放行。
     */
    fun captureOnlyAllowed(ctx: Context): Boolean = sp(ctx).getBoolean(KEY_CAPTURE_ONLY, false)
    fun setCaptureOnlyAllowed(ctx: Context, value: Boolean) {
        sp(ctx).edit().putBoolean(KEY_CAPTURE_ONLY, value).apply()
    }

    fun allowed(ctx: Context): Set<String> =
        sp(ctx).getStringSet(KEY_ALLOWED, emptySet())?.toSet().orEmpty()

    fun setAllowed(ctx: Context, pkgs: Set<String>) {
        sp(ctx).edit().putStringSet(KEY_ALLOWED, pkgs.toSet()).apply()
    }

    /**
     * 已知来源清单（包名 -> 应用名）。每条通知到达时登记一次，即使被入口过滤拦掉也记录，
     * 这样候选列表能列出所有曾经出现过的来源供勾选，不会出现「没进来就没法放行」的死锁。
     * 只保存应用标签，不保存通知正文，无隐私数据落盘。
     */
    fun knownSources(ctx: Context): Map<String, String> {
        val raw = sp(ctx).getString(KEY_KNOWN, "").orEmpty()
        if (raw.isBlank()) return emptyMap()
        return raw.split("\u0001").mapNotNull { entry ->
            val parts = entry.split("\u0002", limit = 2)
            if (parts.size == 2) parts[0] to parts[1] else null
        }.toMap()
    }

    /** 登记一个来源；应用名可能在不同时间变化，取非空且不覆盖已有非空值。 */
    fun rememberSource(ctx: Context, pkg: String, label: String) {
        if (pkg.isBlank()) return
        val current = knownSources(ctx).toMutableMap()
        if (current[pkg] == label) return
        if (current[pkg].isNullOrBlank() || label.isNotBlank()) current[pkg] = label
        sp(ctx).edit().putString(KEY_KNOWN, current.entries.joinToString("\u0001") { "${it.key}\u0002${it.value}" }).apply()
    }

    fun toggleAllowed(ctx: Context, pkg: String) {
        val next = allowed(ctx).toMutableSet()
        if (!next.add(pkg)) next.remove(pkg)
        setAllowed(ctx, next)
    }

    /**
     * 是否把捕获到的通知在本机自动识别成草稿。
     * 来源过滤由 [captureOnlyAllowed] 在更早的入口处完成，因此这里只看「自动出草稿」总开关。
     */
    fun shouldAutoDraft(ctx: Context): Boolean = isAutoDraft(ctx)
}
