@file:JvmName("CourierTest")
package test

import com.example.memonow.extraction.CourierParser
import com.example.memonow.extraction.SmartParser
import com.example.memonow.extraction.TextParser
import com.example.memonow.intake.EntityExtractor
import com.example.memonow.intake.OcrTextCleaner
import com.example.memonow.model.Card
import com.example.memonow.model.CardEdit
import com.example.memonow.model.CardKind
import kotlinx.coroutines.runBlocking

/**
 * 2026-11-13 新增回归锁：取件卡片左上角标题由「重复显示取件码」改为「快递公司名称」。
 *
 * 覆盖：
 *  A 用户 5 张真实快递短信逐张核对公司名；
 *  B 主流快递 / 物流品牌与简写、EMS、代收点兜底；
 *  C 多公司共存时的上下文优先级（包裹承运方 > 短信抬头 > 地址里的取件点名）；
 *  D 不误判（中通路 / 非快递文本 / 整屏乱码 OCR / 只有「快递公司」四字）；
 *  E 标题契约（公司名当标题、识别不到显示「快递」、其余 15 类标题不变）；
 *  F 短信 / OCR / 自动草稿三条链路都拿到同一个字段，且不破坏 startAt 推导；
 *  G OCR 折行 / 错字容错。
 */
object CourierTest {
    private var pass = 0
    private var fail = 0

    private fun check(name: String, ok: Boolean, detail: String = "") {
        if (ok) {
            pass++; println("  [OK] $name")
        } else {
            fail++; println("  [FAIL] $name  $detail")
        }
    }

    private fun c(t: String) = CourierParser.courierOf(t)
    private fun f(t: String) = TextParser.parse(CardKind.PARCEL, t)["快递公司"].orEmpty()

    @JvmStatic
    fun main(args: Array<String>) {
        println("===== A. 用户 5 张真实快递短信：公司名逐张核对 =====")
        val sms = listOf(
            "【兔喜生活】您的包裹已到达临江安平义和店，取件码为081102，地址:安平县义和镇中通快递" to "中通快递",
            "【极兔速递】凭3-3-2457到义和镇大街005号取尾号6722包裹" to "极兔速递",
            "【欢猫驿站】您的韵达快递包裹已到粮所极兔快递上来15米，煌中煌超市下来15米，请凭03-29373取件" to "韵达快递",
            "【多多代收点】凭5-5-2302到义和邮政快递取尾号3588包裹" to "中国邮政",
            "【申通快递】请凭M-1-4093到长乐街路村委会斜对面申通快递取您的快递，详询代收驿站" to "申通快递"
        )
        for ((t, expect) in sms) {
            val got = c(t)
            check("「${t.take(12)}…」→ $expect", got == expect, "实际「$got」")
            check("  同一条走 TextParser 也拿到 $expect", f(t) == expect, "实际「${f(t)}」")
        }

        println()
        println("===== B. 主流快递 / 物流品牌与简写 =====")
        val brands = listOf(
            "【中通快递】您的快递已到，取件码 1234" to "中通快递",
            "【申通快递】提醒您及时取件" to "申通快递",
            "【圆通速递】您的包裹已到，取件码 1234" to "圆通速递",
            "您的韵达快递包裹已到，取件码 1234" to "韵达快递",
            "【顺丰速运】快件已到，取件码 1234" to "顺丰速运",
            "【极兔快递】凭 1-2-3456 取件" to "极兔速递",
            "【EMS】您的包裹已到，取件码 1234" to "中国邮政",
            "【京东物流】您的包裹已到，取件码 1234" to "京东物流",
            "【德邦快递】您的包裹已到，取件码 1234" to "德邦快递",
            "【百世快递】您的包裹已到，取件码 1234" to "百世快递",
            "【天天快递】您的包裹已到，取件码 1234" to "天天快递",
            "【跨越速运】您的包裹已到，取件码 1234" to "跨越速运",
            "【安能物流】您的包裹已到，取件码 1234" to "安能物流",
            "【宅急送】您的包裹已到，取件码 1234" to "宅急送",
            "【速尔快递】您的包裹已到，取件码 1234" to "速尔快递",
            "【丹鸟】您的包裹已到，取件码 1234" to "丹鸟",
            "您的中通包裹已到，取件码 1234" to "中通快递",
            "请到圆通快递取件，取件码 1234" to "圆通速递",
            "凭 1234 到汇通快运取件" to "百世快递"
        )
        for ((t, expect) in brands) check("「${t.take(14)}」→ $expect", c(t) == expect, "实际「${c(t)}」")

        println("----- B2. 代收点 / 快递柜：找不到承运公司时才兜底 -----")
        check("只有丰巢 → 丰巢", c("【丰巢】您的取件码 1234，请到丰巢柜取件") == "丰巢")
        check("只有菜鸟驿站 → 菜鸟驿站", c("【菜鸟驿站】您的取件码 1234，请到 3 号楼领取") == "菜鸟驿站")

        println()
        println("===== C. 多公司共存：包裹承运方 > 抬头 > 地址里的取件点名 =====")
        check("代收点抬头【菜鸟驿站】+ 正文「中通包裹」→ 中通快递",
            c("【菜鸟驿站】您的中通包裹已到北京市朝阳区三三大道2栋102室店,请20:00前凭1-3-9884取件") == "中通快递",
            "实际「${c("【菜鸟驿站】您的中通包裹已到北京市朝阳区三三大道2栋102室店,请20:00前凭1-3-9884取件")}」")
        check("「圆通快递包裹」压过地址里的取件点名",
            c("【妈妈驿站】取货码1-3-4311,您有圆通快递包裹,已到新世界君颐华庭自然素问超市") == "圆通速递")
        check("抬头【申通快递】压过「妈妈驿站」",
            c("【申通快递】您有一票生鲜尊享件运单3535,已放恒大华府妈妈驿站,取件码4-3-8-7请及时取件") == "申通快递")
        check("抬头【兔喜生活】不是公司，取地址里的中通",
            c("【兔喜生活】请凭484872至银海北极星菜鸟驿站3号兔喜快递柜取件，取件码484872") != "兔喜生活")

        println()
        println("===== D. 不误判 =====")
        check("「中通路」是地名不是中通快递", c("快递请送到中通路15号，取件码 1234").isEmpty(),
            "实际「${c("快递请送到中通路15号，取件码 1234")}」")
        check("普通文本不产公司名", c("记得买牛奶，明天带伞").isEmpty())
        check("邮政储蓄不产公司名", c("去邮政储蓄银行取钱").isEmpty())
        check("只出现「快递公司」四个字不产公司名", c("快递公司提醒您按时取件").isEmpty(),
            "实际「${c("快递公司提醒您按时取件")}」")
        val ocrNoise = listOf(
            "22:13", "个", "0 首 白 1742", "3.9W", "bái sǒng wàng diàn", "+",
            "【免套笙活1卷者省蕙色對送圭林", "1.04A", "x 江 sheng huó",
            "址: 百買慾密附馆", "用演中選筷递", "5G", "5G", "all 令 固", "1"
        ).joinToString("\n")
        check("整屏乱码 OCR 不造假公司名", c(OcrTextCleaner.clean(ocrNoise)).isEmpty(),
            "实际「${c(OcrTextCleaner.clean(ocrNoise))}」")
        check("整屏乱码 OCR 的 PARCEL 字段仍全空", TextParser.parse(CardKind.PARCEL, ocrNoise).isEmpty(),
            "实际 ${TextParser.parse(CardKind.PARCEL, ocrNoise)}")

        println()
        println("===== E. 标题契约：左上角不再重复取件码 =====")
        check("有公司名 → 标题就是公司名",
            CardEdit.deriveTitle(CardKind.PARCEL, mapOf("取件码" to "291002", "快递公司" to "中通快递")) == "中通快递")
        check("标题不含取件码 291002",
            !CardEdit.deriveTitle(CardKind.PARCEL, mapOf("取件码" to "291002", "快递公司" to "中通快递")).contains("291002"))
        check("识别不到公司名 → 显示「快递」，绝不回退取件码",
            CardEdit.deriveTitle(CardKind.PARCEL, mapOf("取件码" to "71404", "有效期" to "2026-11-12 21:30")) == "快递",
            "实际「${CardEdit.deriveTitle(CardKind.PARCEL, mapOf("取件码" to "71404"))}」")
        check("空字段表 → 显示「快递」", CardEdit.deriveTitle(CardKind.PARCEL, emptyMap()) == "快递")
        check("TRAIN 标题不变（车次）",
            CardEdit.deriveTitle(CardKind.TRAIN, mapOf("车次" to "G1234")) == "G1234")
        check("MEAL 标题不变（取餐）",
            CardEdit.deriveTitle(CardKind.MEAL, mapOf("取餐号" to "A123")) == "取餐")
        check("其余 15 类标题仍非空且不含时间串",
            CardKind.values().filter { it != CardKind.PARCEL }.all {
                val labels = Card.FIELD_LABELS[it].orEmpty()
                val tl = labels.firstOrNull { Card.isTimeField(it) }
                val filled = if (tl != null) mapOf(tl to "2026-11-12 21:30") else mapOf(labels.first() to "测试值")
                val title = CardEdit.deriveTitle(it, filled)
                title.isNotBlank() && !Regex("\\d{4}-\\d{1,2}-\\d{1,2}|\\d{1,2}:\\d{2}").containsMatchIn(title)
            })

        println()
        println("===== F. 短信 / OCR / 草稿三条链路一致，且不破坏 startAt =====")
        val one = "【极兔速递】凭3-3-2457到义和镇大街005号取尾号6722包裹"
        check("parse / parseStrict / CourierParser 三处一致",
            f(one) == TextParser.parseStrict(CardKind.PARCEL, one)["快递公司"] &&
                f(one) == CourierParser.courierOf(one))
        check("SmartParser.regexOnly 也带出快递公司",
            SmartParser(EntityExtractor()).regexOnly(one, CardKind.PARCEL).fields["快递公司"] == "极兔速递")
        check("SmartParser.smart 也带出快递公司",
            runBlocking { SmartParser(EntityExtractor()).smart(one, CardKind.PARCEL).fields["快递公司"] } == "极兔速递")
        check("PARCEL 字段表新增「快递公司」", "快递公司" in (Card.FIELD_LABELS[CardKind.PARCEL] ?: emptyList()))
        check("取件类的时间字段仍是「有效期」（startAt 推导不受影响）",
            Card.timeFieldOf(CardKind.PARCEL) == "有效期")
        check("取件码仍是 3-3-2457（新字段不影响原有识别）",
            TextParser.parse(CardKind.PARCEL, one)["取件码"] == "3-3-2457")
        check("地址仍是 义和镇大街005号",
            TextParser.parse(CardKind.PARCEL, one)["地址"] == "义和镇大街005号")
        check("非取件类不会冒出「快递公司」字段",
            "快递公司" !in TextParser.parse(CardKind.TRAIN, "G1234 北京南 → 上海虹桥"))

        println()
        println("===== G. OCR 折行 / 错字容错 =====")
        check("公司名被 OCR 折行拆开仍可识别（短词兜底）",
            c("【极兔速\n递】凭3-3-2457到义和镇大街005号取尾号6722包裹") == "极兔速递",
            "实际「${c("【极兔速\n递】凭3-3-2457到义和镇大街005号取尾号6722包裹")}」")
        check("OCR 把公司名彻底认错 → 留空，不猜",
            c("【免套笙活】取件码 1234，用演中選筷递").isEmpty(),
            "实际「${c("【免套笙活】取件码 1234，用演中選筷递")}」")

        println()
        println("========== 快递公司 → 卡片标题 汇总: OK=$pass FAIL=$fail / ${pass + fail} ==========")
        if (fail > 0) kotlin.system.exitProcess(1)
    }
}
