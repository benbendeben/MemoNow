package com.example.memonow.extraction

/**
 * 快递公司名称识别（2026-11-13 新增）。
 *
 * 需求：取件卡片左上角（card.title）不再重复显示取件码，改为显示快递公司名称，
 *       例如「中通快递」。短信文本识别与截图 OCR 两条入口都走同一套规则。
 *
 * 设计约束：
 *  1) 纯 Kotlin 标准库，不依赖 Android，可在纯 JVM 回归台直接编译验证；
 *  2) 只在文本带「快递 / 取件 / 包裹 / 驿站…」特征时才启用，避免普通文本里的
 *     「中通路」「邮政储蓄」被误判成快递公司，也避免整屏乱码 OCR 造出假公司名；
 *  3) 代收点 / 快递柜品牌（菜鸟驿站、丰巢）降为兜底层，只有找不到承运公司才用；
 *  4) 多公司同时出现时按上下文打分，解决真实短信里的典型冲突：
 *     「您的韵达快递包裹已到粮所极兔快递…」应判韵达（包裹承运方），
 *     不判地址里作为取件点名的极兔；
 *     「【兔喜生活】…地址:安平县义和镇中通快递」应判中通，不判代收点抬头；
 *  5) 识别不到返回空字符串，由上层标题推导兜底，绝不猜。
 *
 * 关键词按「长词在前」：先匹配完整公司名，短词只作 OCR 丢字 / 简写时的补充。
 * 短词（长度 ≤2）额外做后缀校验，避免「中通路 15 号」被当成中通快递。
 */
object CourierParser {

    private data class Brand(
        val name: String,          // 卡片标题里显示的标准名
        val keys: List<String>,    // 原文里可能出现的叫法
        val tier: Int = 0          // 0=承运公司；1=代收点/柜（兜底）
    )

    /** 国内主流快递 / 物流品牌。新增公司只需在这里加一行，规则不用改。 */
    private val BRANDS = listOf(
        Brand("中通快递", listOf("中通快递", "中通速递", "中通快运", "中通")),
        Brand("申通快递", listOf("申通快递", "申通速递", "申通")),
        Brand("圆通速递", listOf("圆通速递", "圆通快递", "圆通")),
        Brand("韵达快递", listOf("韵达快递", "韵达速递", "韵达")),
        Brand("顺丰速运", listOf("顺丰速运", "顺丰快递", "顺丰")),
        Brand("极兔速递", listOf("极兔速递", "极兔快递", "极兔")),
        Brand("中国邮政", listOf("中国邮政", "邮政速递", "邮政快递", "邮政", "EMS")),
        Brand("京东物流", listOf("京东物流", "京东快递", "京东")),
        Brand("德邦快递", listOf("德邦快递", "德邦物流", "德邦")),
        Brand("百世快递", listOf("百世快递", "百世汇通", "百世", "汇通快运")),
        Brand("天天快递", listOf("天天快递")),
        Brand("跨越速运", listOf("跨越速运", "跨越")),
        Brand("安能物流", listOf("安能物流", "安能")),
        Brand("宅急送", listOf("宅急送")),
        Brand("速尔快递", listOf("速尔快递", "速尔")),
        Brand("丹鸟", listOf("丹鸟")),
        // 代收点 / 柜不是承运公司：只在没有任何承运公司时才兜底显示
        Brand("菜鸟驿站", listOf("菜鸟驿站", "菜鸟直送", "菜鸟裹裹", "菜鸟"), tier = 1),
        Brand("丰巢", listOf("丰巢"), tier = 1)
    )

    /** 只有快递语境才启用识别，防止普通文本误命中品牌名 */
    private val HINT = Regex("""快递|速递|物流|速运|快运|取件|取货|包裹|快件|驿站|丰巢|自提|代收|运单|货号|提货""")

    /** 短信抬头【…】/ […] 通常是发件方，可信度仅次于「XX快递包裹」 */
    private val HEADER = Regex("""[【\[]([^\]】]{1,24})[\]】]""")

    /** 打分用的固定正则，避免在逐词循环里反复编译 */
    private val PARCEL_OWNER = Regex("""(?:包裹|快件)""")            // 明确是包裹承运方
    private val SENDER_TONE = Regex("""(?:提醒|通知|提示|为您|已发出|已揽收|派送|派件|送达|寄件|正在派)""")
    private val PICKUP_POINT = Regex("""(?:到|至|已到|已放|放在|地址|取件点|取件地址|取件地点|驿站|超市|柜|斜对面|对面)""")

    /** 短品牌词后若紧跟地址后缀，说明是地名（中通路 / 邮政局），不是公司 */
    private val BAD_SUFFIX = setOf(
        '路', '街', '道', '巷', '号', '镇', '村', '区', '县', '市', '楼', '栋',
        '苑', '园', '厦', '场', '店', '行', '局', '所', '馆', '院', '站'
    )

    private data class Hit(val name: String, val tier: Int, val score: Int, val pos: Int)

    /**
     * 上下文打分。分数越高越可信；同分时按出现位置靠前者。
     *  5 「XX快递包裹 / XX包裹」——明确是包裹的承运方，压过地址里的取件点名；
     *  4 出现在短信抬头【XX】里——发件方；
     *  3 「XX提醒您 / XX派送」等发件方语境；
     *  2 一般出现；
     *  1 「到/已到/地址/驿站…」之后的取件点名，可信度最低。
     */
    private fun score(text: String, keyLen: Int, pos: Int, header: String): Int {
        val end = pos + keyLen
        val before = text.substring(maxOf(0, pos - 14), pos)
        val after = text.substring(end, minOf(text.length, end + 10))

        if (PARCEL_OWNER.containsMatchIn(after.take(6))) return 5
        if (header.isNotEmpty() && header.contains(text.substring(pos, end))) return 4
        if (SENDER_TONE.containsMatchIn(after.take(8))) return 3
        if (PICKUP_POINT.containsMatchIn(before)) return 1
        return 2
    }

    /**
     * 从短信 / OCR 原文里识别快递公司名称；识别不到返回空串。
     * 优先级：承运公司(tier 0) > 代收点(tier 1)；同层内分数高者胜，同分取靠前出现。
     */
    fun courierOf(raw: String): String {
        if (raw.isBlank()) return ""
        // 短信气泡里的换行只是折行，按空格连接，避免跨行把公司名拆开
        val text = raw.replace(Regex("""[\r\n]+"""), " ")
        if (!HINT.containsMatchIn(text)) return ""
        val header = HEADER.find(text)?.groupValues?.getOrNull(1).orEmpty()

        val hits = mutableListOf<Hit>()
        for (b in BRANDS) {
            var best: Hit? = null
            for (key in b.keys) {
                var from = 0
                while (true) {
                    val p = text.indexOf(key, from)
                    if (p < 0) break
                    from = p + key.length
                    val next = text.getOrNull(p + key.length)
                    if (key.length <= 2 && next != null && next in BAD_SUFFIX) continue
                    val h = Hit(b.name, b.tier, score(text, key.length, p, header), p)
                    if (best == null || h.score > best.score || (h.score == best.score && h.pos < best.pos)) {
                        best = h
                    }
                }
            }
            best?.let { hits += it }
        }
        if (hits.isEmpty()) return ""
        return hits.sortedWith(
            compareBy<Hit> { it.tier }.thenByDescending { it.score }.thenBy { it.pos }
        ).first().name
    }
}
