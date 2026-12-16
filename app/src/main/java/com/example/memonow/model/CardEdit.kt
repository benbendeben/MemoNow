package com.example.memonow.model

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * 时间类字段在表单里选完选择器后，按精度格式化成字符串回填到字段表：
 * - DATE    → yyyy-MM-dd
 * - MINUTE  → yyyy-MM-dd HH:mm
 * - SECONDS → yyyy-MM-dd HH:mm:ss
 * 这套格式同时被 [TextParser.parseTime] 反向解析，保证存储与解析一致、可回合。
 */
fun formatDateTime(ms: Long?, precision: TimePrecision): String {
    if (ms == null) return ""
    val fmt = when (precision) {
        TimePrecision.DATE -> "yyyy-MM-dd"
        TimePrecision.MINUTE -> "yyyy-MM-dd HH:mm"
        TimePrecision.SECONDS -> "yyyy-MM-dd HH:mm:ss"
    }
    return SimpleDateFormat(fmt, Locale.CHINA).format(Date(ms))
}

/**
 * 「修改卡片」的纯逻辑，不依赖 Android，可在 JVM 上直接回归验证。
 *
 * 设计约束（避免编辑一次就把原有信息改坏）：
 *  1. 只改「类型 / 标题 / 字段 / 到期时间」四项；
 *     id、status、done、createdAt、doneAt、snoozeUntil、endAt、showMode、themeId 一律原样保留。
 *     否则把「已完成」的卡片改成未完成、把创建时间刷新，都会让记录页和排序错乱。
 *  2. 到期日输入框只有 yyyy-MM-dd 精度，若用户没动过它，保存时必须沿用原始毫秒时间戳，
 *     不然回显再保存会把原来的 23:53 静默改成 09:00。
 *  3. 用户主动清空输入框 → 长期有效（startAt = null）；主动改了 → 按新日期解析。
 */
object CardEdit {

    /** 回显到「到期日 yyyy-MM-dd」输入框；null（长期有效）回显为空 */
    fun formatDue(ms: Long?): String =
        if (ms == null) "" else SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(Date(ms))

    /** 解析 yyyy-MM-dd / yyyy/MM/dd，非法输入按「留空」处理；统一取当天 09:00 */
    fun parseDue(text: String): Long? {
        val s = text.trim()
        if (s.isBlank()) return null
        val p = s.split("-", "/")
        if (p.size != 3) return null
        val y = p[0].toIntOrNull() ?: return null
        val m = p[1].toIntOrNull() ?: return null
        val d = p[2].toIntOrNull() ?: return null
        // 不做 Calendar 的宽松归一化：2026-13-45 这类输入直接判非法，而不是悄悄变成明年
        if (m !in 1..12 || d !in 1..31) return null
        return runCatching {
            Calendar.getInstance().apply {
                clear()
                set(y, m - 1, d, 9, 0, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
        }.getOrNull()
    }

    /**
     * 决定保存后的到期时间：
     * - 输入框没被改动 → 原样返回（保留原始时分秒）
     * - 改了 → 按新日期解析
     * - 清空 → null（长期有效）
     */
    fun resolveStartAt(originalStartAt: Long?, dueText: String, initialDueText: String): Long? =
        if (dueText.trim() == initialDueText.trim()) originalStartAt else parseDue(dueText)

    /** 只覆盖可编辑的四项，其余字段由 data class 的 copy 原样带过去 */
    fun build(
        original: Card,
        kind: CardKind,
        title: String,
        fields: Map<String, String>,
        startAt: Long?
    ): Card = original.copy(
        kind = kind,
        title = title,
        fields = fields,
        startAt = startAt
    )

    /**
     * 新建卡片的时间来源优先级（2026-11-12 修复）。
     * 历史 bug：识别时推断的 pickedTime 被排在用户「手动选的时间字段」前面，
     * 导致用户用选择器挑好精确到秒的「目标时间」后保存，startAt 仍用识别时的旧值，倒计时全错。
     *
     * 固定契约：**到期日 > 时间字段 > 识别兜底**。
     *  - 到期日(dueMs)：用户明确设定的归属日期，最高优先，绝不被识别碎片覆盖；
     *  - 时间字段(fieldMs)：用户用选择器/识别填入的本类核心时刻，可能精确到秒；
     *  - 识别兜底(pickedMs)：仅当上面都为空时才用。
     * 三者皆空 → null（长期有效）。
     */
    fun newStartAt(dueMs: Long?, fieldMs: Long?, pickedMs: Long?): Long? =
        dueMs ?: fieldMs ?: pickedMs

    /**
     * 编辑保存后的 startAt 决策（2026-11-12 修复）。
     * 历史 bug：编辑态完全忽略「时间字段」的改动，用户在修改页重选了目标时间/发车时间，
     * 保存后 startAt 不变，倒计时/发车时间显示的还是旧值。
     *
     * 规则：
     *  1. 用户明确改了本类时间字段（相对载入时的值发生变化）且能解析 → 采用新时间（含秒）；
     *  2. 否则沿用 [resolveStartAt]（按到期日是否改动，决定保留原始时间戳 / 新日期 09:00 / 长期有效）。
     */
    fun editStartAt(
        original: Long?,
        dueText: String,
        initialDueText: String,
        timeFieldMs: Long?,
        timeFieldChanged: Boolean
    ): Long? =
        if (timeFieldChanged && timeFieldMs != null) timeFieldMs
        else resolveStartAt(original, dueText, initialDueText)

    /**
     * 卡片标题推导（纯逻辑，便于 JVM 回归）。
     * 固定契约：优先取本类语义字段 → 未命中时用可读的类型默认名 → 乘车·航班退到第一个
     * 「非时间字段」；**任何情况下都不把时间字段的值当标题**。
     *
     * 快递类单独处理：左上角标题显示「快递公司名称」（中通快递 / 极兔速递…），识别不到时
     * 显示类型名「快递」，**不回退到取件码**（取件码在票券主视觉区已有，重复占位看不出哪家快递）。
     */
    fun deriveTitle(kind: CardKind, filled: Map<String, String>): String {
        val fallback = filled.entries.firstOrNull { !Card.isTimeField(it.key) }?.value
            ?: Card.LABELS[kind] ?: "卡片"
        return when (kind) {
            CardKind.PARCEL -> filled["快递公司"]?.takeIf { it.isNotBlank() }
                ?: (Card.LABELS[CardKind.PARCEL] ?: "快递")
            CardKind.TRAIN -> filled["车次"] ?: fallback
            CardKind.FLIGHT -> filled["航班号"] ?: fallback
            CardKind.MEAL -> filled["店铺"] ?: "取餐"
            CardKind.QUEUE -> filled["事项"] ?: "排队"
            CardKind.PARKING -> filled["车位/区域"] ?: "停车"
            CardKind.MOVIE -> filled["片名"] ?: "电影"
            CardKind.CONCERT -> filled["名称"] ?: "演出"
            CardKind.MATCH -> filled["对阵"] ?: "赛事"
            CardKind.REMINDER -> filled["备注"]?.take(12) ?: "提醒"
            CardKind.CHECKIN -> filled["地点"] ?: "签到"
            CardKind.DATE -> filled["对象"] ?: "约会"
            CardKind.ANNIVERSARY -> filled["对象"] ?: "纪念日"
            CardKind.VACCINE -> filled["疫苗名"] ?: filled["剂次"] ?: "疫苗"
            CardKind.SHOPPING -> filled["商品"] ?: "购物"
            CardKind.CREDIT -> filled["银行"] ?: "信用卡还款"
        }
    }
}
