package com.example.memonow.model

import java.util.Calendar

/**
 * 三页分区规则（三页互斥、不重复）：
 * - 今天：到期日在今天、或长期有效（无到期时间）的未完成卡片，按日期自动归集
 * - 事项：其余所有未完成卡片（未来的、已延后的、已过期的）
 * - 记录：仅已完成（已登机 / 已上车 / 已取件…）
 *
 * 已延后属于「未完成」，按规则留在「事项」，既不进「今天」也不进「记录」。
 * 未来卡片到了当天，[isToday] 自然变为 true，无需手动搬动，会自动出现在「今天」。
 */
fun Card.isActive(): Boolean = status != CardStatus.DONE

/** 是否属于「今天」：按当前日期实时计算，跨天自动生效 */
fun Card.isToday(now: Long = System.currentTimeMillis()): Boolean {
    if (!isActive()) return false
    if (status == CardStatus.SNOOZED) return false
    val due = startAt ?: return true // 长期有效：一直算「今天」
    return isSameDay(due, now)
}

fun Card.isInItems(now: Long = System.currentTimeMillis()): Boolean =
    isActive() && !isToday(now)

fun Card.isInRecords(): Boolean = status == CardStatus.DONE

fun isSameDay(a: Long, b: Long): Boolean {
    val ca = Calendar.getInstance().apply { timeInMillis = a }
    val cb = Calendar.getInstance().apply { timeInMillis = b }
    return ca.get(Calendar.YEAR) == cb.get(Calendar.YEAR) &&
        ca.get(Calendar.DAY_OF_YEAR) == cb.get(Calendar.DAY_OF_YEAR)
}

private fun startOfDay(ts: Long): Long = Calendar.getInstance().apply {
    timeInMillis = ts
    set(Calendar.HOUR_OF_DAY, 0)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
}.timeInMillis

/** 「事项」页显示的日期标签，让未到今天的事项一眼可辨 */
fun Card.dueLabel(now: Long = System.currentTimeMillis()): String {
    if (isInRecords()) return "已完成"
    if (status == CardStatus.SNOOZED) return "已延后 · 仍在事项里"
    val due = startAt ?: return "长期有效 · 一直留在今天"
    val c = Calendar.getInstance().apply { timeInMillis = due }
    val diff = ((startOfDay(due) - startOfDay(now)) / 86_400_000L).toInt()
    val hm = String.format("%02d:%02d", c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE))
    val md = "${c.get(Calendar.MONTH) + 1}月${c.get(Calendar.DAY_OF_MONTH)}日"
    return when {
        diff == 0 -> "今天 $hm"
        diff == 1 -> "明天 $hm · 到期自动进今天"
        diff > 1 -> "$md $hm · 到期自动进今天"
        else -> "已过期 · $md"
    }
}
