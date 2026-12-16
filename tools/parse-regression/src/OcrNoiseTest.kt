package test

import com.example.memonow.extraction.TextParser
import com.example.memonow.intake.OcrTextCleaner
import com.example.memonow.model.CardKind

/**
 * 2026-11-13 用户实测回归锁：整屏短信截图（带每字拼音注音 + 状态栏 + 按钮）经 OCR 后，
 * 旧版把状态栏噪声数字抓成假取件码 1742，新版 flatten 换行拼接又把它粘成 17423。
 *
 * 修复三件事，用真实 TextParser / OcrTextCleaner 源码编译运行，防止以后改回去：
 *  A) 取件码只认「显式标签 / 凭」引导，无引导一律留空；
 *  B) flatten 换行用空格连接，不删掉直接拼接，杜绝跨行数字粘连；
 *  C) 新增 OcrTextCleaner，按行过滤状态栏 / 拼音 / 按钮噪声，且绝不误删正文。
 */
object OcrNoiseTest {
    private var pass = 0
    private var fail = 0

    private fun check(name: String, ok: Boolean, detail: String = "") {
        if (ok) {
            pass++; println("  [OK] $name")
        } else {
            fail++; println("  [FAIL] $name  $detail")
        }
    }

    /** 图二「原始文字」框里 OCR 出的 15 行（按用户截图逐行转写） */
    private val OCR_SCREEN = listOf(
        "22:13",
        "个",
        "0 首 白 1742",
        "3.9W",
        "bái sǒng wàng diàn",
        "+",
        "【免套笙活1卷者省蕙色對送圭林",
        "1.04A",
        "x 江 sheng huó",
        "址: 百買慾密附馆",
        "用演中選筷递",
        "5G",
        "5G",
        "all 令 固",
        "1"
    ).joinToString("\n")

    private val CLEAN_SMS =
        "【兔喜生活】您的包裹已到达临江安平义和店，取件码为081102，地址:安平县义和镇中通快递"

    @JvmStatic
    fun main(args: Array<String>) {
        println("===== A. 整屏 OCR 噪声：绝不产假码 =====")
        val f = TextParser.parse(CardKind.PARCEL, OCR_SCREEN)
        check("取件码留空（旧版 17423）", f["取件码"].isNullOrEmpty(), "实际「${f["取件码"]}」")
        check("不出现 17423", !(f["取件码"] ?: "").contains("17423"))
        check("不出现 1742", !(f["取件码"] ?: "").contains("1742"))
        check("地址留空", f["地址"].isNullOrEmpty(), "实际「${f["地址"]}」")
        check("有效期留空", f["有效期"].isNullOrEmpty(), "实际「${f["有效期"]}」")
        check("整屏噪声字段全空", f.isEmpty(), "实际 $f")
        check("乱码文本无强特征回落提醒（不伪装成取件）", TextParser.detectKind(OCR_SCREEN) == CardKind.REMINDER,
            "实际 ${TextParser.detectKind(OCR_SCREEN)}")

        println()
        println("===== B. 换行不再拼接粘连 / 裸码不再兜底 =====")
        check("「1742\\n3.9W」不粘成 17423 也不产码",
            TextParser.parse(CardKind.PARCEL, "0 首 白 1742\n3.9W")["取件码"].isNullOrEmpty())
        check("跨行裸数字不产码",
            TextParser.parse(CardKind.PARCEL, "1234\n5678")["取件码"].isNullOrEmpty())
        check("纯噪声行不产码",
            TextParser.parse(CardKind.PARCEL, "22:13 个 0 首 白 1742 3.9W 5G 1")["取件码"].isNullOrEmpty())
        check("无标签/无凭的裸码留空（不再猜）",
            TextParser.parse(CardKind.PARCEL, "取件通知 081102 请尽快领取")["取件码"].isNullOrEmpty(),
            "实际「${TextParser.parse(CardKind.PARCEL, "取件通知 081102 请尽快领取")["取件码"]}」")

        println()
        println("===== C. 收紧兜底不影响 5 张真实短信 =====")
        val cases = listOf(
            "【兔喜生活】您的包裹已到达临江安平义和店，取件码为081102，地址:安平县义和镇中通快递" to "081102",
            "【极兔速递】凭3-3-2457到义和镇大街005号取尾号6722包裹" to "3-3-2457",
            "【欢猫驿站】您的韵达快递包裹已到粮所极兔快递上来15米，煌中煌超市下来15米，请凭03-29373取件" to "03-29373",
            "【多多代收点】凭5-5-2302到义和邮政快递取尾号3588包裹" to "5-5-2302",
            "【申通快递】请凭M-1-4093到长乐街路村委会斜对面申通快递取您的快递" to "M-1-4093",
            "取件码 A-1-617 快递状态 已到 取件地址 义和镇长乐街 路村委会对面 取件" to "A-1-617",
            // 「取尾号3588」是手机号后四位，必须被排除；真取件码是「凭」引导的 5-5-2302
            "【妈妈代收点】凭5-5-2302到义和镇长乐街路村委会对面取件 取尾号3588 包裹" to "5-5-2302"
        )
        for ((t, exp) in cases) {
            val got = TextParser.parse(CardKind.PARCEL, t)["取件码"]
            check("取件码 $exp", got == exp, "实际「$got」")
        }
        check("干净短信地址仍识别", TextParser.parse(CardKind.PARCEL, CLEAN_SMS)["地址"] == "安平县义和镇中通快递")

        println()
        println("===== D. OcrTextCleaner.isNoise：整行噪声判噪 =====")
        val noiseLines = listOf(
            "22:13", "3.9W", "1.04A", "0.32KB/s", "5G", "66", "1", "+", "↑", "个",
            "0 首 白 1742", "bái sǒng wàng diàn", "x 江 sheng huó", "all 令 固",
            "查看更多", "戳我", "已隐藏敏感通知内容", "正在运行"
        )
        for (l in noiseLines) check("判噪声「$l」", OcrTextCleaner.isNoise(l))

        val keepLines = listOf(
            "【兔喜生活】您的包裹已到达临江安平义和店",
            "取件码为081102，地址:安平县义和镇中通快递",
            CLEAN_SMS,
            "081102",
            "取件码 A-1-617 快递状态 已到",
            "义和镇长乐街路村委会斜对面申通快递",
            "【免套笙活1卷者省蕙色對送圭林",
            "址: 百買慾密附馆",
            "用演中選筷递"
        )
        for (l in keepLines) check("保留「${l.take(16)}」", !OcrTextCleaner.isNoise(l))

        println()
        println("===== E. OcrTextCleaner.clean：整体清洗不误伤 =====")
        val cleaned = OcrTextCleaner.clean(OCR_SCREEN)
        check("清洗后不含 22:13", !cleaned.contains("22:13"))
        check("清洗后不含 3.9W / 1.04A / 5G",
            !cleaned.contains("3.9W") && !cleaned.contains("1.04A") && !cleaned.contains("5G"))
        check("清洗后不含拼音 bái / sheng", !cleaned.contains("bái") && !cleaned.contains("sheng"))
        check("清洗后不含噪声数字 1742", !cleaned.contains("1742"))
        check("清洗后保留正文行（乱码也算）",
            cleaned.contains("免套笙活") && cleaned.contains("用演中選筷递"))
        check("清洗后行数由 15 降到 ≤4", cleaned.lines().size <= 4, "实际 ${cleaned.lines().size} 行")
        check("清洗后 parse 仍不产假码",
            TextParser.parse(CardKind.PARCEL, cleaned)["取件码"].isNullOrEmpty())
        check("干净单行文本原样保留", OcrTextCleaner.clean(CLEAN_SMS) == CLEAN_SMS)
        check("全噪声时回退原文、不静默清空",
            OcrTextCleaner.clean("22:13\n5G\n+") == "22:13\n5G\n+")
        check("关掉拼音注音后的干净 OCR 文本仍能识别 081102",
            TextParser.parse(CardKind.PARCEL, OcrTextCleaner.clean(CLEAN_SMS))["取件码"] == "081102")

        println()
        println("===== F. 拼音注音体：行级筛选 / 乱码识别 / 长号码判噪 =====")
        val PINYIN_SCREEN = listOf(
            "22:13", "1068299230000004800",
            "【极兔速13-3-2457", "bái sǒng wàng diàn",
            "关舍005昌敢龍尊6722省簽", "x 江 sheng huó"
        ).joinToString("\n")
        check("拼音注音行 >= 2 才启用行级筛选",
            OcrTextCleaner.pinyinLineCount(PINYIN_SCREEN) >= 2)
        check("普通短信 0 行拼音 → 不走行级筛选（零误伤）",
            OcrTextCleaner.pinyinLineCount(CLEAN_SMS) == 0)
        val lines = listOf(
            "bái sǒng" to 12, "【极兔速递】凭3-3-2457" to 40,
            "x 江 sheng" to 11, "大街005号取尾号6722包裹" to 40
        )
        val picked = OcrTextCleaner.pickMainLines(lines)
        check("行级筛选剔除矮注音行", !picked.contains("bái") && !picked.contains("x 江"),
            "实际「$picked」")
        check("行级筛选保留正文行", picked.contains("极兔速递") && picked.contains("大街005号"))
        check("行高全为 0 时回退全保留（绝不静默清空）",
            OcrTextCleaner.pickMainLines(listOf("甲" to 0, "乙" to 0)) == "甲\n乙")
        val GARBLED = "【极兔速13-3-2457\n关舍005昌敢龍尊6722省簽"
        check("图二拼音体乱码被判疑似乱码", OcrTextCleaner.isGarbled(GARBLED))
        check("真实快递短信不判乱码", !OcrTextCleaner.isGarbled(CLEAN_SMS))
        check("短文本不判乱码（避免误报）", !OcrTextCleaner.isGarbled("取件码 081102"))
        check("乱码文本仍不产假码", TextParser.parse(CardKind.PARCEL, GARBLED)["取件码"].isNullOrEmpty())
        check("19 位短信端口号整行判噪", OcrTextCleaner.isNoise("1068299230000004800"))
        check("6 位取件码不判噪", !OcrTextCleaner.isNoise("081102"))

        println()
        println("===== G. 通知栏两栏卡片 OCR 拆散：假码 557 → 真码 294098 =====")
        // 2026-12-01 用户实测：通知栏里「取件码 294098」是左右两栏布局，
        // 整屏 OCR 后标签和值被拆成多行，状态栏网速 557 混在标签下一行。
        // 旧版把 557 误当取件码，真码 294098 因「裸数字不猜」被丢弃。
        val NB = listOf(
            "a兔喜生活", "取件提醒", "取件码", "557 D令洲2", "地址",
            "快递到达,请及时取件", "快递状态已到达", "294098",
            "取件地址临江安平义和店", "种递", "11/29 .", "宴平县义和镇中通"
        ).joinToString("\n")
        val fnb = TextParser.parse(CardKind.PARCEL, NB)
        check("通知栏拆散：取件码=294098（不是状态栏 557）", fnb["取件码"] == "294098", "实际「${fnb["取件码"]}」")
        check("通知栏拆散：假码 557 不再出现", fnb["取件码"] != "557", "实际「${fnb["取件码"]}」")
        check("通知栏拆散：地址=临江安平义和店（无分隔直读）", fnb["地址"] == "临江安平义和店", "实际「${fnb["地址"]}」")
        check("通知栏拆散：判为 PARCEL", TextParser.detectKind(NB) == CardKind.PARCEL)

        println()
        println("========== 整屏 OCR 噪声清洗汇总: OK=$pass FAIL=$fail / ${pass + fail} ==========")
        if (fail > 0) kotlin.system.exitProcess(1)
    }
}
