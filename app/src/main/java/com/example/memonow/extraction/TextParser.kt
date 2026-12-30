package com.example.memonow.extraction

import com.example.memonow.model.Card
import com.example.memonow.model.CardKind
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * 本机文本抽取：16 类卡片共用的字段级识别。
 *
 * 设计原则（2026-11-11 修订，修复「取件地址填成店名、有效期填成品牌名」等错填）：
 *
 *  1) **只填有证据的字段**：显式标签（`地址:xxx`）> 该字段的语义规则 > 留空。
 *     绝不用原文剩余片段按序补空字段，绝不造「今天 / 0 元 / 待核对」等默认值。
 *     留空比填错安全，界面本来就提示「请核对」。
 *  2) **显式标签优先**：地址 / 场馆 / 接种点 / 疫苗名等实体字段先按标签直读，
 *     再用语义正则兜底；语义正则要求关键词前有实体名，不允许把「场馆」「接种点」
 *     「疫苗」这类标签词本身当成识别结果。
 *  3) **状态描述不是地址**：「已到达 XX 店 / 包裹已到达」是物流状态，不是取件地址。
 *     地址引导词里不含裸「到」，只认「地址 / 取件地点 / 请到 / 请至 / 位于」等明确引导。
 *  4) 结果一律是「待用户核对」的预填值，不静默入库。
 *
 * 公开 API（detectKind / parse / parseStrict / parseTime）保持不变，上层无需改动。
 */
object TextParser {

    private data class Slots(
        val train: String = "", val flight: String = "",
        val times: List<String> = emptyList(), val dates: List<String> = emptyList(),
        val monies: List<String> = emptyList(),
        val car: String = "", val seat: String = "", val seatCn: String = "", val seatNum: String = "",
        val gate: String = "", val from: String = "", val to: String = "",
        val code: String = "", val courier: String = "", val address: String = "", val valid: String = "",
        val plate: String = "", val area: String = "", val shop: String = "",
        val cinema: String = "", val hall: String = "", val venue: String = "", val vs: String = "",
        val bank: String = "", val dose: String = "", val vaccine: String = "", val site: String = "",
        val curNo: String = "", val myNo: String = "", val wait: String = "",
        val goods: String = "", val film: String = "", val concertName: String = "",
        val items: List<String> = emptyList()
    )

    /** 字段别名，用于「标签：值」直读 */
    private val ALIAS: Map<String, List<String>> = mapOf(
        "车次" to listOf("车次", "列车号"), "出发" to listOf("出发", "出发站", "始发站"),
        "到达" to listOf("到达", "到达站", "终点站"), "车厢" to listOf("车厢", "车箱"),
        "座位" to listOf("座位", "席位"), "发车时间" to listOf("发车时间", "发车", "开车时间"),
        "检票口" to listOf("检票口", "闸口"), "航班号" to listOf("航班号", "航班"),
        "起飞" to listOf("起飞时间", "起飞"), "登机口" to listOf("登机口"),
        "取件码" to listOf("取件码", "取件号", "取货码"), "地址" to listOf("地址", "取件地点", "取件点", "位置"),
        "有效期" to listOf("有效期", "截止时间"), "店铺" to listOf("店铺", "商家", "门店"),
        "取餐号" to listOf("取餐号", "取餐码", "取货号"), "备注" to listOf("备注", "说明"),
        "事项" to listOf("事项", "业务"), "当前号" to listOf("当前号", "叫号"),
        "我的号" to listOf("我的号", "您的号", "排队号"), "等待" to listOf("等待", "预计等待"),
        "内容" to listOf("内容", "文本"), "片名" to listOf("片名", "影片"),
        "影院" to listOf("影院", "影城"), "影厅" to listOf("影厅", "影厅号"),
        "场次" to listOf("场次", "开场"), "名称" to listOf("名称", "演出名"),
        "场馆" to listOf("场馆", "场地"), "时间" to listOf("时间"),
        "票档" to listOf("票档", "票价"), "对阵" to listOf("对阵", "比赛"),
        "车位/区域" to listOf("车位", "区域", "停车位"), "车牌" to listOf("车牌", "牌照"),
        "入口" to listOf("入口", "进口"), "出场时限" to listOf("出场时限", "离场时间"),
        "商品" to listOf("商品", "物品"), "金额" to listOf("金额", "费用", "总价"),
        "平台" to listOf("平台", "渠道"), "条目" to listOf("条目", "清单"),
        "银行" to listOf("银行"), "还款日" to listOf("还款日", "最后还款日"),
        "项目" to listOf("项目", "费用项"), "截止日" to listOf("截止日", "缴费截止"),
        "对象" to listOf("对象", "人物"), "日期" to listOf("日期"),
        "地点" to listOf("地点", "位置"), "目标时间" to listOf("目标时间", "目标"),
        "起始时间" to listOf("起始时间", "开始时间"), "剂次" to listOf("剂次", "针次"),
        "疫苗名" to listOf("疫苗名", "疫苗"), "接种点" to listOf("接种点", "接种地点")
    )

    /** 全部已知标签词：用于排除「把标签词本身当成值」，以及值的前瞻截断 */
    private val ALL_LABELS: Set<String> by lazy {
        (ALIAS.keys + ALIAS.values.flatten() + Card.FIELD_LABELS.values.flatten()).toSet()
    }

    /** 「空格 + 下一个标签」——用于把弱分隔读到的长值截断到本字段 */
    private val NEXT_LABEL: Regex by lazy {
        val names = ALL_LABELS.filter { it.length >= 2 }
            .sortedByDescending { it.length }
            .joinToString("|") { Regex.escape(it) }
        Regex("""\s+(?:$names)\s*[:：=是为]?""")
    }

    /** 值清洗：截断到下一个标签、去首尾标点；标签词本身不算有效值 */
    private fun clean(v: String): String {
        var x = NEXT_LABEL.split(v)[0].trim()
        x = x.trim(':', '：', '=', ' ', '\t', '　', ',', '，', ';', '；', '。', '|', '｜', '、', '-', '—')
        if (x.isEmpty() || x in ALL_LABELS) return ""
        // 「已到达 / 到达 / 到达」这类状态词单独出现时不是有效值
        if (x in setOf("至", "到", "为", "是", "前", "后", "已到达", "到达", "已到", "请到", "请至")) return ""
        return x
    }

    /**
     * 编码类字段（取件码 / 取餐号 / 车次 / 航班号 / 检票口 / 当前号…）的值必须是
     * **一个紧凑码**，绝不能夹带后面的中文说明或其它字段文字。
     *
     * 触发场景（2026-11-12 用户实测）：OCR 把通知截图的多个视觉块拼成一行，
     * 「取件码 A-1-617 快递状态 已到 取件地址 义和镇…」之间只有空格、没有标点，
     * [byLabel] 的弱分隔会把整行吞进取件码；卡片标题取 filled["取件码"]，也跟着变成一长串。
     */
    // 只列「值本来就是纯 ASCII 紧凑码」的字段；车牌含省份简称、车位可能是「地下2层」，不在此列。
    private val CODE_FIELDS = setOf(
        "取件码", "取餐号", "车次", "航班号", "检票口", "登机口",
        "当前号", "我的号"
    )
    private val CODE_TOKEN = Regex("""[A-Za-z0-9][A-Za-z0-9\-]{1,19}""")
    private fun isCodeChar(c: Char) =
        c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c == '-'

    /** 纯 ASCII 码原样保留；含中文/空白/标点时只取第一段紧凑码，其余丢弃。多码逐段净化。 */
    private fun cleanCode(v: String): String {
        val x = normalizeCode(v)
        if (x.isEmpty()) return ""
        // 多码：字段出口统一净化时不能把第二段丢掉，逐段只保留紧凑码
        if (x.any { it == ',' || it == '，' || it == '、' }) {
            return x.split(Regex("""[,，、]"""))
                .map { part ->
                    val p = part.trim()
                    if (p.all { isCodeChar(it) }) p else CODE_TOKEN.find(p)?.value.orEmpty()
                }
                .filter { it.isNotEmpty() }
                .distinct()
                .joinToString(", ")
        }
        if (x.all { isCodeChar(it) }) return x
        return CODE_TOKEN.find(x)?.value.orEmpty()
    }

    /** 多码按分隔符切开、逐段归一化、去重；单码走同一路径。 */
    private fun normalizeCodes(seq: String): String =
        seq.split(Regex("""[,，、]"""))
            .map { normalizeCode(it) }
            .filter { it.isNotEmpty() }
            .distinct()
            .joinToString(", ")

    // ---------------- 取件码：快递短信主流句式（2026-11-12 用户 5 张实测截图归纳） ----------------
    //
    // 真实句式（加粗处才是取件码）：
    //   【兔喜生活】…取件码为081102，地址:安平县义和镇中通快递
    //   【极兔速递】凭3-3-2457到义和镇大街005号取尾号6722包裹
    //   【欢猫驿站】…已到粮所极兔快递上来15米，煌中煌超市下来15米，请凭03-29373取件
    //   【多多代收点】凭5-5-2302到义和邮政快递取尾号3588包裹
    //   【申通快递】请凭M-1-4093到长乐街路村委会斜对面申通快递取您的快递
    //
    // 三条铁律：
    //  1) 只认「显式标签」或「凭」引导的紧凑码，不靠裸数字猜；
    //  2) 「取尾号XXXX包裹」的 XXXX 是手机号后四位，绝不能当取件码；
    //  3) 连字符可能是半角 - / 全角－ / 长横线—，OCR 还会在数字间插空格，统一归一化。
    // 刻意排除「运单码 / 运单号 / 快件编号 / 订单号」这类物流单号词：它们不是取件码，
    // 收进来会把运单号误填进卡片，宽松正则正是在这里会误判，我们不跟。
    private val PICKUP_LABELS =
        """(?:取件码|取件号|取件编号|取件编码|取货码|取货号|提货码|提货号|提货编号|提货编码|签收码|签收编码|收货编码|操作码|包裹码|货品码|快件码|取餐号|取餐码|货号|取票码|取件編號|提貨號碼|快遞碼|包裹碼|貨品碼)"""
    private val PICKUP_GUIDE = """(?:凭|憑|請憑|请用)"""
    private val CODE_BODY = """[A-Za-z0-9]+(?:[\-－—–‐‑][A-Za-z0-9]+)*"""
    /** 一条短信多个取件码：「取件码 081102、081103」或「081102, 081103」 */
    private val CODE_SEQ = CODE_BODY + """(?:\s*[,，、]\s*""" + CODE_BODY + ")*"
    private val TAIL_NO = Regex("""尾\s*号\s*[:：]?\s*\d{3,6}""")
    private val WAYBILL_NO = Regex("""(?:运单|单号|快递单号|订单号)\s*[:：]?\s*[A-Za-z0-9]{6,}""")
    private val PARCEL_HINT = Regex("""凭|取件|取货|快递|包裹|驿站|自提|货号|提货|代收|取餐""")

    /** 全角/长横线统一成半角 -，压掉码内部空格；只用于编码类值。 */
    private fun normalizeCode(v: String): String {
        var x = v.trim().replace(Regex("""[－—–‐‑]"""), "-")
        x = x.replace(Regex("""\s*-\s*"""), "-").replace(Regex("""\s+"""), "")
        return x.trim('-', ':', '：', '=', ' ', ',', '，', '。', ';', '；')
    }

    /**
     * OCR 视觉折行合并：短信气泡里的换行只是折行，不是语义分段。
     * 必须用「空格」连接，不能删掉直接拼接——2026-11-13 实测整屏截图 OCR 把
     * 「…1742」和下一行「3.9W」直接粘成「17423」，被裸数字兜底抓成假取件码。
     */
    private fun flatten(t: String): String =
        t.replace(Regex("""[\r\n]+"""), " ").replace(Regex("""[ \t\u3000]+"""), " ")

    /** 独占整行的紧凑码：整行 trim 后必须完全匹配 CODE_BODY，长度 4~20。 */
    private val STANDALONE_CODE = Regex("""^$CODE_BODY$""")

    /**
     * 通知栏卡片 OCR「两栏被拆散」兜底（2026-12-01 用户实测）。
     *
     * 原图是「标签在左、值在右」的通知卡片：
     *   取件码  294098
     * 整屏 OCR 后标签和值被拆成两行，中间还插入状态栏网速等噪声：
     *   取件码 / 557 D令洲2 / 地址 / … / 294098 / …
     * 此时 A 规则会把「557」当成取件码（假码），真码 294098 反而因「裸数字不猜」被丢弃。
     *
     * 强约束（缺一不启用，保证普通短信/噪声文本零改动）：
     *  1) 必须存在「取件码」类标签**独占整行**（两栏拆散的典型特征）；
     *  2) 只取**独占一行的纯紧凑码**（长度 4~20、纯 ASCII 码/连字符）。
     * 这样状态栏 557（后跟中文）、时间 11/29、尾号等都不满足，绝不裸数字乱猜。
     * 找不到就返回空，交给调用方继续走 A/B 或留空让用户手填。
     */
    private fun standaloneCodeLine(t: String): String {
        val labelAlone = Regex("""(?m)^[ \t]*$PICKUP_LABELS[ \t]*[:：=]?[ \t]*$""")
        if (!labelAlone.containsMatchIn(t)) return ""
        return t.lines()
            .map { it.trim().replace(Regex("""\s*[-－—–‐‑]\s*"""), "-") }
            .firstOrNull { line -> line.length in 4..20 && STANDALONE_CODE.matches(line) }
            ?.let { normalizeCode(it) } ?: ""
    }

    /** 取件码专用抽取，替代旧的「标签兜底裸数字」逻辑。 */
    private fun pickupCodeOf(t: String): String {
        val flat = flatten(t)
        // OCR 常在连字符两侧插空格、或把半角 - 认成全角－/长横线—：先统一成半角紧凑码。
        // 必须前置到「抽取之前」——后置的 normalizeCode 救不回已被截断的 "3"。
        val glued = Regex("""\s*[-－—–‐‑]\s*""").replace(flat, "-")
        // 再把「尾号」「运单/单号」挖掉，杜绝 3588 / 6722 / 9959 / 单号尾数被误取
        val safe = WAYBILL_NO.replace(TAIL_NO.replace(glued, " "), " ")
        // 通知栏两栏拆散：优先取「独占一行的紧凑码」，避免 A 把下一行状态栏噪声 557 当码。
        val detached = standaloneCodeLine(t)
        if (detached.isNotEmpty()) return detached
        // A) 显式标签：取件码为081102 / 取货码1-3-4311 / 请凭取件码 13-DD144
        //    支持一条短信多个码（逗号 / 顿号分隔），逐段归一化后去重。
        //    2026-11-17 补「括号包裹」：拼多多/代收点通知常写成「取件码(6-6-5164)」
        //    「取件码（081102）」，码被圆括号包住；此前标签后要求直接跟码，括号挡住匹配。
        Regex(PICKUP_LABELS + """\s*[:：=]?\s*[为是]?\s*[（(]?\s*(""" + CODE_SEQ + """)\s*[）)]?""")
            .find(safe)?.let { return normalizeCodes(it.groupValues[1]) }
        // B) 「凭 / 请用」引导：凭3-3-2457 / 请凭03-29373取件 / 20:00前凭1-3-9884
        //    同样兼容「凭(6-6-5164)」这类括号包裹写法。
        Regex(PICKUP_GUIDE + """\s*[（(]?\s*(""" + CODE_SEQ + """)\s*[）)]?""").find(safe)?.let {
            return normalizeCodes(it.groupValues[1])
        }
        // 没有「显式标签」或「凭」引导 → 留空，绝不靠裸数字猜。
        //
        // 2026-11-13 用户实测回归：整屏短信截图经 ML Kit 中文 OCR 后，状态栏时间(22:13)、
        // 充电功率(3.9W)、电流(1.04A)、5G、孤立数字、拼音注音全被当成文字读进来，
        // 真正的「取件码为081102」反而整行丢失。旧版 C 兜底 `\d{4,8}` 从噪声里抓出
        // 「1742」，再叠加 flatten 换行拼接变成「17423」，看起来更像真码、误导性更强。
        // 真快递短信几乎必然带「取件码 / 取货码 / 凭」之一（5 张实测截图 + 公开模板均如此），
        // 读不出就留空让用户手填，比填一个假码安全——这是设计原则第 1 条「只填有证据的字段」。
        return ""
    }

    /** 标点切段：一段里通常只含一个字段，避免跨字段吞值 */
    private fun segments(t: String): List<String> =
        t.split(Regex("""[,，;；。|｜、\n]+""")).map { it.trim() }.filter { it.isNotBlank() }

    /** 标签必须处于词首（前面不能是中文/字母/数字），避免「万达影城」里的「影城」被当成标签 */
    private val LABEL_HEAD = """(?<![\u4e00-\u9fa5A-Za-z0-9])"""

    /**
     * 标签直读：只认「标签 + 明确分隔符 + 值」。
     * 强分隔（:/：/=/为/是）优先，弱分隔（空白）次之；值不等于标签词本身。
     */
    private fun byLabel(t: String, f: String): String {
        val names = (ALIAS[f].orEmpty() + f).distinct().sortedByDescending { it.length }
        for (seg in segments(t)) {
            for (n in names) {
                // 强分隔符
                Regex(LABEL_HEAD + Regex.escape(n) + """\s*[:：=]\s*([^,，;；。|｜、\n]+)""")
                    .find(seg)?.let {
                        val v = clean(it.groupValues[1])
                        if (v.isNotBlank()) return v
                    }
                // 「为 / 是」作分隔符：取件码为081102
                Regex(LABEL_HEAD + Regex.escape(n) + """\s*[为是]\s*([^,，;；。|｜、\n]+)""")
                    .find(seg)?.let {
                        val v = clean(it.groupValues[1])
                        if (v.isNotBlank()) return v
                    }
                // 弱分隔符：场馆 梅赛德斯奔驰文化中心
                Regex(LABEL_HEAD + Regex.escape(n) + """\s+([^,，;；。|｜、\n]+)""")
                    .find(seg)?.let {
                        val v = clean(it.groupValues[1])
                        if (v.isNotBlank() && v !in ALL_LABELS) return v
                    }
            }
        }
        return ""
    }

    // ---------------- 地址：显式标签 > 明确引导词 > 留空 ----------------

    /** 显式地址标签（长词优先） */
    private val ADDR_LABELS = listOf(
        "取件地址", "取货地址", "取餐地址", "门店地址", "收货地址", "自提地址",
        "取件地点", "取货地点", "取餐地点", "取件点", "自提点", "取餐点", "取件处",
        "地址", "位置", "地点"
    )

    /** 明确的位置引导动词（不含裸「到」，避免命中「已到达 / 签到」） */
    private val ADDR_GUIDES = listOf("请到", "请至", "请前往", "前往", "位于")

    /** 尾部动词短语：只切「空格/逗号 + 取件、取餐…」，保护「一楼取餐区」这类地名 */
    private val ADDR_TAIL = Regex("""(?:^|[\s,，])(?:取件|取餐|领取|取货|自提|凭码|凭)[^,，;；。|｜、\n]*$""")

    private fun cleanAddress(v: String): String {
        var x = NEXT_LABEL.split(v)[0].trim()
        x = ADDR_TAIL.replace(x, "").trim()
        return clean(x)
    }

    // ---------------- 柜号 / 格口 ----------------
    private val CN_DIGITS = mapOf(
        '零' to 0, '〇' to 0, '一' to 1, '二' to 2, '两' to 2, '三' to 3,
        '四' to 4, '五' to 5, '六' to 6, '七' to 7, '八' to 8, '九' to 9
    )

    /** 中文数字柜号归一化为阿拉伯数字：「四」→4、「十五」→15、「一百零五」→105 */
    private fun normalizeLockerNumber(raw: String): String {
        if (raw.isEmpty() || raw.all { it in '0'..'9' }) return raw
        var total = 0
        var current = 0
        for (c in raw) {
            when {
                CN_DIGITS.containsKey(c) -> current = CN_DIGITS[c]!!
                c == '十' -> { total += (if (current == 0) 1 else current) * 10; current = 0 }
                c == '百' -> { total += (if (current == 0) 1 else current) * 100; current = 0 }
                else -> return raw // 非法字符，原样返回
            }
        }
        return (total + current).toString()
    }

    private val LOCKER = Regex("""([0-9]+|[零〇一二两三四五六七八九十百]+)号(?:柜|快递柜|丰巢柜|蜂巢柜|熊猫柜|兔喜快递柜)""")
    private val COMP_BEFORE = Regex("""([A-Za-z0-9][A-Za-z0-9\-*—_]*)\s*格口""")
    private val COMP_PREFIX = Regex("""格口\s*[:：]?\s*([A-Za-z0-9][A-Za-z0-9\-*—_]*)""")
    private val COMP_AFTER_LOCKER = Regex("""(?:[0-9]+|[零〇一二两三四五六七八九十百]+)号(?:柜|快递柜|丰巢柜|蜂巢柜|熊猫柜|兔喜快递柜)\s*(?:领取|取件)?\s*([A-Za-z0-9][A-Za-z0-9\-*—_]*)""")
    /** 紧跟数字后的计量单位词 → 是时长/费用，不是格口，如「7号柜36小时免费」 */
    private val UNIT_AFTER = Regex("""^(小时|天|日|分钟|秒|元|件|个|月|年|折)""")

    /** 柜号 + 格口归一化后的补充说明；没有柜体信息返回空。 */
    private fun lockerTail(t: String): String {
        val lm = LOCKER.find(t) ?: return ""
        val locker = lm.value.replaceFirst(lm.groupValues[1], normalizeLockerNumber(lm.groupValues[1]))
        var comp = COMP_BEFORE.find(t)?.groupValues?.get(1).orEmpty()
        if (comp.isEmpty()) comp = COMP_PREFIX.find(t)?.groupValues?.get(1).orEmpty()
        if (comp.isEmpty()) {
            val m = COMP_AFTER_LOCKER.find(t)
            if (m != null) {
                val candidate = m.groupValues[1]
                val after = t.substring(m.range.last + 1)
                if (candidate.isNotEmpty() && !UNIT_AFTER.containsMatchIn(after)) comp = candidate
            }
        }
        return if (comp.isEmpty()) locker else locker + comp + "格口"
    }

    /** 地址 + 柜号/格口补充说明；地址为空或已包含时不改（设计原则「只填有证据的字段」）。 */
    private fun appendLocker(t: String, addr: String): String {
        if (addr.isBlank()) return addr
        val tail = lockerTail(t)
        if (tail.isEmpty() || addr.contains(tail)) return addr
        return (addr + " " + tail).trim()
    }

    private fun addressOf(t: String): String = appendLocker(t, addressCore(t))

    /**
     * 地址专用抽取。
     * 关键：显式标签优先于位置推断；「已到达 XX 店」不参与匹配，因为它不是地址。
     */
    private fun addressCore(t: String): String {
        val segs = segments(t)
        // 1) 显式标签：地址:xxx / 取件地点:xxx / 地址 xxx
        //    长词优先 + 词首约束，保证「取件地点」不会被内部的「地址/地点」抢先命中
        for (seg in segs) {
            for (n in ADDR_LABELS) {
                Regex(LABEL_HEAD + Regex.escape(n) + """\s*[:：=]\s*([^,，;；。|｜、\n]+)""")
                    .find(seg)?.let {
                        val v = cleanAddress(it.groupValues[1])
                        if (v.isNotBlank()) return v
                    }
                Regex(LABEL_HEAD + Regex.escape(n) + """\s+([^,，;；。|｜、\n]+)""")
                    .find(seg)?.let {
                        val v = cleanAddress(it.groupValues[1])
                        if (v.isNotBlank() && v !in ALL_LABELS) return v
                    }
                // 无分隔直读（2026-12-01 通知栏 OCR 实测）：两栏拆散后标签和值粘连，
                // 如「取件地址临江安平义和店」没有空格/冒号。只认紧跟的中文值（≥2 字），
                // 由 cleanAddress 的 NEXT_LABEL 截断防止吞入下一个标签词。
                Regex(LABEL_HEAD + Regex.escape(n) + """([\u4e00-\u9fa5][^,，;；。|｜、\n]{1,})""")
                    .find(seg)?.let {
                        val v = cleanAddress(it.groupValues[1])
                        if (v.isNotBlank() && v !in ALL_LABELS) return v
                    }
            }
        }
        // 2) 明确引导动词：请到 / 请至 / 位于 …
        for (seg in segs) {
            for (n in ADDR_GUIDES) {
                Regex(LABEL_HEAD + Regex.escape(n) + """\s*([^,，;；。|｜、\n]+)""")
                    .find(seg)?.let {
                        val v = cleanAddress(it.groupValues[1])
                        if (v.isNotBlank()) return v
                    }
            }
        }
        // 3) 快递短信句式（2026-11-12 用户 5 张实测截图归纳）
        //    仅在文本带快递特征时启用，且排在显式标签之后：
        //    「…已到达临江安平义和店，取件码为081102，地址:xxx」仍以显式地址为准，
        //    不会把物流状态里的店名当成地址。
        if (PARCEL_HINT.containsMatchIn(t)) {
            val flat = flatten(t)
            // 3a) 凭X到Y取… / 凭X至Y取…：「到/至」后到第一个取件动词之前是地址
            Regex("""凭[^,，。;；到至]{0,40}?(?:到|至)(.+?)(?:取件|取货|取餐|领取|取您的|取自|取尾号|取|拿|详询|，详|$)""")
                .find(flat)?.let {
                    val v = cleanAddress(it.groupValues[1])
                    if (v.isNotBlank() && v.length >= 2) return v
                }
            // 3b) 已到Y，请凭X取件：「已到」后到「，请凭 / ,请 / 凭码」之前是地址。
            //     图三韵达地址含逗号与「上来15米/下来15米」方位描述，必须整段保留，
            //     绝不能按逗号切段只留前半截。
            Regex("""已到(?!达)(.+?)(?:[,，]\s*请?凭|[,，]请|凭[A-Za-z0-9]|取件码|取货码|$)""")
                .find(flat)?.let {
                    val v = cleanAddress(it.groupValues[1])
                    if (v.isNotBlank() && v.length >= 2) return v
                }
            // 3c) 已放Y / 放在Y：驿站模板（已放恒大华府妈妈驿站，取件码…）
            //     2026-11-17 补「已存放至」：拼多多通知写「商品已存放至义和服务站代收点」，
            //     旧规则只认「已存放于」，「至/于」一字之差导致地址整段漏掉。
            Regex("""(?:已放|放在|已存放于|已存放至|已放至)(.+?)(?:[,，。;；]|取件|请及时|$)""")
                .find(flat)?.let {
                    val v = cleanAddress(it.groupValues[1])
                    if (v.isNotBlank() && v.length >= 2) return v
                }
        }
        // 4) 没有可靠证据 → 留空
        return ""
    }

    private fun first(t: String, re: Regex, group: Int = 0): String =
        re.find(t)?.groupValues?.getOrNull(group).orEmpty()

    private fun all(t: String, re: Regex): List<String> =
        re.findAll(t).map { it.value }.toList()

    /** 场馆 / 接种点后缀 */
    private val VENUE_SUFFIX = """(?:体育场|体育馆|足球场|球馆|文化中心|中心|梅奔)"""
    private val SITE_SUFFIX = """(?:卫生服务中心|社区卫生中心|接种门诊|医院|卫生院)"""

    /**
     * 引导词后的实体名：只取引导词之后到实体后缀之前的最短片段。
     * 杜绝「周杰伦演唱会地点在梅赛德斯奔驰文化中心」「场馆浦东足球场」把引导词吞进值里。
     */
    private fun guidedEntity(t: String, guide: String, suffix: String, maxLen: Int = 20): String =
        Regex("""(?:$guide)\s*[:：=]?\s*([\u4e00-\u9fa5A-Za-z0-9·]{2,$maxLen}?(?:$suffix))""")
            .find(t)?.groupValues?.get(1).orEmpty()

    /** 完整「日期 + 时刻」相邻片段：用于把「2026-11-22 14:30 起飞」还原为完整时刻 */
    private val DATETIME_SPAN = Regex("""\d{4}[-/年]\d{1,2}[-/月]\d{1,2}日?\s*\d{1,2}[:：]\d{2}""")

    private fun slotTime(t: String, times: List<String>): String {
        val hhmm = times.firstOrNull().orEmpty()
        if (hhmm.isBlank()) return ""
        DATETIME_SPAN.findAll(t).map { it.value.replace('：', ':').replace(Regex("""\s+"""), " ") }
            .firstOrNull { it.endsWith(" $hhmm") }?.let { return it }
        return hhmm
    }

    private val VS_RE = Regex("""([\u4e00-\u9fa5A-Za-z0-9]{2,12})(\s*(?:vs|VS|对阵|对)\s*)([\u4e00-\u9fa5A-Za-z0-9]{2,12})""")
    private val LEAGUE_PREFIX = Regex("""^(?:中超联赛|中甲联赛|英超联赛|西甲联赛|德甲联赛|意甲联赛|法甲联赛|欧冠联赛|中超|中甲|中乙|英超|西甲|德甲|意甲|法甲|欧冠|亚冠|NBA|CBA|世界杯|亚洲杯|足协杯|联赛)\s*""")
    /** 疫苗名不得包含「去接种 / 明早 / 提醒」等动词、时间状语 */
    private val VACCINE_VERB = Regex("""[去打注接提醒明今昨前往请到在带别忘您我]""")

    private fun slots(t: String): Slots {
        val route = Regex("""([\u4e00-\u9fa5A-Za-z0-9·]{2,12})\s*(?:→|➜|—>|->|至)\s*([\u4e00-\u9fa5A-Za-z0-9·]{2,12})""").find(t)
        val carSeat = Regex("""(\d{1,3})\s*车(?:厢)?\s*(\d{1,3}\s*[A-Fa-f]?|[A-Fa-f]\s*\d{1,2})\s*座?""").find(t)

        val datesRe = Regex("""\d{4}[-/年]\d{1,2}[-/月]\d{1,2}日?|\d{1,2}月\d{1,2}日""")
        val timesRe = Regex("""\d{1,2}[:：]\d{2}""")
        val times = all(t, timesRe).map { it.replace('：', ':') }
        // 取件码走专用句式抽取：只认「取件码为X」「凭X」「请凭X取件」，
        // 排除「尾号 / 运单号」，且不再做裸数字兜底（见 pickupCodeOf 注释）。
        val code = pickupCodeOf(t)

        val valid = first(
            t,
            Regex("""(?:有效期|截止时间|截止|出场时限)\s*(?:至|到|为|是)?\s*[:：=]?\s*(\d{4}[-/年]\d{1,2}[-/月]\d{1,2}日?|\d{1,2}月\d{1,2}日|\d{1,2}[:：]\d{2})"""),
            1
        ).ifBlank { first(t, Regex("""(\d{1,2}[:：]\d{2})\s*前"""), 1).replace('：', ':') }

        val vaccineName = first(t, Regex("""([\u4e00-\u9fa5A-Za-z0-9]{2,8})疫苗"""), 1)
            .takeIf { it.isNotBlank() && !VACCINE_VERB.containsMatchIn(it) }
            ?.let { it + "疫苗" }.orEmpty()

        return Slots(
            train = first(t, Regex("""(?<![A-Za-z0-9])([GDCZKTS]\d{2,5})(?![A-Za-z0-9])"""), 1),
            flight = first(t, Regex("""(?<![A-Za-z0-9])([A-Z]{2}\d{2,4})(?![A-Za-z0-9])"""), 1),
            times = times,
            dates = all(t, datesRe),
            monies = all(t, Regex("""[¥￥]\s*\d[\d,]*(?:\.\d{1,2})?|\d[\d,]*(?:\.\d{1,2})?\s*(?:元|块)""")),
            car = carSeat?.groupValues?.getOrNull(1).orEmpty(),
            seat = carSeat?.groupValues?.getOrNull(2).orEmpty().replace(" ", ""),
            seatCn = first(t, Regex("""\d{1,3}\s*排\s*\d{1,3}\s*座""")).replace(" ", ""),
            seatNum = first(t, Regex("""\b\d{1,2}[A-F]\b""")),
            gate = first(t, Regex("""(?:检票口|登机口|闸口|检票)\s*[:：=]?\s*([A-Za-z]?\s*\d{1,3}\s*[A-Za-z]?)"""), 1).replace(" ", ""),
            from = route?.groupValues?.getOrNull(1).orEmpty(),
            to = route?.groupValues?.getOrNull(2).orEmpty(),
            code = code,
            courier = CourierParser.courierOf(t),
            address = addressOf(t),
            valid = valid.replace('：', ':'),
            // 新能源车牌 6 位（沪AD12345），普通车牌 5 位（沪A12345），后边界必须不是字母数字
            plate = first(t, Regex("""[\u4e00-\u9fa5][A-Z][·\-]?[A-Z0-9]{5,6}(?![A-Z0-9])""")),
            area = first(t, Regex("""[A-Z]\d{1,2}[-－][A-Z]?\d{1,3}|[A-Z]\d{1,2}\s*层|地下\s*\d\s*层|[BF]\d{1,2}""")),
            // 实体名一律要求关键词前有 ≥2 个字符，避免把标签词本身当成值
            shop = first(t, Regex("""[\u4e00-\u9fa5A-Za-z0-9]{2,}(?:咖啡|餐厅|奶茶|面包|便利|食堂|小店|商铺|门店|店)""")),
            cinema = first(t, Regex("""[\u4e00-\u9fa5A-Za-z0-9]{2,}(?:影城|影院|影剧院)""")),
            hall = first(t, Regex("""\d+\s*号厅|IMAX\s*\d*\s*号?厅?|[A-Z]\s*厅""")),
            venue = guidedEntity(t, """地点在|场馆(?:在)?|场地(?:在)?|位于|举办地|在""", VENUE_SUFFIX)
                .ifBlank { first(t, Regex("""([\u4e00-\u9fa5A-Za-z0-9·]{2,12}$VENUE_SUFFIX)"""), 1) },
            vs = VS_RE.find(t)?.let { m ->
                LEAGUE_PREFIX.replace(m.groupValues[1], "") + m.groupValues[2] + m.groupValues[3]
            }.orEmpty(),
            bank = first(t, Regex("""招商银行|工商银行|建设银行|农业银行|中国银行|交通银行|浦发银行|中信银行|民生银行|光大银行|平安银行|兴业银行|广发银行|招行|工行|建行|农行|中行|交行"""))
                .ifBlank { first(t, Regex("""[\u4e00-\u9fa5]{2,}银行""")) },
            dose = first(t, Regex("""第[一二三四五六七八九十\d]+[针剂次]|加强针|首针""")),
            vaccine = vaccineName,
            site = guidedEntity(t, """接种点(?:在)?|接种地点(?:在)?|前往|地点在|在""", SITE_SUFFIX)
                .ifBlank { first(t, Regex("""([\u4e00-\u9fa5]{2,12}$SITE_SUFFIX)"""), 1) },
            curNo = first(t, Regex("""(?:当前号|叫号|现在叫到|现号)\s*[:：=]?\s*([A-Z]?\d{2,4})"""), 1),
            myNo = first(t, Regex("""(?:我的号|您的号|取号|排队号)\s*[:：=]?\s*([A-Z]?\d{2,4})"""), 1),
            // 只取「数字 + 单位」；「3 号窗口」是窗口编号，不是等待人数/时长
            wait = Regex("""(\d+)\s*(分钟|人|位|号(?!窗口|厅|柜|房|铺|座|门|楼|包|箱))""")
                .find(t)?.let { it.groupValues[1] + it.groupValues[2] }.orEmpty(),
            goods = first(t, Regex("""(?:已发货|已下单|已购买|购买了|下单成功)\s*[:：]\s*([^,，;；。|｜、\n]+)"""), 1)
                .ifBlank { first(t, Regex("""(?:您)?购买的?([^,，;；。|｜、\n]{2,20}?)(?=已发货|已下单|已购买|购买了|下单成功|[,，;；。|｜\n]|$)"""), 1) }
                .ifBlank { first(t, Regex("""(?:已发货|已下单|已购买|购买了|下单成功)\s+([^,，;；。|｜、\n]{2,20})"""), 1) },
            film = first(t, Regex("""《([^》]+)》"""), 1),
            concertName = first(t, Regex("""[\u4e00-\u9fa5A-Za-z0-9·]{2,20}(?:演唱会|音乐会|音乐节|话剧|演出)""")),
            items = t.split(Regex("""[\n|｜,，、;；]+""")).map { it.trim() }.filter { it.isNotBlank() }
        )
    }

    /**
     * 单字段求值：显式标签 > 语义规则 > 留空。
     * 「内容 / 条目」是整段原文的搬运，属于明确语义，直接返回。
     */
    /**
     * 这些字段的语义规则比标签直读更精确（标签直读会带上「至 / 约 / 前」等衬字）。
     * 「快递公司」也在此列：它由 [CourierParser] 扫整段原文识别，若走 byLabel 的弱分隔
     * 会把「快递公司提醒您…」里的衬字当成值，且会漏掉【中通快递】这类抬头写法。
     *
     * 2026-11-13 补「取件码 / 取餐号」：byLabel 按 [,，、] 切段后弱分隔只会读到第一个码，
     * 会把「取件码 081102、081103」截成 081102；且它曾把 OCR 整行吞进编码字段。
     * 取件码一律走 [pickupCodeOf] 的专用句式抽取（假码防护与多码都在这条路上）。
     */
    private val SEMANTIC_FIRST = setOf(
        "有效期", "出场时限", "等待", "快递公司", "取件码", "取餐号", "车牌"
    )

    private fun fieldValue(f: String, s: Slots, t: String): String {
        val raw = fieldValueRaw(f, s, t)
        // 编码类字段出口统一净化：OCR 弱分隔吞进来的中文说明在这里被彻底剥掉。
        var v = if (f in CODE_FIELDS) cleanCode(raw) else raw
        // 地址出口补柜号/格口：byLabel 可能抢在 addressOf 之前返回值，故在这里兜底追加。
        // 只对「地址」生效，不动 CHECKIN 等类的「地点」。
        if (f == "地址" && v.isNotBlank()) v = appendLocker(t, v)
        return v
    }

    private val TIME_ONLY = Regex("""^\d{1,2}[:：]\d{2}$""")

    private fun fieldValueRaw(f: String, s: Slots, t: String): String {
        if (f == "内容") return t.trim()
        if (f == "条目") return s.items.joinToString("|")

        if (f !in SEMANTIC_FIRST) {
            val labelled = byLabel(t, f)
            // 「到达 18:00 / 出发 14:30」是时刻，不是站名，交给航线/车次线路规则
            if (labelled.isNotBlank() &&
                !((f == "出发" || f == "到达") && TIME_ONLY.matches(labelled))
            ) return labelled
        }

        return when (f) {
            "车次" -> s.train
            "出发" -> s.from
            "到达" -> s.to
            "车厢" -> s.car
            "座位" -> s.seat.ifBlank { s.seatCn.ifBlank { s.seatNum } }
            "发车时间", "起飞" -> slotTime(t, s.times)
            "检票口", "登机口" -> s.gate
            "航班号" -> s.flight
            "取件码", "取餐号" -> s.code
            "快递公司" -> s.courier
            "地址", "地点" -> s.address
            "有效期" -> s.valid
            "店铺" -> s.shop
            "当前号" -> s.curNo
            "我的号" -> s.myNo
            "等待" -> s.wait
            "片名" -> s.film
            "名称" -> s.concertName
            "影院" -> s.cinema
            "影厅" -> s.hall
            "场次" -> slotTime(t, s.times)
            "场馆" -> s.venue
            "时间" -> slotTime(t, s.times).ifBlank { s.dates.firstOrNull().orEmpty() }
            "票档", "金额" -> s.monies.firstOrNull().orEmpty()
            "对阵" -> s.vs
            "车位/区域" -> s.area
            "车牌" -> s.plate
            "出场时限" -> s.valid.ifBlank { slotTime(t, s.times) }
            "商品" -> s.goods
            "银行" -> s.bank
            "还款日", "截止日", "日期" -> s.dates.firstOrNull().orEmpty()
            "目标时间" -> s.dates.firstOrNull() ?: slotTime(t, s.times)
            "起始时间" -> slotTime(t, s.times).ifBlank { s.dates.firstOrNull().orEmpty() }
            "剂次" -> s.dose
            "疫苗名" -> s.vaccine
            "接种点" -> s.site
            // 事项 / 备注 / 平台 / 项目 / 对象 / 入口 等只认显式标签，识别不到就留空
            else -> ""
        }
    }

    /** 逐字段填充：只返回「从原文识别到」的字段，空值不返回；绝不推断、绝不兜底 */
    private fun extract(kind: CardKind, raw: String): Map<String, String> {
        val text = raw.trim()
        if (text.isBlank()) return emptyMap()
        val labels = Card.FIELD_LABELS[kind].orEmpty()
        val s = slots(text)
        val out = linkedMapOf<String, String>()
        for (f in labels) {
            val v = try {
                fieldValue(f, s, text)
            } catch (_: Exception) {
                ""
            }.trim()
            if (v.isNotBlank()) out[f] = v
        }
        return out
    }

    /** 自动填充（用户核对）：只填有证据的字段 */
    fun parse(kind: CardKind, raw: String): Map<String, String> = extract(kind, raw)

    /**
     * 严格模式：与 [parse] 一致（引擎已不再做兜底推断）。
     * 供自动草稿链路判断「这条通知有没有可用的结构化信息」，保留 API 兼容。
     */
    fun parseStrict(kind: CardKind, raw: String): Map<String, String> = extract(kind, raw)

    /** 加权语义信号：主语义（取件码 / 演唱会 / 提醒…）权重高于场景词（机场 / 场次 / 场馆…） */
    private data class KindSignal(val kind: CardKind, val re: Regex, val weight: Int, val cap: Int = 2)

    private val KIND_SIGNALS: List<KindSignal> = listOf(
        // 取拿
        KindSignal(CardKind.PARCEL, Regex("""取件码|取件号|取件编号|取件编码|取货码|取货号|提货码|提货编号|签收码|操作码|货品码|包裹码|快件码|取票码|取件編號|提貨號碼"""), 12),
        KindSignal(CardKind.PARCEL, Regex("""快递|速递|包裹|驿站|丰巢|自提柜|代收|取件|取货|提货|货号|快件"""), 6),
        KindSignal(CardKind.PARCEL, Regex("""(?:^|[^A-Za-z0-9])凭\s*[A-Za-z0-9]"""), 4),
        KindSignal(CardKind.MEAL, Regex("""取餐号|取餐码|出餐|取餐|外卖|取货号"""), 12),
        KindSignal(CardKind.QUEUE, Regex("""叫号|当前号|我的号|排队号|取号"""), 12),
        KindSignal(CardKind.QUEUE, Regex("""排队|预计等待"""), 4),
        // 出行
        KindSignal(CardKind.TRAIN, Regex("""12306|车次|检票口|高铁|动车|列车|发车|车厢"""), 12),
        KindSignal(CardKind.TRAIN, Regex("""(?<![A-Za-z0-9])[GDCZKTS]\d{2,5}(?![A-Za-z0-9])"""), 8, 1),
        KindSignal(CardKind.FLIGHT, Regex("""航班|登机|起飞|机票|航站楼|值机"""), 10),
        KindSignal(CardKind.FLIGHT, Regex("""(?<![A-Za-z0-9])[A-Z]{2}\d{2,4}(?![A-Za-z0-9])"""), 8, 1),
        KindSignal(CardKind.FLIGHT, Regex("""机场"""), 3),
        KindSignal(CardKind.PARKING, Regex("""停车|车位|车牌|出场时限"""), 12),
        // 票务
        KindSignal(CardKind.MOVIE, Regex("""电影|影院|影城|影剧院|IMAX""", RegexOption.IGNORE_CASE), 10),
        KindSignal(CardKind.MOVIE, Regex("""《[^》]+》"""), 6, 1),
        KindSignal(CardKind.MOVIE, Regex("""场次|影厅"""), 3),
        KindSignal(CardKind.CONCERT, Regex("""演唱会|音乐会|音乐节|话剧|live""", RegexOption.IGNORE_CASE), 12),
        KindSignal(CardKind.CONCERT, Regex("""场馆|票档"""), 2),
        KindSignal(CardKind.MATCH, Regex("""赛事|球赛|对阵|比赛|联赛|\bvs\b""", RegexOption.IGNORE_CASE), 10),
        KindSignal(CardKind.MATCH, Regex("""场馆"""), 2),
        // 约会
        KindSignal(CardKind.REMINDER, Regex("""提醒|别忘|备忘"""), 10),
        KindSignal(CardKind.REMINDER, Regex("""吃药"""), 8),
        KindSignal(CardKind.CHECKIN, Regex("""签到|打卡"""), 8),
        KindSignal(CardKind.DATE, Regex("""约会|相亲"""), 12),
        KindSignal(CardKind.ANNIVERSARY, Regex("""纪念日|周年"""), 12),
        KindSignal(CardKind.VACCINE, Regex("""疫苗|接种|剂次"""), 8),
        // 钱物
        KindSignal(CardKind.SHOPPING, Regex("""已发货|已下单|已购买|下单成功|购物|订单|收货"""), 6),
        KindSignal(CardKind.SHOPPING, Regex("""金额|[¥￥]\s*\d|\d+\s*元"""), 8),
        KindSignal(CardKind.CREDIT, Regex("""信用卡|还款日|最后还款|账单.{0,12}还款"""), 12),
        KindSignal(CardKind.CREDIT, Regex("""银行"""), 4, 1)
    )

    /** 同分时按专一程度排序，避免泛化类型抢主语义 */
    private val KIND_TIE_ORDER: List<CardKind> = listOf(
        CardKind.CREDIT, CardKind.CONCERT, CardKind.MATCH, CardKind.MOVIE,
        CardKind.PARCEL, CardKind.MEAL, CardKind.QUEUE, CardKind.TRAIN,
        CardKind.FLIGHT, CardKind.PARKING, CardKind.ANNIVERSARY, CardKind.DATE,
        CardKind.VACCINE, CardKind.SHOPPING, CardKind.CHECKIN, CardKind.REMINDER
    )

    /**
     * 自动推断卡片类型：按主语义加权打分，而非固定顺序抢占。
     * 例：「演唱会门票 场次 19:30」→ 演唱会(12) > 场次(3)；
     *     「取件码1234，地址:机场东路菜鸟驿站」→ 取件码(12)+快递/驿站(12) > 机场(3)；
     *     「提醒：订单已发货，金额¥299」→ 购物(28) > 提醒(10)；
     *     「提醒：明早去接种疫苗，别忘带身份证」→ 提醒(20) > 疫苗/接种(16)。
     * 无强信号时统一回落到「提醒」，不返回已下线的类型。
     */
    fun detectKind(text: String): CardKind {
        if (text.isBlank()) return CardKind.REMINDER
        val scores = mutableMapOf<CardKind, Int>()
        for (s in KIND_SIGNALS) {
            val n = s.re.findAll(text).take(s.cap).count()
            if (n > 0) scores[s.kind] = (scores[s.kind] ?: 0) + n * s.weight
        }
        return scores.entries
            .sortedWith(compareByDescending<Map.Entry<CardKind, Int>> { it.value }
                .thenBy { KIND_TIE_ORDER.indexOf(it.key) })
            .firstOrNull()?.key ?: CardKind.REMINDER
    }

    /**
     * 把 "HH:mm" / "yyyy-MM-dd" / "11月11日 00:00" 等解析为毫秒。
     * SimpleDateFormat 对不带年份的格式会落在 1970 年，必须补当前年，
     * 否则卡片会被判成「已过期」而永远进不了「今天」。
     */
    fun parseTime(value: String?): Long? {
        if (value.isNullOrBlank()) return null
        val text = value.trim()
        for (f in listOf(
            "yyyy-MM-dd HH:mm:ss", "yyyy/MM/dd HH:mm:ss", "yyyy年MM月dd日 HH:mm:ss",
            "yyyy-MM-dd HH:mm", "yyyy/MM/dd HH:mm", "yyyy年MM月dd日 HH:mm",
            "yyyy-MM-dd", "yyyy/MM/dd", "yyyy年MM月dd日"
        )) {
            runCatching {
                val d = SimpleDateFormat(f, Locale.CHINA).parse(text) ?: return@runCatching
                return d.time
            }
        }
        for (f in listOf("MM-dd HH:mm", "MM月dd日 HH:mm", "MM月dd日", "MM-dd")) {
            runCatching {
                val d = SimpleDateFormat(f, Locale.CHINA).parse(text) ?: return@runCatching
                val now = Calendar.getInstance(Locale.CHINA)
                val cal = Calendar.getInstance(Locale.CHINA).apply {
                    time = d
                    set(Calendar.YEAR, now.get(Calendar.YEAR))
                    // 已过去超过 30 天，视为跨年的下一年
                    if (timeInMillis < now.timeInMillis - 30L * 24 * 60 * 60 * 1000) {
                        add(Calendar.YEAR, 1)
                    }
                }
                return cal.timeInMillis
            }
        }
        runCatching {
            val t = SimpleDateFormat("HH:mm", Locale.CHINA).parse(text) ?: return null
            val cal = Calendar.getInstance(Locale.CHINA).apply { time = t }
            val now = Calendar.getInstance(Locale.CHINA)
            cal.set(now.get(Calendar.YEAR), now.get(Calendar.MONTH), now.get(Calendar.DAY_OF_MONTH))
            return cal.timeInMillis
        }
        return null
    }

    /**
     * 统一时间键清单（SmartParser / SmsIntake / UI 收件箱确认共用同一口径）：
     * 发车时间、起飞、有效期、场次、时间、还款日、日期、目标时间、起始时间、截止日、出场时限。
     */
    val TIME_KEYS: List<String> = listOf(
        "发车时间", "起飞", "有效期", "场次", "时间", "还款日", "日期",
        "目标时间", "起始时间", "截止日", "出场时限"
    )

    fun pickTimeValue(fields: Map<String, String>): String? =
        TIME_KEYS.firstNotNullOfOrNull { k -> fields[k]?.trim()?.takeIf { it.isNotEmpty() } }

    /** 由字段 + 原文推导 startAt；字段值是纯 HH:mm 时优先与原文紧邻的完整日期合成 */
    fun resolveStartAt(fields: Map<String, String>, raw: String): Long? {
        val value = pickTimeValue(fields) ?: return null
        val hhmm = Regex("""^\d{1,2}[:：]\d{2}$""")
        val merged = if (hhmm.matches(value)) {
            val span = Regex("""(\d{4}[-/年]\d{1,2}[-/月]\d{1,2}日?)\s*(\d{1,2}[:：]\d{2})""").find(raw)
            if (span != null && span.groupValues[2].replace('：', ':') == value.replace('：', ':')) {
                "${span.groupValues[1]} ${span.groupValues[2]}"
            } else value
        } else value
        return parseTime(merged)
    }
}
