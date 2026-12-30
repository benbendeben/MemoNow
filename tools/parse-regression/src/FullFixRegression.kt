@file:JvmName("FullFixRegression")
package test

import android.content.Context
import com.example.memonow.data.CardDao
import com.example.memonow.data.CardEntity
import com.example.memonow.data.CardRepository
import com.example.memonow.extraction.SmartParser
import com.example.memonow.extraction.TextParser
import com.example.memonow.intake.DraftRecognizer
import com.example.memonow.intake.EntityExtractor
import com.example.memonow.intake.SmsIntake
import com.example.memonow.model.Card
import com.example.memonow.model.CardEdit
import com.example.memonow.model.CardKind
import com.example.memonow.schedule.CardScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * B01–B13 全修回归固化（纯 JVM，编译工程真实源码）。
 *
 * 覆盖：
 *  1) 21 组后端固化样本（B01/B02/B03/B06/B07/B08/B09）
 *  2) Phase 1 的 48 类样本（16 类 × 2 正 + 1 负）全量回放，防修复回退
 *  3) B02 交叉关键词矩阵、B03 草稿门槛、B06 去重三键隔离、B05 并发原子去重
 *  4) 契约断言：Card.TIME_KEYS == TextParser.TIME_KEYS、16 类主题/图标、18 色 ΔE76 ≥ 20
 *  5) UI 侧源码级断言（B01/B04/B10/B11/B13，纯 JVM 不渲染 Compose）
 */
private var ok = 0
private var fail = 0

private fun check(name: String, cond: Boolean, detail: String = "") {
    if (cond) {
        ok++
        println("  [OK  ] $name")
    } else {
        fail++
        println("  [FAIL] $name :: $detail")
    }
}

private fun fmt(ms: Long?): String =
    if (ms == null) "null" else SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(Date(ms))

private val DAY = SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(Date())

private val projSrc: File by lazy {
    File(System.getProperty("proj.src") ?: error("缺少 -Dproj.src=<app/src/main/java/com/example/memonow>"))
}
private fun src(rel: String): String {
    val f = File(projSrc, rel)
    check("源码可读 $rel", f.isFile, "路径=${f.absolutePath}")
    return if (f.isFile) f.readText() else ""
}

/** 测试用最小 DAO：行存内存，@Transaction 边界用独立 Mutex 模拟（其余走真实 CardDao 默认实现） */
private class FakeDao : CardDao {
    private val lock = Mutex()
    private val rows = mutableListOf<CardEntity>()
    private var nextId = 1L
    override fun observeAll(): Flow<List<CardEntity>> = emptyFlow()
    override suspend fun getAll(): List<CardEntity> = lock.withLock { rows.toList() }
    override suspend fun getUnfinished(): List<CardEntity> = getAll().filter { it.status != "DONE" }
    override suspend fun getById(id: Long): CardEntity? = lock.withLock { rows.firstOrNull { it.id == id } }
    override suspend fun insert(entity: CardEntity): Long = lock.withLock {
        val id = nextId++
        rows += entity.copy(id = id)
        id
    }
    override suspend fun update(entity: CardEntity) = lock.withLock {
        val i = rows.indexOfFirst { it.id == entity.id }
        if (i >= 0) rows[i] = entity
    }
    override suspend fun delete(entity: CardEntity) {
        lock.withLock { rows.removeAll { it.id == entity.id } }
    }
    private val txLock = Mutex()
    override suspend fun insertIfNoSmsDuplicate(
        entity: CardEntity, key: String, dayStart: Long, dayEnd: Long
    ): Long? = txLock.withLock { super.insertIfNoSmsDuplicate(entity, key, dayStart, dayEnd) }
}

private data class Sample(
    val kind: CardKind,
    val positive: Boolean,
    val text: String,
    val must: Map<String, String> = emptyMap(),
    val empty: List<String> = emptyList(),
    val note: String = ""
)

/** Phase 1 的 48 个类样本（16 类 × 2 正 + 1 负），按 B01–B09 修复后的口径更新期望 */
private val SAMPLES_48 = listOf(
    // PARCEL
    Sample(CardKind.PARCEL, true, "【兔喜生活】您有包裹已到达义和镇大街005号，取件码为081102，地址:安平县义和镇中通快递",
        mapOf("取件码" to "081102", "地址" to "安平县义和镇中通快递", "快递公司" to "中通快递")),
    Sample(CardKind.PARCEL, true, "【丰巢】凭3-3-2457到义和镇大街005号取尾号6722包裹，有效期至 2026-11-20",
        mapOf("取件码" to "3-3-2457", "地址" to "义和镇大街005号", "有效期" to "2026-11-20")),
    Sample(CardKind.PARCEL, false, "【中通快递】您的快件已到达杭州西湖区文三路90号，取尾号9959包裹，请凭码取件",
        empty = listOf("取件码", "地址", "有效期"), note = "不造码、不把已到达当地址"),
    // MEAL
    Sample(CardKind.MEAL, true, "【美团】您的取餐号 A203，商家：老乡鸡（望京SOHO店），地址:望京街10号，备注 少辣",
        mapOf("取餐号" to "A203", "店铺" to "老乡鸡（望京SOHO店）", "地址" to "望京街10号", "备注" to "少辣")),
    Sample(CardKind.MEAL, true, "取餐号 B12，请到 一楼取餐区 取餐，店铺:星巴克咖啡，备注 少冰",
        mapOf("取餐号" to "B12", "店铺" to "星巴克咖啡", "备注" to "少冰")),
    Sample(CardKind.MEAL, false, "【外卖】您的订单已接单，骑手正在配送，预计 20 分钟送达",
        empty = listOf("取餐号", "店铺", "地址", "备注"), note = "配送状态零字段"),
    // QUEUE
    Sample(CardKind.QUEUE, true, "【银行叫号】当前号 A012，我的号 A035，预计等待 23 分钟，事项 个人业务",
        mapOf("当前号" to "A012", "我的号" to "A035", "等待" to "23分钟", "事项" to "个人业务")),
    Sample(CardKind.QUEUE, true, "排队号 B108，当前号 B101，等待 7 人，业务 对公业务",
        mapOf("我的号" to "B108", "当前号" to "B101", "等待" to "7人", "事项" to "对公业务")),
    Sample(CardKind.QUEUE, false, "排队 3 号窗口，当前号 A012",
        mapOf("当前号" to "A012"), empty = listOf("等待", "我的号", "事项"), note = "B07 窗口号不算等待"),
    // TRAIN
    Sample(CardKind.TRAIN, true, "【12306】订单已出票：G1023 北京南 → 上海虹桥，2026-11-20 08:05 发车，05车12A座，检票口 A12",
        mapOf("车次" to "G1023", "出发" to "北京南", "到达" to "上海虹桥", "车厢" to "05", "座位" to "12A", "检票口" to "A12")),
    Sample(CardKind.TRAIN, true, "D2281 杭州东->宁波，10:30 发车，03车厢 08F 座，检票口 B6",
        mapOf("车次" to "D2281", "出发" to "杭州东", "到达" to "宁波", "车厢" to "03", "座位" to "08F", "检票口" to "B6")),
    Sample(CardKind.TRAIN, false, "高铁 G1023 因故晚点，预计延误 30 分钟",
        mapOf("车次" to "G1023"), empty = listOf("出发", "到达", "发车时间")),
    // FLIGHT
    Sample(CardKind.FLIGHT, true, "【航旅纵横】CA1501 首都机场T3 → 虹桥机场T2，2026-11-22 14:30 起飞，登机口 C21，座位 32A",
        mapOf("航班号" to "CA1501", "出发" to "首都机场T3", "到达" to "虹桥机场T2", "登机口" to "C21", "座位" to "32A")),
    Sample(CardKind.FLIGHT, true, "航班号 MU5101，登机口 C21，座位 12F，起飞 09:15",
        mapOf("航班号" to "MU5101", "登机口" to "C21", "座位" to "12F", "起飞" to "09:15")),
    Sample(CardKind.FLIGHT, false, "机场 T3 航站楼关闭，请改乘高铁",
        empty = listOf("航班号", "出发", "到达", "登机口", "起飞")),
    // PARKING
    Sample(CardKind.PARKING, true, "【停车场】车位 B2-018，车牌 沪A12345，入口 西门，出场时限 22:00 前",
        mapOf("车位/区域" to "B2-018", "车牌" to "沪A12345", "入口" to "西门", "出场时限" to "22:00")),
    Sample(CardKind.PARKING, true, "车牌 京A·12345，入口 东门，出场时限 2026-11-21 10:00",
        mapOf("车牌" to "京A·12345", "入口" to "东门"), empty = listOf("车位/区域")),
    Sample(CardKind.PARKING, false, "车牌 沪AD12345 停在地库，出场时限 22:00",
        mapOf("车牌" to "沪AD12345", "出场时限" to "22:00"), note = "B07 新能源车牌"),
    // MOVIE
    Sample(CardKind.MOVIE, true, "【猫眼】《流浪地球3》万达影城 3号厅，19:30 场次，8排12座",
        mapOf("片名" to "流浪地球3", "影院" to "万达影城", "影厅" to "3号厅", "场次" to "19:30", "座位" to "8排12座")),
    Sample(CardKind.MOVIE, true, "电影票：片名《哪吒2》，影院 CGV影城，影厅 IMAX 2号厅，场次 14:20，座位 6排8座",
        mapOf("片名" to "哪吒2", "影院" to "CGV影城", "场次" to "14:20", "座位" to "6排8座")),
    Sample(CardKind.MOVIE, false, "【猫眼】电影《流浪地球3》场次已取消，请办理退票",
        mapOf("片名" to "流浪地球3"), empty = listOf("场次", "影院", "座位")),
    // CONCERT
    Sample(CardKind.CONCERT, true, "周杰伦演唱会，场馆 梅赛德斯奔驰文化中心，时间 2026-12-01 20:00，座位 内场A区，票档 ¥1280",
        mapOf("名称" to "周杰伦演唱会", "场馆" to "梅赛德斯奔驰文化中心", "时间" to "2026-12-01 20:00", "票档" to "¥1280")),
    Sample(CardKind.CONCERT, true, "演唱会：名称 五月天回到那一天演唱会，场馆 上海体育场，时间 19:00，票档 880元",
        mapOf("名称" to "五月天回到那一天演唱会", "场馆" to "上海体育场", "时间" to "19:00", "票档" to "880元")),
    Sample(CardKind.CONCERT, false, "演唱会门票 场次 19:30，场馆 梅奔文化中心，座位 内场A区",
        mapOf("场馆" to "梅奔文化中心", "时间" to "19:30", "座位" to "内场A区"), note = "B02 修复后不再判电影"),
    // MATCH
    Sample(CardKind.MATCH, true, "中超联赛 上海海港 vs 北京国安，场馆 浦东足球场，时间 19:35，座位 12排8号",
        mapOf("对阵" to "上海海港 vs 北京国安", "场馆" to "浦东足球场", "时间" to "19:35", "座位" to "12排8号")),
    Sample(CardKind.MATCH, true, "比赛：对阵 广东宏远 vs 辽宁本钢，场馆 东莞篮球中心，时间 2026-12-05 19:35",
        mapOf("对阵" to "广东宏远 vs 辽宁本钢", "场馆" to "东莞篮球中心", "时间" to "2026-12-05 19:35")),
    Sample(CardKind.MATCH, false, "中超上海海港vs北京国安，场馆浦东足球场（无空格）",
        mapOf("对阵" to "上海海港vs北京国安", "场馆" to "浦东足球场"), note = "B08 剥联赛前缀与标签词"),
    // REMINDER
    Sample(CardKind.REMINDER, true, "提醒：21:00 吃药，备注 饭后",
        mapOf("时间" to "21:00", "备注" to "饭后")),
    Sample(CardKind.REMINDER, true, "别忘 2026-12-10 交电费，备注 带身份证",
        mapOf("时间" to "2026-12-10", "备注" to "带身份证")),
    Sample(CardKind.REMINDER, false, "记得带伞", empty = listOf("时间", "备注"), note = "零字段不出草稿"),
    // CHECKIN
    Sample(CardKind.CHECKIN, true, "签到 地点:公司前台，时间 09:00，备注 工作日打卡",
        mapOf("地点" to "公司前台", "时间" to "09:00", "备注" to "工作日打卡")),
    Sample(CardKind.CHECKIN, true, "打卡 地点 深圳湾体育馆，时间 2026-12-01 08:30",
        mapOf("地点" to "深圳湾体育馆", "时间" to "2026-12-01 08:30")),
    Sample(CardKind.CHECKIN, false, "今天在公司打卡签到", empty = listOf("地点", "时间", "备注")),
    // DATE
    Sample(CardKind.DATE, true, "约会 对象:小李，地点:星巴克，时间 18:30，备注 带礼物",
        mapOf("对象" to "小李", "地点" to "星巴克", "时间" to "18:30", "备注" to "带礼物")),
    Sample(CardKind.DATE, true, "和爱人约会，地点 外滩，时间 2026-12-24 19:00，备注 订餐厅",
        mapOf("地点" to "外滩", "时间" to "2026-12-24 19:00", "备注" to "订餐厅")),
    Sample(CardKind.DATE, false, "约会 对象:小李",
        mapOf("对象" to "小李"), empty = listOf("时间", "地点", "备注")),
    // ANNIVERSARY
    Sample(CardKind.ANNIVERSARY, true, "纪念日 对象:爱人，日期 2026-12-24，备注 订餐厅",
        mapOf("对象" to "爱人", "日期" to "2026-12-24", "备注" to "订餐厅")),
    Sample(CardKind.ANNIVERSARY, true, "结婚周年 对象:老婆，日期 2026-12-25，备注 送花",
        mapOf("对象" to "老婆", "日期" to "2026-12-25", "备注" to "送花")),
    Sample(CardKind.ANNIVERSARY, false, "纪念日快到了", empty = listOf("对象", "日期", "备注")),
    // VACCINE
    Sample(CardKind.VACCINE, true, "第2剂 新冠疫苗，接种点 城东社区卫生服务中心，时间 14:00",
        mapOf("剂次" to "第2剂", "疫苗名" to "新冠疫苗", "接种点" to "城东社区卫生服务中心", "时间" to "14:00")),
    Sample(CardKind.VACCINE, true, "接种点: 城东社区卫生服务中心，疫苗: 流感疫苗，剂次: 第1剂，时间 09:30",
        mapOf("接种点" to "城东社区卫生服务中心", "疫苗名" to "流感疫苗", "剂次" to "第1剂")),
    Sample(CardKind.VACCINE, false, "提醒：明早去接种疫苗，别忘带身份证",
        empty = listOf("疫苗名", "剂次", "接种点", "时间"), note = "B02/B08 归 REMINDER 且不造疫苗名"),
    // SHOPPING
    Sample(CardKind.SHOPPING, true, "【淘宝】订单 已发货：无线耳机，金额 ¥299.00，平台 淘宝，备注 明日达",
        mapOf("商品" to "无线耳机", "金额" to "¥299.00", "平台" to "淘宝", "备注" to "明日达")),
    Sample(CardKind.SHOPPING, true, "【京东】已下单：机械键盘，金额 399元，平台 京东",
        mapOf("商品" to "机械键盘", "金额" to "399元", "平台" to "京东")),
    Sample(CardKind.SHOPPING, false, "您购买的无线耳机已发货，金额 299元",
        mapOf("商品" to "无线耳机", "金额" to "299元"), note = "B09 无冒号已发货"),
    // CREDIT
    Sample(CardKind.CREDIT, true, "【招商银行】信用卡本期账单 ¥3580.50，还款日 2026-11-25",
        mapOf("银行" to "招商银行", "金额" to "¥3580.50", "还款日" to "2026-11-25")),
    Sample(CardKind.CREDIT, true, "【工商银行】信用卡还款提醒，还款日 12月05日，金额 1200元",
        mapOf("银行" to "工商银行", "还款日" to "12月05日", "金额" to "1200元")),
    Sample(CardKind.CREDIT, false, "【花旗银行】信用卡还款日 2026-12-20，金额 ¥500",
        mapOf("银行" to "花旗银行", "还款日" to "2026-12-20", "金额" to "¥500"), note = "B09 白名单外银行")
)

/** B02 交叉关键词矩阵（主语义不得被场景词抢占） */
private val CROSS_KINDS = listOf(
    "演唱会门票 场次 19:30，场馆 梅奔文化中心" to CardKind.CONCERT,
    "球赛场次 20:00，对阵 上海海港 vs 北京国安，场馆 浦东足球场" to CardKind.MATCH,
    "【中通快递】取件码1234，地址:机场东路菜鸟驿站" to CardKind.PARCEL,
    "取件码 081102，地址 菜鸟驿站签到点" to CardKind.PARCEL,
    "收货地址:上海市浦东新区世纪大道，取件码 1234" to CardKind.PARCEL,
    "【淘宝】提醒：订单已发货：无线耳机，金额¥299.00" to CardKind.SHOPPING,
    "提醒：明早去接种疫苗，别忘带身份证" to CardKind.REMINDER,
    "提醒：信用卡还款日 2026-12-20" to CardKind.CREDIT,
    "签到 地点:公司前台，时间 09:00" to CardKind.CHECKIN,
    "约会 对象:小李，地点:星巴克，时间 18:30" to CardKind.DATE,
    "纪念日 对象:爱人，日期 2026-12-24" to CardKind.ANNIVERSARY,
    "第2剂 新冠疫苗，接种点 城东社区卫生服务中心，时间 14:00" to CardKind.VACCINE
)

private fun checkSamples(tag: String) {
    var p = 0
    var f = 0
    for (c in SAMPLES_48) {
        val det = TextParser.detectKind(c.text)
        val got = TextParser.parseStrict(c.kind, c.text)
        val issues = mutableListOf<String>()
        if (c.positive && det != c.kind) issues += "detect=${det.name}≠${c.kind.name}"
        for ((k, v) in c.must) if (got[k].orEmpty() != v) issues += "$k 期望「$v」实际「${got[k].orEmpty()}」"
        for (k in c.empty) if (!got[k].isNullOrBlank()) issues += "$k 应空实际「${got[k]}」"
        val okCase = issues.isEmpty()
        if (okCase) p++ else f++
        check("$tag ${if (c.positive) "正" else "负"} ${c.kind.name}${if (c.note.isNotBlank()) "（${c.note}）" else ""}",
            okCase, "${c.text} :: ${issues.joinToString("; ")} :: strict=$got")
    }
    println("  ---- $tag 小计 OK=$p FAIL=$f / ${SAMPLES_48.size}")
}

/** sRGB(0xRRGGBB) → CIELAB(D65)，返回 ΔE76 */
private fun deltaE76(hexA: String, hexB: String): Double {
    fun lab(hex: String): Triple<Double, Double, Double> {
        val r = hex.substring(0, 2).toInt(16) / 255.0
        val g = hex.substring(2, 4).toInt(16) / 255.0
        val b = hex.substring(4, 6).toInt(16) / 255.0
        fun lin(c: Double) = if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        val rl = lin(r); val gl = lin(g); val bl = lin(b)
        val x = (0.4124 * rl + 0.3576 * gl + 0.1805 * bl) / 0.95047
        val y = (0.2126 * rl + 0.7152 * gl + 0.0722 * bl) / 1.00000
        val z = (0.0193 * rl + 0.1192 * gl + 0.9505 * bl) / 1.08883
        fun f(t: Double) = if (t > 0.008856) t.pow(1.0 / 3.0) else (7.787 * t + 16.0 / 116.0)
        val fx = f(x); val fy = f(y); val fz = f(z)
        return Triple(116 * fy - 16, 500 * (fx - fy), 200 * (fy - fz))
    }
    val (l1, a1, b1) = lab(hexA)
    val (l2, a2, b2) = lab(hexB)
    return sqrt((l1 - l2).pow(2) + (a1 - a2).pow(2) + (b1 - b2).pow(2))
}

fun main() = runBlocking {
    val sp = SmartParser(EntityExtractor())

    // ===================== B01：21 组固化样本中的时间键 / startAt =====================
    println("=== B01 时间键与 startAt（有效期内 / 起飞 / 场次）===")
    val parcel = "凭3-3-2457到义和镇大街005号取尾号6722包裹，有效期至 2026-11-20"
    val p = sp.regexOnly(parcel)
    check("B01 快递 detect=PARCEL 取件码=3-3-2457 有效期=2026-11-20",
        p.kind == CardKind.PARCEL && p.fields["取件码"] == "3-3-2457" && p.fields["有效期"] == "2026-11-20",
        "kind=${p.kind} fields=${p.fields}")
    check("B01 快递 regexOnly startAt=2026-11-20 00:00", fmt(p.startAt) == "2026-11-20 00:00", fmt(p.startAt))
    check("B01 快递 SmsIntake.parse 字段与 startAt",
        SmsIntake.parse(parcel)?.let { fmt(it.startAt) == "2026-11-20 00:00" && it.fields["有效期"] == "2026-11-20" } == true,
        "card=${SmsIntake.parse(parcel)}")

    val flight = "CA1501 首都机场T3→虹桥机场T2，2026-11-22 14:30 起飞，登机口 C21"
    val f = sp.regexOnly(flight)
    check("B01 航班 detect=FLIGHT 起飞含完整日期时间",
        f.kind == CardKind.FLIGHT && f.fields["起飞"] == "2026-11-22 14:30" && fmt(f.startAt) == "2026-11-22 14:30",
        "kind=${f.kind} fields=${f.fields} startAt=${fmt(f.startAt)}")
    check("B01 航班 smart() 同样保留 startAt", fmt(sp.smart(flight).startAt) == "2026-11-22 14:30", fmt(sp.smart(flight).startAt))

    val movie = "《流浪地球3》万达影城 3号厅，19:30 场次，8排12座"
    val m = sp.regexOnly(movie)
    check("B01 电影 detect=MOVIE 场次=19:30 startAt=当日19:30",
        m.kind == CardKind.MOVIE && m.fields["场次"] == "19:30" && fmt(m.startAt) == "$DAY 19:30",
        "kind=${m.kind} fields=${m.fields} startAt=${fmt(m.startAt)}")

    // 16 类（有时间字段的 12 类）timeKeyOf + resolveStartAt 闭环
    val kindsWithTime = CardKind.values().filter { Card.timeFieldOf(it) != null }
    check("B01 有时间字段的类别数=12", kindsWithTime.size == 12, "实际=$kindsWithTime")
    for (k in kindsWithTime) {
        val tf = Card.timeFieldOf(k)!!
        val fields = mapOf(tf to "2026-12-01 19:30")
        check("B01 $k timeKeyOf/resolveStartAt 可命中 $tf",
            Card.timeKeyOf(fields) == tf && fmt(TextParser.resolveStartAt(fields, "")) == "2026-12-01 19:30",
            "tf=$tf timeKeyOf=${Card.timeKeyOf(fields)} startAt=${fmt(TextParser.resolveStartAt(fields, ""))}")
    }
    // PARKING 的「出场时限」在 TIME_KEYS 中（草稿/短信 startAt 可解析），但不在 TIME_FIELD_PRECISION 中（新建页无日期选择器）
    check("B01 PARKING 出场时限在 TIME_KEYS 且 startAt 可解析",
        "出场时限" in Card.TIME_KEYS && fmt(TextParser.resolveStartAt(mapOf("出场时限" to "22:00"), "")) == "$DAY 22:00",
        "TIME_KEYS=${Card.TIME_KEYS} startAt=${fmt(TextParser.resolveStartAt(mapOf("出场时限" to "22:00"), ""))}")
    check("已知口径：出场时限未进 TIME_FIELD_PRECISION（新建页无时间选择器，仅手填/识别）",
        Card.timePrecision("出场时限") == null)

    // ===================== B02：交叉关键词矩阵 =====================
    println("=== B02 detectKind 主语义优先 ===")
    for ((t, expect) in CROSS_KINDS) {
        val got = TextParser.detectKind(t)
        check("B02 期望=$expect 实际=$got ｜ $t", got == expect)
    }
    for (t in listOf("演唱会门票 场次 19:30，场馆 梅奔文化中心", "球赛场次 20:00，对阵 上海海港 vs 北京国安，场馆 浦东足球场")) {
        val got = TextParser.parseStrict(if (t.contains("演唱会")) CardKind.CONCERT else CardKind.MATCH, t)
        check("B02 含场次的票务类不被判成电影（片名/影院为空）｜ $t",
            got["片名"].isNullOrBlank() && got["影院"].isNullOrBlank() && got["影厅"].isNullOrBlank(), "$got")
    }

    // ===================== B03：草稿硬字段门槛 =====================
    println("=== B03 草稿门槛（DraftRecognizer 真实源码）===")
    val d1 = DraftRecognizer.fromText("签到 地点:公司前台")
    check("B03 签到仅地点可出草稿", d1.usable && d1.kind == "CHECKIN" && d1.fields["地点"] == "公司前台", "$d1")
    val d2 = DraftRecognizer.fromText("约会 对象:小李，地点:星巴克")
    check("B03 约会对象+地点可出草稿",
        d2.usable && d2.kind == "DATE" && d2.fields["对象"] == "小李" && d2.fields["地点"] == "星巴克", "$d2")
    val d3 = DraftRecognizer.fromText("签到 地点:公司前台，时间 09:00，备注 工作日打卡")
    check("B03 带时间的签到仍可出草稿", d3.usable && d3.kind == "CHECKIN" && d3.fields["时间"] == "09:00", "$d3")
    for (n in listOf(
        "您的验证码是123456，请勿泄露",
        "物流更新：包裹正在运输中",
        "已签收，感谢使用中通快递，派送中",
        "记得带伞"
    )) {
        val d = DraftRecognizer.fromText(n)
        check("B03 噪声不出草稿 ｜ $n", !d.usable, "$d")
    }
    val dParcel = DraftRecognizer.fromText("取件码 081102，地址 菜鸟驿站签到点")
    check("B03 快递硬字段可出草稿", dParcel.usable && dParcel.kind == "PARCEL", "$dParcel")

    // ===================== B06：通知去重键三键隔离 =====================
    println("=== B06 通知去重键（多码拆分 / 类型 / 地址隔离）===")
    SmsIntake.markHandled("取件码 081102, 081103，地址:义和镇中通快递", "081102, 081103")
    check("B06 多码后单码 081102 命中", SmsIntake.isHandled("取件码 081102"))
    check("B06 多码后单码 081103 命中", SmsIntake.isHandled("取件码 081103"))
    check("B06 同地址同码命中", SmsIntake.isHandled("取件码 081102，地址:义和镇中通快递"))
    check("B06 同码不同地址不误吞", !SmsIntake.isHandled("取件码 081102，地址:菜鸟驿站"))
    check("B06 跨类同号不误吞（取餐号）", !SmsIntake.isHandled("取餐号 081102，地址:义和镇中通快递"))
    check("B06 跨类同号不误吞（排队号）", !SmsIntake.isHandled("当前号 081102"))
    SmsIntake.markHandled("取餐号 777777，地址:老乡鸡", "777777")
    check("B06 先登记取餐号不误吞同号取件码", !SmsIntake.isHandled("取件码 777777"))

    // ===================== B05：并发原子去重（真实 CardDao + CardRepository） =====================
    println("=== B05 并发短信入库原子去重 ===")
    val dao = FakeDao()
    val repo = CardRepository(dao, CardScheduler(), Context())
    val sms = "【中通快递】取件码 081102，地址:安平县义和镇中通快递"
    val results = (1..24).map { async(Dispatchers.IO) { repo.addFromSms(sms) } }.awaitAll()
    check("B05 24 并发仅 1 条成功", results.count { it != null } == 1, "成功=${results.count { it != null }}")
    check("B05 库中仅 1 行", dao.getAll().size == 1, "行数=${dao.getAll().size}")
    check("B05 再次重复调用仍返回 null 且不增行", repo.addFromSms(sms) == null && dao.getAll().size == 1)
    check("B05 入库卡片 startAt 正确（取件码+有效期链路）",
        repo.addFromSms("【丰巢】取件码 5-5-2302，地址:义和镇大街005号，有效期至 2026-11-21")?.let {
            fmt(it.startAt) == "2026-11-21 00:00" && it.fields["取件码"] == "5-5-2302"
        } == true)

    // ===================== B07/B08/B09：样本 13–21 =====================
    println("=== B07/B08/B09 号码 / 实体名 / 漏抽字段 ===")
    val q = TextParser.parse(CardKind.QUEUE, "排队 3 号窗口，当前号 A012")
    check("B07 3号窗口不算等待且当前号=A012", q["等待"].isNullOrEmpty() && q["当前号"] == "A012", "$q")
    val tr = TextParser.parse(CardKind.TRAIN, "G1023 北京南→上海虹桥，到达 18:00，发车 14:30")
    check("B07 到达=上海虹桥、发车时间=14:30", tr["到达"] == "上海虹桥" && tr["发车时间"] == "14:30", "$tr")
    check("B07 有标签新能源车牌", TextParser.parse(CardKind.PARKING, "车牌 沪AD12345 停在地库")["车牌"] == "沪AD12345")
    check("B07 无标签新能源车牌不截断", TextParser.parse(CardKind.PARKING, "沪AD12345停在地库")["车牌"] == "沪AD12345",
        "实际=${TextParser.parse(CardKind.PARKING, "沪AD12345停在地库")["车牌"]}")
    val ma = TextParser.parse(CardKind.MATCH, "中超上海海港vs北京国安，场馆浦东足球场")
    check("B08 对阵剥联赛前缀、场馆剥标签词",
        ma["对阵"] == "上海海港vs北京国安" && ma["场馆"] == "浦东足球场", "$ma")
    val v1 = TextParser.parse(CardKind.VACCINE, "提醒：明早去接种疫苗")
    check("B08 无具体疫苗名时留空", v1["疫苗名"].isNullOrEmpty(), "$v1")
    val co = TextParser.parse(CardKind.CONCERT, "周杰伦演唱会地点在梅赛德斯奔驰文化中心")
    check("B08 场馆不含引导词", co["场馆"] == "梅赛德斯奔驰文化中心", "$co")
    val si = TextParser.parse(CardKind.VACCINE, "明早去接种点城东社区卫生服务中心接种疫苗")
    check("B08 接种点不含前缀", si["接种点"] == "城东社区卫生服务中心", "$si")
    val cr = TextParser.parse(CardKind.CREDIT, "【花旗银行】信用卡还款日 2026-12-20，金额 ¥500")
    check("B09 银行=花旗银行、还款日、金额", cr["银行"] == "花旗银行" && cr["还款日"] == "2026-12-20" && cr["金额"] == "¥500", "$cr")
    val sh = TextParser.parse(CardKind.SHOPPING, "您购买的无线耳机已发货，金额 299元")
    check("B09 无冒号商品=无线耳机、金额=299元", sh["商品"] == "无线耳机" && sh["金额"] == "299元", "$sh")

    // ===================== 短信直入库口径（仅 PARCEL 直入库，其余 15 类走草稿） =====================
    println("=== 短信直入库口径（产品口径固化）===")
    for (t in listOf(
        "【美团】取餐号 A203，商家：老乡鸡，地址:望京街10号",
        "【银行叫号】当前号 A012，我的号 A035，等待 23 分钟",
        "【招商银行】信用卡本期账单 ¥3580.50，还款日 2026-11-25",
        "提醒：21:00 吃药，备注 饭后"
    )) {
        check("直入库仅 PARCEL，非快递短信返回 null ｜ $t", SmsIntake.parse(t) == null,
            "parse=${SmsIntake.parse(t)}")
    }

    // ===================== 契约断言 =====================
    println("=== 契约：TIME_KEYS / 主题色 / 图标 / 18 色 ΔE76 ===")
    check("契约 Card.TIME_KEYS 与 TextParser.TIME_KEYS 字面一致",
        Card.TIME_KEYS == TextParser.TIME_KEYS, "Card=${Card.TIME_KEYS} Parser=${TextParser.TIME_KEYS}")
    check("契约 TIME_KEYS=11 键且顺序固定",
        Card.TIME_KEYS == listOf("发车时间", "起飞", "有效期", "场次", "时间", "还款日", "日期", "目标时间", "起始时间", "截止日", "出场时限"),
        "${Card.TIME_KEYS}")

    val themeSrc = src("theme/AppTheme.kt")
    val colorRe = Regex("""ThemeEntry\("([a-z]+)",\s*"[^"]+",\s*Color\(0xFF([0-9A-Fa-f]{6})\)""")
    val colors = colorRe.findAll(themeSrc).map { it.groupValues[1] to it.groupValues[2].uppercase() }.toList()
    check("主题色 18 条可解析", colors.size == 18, "解析到=${colors.size}")
    var minDe = Double.MAX_VALUE
    var minPair = ""
    for (i in colors.indices) for (j in i + 1 until colors.size) {
        val d = deltaE76(colors[i].second, colors[j].second)
        if (d < minDe) { minDe = d; minPair = "${colors[i].first}/${colors[j].first}" }
    }
    check("18 色最小 CIELAB ΔE76 ≥ 20（实测 ${"%.2f".format(minDe)}，$minPair）", minDe >= 20.0)

    check("CATEGORY_THEME_IDS 覆盖 16 类", Card.CATEGORY_THEME_IDS.keys.size == 16 &&
        CardKind.values().all { it in Card.CATEGORY_THEME_IDS }, "${Card.CATEGORY_THEME_IDS.keys}")
    val themeIds = Card.CATEGORY_THEME_IDS.values.toList()
    check("CATEGORY_THEME_IDS 无重复（16 个互异）", themeIds.distinct().size == 16, "distinct=${themeIds.distinct().size}")
    val catalogIds = colors.map { it.first }.toSet()
    check("CATEGORY_THEME_IDS 均来自现有 18 色 catalog", themeIds.all { it in catalogIds },
        "缺失=${themeIds.filter { it !in catalogIds }}")
    check("themeIdFor 与映射一致", CardKind.values().all { Card.themeIdFor(it) == Card.CATEGORY_THEME_IDS[it] })

    val styleSrc = src("ui/cards/CategoryStyle.kt")
    val iconRe = Regex("""CardKind\.(\w+)\s+to\s+Icons\.([A-Za-z.]+)""")
    val icons = iconRe.findAll(styleSrc).map { it.groupValues[1] to it.groupValues[2] }.toList()
    check("CATEGORY_ICONS 覆盖 16 类", icons.size == 16 && icons.map { it.first }.toSet().size == 16, "解析到=${icons.size}")
    check("16 类图标互不重复", icons.map { it.second }.distinct().size == 16, "distinct=${icons.map { it.second }.distinct().size}")

    // ===================== UI 源码级断言（不渲染 Compose） =====================
    println("=== B01/B04/B10/B11/B13 UI 源码级断言 ===")
    val cardsSrc = src("ui/cards/CardCards.kt")
    check("B04 票券改为最小高度、不再固定高度裁切",
        cardsSrc.contains("defaultMinSize(minHeight = TICKET_HEIGHT)") && !cardsSrc.contains(".height(TICKET_HEIGHT)"))
    check("B10 字段行空值跳过（text.isBlank() return）", cardsSrc.contains("if (text.isBlank()) return"))
    check("B10 长值降字号 + 可展开", cardsSrc.contains("val expandable = text.length > 9") && cardsSrc.contains("if (expanded) Int.MAX_VALUE"))
    check("B10 空值拼接跳过（joinRoute/joinCarSeat）",
        cardsSrc.contains("private fun joinRoute(") && cardsSrc.contains("private fun joinCarSeat("))
    check("B01/B10 模板时间回退读字段（effectiveTime）", cardsSrc.contains("private fun effectiveTime("))
    check("B10 GenericCard 无时间字段时展示 startAt",
        cardsSrc.contains("isDisplayTimeField(k)") && cardsSrc.contains("if (card.startAt != null && !hasTimeField)"))
    check("B10 ReminderCard 仅一条时间行", cardsSrc.contains("FieldRow(\"提醒于\", effectiveTime(card, \"时间\")"))
    check("B11 票券按类别取色/图标", cardsSrc.contains("CategoryStyle") || cardsSrc.contains("categoryIcon("))

    val addVm = src("ui/viewmodel/AddCardViewModel.kt")
    check("B01 新建卡片优先级=时间字段>到期日>识别兜底",
        addVm.contains("val startAt = tfMs ?: CardEdit.parseDue(_dueText.value) ?: pickedTime"))
    check("B13 保存强校验：2000 字/20 字标题/字段长度/非法时间/到期日",
        addVm.contains("粘贴原文最多 2000 字") && addVm.contains("标题最多 20 个字") &&
            addVm.contains("if (k in codeKeys) 20 else 60") && addVm.contains("时间格式不正确") &&
            addVm.contains("到期日格式应为 yyyy-MM-dd"))
    check("B13 自定义类别以 REMINDER 存储并写入 fields[自定义类别]",
        addVm.contains("CardKind.REMINDER") && addVm.contains("\"自定义类别\" to"))
    val addScreen = src("ui/screens/AddCardScreen.kt")
    check("B13 新建页提供「自定义」入口与 18 色选择",
        addScreen.contains("Text(\"自定义\"") && addScreen.contains("选择类别主题色"))

    // ===================== 48 类样本回放 =====================
    println("=== Phase 1 的 48 个类样本（每类 2 正 + 1 负）回放 ===")
    checkSamples("48样本")

    println("\n========== FullFixRegression 汇总: OK=$ok FAIL=$fail / ${ok + fail} ==========")
    if (fail > 0) throw AssertionError("B01–B13 固化回归有 $fail 项失败")
}
