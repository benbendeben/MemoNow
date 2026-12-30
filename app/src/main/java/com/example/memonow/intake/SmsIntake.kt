package com.example.memonow.intake

import com.example.memonow.extraction.TextParser
import com.example.memonow.model.Card
import com.example.memonow.model.CardEdit
import com.example.memonow.model.CardKind
import com.example.memonow.model.ShowMode
import java.util.Calendar

/**
 * 短信实时识别的**纯逻辑层**（不依赖 Android 类，可在纯 JVM 回归台直接验证）。
 *
 * 工程机制：拿到完整短信正文 → 单一解析入口 → 去重 → 入库。
 * 关键：与通知栏草稿共用 [TextParser]，绝不建立第二套识别规则；解析层仍是 16 类语义引擎，
 * 采用「字段级语义识别 + 假码防护」的严格判定，而不是「地址非空 + 码非空就算成功」的宽松规则。
 *
 * 只把「取件类 + 识别出取件码」的短信直接入库，其余 15 类继续走草稿确认，
 * 避免把营销短信、物流状态通知变成垃圾卡片。
 */
object SmsIntake {

    /** 明显不是取件通知的推送：命中即忽略，不入库也不出草稿。 */
    private val IGNORE = listOf(
        "验证码", "动态密码", "校验码", "回复TD退订", "退订回", "点击领取",
        "立即抢购", "限时优惠", "积分兑换", "会员到期", "账单日", "已签收",
        "派送中", "正在派送", "运输中", "已揽收", "已发出", "物流更新"
    )

    fun shouldIgnore(text: String): Boolean =
        text.isBlank() || IGNORE.any { text.contains(it) }

    /**
     * 完整短信正文 → 可直接入库的取件卡片；条件不满足返回 null（静默退回通知栏草稿链路）。
     * 硬证据：必须有「取件码」，只有公司名/地址不会入库。
     */
    fun parse(text: String): Card? {
        val body = text.trim()
        if (body.length < 6 || shouldIgnore(body)) return null
        if (TextParser.detectKind(body) != CardKind.PARCEL) return null
        val fields = TextParser.parseStrict(CardKind.PARCEL, body).filterValues { it.isNotBlank() }
        if (fields["取件码"].isNullOrBlank()) return null
        return Card(
            kind = CardKind.PARCEL,
            // 标题与新建/修改页共用同一契约（快递公司名，识别不到显示「取件」，不重复取件码）
            title = CardEdit.deriveTitle(CardKind.PARCEL, fields),
            fields = fields,
            startAt = TextParser.resolveStartAt(fields, body),
            showMode = ShowMode.AUTO
        )
    }

    /** 去重键：同取件码 + 同地址 + 同一天视为同一条短信（广播重发 / 短信重发都不重复入库）。 */
    fun dedupeKey(fields: Map<String, String>, timestamp: Long): String =
        listOf(
            dayKey(timestamp),
            fields["取件码"].orEmpty().trim(),
            fields["地址"].orEmpty().trim()
        ).joinToString("|")

    fun sameDay(a: Long, b: Long): Boolean = dayKey(a) == dayKey(b)

    private fun dayKey(ts: Long): String {
        val c = Calendar.getInstance().apply { timeInMillis = ts }
        return "%04d%02d%02d".format(
            c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH)
        )
    }

    // ------------------------------------------------------------------
    // 进程内去重：短信已直接入库后，通知栏里同一条短信不必再生成草稿。
    // 三键隔离：完整正文 + (类型,码) + (类型,地址,码)。
    //  - 多码通知逐条拆分登记，「取件码 081102, 081103」后再来单码 081102 仍能命中；
    //  - 按类型隔离，取件码 081102 不会误吞取餐号 / 排队号等同号通知；
    //  - 按地址隔离，同码不同驿站不互吞；通知栏截断正文无地址时允许按类型+码兜底。
    // 只保留最近 64 条，进程重启后自然清空。
    // ------------------------------------------------------------------
    private val handledBodies = LinkedHashSet<String>()
    private val handledKindCodes = LinkedHashSet<String>()
    private val handledSiteCodes = LinkedHashSet<String>()

    @Synchronized
    fun markHandled(text: String, code: String) {
        val body = normalize(text)
        handledBodies.remove(body); handledBodies.add(body)
        val kind = TextParser.detectKind(text)
        val fields = runCatching { TextParser.parseStrict(kind, text) }.getOrDefault(emptyMap())
        val addr = normalize(fields["地址"] ?: fields["地点"] ?: "")
        val codes = splitCodes(code).ifEmpty { splitCodes(fields["取件码"].orEmpty()) }
        for (c in codes) {
            val key = if (addr.isEmpty()) "$kind|$c" else "$kind|$addr|$c"
            val target = if (addr.isEmpty()) handledKindCodes else handledSiteCodes
            target.remove(key); target.add(key)
        }
        trim(handledBodies); trim(handledKindCodes); trim(handledSiteCodes)
    }

    @Synchronized
    fun isHandled(text: String): Boolean {
        if (normalize(text) in handledBodies) return true
        val kind = TextParser.detectKind(text)
        val fields = runCatching { TextParser.parseStrict(kind, text) }.getOrDefault(emptyMap())
        val codeKey = when (kind) {
            CardKind.PARCEL -> fields["取件码"]
            CardKind.MEAL -> fields["取餐号"]
            CardKind.QUEUE -> fields["我的号"] ?: fields["当前号"]
            CardKind.TRAIN -> fields["车次"]
            CardKind.FLIGHT -> fields["航班号"]
            CardKind.PARKING -> fields["车牌"]
            else -> null
        }.orEmpty()
        val addr = normalize(fields["地址"] ?: fields["地点"] ?: "")
        for (c in splitCodes(codeKey)) {
            if (addr.isEmpty()) {
                // 截断通知无地址：类型 + 码命中即可（含已登记带地址的同码）
                if ("$kind|$c" in handledKindCodes ||
                    handledSiteCodes.any { it.startsWith("$kind|") && it.endsWith("|$c") }
                ) return true
            } else {
                // 带地址通知：只在同地址或原登记无地址时命中
                if ("$kind|$addr|$c" in handledSiteCodes || "$kind|$c" in handledKindCodes) return true
            }
        }
        return false
    }

    private fun splitCodes(code: String): List<String> =
        code.split(Regex("""[,，、]""")).map { normalize(it) }.filter { it.isNotEmpty() }.distinct()

    private fun trim(set: LinkedHashSet<String>) {
        while (set.size > 64) set.remove(set.first())
    }

    private fun normalize(text: String): String = text.replace(Regex("""\s+"""), "").trim()
}
