package com.example.memonow.intake

/**
 * 通知正文抽取的纯逻辑（**不依赖 Android 类**，可在纯 JVM 回归测试台直接验证）。
 *
 * 修复背景（2026-11-12 用户实测）：快递短信来了，收件箱里却没有短信正文，只有
 * 「短信 正在运行 点按即可了解详情或停止应用」「已隐藏敏感通知内容」这类系统占位文字。
 * 根因有二：
 *  1) 旧版 NotificationListener 只读 EXTRA_TITLE / EXTRA_BIG_TEXT / EXTRA_TEXT，
 *     而短信通知普遍用 MessagingStyle（正文在 EXTRA_MESSAGES）或 InboxStyle
 *     （正文在 EXTRA_TEXT_LINES），这三个字段经常为空或只有一句摘要；
 *  2) 锁屏「隐藏敏感通知内容」时系统把 EXTRA_TEXT 换成占位文字，旧版照单全收，
 *     把占位文字当成通知内容塞进收件箱刷屏。
 *
 * 职责划分：Android 侧 [NotificationListener] 负责把各 extras 通道读成字符串片段，
 * 本对象负责挑出真正有信息量的片段、过滤系统噪声、合并成一段可识别的正文。
 * 全程本机、不读短信库（无 READ_SMS）。
 */
object NotificationText {

    /** 系统占位 / 常驻提示词。命中后从片段里剔除，剩余实质内容过少即判为噪声。 */
    private val NOISE_WORDS = listOf(
        "已隐藏敏感通知内容", "隐藏敏感通知内容", "敏感通知内容已隐藏",
        "已隐藏内容", "内容已隐藏", "通知内容已隐藏", "已隐藏",
        "Sensitive notification content hidden", "Contents hidden",
        "正在后台运行", "在后台运行", "正在运行", "后台运行",
        "点按即可了解详情或停止应用", "点击即可了解详情或停止应用",
        "点按即可了解详情", "点击了解详情或停止应用", "轻触了解详情",
        "Tap to learn more or stop the app", "App is running in the background",
        "您有新消息", "你有新消息", "你有一条新消息", "您有一条新消息"
    )

    /** 剔除占位词后剩下的「渠道名」残字，不构成实质内容 */
    private val CHANNEL_WORDS = listOf("短信", "通知", "消息", "信息", "SMS", "MMS", "彩信")

    /**
     * 判断一行是否只是系统占位 / 常驻提示文字，而非用户内容。
     * 采用「剔除占位词后剩余实质字符数」判定，避免误杀真短信
     * （例如「您有新消息，取件码 3588」里虽然含占位词，但剔除后仍有内容）。
     */
    fun isNoise(line: String): Boolean {
        val t = line.trim()
        if (t.isEmpty()) return true
        var rest = t
        for (w in NOISE_WORDS) rest = rest.replace(w, "", ignoreCase = true)
        for (w in CHANNEL_WORDS) rest = rest.replace(w, "", ignoreCase = true)
        // 只去掉标点与空白；数字要保留——「3588」「取件码 3588」都是有效内容，不能被误杀
        val meaningful = rest.replace(Regex("""[\s,，。.、;；:：·\-—…()（）\[\]【】]+"""), "")
        return meaningful.trim().length <= 1
    }

    /**
     * 把从各 extras 通道收集到的片段合并成一段正文：
     * 去空 → 去系统噪声 → 丢弃被更长片段完全包含的重复片段 → 保序拼接。
     * 全部是噪声时返回空字符串，调用方据此**不入库**（不再刷屏收件箱）。
     */
    fun merge(parts: List<String>): String {
        val cleaned = parts
            .map { it.trim() }
            .filter { it.isNotEmpty() && !isNoise(it) }
            .distinct()
        if (cleaned.isEmpty()) return ""
        // title 常常被 bigText / messages 完整包含，保留最长的那份即可
        val kept = cleaned.filterNot { short ->
            cleaned.any { long -> long.length > short.length && long.contains(short) }
        }
        return kept.joinToString("\n").trim()
    }

    /** 是否命中「系统隐藏了敏感内容」——用于给出可操作的提示，而非静默丢弃 */
    fun isHiddenBySystem(text: String): Boolean =
        text.contains("已隐藏敏感通知内容") ||
            text.contains("隐藏敏感通知内容") ||
            text.contains("Sensitive notification content hidden", ignoreCase = true)
}
