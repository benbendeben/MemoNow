package com.example.memonow.intake

import android.content.Context
import android.net.Uri
import com.example.memonow.extraction.TextParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 自动草稿识别器：全部在本机完成。
 *  - 通知/短信通知 → 纯正则抽取（离线、零依赖、毫秒级，适合在通知回调里跑）；
 *  - 截屏 → ML Kit 设备端中文 OCR，再走同一套正则。
 * 只产出「待确认草稿」，绝不直接写卡片表；字段拿不准时宁可跳过，不制造垃圾卡片。
 */
object DraftRecognizer {
    data class Result(
        val kind: String = "",
        val fields: Map<String, String> = emptyMap(),
        val reason: String = ""
    ) {
        val usable: Boolean get() = kind.isNotBlank() && fields.isNotEmpty()
    }

    // 明显与卡片无关的推送，直接忽略，避免草稿区被广告和系统提示淹没
    private val NOISE = listOf(
        "下载更新", "版本更新", "已安装", "正在下载", "后台运行", "电量",
        "点击查看更多", "立即领取", "限时优惠", "正在播放", "清理加速",
        // 系统占位 / 常驻提示：锁屏隐藏敏感内容、前台服务运行时，
        // 这些不是用户内容，绝不该出草稿（NotificationText 已先过滤一层，这里是双保险）
        "已隐藏敏感通知内容", "隐藏敏感通知内容", "敏感通知内容已隐藏",
        "正在运行", "点按即可了解详情或停止应用", "正在后台运行",
        // 验证码 / 物流状态推送不是待办，绝不进入草稿区
        "验证码", "动态密码", "物流更新", "已签收", "正在派送", "派送中"
    )

    // 这些字段只是整段原文的搬运或泛化描述，不能作为「这条通知值得出草稿」的依据。
    // 「快递公司」只是标题用的描述性标签：只有公司名、没有取件码/地址的通知
    // 不该凭它单独生成一张空草稿。
    // 注意：「地点」「对象」在 CHECKIN / DATE / ANNIVERSARY 里是硬字段，
    // 「签到 地点:公司前台」「约会 对象:小李，地点:星巴克」必须能出草稿，故不列入弱字段。
    private val WEAK_FIELDS = setOf(
        "内容", "条目", "备注", "事项", "名称", "片名", "项目",
        "商品", "平台", "店铺", "对阵", "快递公司"
    )

    /** 纯正则，同步；可在 NotificationListenerService 回调线程直接调用 */
    fun fromText(raw: String): Result {
        val text = raw.trim()
        if (text.length < 6) return Result(reason = "内容太短")
        if (NOISE.any { text.contains(it) }) return Result(reason = "疑似无关通知")
        val kind = TextParser.detectKind(text)
        // 用严格模式：只认直接识别到的字段，绝不把推断兜底值当成识别结果
        val fields = TextParser.parseStrict(kind, text).filterValues { it.isNotBlank() }
        if (fields.isEmpty()) return Result(reason = "未识别出可用字段")
        // 至少要有一个「硬字段」（编号 / 时间 / 地址 / 金额 / 车厢座位…）才出草稿
        if (fields.keys.none { it !in WEAK_FIELDS }) {
            return Result(reason = "缺少可确认的关键字段")
        }
        return Result(kind.name, fields)
    }

    @Volatile
    private var cachedOcr: OcrRecognizer? = null
    private fun ocr(ctx: Context): OcrRecognizer = cachedOcr ?: synchronized(this) {
        cachedOcr ?: OcrRecognizer(ctx.applicationContext).also { cachedOcr = it }
    }

    /** 截图：设备端 OCR → 文本识别。返回 OCR 原文便于用户核对 */
    suspend fun fromImage(ctx: Context, uri: Uri): Pair<String, Result> = withContext(Dispatchers.IO) {
        val text = runCatching { ocr(ctx).recognize(uri) }
            .getOrElse { return@withContext "" to Result(reason = "OCR 失败：${it.message.orEmpty()}") }
        text to fromText(text)
    }
}
