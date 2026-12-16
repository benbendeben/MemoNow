package com.example.memonow.intake

/**
 * 整屏截图 OCR 文本清洗（纯 JVM，不依赖 Android 类，可被回归测试台直接编译验证）。
 *
 * 背景（2026-11-13 用户实测）：手机「短信详情」整屏截图经 ML Kit 中文 OCR 后，
 * 状态栏（22:13 / 3.9W / 1.04A / 5G / 66）、「查看更多」按钮、以及每个汉字上方的
 * 拼音小字注音，都会被当成文字读进来，和短信正文混成十几行。这些噪声既让「原始文字」
 * 框不可读，又会被取件码抽取误当成号码（旧版曾抓出 1742，换行拼接后变成 17423）。
 *
 * 2026-11-15 追加（用户再次实测确认）：截图里若开了「汉字拼音注音」字体，ML Kit 会把
 * 注音与汉字混着识别，正文汉字直接变成形近的乱码字（如「到义和镇大街」→「关舍…昌敢龍尊」）。
 * 这类字符在识别阶段就已经丢失，**任何文本后处理都无法把它还原成正确汉字**。
 * 因此新增两件事（思路来自 GitHub 上 OCR 项目常用的「结构化结果 + 行级筛选」）：
 *  1) pickMainLines：利用 ML Kit 每个 Line 的 boundingBox 高度，先剔除明显矮于正文的
 *     注音小字行 / 状态栏行，减少干扰（纯 JVM，传入的是 (文本, 行高) 列表）；
 *  2) isGarbled：识别出「疑似拼音体乱码」，由 UI 给出明确可操作的替代指引，
 *     而不是让用户对着一堆乱码不知所措。
 * 说明：行级筛选只对「注音独立成行」有效；若 ML Kit 已把注音与汉字合并成一行乱码，
 * 规则层救不回来。此时唯一 100% 可靠的路径是关闭手机汉字注音后重截，或直接粘贴短信原文。
 *
 * 设计原则（不变）：
 *  1) 只删「整行都是噪声」的行，绝不改写或删减含中文正文的行；
 *  2) 宁可保守保留，也不误删——识别不出来的东西留着让用户看/手改；
 *  3) 若清洗后一行不剩，回退返回原文，绝不静默清空用户的输入；
 *  4) 清洗只解决「噪声污染」，不能恢复 OCR 根本没读出来的字符。
 */
object OcrTextCleaner {

    private val CJK = Regex("""[\u4e00-\u9fa5]""")
    /** 拉丁字母 + 拼音声调字符（ā á ǎ à ō ó ǒ ò ē é ě è ī í ǐ ì ū ú ǔ ù ǖ ǘ ǚ ǜ ü） */
    private val LATIN = Regex("""[A-Za-z\u00C0-\u024F]""")
    private val DIGIT = Regex("""\d""")

    /** 状态栏时间：22:13 / 9:05 */
    private val CLOCK = Regex("""^\d{1,2}[:：]\d{2}$""")

    /** 状态栏数值：3.9W / 1.04A / 0.32KB/s / 66% —— 必须带单位，避免误杀 081102 这类裸码 */
    private val STATUS_WITH_UNIT = Regex(
        """^\d+(?:\.\d+)?\s*(?:W|A|V|mA|KB/s|MB/s|K/s|M/s|%|°C)$""",
        RegexOption.IGNORE_CASE
    )

    /** 网络 / 制式标识：5G / 4G+ / LTE / HD / VoLTE */
    private val NETWORK_TAG = Regex("""^(?:[45]G\+?|LTE|HD|VoLTE|Wi-?Fi)$""", RegexOption.IGNORE_CASE)

    /** 孤立短数字：1 / 66 —— 只限 1~2 位，6 位取件码不会被判噪声 */
    private val SHORT_NUM = Regex("""^\d{1,2}$""")

    /** 短信端口号 / 超长订单号：13 位以上纯数字不可能是取件码，整行判噪 */
    private val LONG_NUM = Regex("""^\d{13,}$""")

    /** 纯符号 / 标点行：+ ↑ · … */
    private val SYMBOL_ONLY = Regex("""^[^\u4e00-\u9fa5A-Za-z0-9]{1,3}$""")

    /** 按钮与系统占位文字：只列明确的 UI 文案，不列「短信 / 通知」这类可能是正文的词 */
    private val UI_NOISE = listOf(
        "查看更多", "戳我", "点按即可了解详情或停止应用", "点按即可", "展开", "收起",
        "已隐藏敏感通知内容", "隐藏敏感通知内容", "正在运行", "正在后台运行"
    )

    /** 快递/票券类文本里的高频汉字；用于判断 OCR 是否已把正文读成乱码 */
    private val COMMON_CJK = setOf(
        '取', '件', '码', '凭', '到', '包', '裹', '快', '递', '地', '址', '尾', '号',
        '驿', '站', '您', '的', '已', '请', '时', '间', '车', '次', '座', '票', '日',
        '期', '收', '货', '店', '街', '镇', '楼', '元', '在', '中', '心', '公', '司',
        '通', '知', '达', '领', '放', '存', '大', '小', '前', '后', '东', '西', '南', '北'
    )

    private fun count(re: Regex, s: String): Int = re.findAll(s).count()

    /** 判断单行是否为整屏截图带来的噪声。 */
    fun isNoise(line: String): Boolean {
        val s = line.trim()
        if (s.isEmpty()) return true
        if (CLOCK.matches(s)) return true
        if (STATUS_WITH_UNIT.matches(s)) return true
        if (NETWORK_TAG.matches(s)) return true
        if (SHORT_NUM.matches(s)) return true
        if (LONG_NUM.matches(s)) return true
        if (SYMBOL_ONLY.matches(s)) return true
        if (UI_NOISE.any { s.contains(it) }) return true
        if (s.length == 1) return true

        val cjk = count(CJK, s)
        val latin = count(LATIN, s)
        val digit = count(DIGIT, s)

        // 纯拼音行（含少量被 OCR 混进来的汉字）：bái sǒng wàng diàn / x 江 sheng huó / all 令 固
        if (latin >= 3 && cjk <= 2) return true
        // 数字碎片行（状态栏数值被 OCR 混入 1~2 个汉字）：0 首 白 1742
        // 纯数字行（cjk == 0）不判噪声，避免误删单独成行的 081102 这类取件码。
        if (digit >= 3 && cjk in 1..2 && latin == 0) return true
        return false
    }

    /** 纯拼音注音行：多个带声调的拉丁字母、汉字极少，且不是状态栏/制式标识 */
    private fun isPinyinLine(line: String): Boolean {
        val s = line.trim()
        if (s.isEmpty()) return false
        return count(LATIN, s) >= 3 && count(CJK, s) <= 2 &&
            !NETWORK_TAG.matches(s) && !STATUS_WITH_UNIT.matches(s) && !CLOCK.matches(s)
    }

    /**
     * 整屏 OCR 里「拼音注音行」数量。>= 2 视为「汉字带拼音注音」的字体截图，
     * OcrRecognizer 据此启用结构化行级筛选；普通截图（0 行）完全不走该分支，
     * 保证用户实测「正常文本识别正确」的路径零改动、零误伤。
     */
    fun pinyinLineCount(raw: String): Int =
        raw.split(Regex("""\r?\n""")).count { isPinyinLine(it) }

    /**
     * 清洗 OCR 文本：逐行丢弃整行噪声，保留正文（哪怕 OCR 把正文读成了乱码）。
     * 全被判噪声时返回原文，保证「原始文字」框永远不空。
     */
    fun clean(raw: String): String {
        if (raw.isBlank()) return raw
        val kept = raw.split(Regex("""\r?\n""")).filterNot { isNoise(it) }
        val result = kept.joinToString("\n").trim()
        return if (result.isEmpty()) raw.trim() else result
    }

    /**
     * 行级筛选（结构化 OCR 结果）：传入 (行文本, 行高 px)，按行高中位数剔除明显更矮的
     * 注音小字行 / 状态栏行。行高为 0（拿不到 boundingBox）时保守保留。
     * 若筛完一行不剩，回退返回全部行文本，绝不静默清空。
     */
    fun pickMainLines(lines: List<Pair<String, Int>>): String {
        if (lines.isEmpty()) return ""
        val all = lines.joinToString("\n") { it.first }
        val heights = lines.map { it.second }.filter { it > 0 }.sorted()
        if (heights.isEmpty()) return all
        val median = heights[heights.size / 2]
        val threshold = (median * 0.65).toInt()
        val kept = lines.filter { it.second <= 0 || it.second >= threshold }.map { it.first }
        return if (kept.isEmpty()) all else kept.joinToString("\n")
    }

    /**
     * 疑似「拼音注音体」乱码：正文汉字被 OCR 认成形近的生僻字，高频常用字几乎不出现。
     * 只用于给 UI 加提示，**不清空文本、不阻止识别、不参与字段抽取**；
     * 调用方应仅在「确实一个字段都没识别出来」时升级为明确指引，避免误判打扰。
     */
    fun isGarbled(text: String): Boolean {
        val cjk = text.count { it in '\u4e00'..'\u9fa5' }
        if (cjk < 6) return false
        val common = text.count { COMMON_CJK.contains(it) }
        return common * 8 < cjk
    }
}
