@file:JvmName("EditTest")
package test

import com.example.memonow.model.Card
import com.example.memonow.model.CardEdit
import com.example.memonow.model.CardKind
import com.example.memonow.model.CardStatus
import com.example.memonow.model.ShowMode
import java.util.Calendar

/**
 * 「修改卡片」语义回归：验证编辑不会改坏原有信息。
 * 重点覆盖两个真实风险：
 *  1. 已完成 / 已延后 / 主题 / 展示模式 / 创建时间被重置；
 *  2. 到期日输入框只有日期精度，回显再保存把原来的 23:53 静默改成 09:00。
 */
fun main() {
    var pass = 0
    var fail = 0
    fun check(name: String, cond: Boolean, detail: String) {
        if (cond) { pass++; println("[OK  ] $name") }
        else { fail++; println("[FAIL] $name → $detail") }
    }

    println("========== 修改卡片：只改可编辑项，其余原样保留 ==========")
    val at = { y: Int, m: Int, d: Int, h: Int, min: Int ->
        Calendar.getInstance().apply {
            clear()
            set(y, m - 1, d, h, min, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }
    val due = at(2026, 11, 12, 23, 53) // 带具体时分，专门用来抓「被改成 09:00」

    val original = Card(
        id = 42L,
        kind = CardKind.PARCEL,
        title = "旧标题",
        fields = mapOf("取件码" to "081102", "地址" to "错误地址", "有效期" to "长期"),
        startAt = due,
        endAt = due + 3_600_000L,
        showMode = ShowMode.NOW,
        themeId = "forest",
        createdAt = 1_000_000L,
        done = true,
        status = CardStatus.DONE,
        doneAt = 2_000_000L,
        snoozeUntil = 3_000_000L,
        today = false
    )

    val initialDueText = CardEdit.formatDue(original.startAt)
    check("到期日回显 yyyy-MM-dd", initialDueText == "2026-11-12", initialDueText)
    check("长期有效回显为空", CardEdit.formatDue(null) == "", CardEdit.formatDue(null))

    // 1) 用户没动到期日 → 必须原样保留（含 23:53）
    val unchanged = CardEdit.resolveStartAt(original.startAt, initialDueText, initialDueText)
    check("未改到期日保留原始时间戳", unchanged == due, "$unchanged vs $due")

    val edited = CardEdit.build(
        original = original,
        kind = CardKind.PARCEL,
        title = "081102",
        fields = mapOf("取件码" to "081102", "地址" to "安平县义和镇中通快递"),
        startAt = unchanged
    )
    check("保留 id", edited.id == 42L, "${edited.id}")
    check("保留 status=DONE", edited.status == CardStatus.DONE, "${edited.status}")
    check("保留 done", edited.done, "${edited.done}")
    check("保留 doneAt", edited.doneAt == 2_000_000L, "${edited.doneAt}")
    check("保留 createdAt", edited.createdAt == 1_000_000L, "${edited.createdAt}")
    check("保留 snoozeUntil", edited.snoozeUntil == 3_000_000L, "${edited.snoozeUntil}")
    check("保留 endAt", edited.endAt == due + 3_600_000L, "${edited.endAt}")
    check("保留 showMode", edited.showMode == ShowMode.NOW, "${edited.showMode}")
    check("保留 themeId", edited.themeId == "forest", edited.themeId)
    check("保留 today", !edited.today, "${edited.today}")
    check("标题按新值更新", edited.title == "081102", edited.title)
    check(
        "字段按新值更新（旧的空字段被丢弃）",
        edited.fields["地址"] == "安平县义和镇中通快递" && edited.fields["有效期"] == null,
        "${edited.fields}"
    )
    check("startAt 仍是 23:53", edited.startAt == due, "${edited.startAt}")

    // 2) 用户主动清空 → 长期有效
    val cleared = CardEdit.resolveStartAt(due, "", initialDueText)
    check("清空到期日 → null（长期有效）", cleared == null, "$cleared")

    // 3) 用户改了到期日 → 新日期当天 09:00
    val expected = at(2026, 12, 1, 9, 0)
    val changed = CardEdit.resolveStartAt(due, "2026-12-01", initialDueText)
    check("改到期日 → 新日期 09:00", changed == expected, "$changed vs $expected")
    check("斜杠日期可解析", CardEdit.parseDue("2026/12/01") == expected, "${CardEdit.parseDue("2026/12/01")}")
    check("回显值带空格仍视为未改动", CardEdit.resolveStartAt(due, " 2026-11-12 ", initialDueText) == due, "被误判为已改动")

    // 4) 非法输入按留空处理，不做静默归一化
    check("非法月日不产生时间", CardEdit.parseDue("2026-13-45") == null, "${CardEdit.parseDue("2026-13-45")}")
    check("缺段输入不产生时间", CardEdit.parseDue("2026-12") == null, "${CardEdit.parseDue("2026-12")}")
    check("空白按留空", CardEdit.parseDue("   ") == null, "${CardEdit.parseDue("   ")}")

    // 5) 改类型时，生命周期字段依旧不能丢
    val switched = CardEdit.build(original, CardKind.TRAIN, "G1234", mapOf("车次" to "G1234"), unchanged)
    check(
        "换类型仍保留 id / status / createdAt",
        switched.id == 42L && switched.status == CardStatus.DONE && switched.createdAt == 1_000_000L,
        "${switched.id}/${switched.status}/${switched.createdAt}"
    )
    check(
        "换类型更新 kind / title",
        switched.kind == CardKind.TRAIN && switched.title == "G1234",
        "${switched.kind}/${switched.title}"
    )

    println("\n========== 修改卡片语义汇总: OK=$pass FAIL=$fail / ${pass + fail} ==========")
    if (fail > 0) throw AssertionError("编辑语义测试有 $fail 项失败")
}
