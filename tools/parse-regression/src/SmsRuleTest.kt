package test

import com.example.memonow.extraction.TextParser
import com.example.memonow.intake.SmsIntake
import com.example.memonow.model.CardKind

/**
 * 2026-11-13 短信实时识别 / 规则扩容回归。
 * 覆盖：关键词表扩容、多取件码、柜号格口与中文数字归一化、忽略词、
 * 直接入库条件、去重键、以及既有假码防护不回退。
 */
object SmsRuleTest {
    private var ok = 0
    private var fail = 0

    private fun check(name: String, cond: Boolean, detail: String = "") {
        if (cond) { ok++; println("  [OK] $name") }
        else { fail++; println("  [FAIL] $name :: $detail") }
    }

    private fun field(t: String, f: String): String =
        TextParser.parseStrict(CardKind.PARCEL, t)[f].orEmpty()

    private val REAL_SMS = listOf(
        "【兔喜生活】您的包裹已到达临江安平义和店，取件码为081102，地址:安平县义和镇中通快递" to "中通快递",
        "【极兔速递】凭3-3-2457到义和镇大街005号取尾号6722包裹" to "极兔速递",
        "【欢猫驿站】您的韵达快递包裹已到粮所极兔快递上来15米，煌中煌超市下来15米，请凭03-29373取件" to "韵达快递",
        "【多多代收点】凭5-5-2302到义和邮政快递取尾号3588包裹" to "中国邮政",
        "【申通快递】请凭M-1-4093到长乐街路村委会斜对面申通快递取您的快递，详询代收驿站" to "申通快递"
    )

    @JvmStatic
    fun main(args: Array<String>) {
        println("===== A. 取件码引导词扩容（借鉴 Parcel 关键词表，排除运单类词） =====")
        val expanded = listOf(
            "【申通快递】您的签收码 12345，请到阳光小区3号楼取件" to "12345",
            "【中通快递】操作码 8-3-2105，地址:安平县义和镇中通快递" to "8-3-2105",
            "【圆通速递】提货编号 TY2026，地址:菜鸟驿站东门" to "TY2026",
            "【韵达快递】收货编码 AB-12，地址:妈妈驿站" to "AB-12",
            "【极兔速递】取件编码 3-3-2457，地址:义和镇大街005号" to "3-3-2457",
            "【順豐速運】取件編號 A-1-617，地址:豐巢櫃" to "A-1-617",
            "【快遞】提貨號碼 5521，地址:陽光小區" to "5521",
            "【快递】货品码 7788，地址:阳光小区" to "7788",
            "【中通快递】请用 70144 到妈妈驿站取件" to "70144"
        )
        expanded.forEachIndexed { i, (t, expected) ->
            val actual = field(t, "取件码")
            check("扩容词 ${i + 1} → $expected", actual == expected, "实际「$actual」")
        }

        println("===== B. 一条短信多个取件码 =====")
        val multi = listOf(
            "【中通快递】取件码 081102、081103，地址:安平县义和镇中通快递" to "081102, 081103",
            "【中通快递】取件码为081102,081103 地址:菜鸟驿站" to "081102, 081103",
            "【极兔速递】凭3-3-2457、5-5-2302到义和镇大街005号取尾号6722包裹" to "3-3-2457, 5-5-2302",
            "【中通快递】取件码 081102、081102，地址:菜鸟驿站" to "081102"
        )
        multi.forEachIndexed { i, (t, expected) ->
            val actual = field(t, "取件码")
            check("多码 ${i + 1} → $expected", actual == expected, "实际「$actual」")
        }
        check("单码不受多码逻辑影响",
            field("取件码为081102，地址:安平县义和镇中通快递", "取件码") == "081102")

        println("===== B2. 括号包裹取件码 / 已存放至 地址（2026-11-17 拼多多通知实测） =====")
        val pdd = "您的商品已存放至义和服务站代收点,请凭取件码(6-6-5164)及时取件,今日共3个快递待取。商品待取件提醒"
        check("括号取件码 (6-6-5164) → 6-6-5164", field(pdd, "取件码") == "6-6-5164", field(pdd, "取件码"))
        check("全角括号取件码", field("取件码（081102），地址:义和镇", "取件码") == "081102", field("取件码（081102），地址:义和镇", "取件码"))
        check("凭+括号取件码", field("请凭(5-5-2302)到义和镇取件", "取件码") == "5-5-2302", field("请凭(5-5-2302)到义和镇取件", "取件码"))
        check("已存放至 → 地址=义和服务站代收点", field(pdd, "地址") == "义和服务站代收点", field(pdd, "地址"))

        println("===== C. 运单号 / 手机号尾号仍被排除（不照搬 Parcel 的宽松正则） =====")
        check("运单码不被当取件码",
            field("【顺丰】运单码 SF1234567890，取件码 1234，地址:丰巢柜", "取件码") == "1234",
            field("【顺丰】运单码 SF1234567890，取件码 1234，地址:丰巢柜", "取件码"))
        check("快件编号不被当取件码",
            field("【中通】快件编号 1234567890123，取件码 5678，地址:菜鸟驿站", "取件码") == "5678")
        val tail = field("凭5-5-2302到义和邮政快递取尾号3588包裹", "取件码")
        check("取尾号3588 不是取件码", tail == "5-5-2302" && !tail.contains("3588"), "实际「$tail」")

        println("===== D. 柜号 / 格口 / 中文数字归一化 =====")
        check("4号柜23-32格口 追加到地址",
            field("【中通快递】取件码 1234，地址:阳光小区3号楼，4号柜23-32格口", "地址")
                .contains("4号柜23-32格口"))
        check("四号柜 → 4号柜",
            field("【中通快递】取件码 1234，地址:阳光小区，四号柜23-32格口", "地址")
                .contains("4号柜23-32格口"))
        check("十五号柜 → 15号柜",
            field("【中通快递】取件码 1234，地址:丰巢，十五号柜领取A11", "地址")
                .contains("15号柜"))
        check("格口在前写法 格口：23-32",
            field("【中通快递】取件码 1234，地址:丰巢，格口：23-32，7号柜", "地址")
                .contains("23-32格口"))
        val unit = field("【中通快递】取件码 1234，地址:丰巢，7号柜36小时免费", "地址")
        check("7号柜36小时免费 不造假格口", unit.contains("7号柜") && !unit.contains("36格口"), "实际「$unit」")
        check("地址读不出时不凭柜号造地址",
            field("取件码 1234，7号柜23-32格口", "地址").isEmpty(),
            field("取件码 1234，7号柜23-32格口", "地址"))

        println("===== E. 忽略词 =====")
        check("验证码短信被忽略", SmsIntake.shouldIgnore("您的验证码是 123456，请勿泄露"))
        check("退订营销短信被忽略", SmsIntake.shouldIgnore("回复TD退订，取件码 1234"))
        check("已签收状态通知被忽略", SmsIntake.shouldIgnore("您的快件已签收，如有疑问请联系"))
        check("真实快递短信不被忽略", !SmsIntake.shouldIgnore(REAL_SMS[0].first))
        check("忽略词短信不会直接入库", SmsIntake.parse("您的验证码是 123456，请勿泄露") == null)

        println("===== F. 短信直接入库条件（5 张真实短信 → 卡片） =====")
        REAL_SMS.forEachIndexed { i, (t, company) ->
            val card = SmsIntake.parse(t)
            check("真实短信 ${i + 1} 生成卡片", card != null, "返回 null")
            check("真实短信 ${i + 1} 标题=$company", card?.title == company, "实际「${card?.title}」")
            check("真实短信 ${i + 1} 有取件码", !card?.fields?.get("取件码").isNullOrBlank())
            check("真实短信 ${i + 1} 是取件类", card?.kind == CardKind.PARCEL)
        }
        check("只有公司名没有码 → 不入库", SmsIntake.parse("【中通快递】快递公司提醒您按时取件") == null)
        check("已发出物流状态 → 不入库", SmsIntake.parse("【中通快递】您的快递已发出，请注意查收") == null)
        check("非取件类 → 不入库", SmsIntake.parse("G1234次列车 08:00 发车，检票口 A12") == null)
        check("内容太短 → 不入库", SmsIntake.parse("取件") == null)

        println("===== G. 去重键（同码 + 同址 + 同日） =====")
        val now = System.currentTimeMillis()
        val f1 = mapOf("取件码" to "1234", "地址" to "X")
        check("同码同址同日 → 同一键", SmsIntake.dedupeKey(f1, now) == SmsIntake.dedupeKey(f1, now + 60_000L))
        check("不同码 → 不同键", SmsIntake.dedupeKey(f1, now) != SmsIntake.dedupeKey(mapOf("取件码" to "5678", "地址" to "X"), now))
        check("不同地址 → 不同键", SmsIntake.dedupeKey(f1, now) != SmsIntake.dedupeKey(mapOf("取件码" to "1234", "地址" to "Y"), now))
        check("跨两天 → 不同键", SmsIntake.dedupeKey(f1, now) != SmsIntake.dedupeKey(f1, now + 2 * 24 * 3600 * 1000L))
        check("sameDay 同日", SmsIntake.sameDay(now, now + 60_000L))
        check("sameDay 跨日", !SmsIntake.sameDay(now, now + 2 * 24 * 3600 * 1000L))

        println("===== H. 通知栏同文去重（双键：正文 / 取件码） =====")
        val body = "【中通快递】取件码 081102，地址:义和镇中通快递"
        SmsIntake.markHandled(body, "081102")
        check("完整正文命中", SmsIntake.isHandled(body))
        check("通知栏截断正文靠取件码命中", SmsIntake.isHandled("取件码 081102"))
        check("不同取件码不误判", !SmsIntake.isHandled("取件码 5678"))

        println("===== I. 既有假码防护 / 真实短信字段不回退 =====")
        val noise = listOf(
            "22:13", "个", "0 首 白 1742", "3.9W", "bái sǒng wàng diàn", "+",
            "【免套笙活1卷者省蕙色對送圭林", "1.04A", "x 江 sheng huó",
            "址: 百買慾密附馆", "用演中選筷递", "5G", "all 令 固", "1", "3.9W"
        ).joinToString("\n")
        check("整屏乱码 OCR 不会直接入库", SmsIntake.parse(noise) == null)
        check("整屏乱码里不出现假码 17423", !TextParser.parseStrict(CardKind.PARCEL, noise).values.any { it.contains("17423") })
        check("裸数字不再被猜成取件码", field("快递通知 1742 3.9W 5G", "取件码").isEmpty())
        check("中通短信地址不变", field(REAL_SMS[0].first, "地址") == "安平县义和镇中通快递")
        check("韵达短信地址完整保留",
            field(REAL_SMS[2].first, "地址") == "粮所极兔快递上来15米，煌中煌超市下来15米",
            field(REAL_SMS[2].first, "地址"))

        println("===== J. 系统短信通知兜底直入库（国产 ROM 拦截静态广播时） =====")
        val smsNotify = "+8613800000000：【极兔速递】凭1-1-4369到义和镇大街005号取尾号4304包裹"
        val smsCard = SmsIntake.parse(smsNotify)
        check("带发件人号码前缀的短信通知可直入库", smsCard != null)
        check("取件码不受号码前缀干扰", smsCard?.fields?.get("取件码") == "1-1-4369",
            smsCard?.fields?.get("取件码").orEmpty())
        check("地址不受号码前缀干扰", smsCard?.fields?.get("地址") == "义和镇大街005号",
            smsCard?.fields?.get("地址").orEmpty())
        check("快递公司正确", smsCard?.fields?.get("快递公司") == "极兔速递")
        check("第三方无取件码快递推送仍走草稿", SmsIntake.parse("您的快递已存放至义和服务站代收点，今日共1个快递待取。快递待取件提醒") == null)
        check("验证码短信不误入库", SmsIntake.parse("【某平台】您的验证码为123456，5分钟内有效") == null)

        println("========== 短信实时识别 / 规则扩容 / 去重汇总: OK=$ok FAIL=$fail / ${ok + fail} ==========")
        if (fail > 0) throw AssertionError("SmsRuleTest 有 $fail 项失败")
    }
}
