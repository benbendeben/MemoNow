@file:JvmName("ParserTest")
package test

import com.example.memonow.extraction.TextParser
import com.example.memonow.model.Card
import com.example.memonow.model.CardKind

/**
 * 16 类识别填充回归测试台（纯 JVM，直接编译真实 Card.kt / TextParser.kt）。
 * 每类给一条贴近真实通知/短信的样本，声明：
 *  - must: 必须填对的字段（label -> 期望值）
 *  - empty: 识别不到时必须留空的字段（禁止用无关片段/兜底值乱填）
 */
data class Case(
    val kind: CardKind,
    val text: String,
    val must: Map<String, String> = emptyMap(),
    val empty: List<String> = emptyList(),
    val note: String = ""
)

val CASES = listOf(
    Case(
        CardKind.PARCEL,
        "【兔喜生活】您有包裹已到达临江安平义和店，取件码为081102，地址:安平县义和镇中通快递",
        must = mapOf("取件码" to "081102", "地址" to "安平县义和镇中通快递", "快递公司" to "中通快递"),
        empty = listOf("有效期"),
        note = "用户实测出错的样本（同时锁快递公司名称）"
    ),
    Case(
        CardKind.PARCEL,
        "【菜鸟驿站】您的包裹已到，取件码 8-3-2105，请到 3号楼架空层 领取，有效期至 2026-11-14",
        must = mapOf("取件码" to "8-3-2105", "地址" to "3号楼架空层"),
        note = "取件码含连字符 + 请到式地址"
    ),
    Case(
        CardKind.TRAIN,
        "【12306】订单已出票：G1023 北京南 → 上海虹桥，2026-11-20 08:05 发车，05车12A座，检票口 A12",
        must = mapOf("车次" to "G1023", "出发" to "北京南", "到达" to "上海虹桥", "车厢" to "05", "座位" to "12A", "检票口" to "A12"),
        note = "车次/线路/车厢座位/检票口"
    ),
    Case(
        CardKind.FLIGHT,
        "【航旅纵横】CA1501 首都机场T3 → 虹桥机场T2，2026-11-22 14:30 起飞，登机口 C21，座位 32A",
        must = mapOf("航班号" to "CA1501", "出发" to "首都机场T3", "到达" to "虹桥机场T2", "登机口" to "C21", "座位" to "32A"),
        note = "航班号/登机口/座位"
    ),
    Case(
        CardKind.MEAL,
        "【美团】您的取餐号 A203，商家：老乡鸡（望京SOHO店），地址:望京街10号，备注 少辣",
        must = mapOf("取餐号" to "A203", "地址" to "望京街10号", "备注" to "少辣"),
        note = "取餐：店铺/取餐号/地址/备注"
    ),
    Case(
        CardKind.QUEUE,
        "【银行叫号】当前号 A012，我的号 A035，预计等待 23 分钟，事项 个人业务",
        must = mapOf("当前号" to "A012", "我的号" to "A035", "等待" to "23分钟"),
        note = "排队号码"
    ),
    Case(
        CardKind.MOVIE,
        "【猫眼】《流浪地球3》万达影城 3号厅，19:30 场次，8排12座",
        must = mapOf("影院" to "万达影城", "影厅" to "3号厅", "场次" to "19:30", "座位" to "8排12座"),
        note = "电影场次座位"
    ),
    Case(
        CardKind.CONCERT,
        "周杰伦演唱会，场馆 梅赛德斯奔驰文化中心，时间 2026-12-01 20:00，座位 内场A区，票档 ¥1280",
        must = mapOf("场馆" to "梅赛德斯奔驰文化中心", "票档" to "¥1280"),
        note = "演唱会"
    ),
    Case(
        CardKind.MATCH,
        "中超联赛 上海海港 vs 北京国安，场馆 浦东足球场，时间 19:35，座位 12排8号",
        must = mapOf("对阵" to "上海海港 vs 北京国安", "场馆" to "浦东足球场"),
        note = "赛事对阵"
    ),
    Case(
        CardKind.PARKING,
        "【停车场】车位 B2-018，车牌 沪A12345，入口 西门，出场时限 22:00 前",
        must = mapOf("车位/区域" to "B2-018", "车牌" to "沪A12345", "入口" to "西门"),
        note = "停车"
    ),
    Case(
        CardKind.SHOPPING,
        "【淘宝】订单 已发货：无线耳机，金额 ¥299.00，平台 淘宝，备注 明日达",
        must = mapOf("商品" to "无线耳机", "金额" to "¥299.00", "平台" to "淘宝", "备注" to "明日达"),
        note = "购物"
    ),
    Case(
        CardKind.REMINDER,
        "提醒：21:00 吃药，备注 饭后",
        must = mapOf("时间" to "21:00", "备注" to "饭后"),
        note = "提醒"
    ),
    Case(
        CardKind.CHECKIN,
        "签到 地点:公司前台，时间 09:00，备注 工作日打卡",
        must = mapOf("地点" to "公司前台", "时间" to "09:00", "备注" to "工作日打卡"),
        note = "签到"
    ),
    Case(
        CardKind.CREDIT,
        "【招商银行】信用卡本期账单 ¥3580.50，还款日 2026-11-25",
        must = mapOf("银行" to "招商银行", "金额" to "¥3580.50", "还款日" to "2026-11-25"),
        note = "信用卡还款"
    ),
    Case(
        CardKind.ANNIVERSARY,
        "纪念日 对象:爱人，日期 2026-12-24，备注 订餐厅",
        must = mapOf("对象" to "爱人", "日期" to "2026-12-24", "备注" to "订餐厅"),
        note = "纪念日"
    ),
    Case(
        CardKind.DATE,
        "约会 对象:小李，地点:星巴克，时间 18:30，备注 带礼物",
        must = mapOf("对象" to "小李", "地点" to "星巴克", "时间" to "18:30", "备注" to "带礼物"),
        note = "约会"
    ),
    Case(
        CardKind.VACCINE,
        "第2剂 新冠疫苗，接种点 城东社区卫生服务中心，时间 14:00",
        must = mapOf("剂次" to "第2剂", "疫苗名" to "新冠疫苗", "接种点" to "城东社区卫生服务中心"),
        note = "疫苗"
    )
)

/** 边界/对抗样本：专测「凭空造值」「标签截断」「已到达误截」「类型误判」 */
val EDGE_CASES = listOf(
    Case(
        CardKind.PARCEL,
        "【中通快递】您的快件已到达杭州西湖区文三路90号，取件码 5578，请凭码取件",
        empty = listOf("有效期"),
        note = "无显式地址标签：不得把『已到达…』当地址、不得乱填有效期"
    ),
    Case(
        CardKind.PARCEL,
        "取件码: 123456，地址：广州市天河区体育西路 101 号",
        must = mapOf("取件码" to "123456"),
        note = "全角冒号 + 地址含空格，测是否截断"
    ),
    Case(
        CardKind.PARCEL,
        "您的包裹已到达，取件码 A-123，取件地点: 菜鸟驿站(北门)",
        must = mapOf("地址" to "菜鸟驿站(北门)"),
        note = "『已到达』无地名 + 显式取件地点标签"
    ),
    Case(
        CardKind.CREDIT,
        "信用卡还款提醒",
        note = "信息极少：金额/还款日绝不能凭空造『0 元』『今天』"
    ),
    Case(
        CardKind.CHECKIN,
        "今天在公司打卡签到",
        empty = listOf("地点", "时间"),
        note = "『签到』含裸『到』，不得把『打卡签到』误截成地点"
    ),
    Case(
        CardKind.MEAL,
        "取餐号 B12，请到 一楼取餐区 取餐",
        note = "取餐地址"
    ),
    Case(
        CardKind.VACCINE,
        "接种点: 城东社区卫生服务中心，疫苗: 流感疫苗，剂次: 第1剂，时间 09:30",
        must = mapOf("接种点" to "城东社区卫生服务中心", "疫苗名" to "流感疫苗", "剂次" to "第1剂"),
        note = "全显式标签"
    ),
    Case(
        CardKind.FLIGHT,
        "航班号 MU5101，登机口 C21，座位 12F",
        note = "航班号含 T3/C21 等易被误判为车次的片段"
    ),
    Case(
        CardKind.QUEUE,
        "当前号 A012，我的号 A035，约 15 分钟",
        note = "等待值不应带『约/等待』前缀"
    )
)

fun runCases(title: String, cases: List<Case>): Pair<Int, Int> {
    var pass = 0
    var fail = 0
    val problems = mutableListOf<String>()
    for (c in cases) {
        val detected = TextParser.detectKind(c.text)
        val got = try { TextParser.parse(c.kind, c.text) } catch (e: Exception) { mapOf("EXCEPTION" to (e.message ?: e.toString())) }
        val strict = try { TextParser.parseStrict(c.kind, c.text) } catch (e: Exception) { mapOf("EXCEPTION" to (e.message ?: e.toString())) }
        val issues = mutableListOf<String>()
        for ((label, expect) in c.must) {
            val actual = got[label].orEmpty()
            if (actual != expect) issues.add("字段[$label] 期望「$expect」实际「$actual」")
        }
        for (label in c.empty) {
            val actual = got[label].orEmpty()
            if (actual.isNotBlank()) issues.add("字段[$label] 应留空，却乱填「$actual」")
        }
        for ((label, v) in got) {
            if (v.startsWith("达") && label == "地址") issues.add("字段[$label] 疑似误截「已到达」→「$v」")
            if (v in setOf("今天", "待核对", "0 元", "0元") && label !in setOf("时间", "日期")) {
                issues.add("字段[$label] 被填入兜底假值「$v」")
            }
        }
        val tag = if (issues.isEmpty()) "OK  " else "FAIL"
        println("\n[$tag] ${c.kind.name} (${Card.LABELS[c.kind]})  detect=${detected.name}  ${c.note}")
        println("     原文: ${c.text}")
        println("     填充: $got")
        println("     严格: $strict")
        if (issues.isNotEmpty()) {
            issues.forEach { println("     ❌ $it") }
            problems += "${c.kind.name}: " + issues.joinToString("; ")
            fail++
        } else pass++
        if (detected != c.kind) println("     ⚠ 类型推断为 ${detected.name}，与样本标注的 ${c.kind.name} 不一致（可能是样本措辞导致）")
    }
    println("\n---- $title 汇总: OK=$pass FAIL=$fail / ${cases.size} ----")
    problems.forEach { println("  - $it") }
    return pass to fail
}

fun main() {
    println("========== 16 类识别填充 ==========")
    val (p1, f1) = runCases("主样本", CASES)
    println("\n\n========== 边界/对抗样本 ==========")
    val (p2, f2) = runCases("边界样本", EDGE_CASES)
    println("\n\n========== 总计: OK=${p1 + p2} FAIL=${f1 + f2} / ${CASES.size + EDGE_CASES.size} ==========")
}
