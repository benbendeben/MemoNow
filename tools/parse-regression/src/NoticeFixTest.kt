package test

import com.example.memonow.extraction.TextParser
import com.example.memonow.intake.NotificationText
import com.example.memonow.model.CardKind

/**
 * 2026-11-12 用户实测两个 bug 的回归锁：
 *  A) OCR 取件通知截图 → 取件码字段被填成一长串（连地址都吞进去）
 *  B) 快递短信来了，收件箱只有「已隐藏敏感通知内容」「正在运行」等系统占位文字
 * 用真实 TextParser / NotificationText 源码编译运行，防止以后改回去。
 */
object NoticeFixTest {
    private var pass = 0
    private var fail = 0

    private fun check(name: String, ok: Boolean, detail: String = "") {
        if (ok) {
            pass++; println("  [OK] $name")
        } else {
            fail++; println("  [FAIL] $name  $detail")
        }
    }

    private val hasCjk = { s: String? -> s?.any { it in '\u4e00'..'\u9fff' } == true }

    @JvmStatic
    fun main(args: Array<String>) {
        println("===== A. OCR 取件码字段净化 =====")
        // 用户上传的「妈妈驿站取件通知」截图，OCR 把标签与值连成一行（只有空格、无标点）
        val ocrLine = "取件码 A-1-617 快递状态 已到 取件地址 义和镇长乐街 路村委会对面 取件"
        val f1 = TextParser.parse(CardKind.PARCEL, ocrLine)
        check("OCR 单行连写：取件码只留纯码 A-1-617", f1["取件码"] == "A-1-617", "实际「${f1["取件码"]}」")
        check("取件码不含任何中文", !hasCjk(f1["取件码"]), "实际「${f1["取件码"]}」")
        check("取件码不含地址片段", !(f1["取件码"] ?: "").contains("义和镇"), "实际「${f1["取件码"]}」")

        // 标签与值同行、无空格
        val f2 = TextParser.parse(
            CardKind.PARCEL,
            "取件码A-1-617 快递状态 已到 取件地址 义和镇长乐街 路村委会对面"
        )
        check("标签值同行：取件码 A-1-617", f2["取件码"] == "A-1-617", "实际「${f2["取件码"]}」")

        // 快递短信正文（图四）
        val sms = "【妈妈代收点】凭5-5-2302到义和镇长乐街路村委会对面取件 取件码3588 包裹"
        check("短信取件码 3588", TextParser.parse(CardKind.PARCEL, sms)["取件码"] == "3588")

        // 既有样本不得被净化误伤
        val classic = "【兔喜生活】您有包裹已到达临江安平义和店，取件码为081102，地址:安平县义和镇中通快递"
        val f4 = TextParser.parse(CardKind.PARCEL, classic)
        check("既有：取件码为081102", f4["取件码"] == "081102", "实际「${f4["取件码"]}」")
        check("既有：地址仍正确", f4["地址"] == "安平县义和镇中通快递", "实际「${f4["地址"]}」")
        check(
            "既有：连字符码 8-3-2105 保留",
            TextParser.parse(CardKind.PARCEL, "【菜鸟驿站】取件码 8-3-2105，请到 3号楼架空层 领取")["取件码"] == "8-3-2105"
        )
        check(
            "既有：取餐号 A203 保留",
            TextParser.parse(CardKind.MEAL, "【美团】您的取餐号 A203，商家：老乡鸡")["取餐号"] == "A203"
        )
        check(
            "车牌含中文省份简称不受影响",
            TextParser.parse(CardKind.PARKING, "【停车场】车位 B2-018，车牌 沪A12345，入口 西门")["车牌"] == "沪A12345"
        )
        check(
            "车位「地下2层」不受影响",
            TextParser.parse(CardKind.PARKING, "车位 地下2层，车牌 沪A12345")["车位/区域"] == "地下2层"
        )

        println()
        println("===== B. detectKind 多行不再一律误判 TODO =====")
        val ocrMulti = "取件码\n快递状态 已到\n快递到达，请及时取件\n取件时间\n妈妈驿站\n" +
            "A - 1 - 617\n取件地址义和镇长乐街\n09:00 - 18:00\n昨天\n路村委会对面"
        check(
            "多行 OCR 取件通知判 PARCEL 而非 TODO",
            TextParser.detectKind(ocrMulti) == CardKind.PARCEL,
            "实际 ${TextParser.detectKind(ocrMulti)}"
        )
        check("清单「买牛奶|寄文件|交水电费」无强特征回落提醒", TextParser.detectKind("买牛奶|寄文件|交水电费") == CardKind.REMINDER)
        check("纯多行碎片无强特征仍归提醒", TextParser.detectKind("第一行\n第二行\n第三行") == CardKind.REMINDER)

        println()
        println("===== C. 通知正文抽取（MessagingStyle / 占位过滤） =====")
        check("「已隐藏敏感通知内容」判噪声", NotificationText.isNoise("已隐藏敏感通知内容"))
        check("「短信 正在运行 点按即可了解详情或停止应用」判噪声",
            NotificationText.isNoise("短信 正在运行 点按即可了解详情或停止应用"))
        check("纯渠道名「短信」判噪声", NotificationText.isNoise("短信"))
        check("纯数字 3588 不误杀", !NotificationText.isNoise("3588"))
        check("真快递短信不误杀", !NotificationText.isNoise(sms))
        check("含占位词但仍有内容不误杀", !NotificationText.isNoise("您有新消息，取件码 3588"))
        check("系统隐藏标记可识别", NotificationText.isHiddenBySystem("已隐藏敏感通知内容"))

        // 模拟 NotificationListener 从各 extras 通道读到的片段
        val parts = listOf(
            "+8613800000000",                 // title
            "短信",                            // subText
            "已隐藏敏感通知内容",               // 锁屏占位 text
            sms                               // MessagingStyle EXTRA_MESSAGES 里的真正文
        )
        val merged = NotificationText.merge(parts)
        check("merge 保留真短信正文", merged.contains("取件码3588"), "实际「$merged」")
        check("merge 丢弃系统占位文字", !merged.contains("已隐藏敏感"), "实际「$merged」")
        check("merge 后可识别取件码 3588",
            TextParser.parse(CardKind.PARCEL, merged)["取件码"] == "3588", "实际「${TextParser.parse(CardKind.PARCEL, merged)["取件码"]}」")
        check("全占位时 merge 返回空（不入库刷屏）",
            NotificationText.merge(listOf("短信", "已隐藏敏感通知内容", "正在运行")).isEmpty())
        check("重复片段去重后只剩一份", NotificationText.merge(listOf(sms, sms)) == sms,
            "实际「${NotificationText.merge(listOf(sms, sms))}」")

        println()
        println("========== 通知与 OCR 修复汇总: OK=$pass FAIL=$fail / ${pass + fail} ==========")
        if (fail > 0) kotlin.system.exitProcess(1)
    }
}
