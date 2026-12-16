@file:JvmName("IntegrationTest")
package test

import com.example.memonow.extraction.SmartParser
import com.example.memonow.extraction.TextParser
import com.example.memonow.intake.EntityExtractor
import com.example.memonow.model.Card
import com.example.memonow.model.CardKind
import kotlinx.coroutines.runBlocking

/** 验证：类型推断、用户选定类型锁定、双路补强不造字段、自动草稿严格模式 */
fun main() {
    val sp = SmartParser(EntityExtractor())
    var pass = 0; var fail = 0
    fun check(name: String, cond: Boolean, detail: String) {
        if (cond) { pass++; println("[OK  ] $name") }
        else { fail++; println("[FAIL] $name → $detail") }
    }

    println("========== 1. 16 类自动类型推断 ==========")
    val kindSamples = listOf(
        CardKind.TRAIN to "【12306】G1023 北京南 → 上海虹桥 08:05 发车 检票口 A12",
        CardKind.FLIGHT to "航班 CA1501 首都机场T3 → 虹桥机场T2 14:30 起飞 登机口 C21",
        CardKind.PARCEL to "【兔喜生活】您有包裹已到达临江安平义和店，取件码为081102，地址:安平县义和镇中通快递",
        CardKind.MEAL to "【美团】取餐号 A203，商家：老乡鸡，地址:望京街10号",
        CardKind.QUEUE to "【银行叫号】当前号 A012，我的号 A035，预计等待 23 分钟",
        CardKind.MOVIE to "《流浪地球3》万达影城 3号厅，19:30 场次，8排12座",
        CardKind.CONCERT to "周杰伦演唱会，场馆 梅赛德斯奔驰文化中心，票档 ¥1280",
        CardKind.MATCH to "中超联赛 上海海港 vs 北京国安，场馆 浦东足球场",
        CardKind.PARKING to "【停车场】车位 B2-018，车牌 沪A12345，入口 西门",
        CardKind.SHOPPING to "【淘宝】订单 已发货：无线耳机，金额 ¥299.00，平台 淘宝",
        CardKind.REMINDER to "提醒：21:00 吃药，备注 饭后",
        CardKind.CHECKIN to "签到 地点:公司前台，时间 09:00",
        CardKind.CREDIT to "【招商银行】信用卡本期账单 ¥3580.50，还款日 2026-11-25",
        CardKind.ANNIVERSARY to "纪念日 对象:爱人，日期 2026-12-24",
        CardKind.DATE to "约会 对象:小李，地点:星巴克，时间 18:30",
        CardKind.VACCINE to "第2剂 新冠疫苗，接种点 城东社区卫生服务中心，时间 14:00"
    )
    for ((expect, text) in kindSamples) {
        val got = TextParser.detectKind(text)
        check("detectKind(${(Card.LABELS[expect])})", got == expect, "期望 $expect 实际 $got ｜ $text")
    }

    println("\n========== 2. 用户选定类型后不得被自动推断覆盖 ==========")
    // 用户手选「取件(PARCEL)」，却粘贴了一段带「航班」字样的文字：
    // 锁定后字段必须仍是 PARCEL 的三个字段，且类型保持 PARCEL。
    val tricky = "取件码 7788，地址:望京SOHO T3 座，您的航班信息已更新"
    val forced = sp.regexOnly(tricky, CardKind.PARCEL)
    check("forcedKind 保持 PARCEL", forced.kind == CardKind.PARCEL, "实际 ${forced.kind}")
    check("字段仍为取件类", forced.fields.keys.all { it in setOf("取件码", "地址", "有效期") },
        "实际字段 ${forced.fields.keys}")
    check("未混入航班号等外部字段", forced.fields.keys.none { it == "航班号" || it == "电话" },
        "实际字段 ${forced.fields.keys}")
    val auto = sp.regexOnly(tricky)
    println("      对照：未锁定时自动推断为 ${auto.kind}（说明锁定确实生效）")

    println("\n========== 3. 双路补强不越界造字段 ==========")
    val smartRes = runBlocking { sp.smart(tricky, CardKind.PARCEL) }
    val labels = Card.FIELD_LABELS[CardKind.PARCEL].orEmpty()
    check("smart() 不造不存在字段", smartRes.fields.keys.all { it in labels },
        "多出字段 ${smartRes.fields.keys - labels.toSet()}")
    check("smart() 类型保持", smartRes.kind == CardKind.PARCEL, "实际 ${smartRes.kind}")
    // 「信用卡还款提醒」这类信息极少的文本，补强也不能造出金额/日期
    val emptyText = "信用卡还款提醒"
    val emptyRes = runBlocking { sp.smart(emptyText, CardKind.CREDIT) }
    check("信息极少时不造值", emptyRes.fields.isEmpty(), "实际 ${emptyRes.fields}")

    println("\n========== 4. 用户实测样本端到端 ==========")
    val userText = "【兔喜生活】您有包裹已到达临江安平义和店，取件码为081102，地址:安平县义和镇中通快递"
    val userRes = sp.regexOnly(userText, CardKind.PARCEL)
    println("      填充结果: ${userRes.fields}")
    check("取件码", userRes.fields["取件码"] == "081102", "实际 ${userRes.fields["取件码"]}")
    check("地址取『地址:』后的值", userRes.fields["地址"] == "安平县义和镇中通快递", "实际 ${userRes.fields["地址"]}")
    check("有效期不再乱填", !userRes.fields.containsKey("有效期"), "实际 ${userRes.fields["有效期"]}")
    check("不含店名残片", userRes.fields.values.none { it.contains("临江安平义和店") }, "实际 ${userRes.fields}")

    println("\n========== 5. 自动草稿严格模式（parseStrict）==========")
    val strict = TextParser.parseStrict(CardKind.PARCEL, userText)
    // 2026-11-13 起取件类多一个「快递公司」字段（标题用），严格模式仍只出识别到的字段。
    check("严格模式只出识别到的字段", strict.keys == setOf("取件码", "快递公司", "地址"), "实际 ${strict.keys}")
    check("严格模式的快递公司 = 中通快递", strict["快递公司"] == "中通快递", "实际 ${strict["快递公司"]}")
    val noiseStrict = TextParser.parseStrict(CardKind.CREDIT, "信用卡还款提醒")
    check("无关文本不出硬字段", noiseStrict.isEmpty(), "实际 $noiseStrict")

    println("\n========== 6. 噪声压力测试：16 类 × 混杂无标签文本 ==========")
    // 品牌名 + 状态词 + 日期 + 金额 + 编号混在一起，但没有任何「字段:值」标签。
    // 引擎绝不能造值、不能塞标签词本身、不能把品牌名/状态描述当字段值。
    val noise = "【某某生活】您的包裹已到达城东服务站，2026-11-20 08:05，¥299.00，编号 889900，请凭码办理"
    val forbidden = setOf("今天", "今日", "待核对", "0 元", "0元", "至", "达", "场馆", "接种点", "疫苗", "地址", "地点")
    var noiseBad = 0
    for (k in CardKind.entries) {
        val got = TextParser.parse(k, noise)
        val bad = got.filterValues { it.isBlank() || it in forbidden || it.startsWith("达") }
        if (bad.isNotEmpty()) { noiseBad++; println("     ❌ ${k.name}: $got ｜ 非法值 $bad") }
        // 值必须是原文的子串
        val nonVerbatim = got.filter { (f, v) ->
            !noise.contains(v)
        }
        if (nonVerbatim.isNotEmpty()) println("     ⚠ ${k.name}: 非原文值 $nonVerbatim")
    }
    check("16 类均无兜底/标签词残留", noiseBad == 0, "有 $noiseBad 类出现异常值")
    // 纯文本/极短文本：所有类型都不应造值
    val junk = listOf("", "   ", "收到", "请核对", "谢谢", "【通知】")
    var junkBad = 0
    for (j in junk) for (k in CardKind.entries) {
        val got = TextParser.parse(k, j)
        if (got.values.any { it in forbidden || it == "待核对" }) junkBad++
    }
    check("空/极短文本不造默认值", junkBad == 0, "出现 $junkBad 处")

    println("\n========== 集成测试汇总: OK=$pass FAIL=$fail / ${pass + fail} ==========")
    if (fail > 0) throw AssertionError("集成测试有 $fail 项失败")
}
