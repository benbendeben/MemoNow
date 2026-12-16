package test

import com.example.memonow.model.Card
import com.example.memonow.model.CardEdit
import com.example.memonow.model.CardKind

/**
 * 16 类标题推导回归。
 *
 * 历史 bug：兜底值用 filled.values.first()，而 REMINDER / DATE 等类型的
 * 第一个（或唯一）字段恰好是时间字段，标题会变成 "2026-11-12 21:30" 这种时间串。
 * 这里覆盖「只填时间字段」这一最容易出错的场景，保证以后不会再退化。
 */
object TitleTest {
    private var ok = 0
    private var fail = 0

    private fun check(name: String, cond: Boolean) {
        if (cond) {
            ok++
            println("[OK  ] $name")
        } else {
            fail++
            println("[FAIL] $name")
        }
    }

    private val timeLike = Regex("\\d{4}-\\d{1,2}-\\d{1,2}|\\d{1,2}:\\d{2}")

    @JvmStatic
    fun main(args: Array<String>) {
        println("========== 1. 16 类：只填时间字段时标题不得是时间串 ==========")
        CardKind.values().forEach { kind ->
            val labels = Card.FIELD_LABELS[kind].orEmpty()
            val timeLabel = labels.firstOrNull { Card.isTimeField(it) }
            val filled = if (timeLabel != null)
                mapOf(timeLabel to "2026-11-12 21:30")
            else
                mapOf(labels.first() to "测试值")
            val title = CardEdit.deriveTitle(kind, filled)
            check("$kind 标题非空", title.isNotBlank())
            check("$kind 标题不含时间串（实际：$title）", !timeLike.containsMatchIn(title))
        }

        println()
        println("========== 2. 语义字段优先于兜底值 ==========")
        check(
            "TRAIN 取车次",
            CardEdit.deriveTitle(
                CardKind.TRAIN,
                mapOf("车次" to "G1234", "发车时间" to "2026-11-12 23:53")
            ) == "G1234"
        )
        // 契约变更：快递卡片左上角标题改为「快递公司名称」，不再重复取件码。
        // 详见 CourierTest；这里只锁「识别不到公司名时也不回退到取件码」。
        check(
            "PARCEL 无公司名 → 「快递」，不再重复取件码",
            CardEdit.deriveTitle(
                CardKind.PARCEL,
                mapOf("取件码" to "71404", "有效期" to "2026-11-12 21:30")
            ) == "快递"
        )
        check(
            "PARCEL 有公司名 → 公司名当标题",
            CardEdit.deriveTitle(
                CardKind.PARCEL,
                mapOf("取件码" to "71404", "快递公司" to "中通快递")
            ) == "中通快递"
        )
        check(
            "VACCINE 取疫苗名",
            CardEdit.deriveTitle(
                CardKind.VACCINE,
                mapOf("疫苗名" to "流感疫苗", "时间" to "2026-11-12 09:30")
            ) == "流感疫苗"
        )
        val queueTitle = CardEdit.deriveTitle(CardKind.QUEUE, mapOf("等待" to "约 12 分钟"))
        check(
            "QUEUE 只填等待 → 可读类型名（实际：$queueTitle）",
            queueTitle == "排队"
        )

        println()
        println("========== 3. 时间类字段绝不当标题 ==========")
        check(
            "REMINDER 只填时间 → 提醒",
            CardEdit.deriveTitle(CardKind.REMINDER, mapOf("时间" to "2026-11-12 21:30")) == "提醒"
        )
        check(
            "REMINDER 有备注 → 备注",
            CardEdit.deriveTitle(
                CardKind.REMINDER,
                mapOf("时间" to "2026-11-12 21:30", "备注" to "吃药提醒")
            ) == "吃药提醒"
        )

        println()
        println("========== 标题推导汇总: OK=$ok FAIL=$fail / ${ok + fail} ==========")
        if (fail > 0) System.exit(1)
    }
}
