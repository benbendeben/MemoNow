package com.example.memonow.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.memonow.theme.LocalTicketPalette

/**
 * 《隐私政策》全文的唯一事实来源（真机侧）。
 *
 * 【设计决定 · 勿回退】合规要求隐私政策「独立成文」：这份全文是独立页面 / 独立弹窗，
 * 不再只是「关于」页里的一段说明。首次启动弹窗、关于页、我的页都指向这里。
 * 本文件是真机侧唯一事实来源；HTML 原型已于 2026-12-16 弃用删除，不再有副本。
 *
 * 内容严格按项目实际写，不套用模板里与本 App 不符的条款：
 *  - 应用已在 AndroidManifest 用 tools:node="remove" 摘除 INTERNET，不具备联网能力；
 *  - 依赖里只有 AndroidX / Jetpack、Kotlin、Hilt 与 Google ML Kit 设备端文字识别，
 *    没有任何统计、广告、崩溃收集、用户画像类第三方 SDK；
 *  - 不读历史短信库（无 READ_SMS），不保存原始短信。
 */
object PrivacyPolicyText {
    const val VERSION = "1.0"
    const val EFFECTIVE_DATE = "2026 年 11 月 15 日"
    const val DEVELOPER = "玩ai的摄影师阿浩"
    const val CONTACT_EMAIL = "wuaiwanyi@163.com"

    const val SUMMARY = "暂记（MemoNow）是一款把短信、通知、截图里的取件码、车次、取餐号等小事，" +
        "整理成一张张票券卡片的工具。我们非常重视你的隐私：本应用不具备联网能力，" +
        "所有识别与数据都只在你的手机本机处理与保存，不会上传、不会共享给任何第三方。"

    /** 第三方组件清单：名称 → 用途 / 是否收集信息。按 build.gradle.kts 实际依赖列，不夸大也不遗漏。 */
    val SDK_ITEMS: List<Pair<String, String>> = listOf(
        "未集成统计 / 广告 / 崩溃收集类 SDK" to
            "本应用没有集成任何用于统计分析、广告投放、崩溃上报、用户画像、账号登录或消息推送的第三方服务。",
        "Google ML Kit 文字识别（设备端）" to
            "com.google.mlkit:text-recognition、-chinese，仅用于识别你主动选择的截图 / 图片中的文字；" +
            "识别模型随应用内置、在设备端离线运行，图片与识别结果不上传。" +
            "该库传递引入的 INTERNET 权限已在清单中被 tools:node=\"remove\" 摘除，无法联网上报。" +
            "服务方隐私政策：https://policies.google.com/privacy",
        "AndroidX / Jetpack、Kotlin、Hilt" to
            "界面、本地数据库（Room）、偏好存储（DataStore）、后台任务（WorkManager）、依赖注入（Hilt）等" +
            "开源基础库，全部在本机运行，不收集、不传输任何个人信息。"
    )

    /** 权限清单：权限名称 → 具体功能与用途（按审核要求「名称 + 功能 + 用途」逐项写）。 */
    val PERMISSION_ITEMS: List<Pair<String, String>> = listOf(
        "接收短信 RECEIVE_SMS" to
            "仅在新快递短信到达那一刻读取这一条正文，在本机识别取件码、地址、快递公司并直接生成卡片。" +
            "不读历史短信库（未申请 READ_SMS）、不保存原始短信、不发送短信。" +
            "在小米 / Redmi / HyperOS 等部分机型上，还需你在系统「设置 → 应用设置 → 权限管理 → 暂记 → 其他权限」" +
            "把「通知类短信」设为「始终允许」，本权限才能在后台正常接收快递短信；此为机型系统设置要求，" +
            "不涉及新增权限或新增信息收集。路径因机型而异，以你的机型为准。",
        "通知使用权（需你手动开启）" to
            "读取通知栏里显示的文字：系统短信 App 的取件通知按与「接收短信」相同的本机规则直接生成卡片；" +
            "其它通知 / 截屏内容做成待确认草稿，你点「确认入库」后才成为卡片。" +
            "这项不在系统权限弹窗里，需在「设置 → 通知使用权」手动开启。",
        "发送通知 POST_NOTIFICATIONS" to
            "用于草稿提示，以及「上屏」后在锁屏 / 通知栏常驻显示卡片。",
        "读取图片 READ_MEDIA_IMAGES" to
            "仅用于读取公共目录里的截图、或你从系统分享进来的图片，做本机 OCR 并生成草稿。",
        "开机启动 RECEIVE_BOOT_COMPLETED" to
            "普通权限，自动授予，用于重启后重绘桌面小组件、恢复定时任务、重绑通知监听服务。"
    )

    /** 政策正文（章节标题 → 段落）。 */
    val SECTIONS: List<Pair<String, String>> = listOf(
        "一、开发者与联系方式" to
            "本应用「暂记（MemoNow）」由 $DEVELOPER 开发并提供。联系邮箱：$CONTACT_EMAIL。" +
            "如对本政策有任何疑问、意见或投诉，可通过该邮箱联系我们。" +
            "（提示：发布或备案时填写的开发者名称需与本处一致。）",
        "二、我们处理哪些信息，以及怎么处理" to
            "为把零散信息整理成卡片，本应用会在你的手机本机读取并处理：① 新到达快递短信的正文" +
            "（仅在你授予「接收短信」权限后，通过系统实时广播读取这一条）；② 通知栏里显示的文字" +
            "（仅在你手动开启「通知使用权」后）；③ 你主动选择的截图或分享进来的图片；④ 你手动粘贴、" +
            "输入或编辑的文字与卡片内容。以上全部仅在本机内存与本机数据库中处理、保存，" +
            "不会上传、不会同步到服务器、不会共享给任何第三方。我们不保存原始短信、不读取历史短信库、" +
            "不发送短信；系统短信 App 的取件通知按与短信相同的严格规则直接入库，" +
            "其它通知与截屏自动生成的只是待确认草稿，你不点「确认入库」就不会写进卡片库。",
        "三、权限名称、具体功能与用途" to
            "本应用申请或使用的权限逐项说明见下方「权限清单」。所有危险权限都可以拒绝，" +
            "拒绝后 App 照常可用，只是对应的自动识别失效；你可以在「系统设置 → 应用 → 暂记 → 权限」随时撤回。",
        "四、第三方 SDK 与共享情况" to
            "本应用未集成任何统计、广告、崩溃收集、用户画像、账号或推送类第三方 SDK，" +
            "不存在向第三方共享、出售或交换你个人信息的情况。所使用的本地基础库与设备端文字识别" +
            "逐项列在下方「第三方组件清单」，其中 Google ML Kit 的相关信息一并披露。",
        "五、不联网声明" to
            "本应用在 AndroidManifest 中已用 tools:node=\"remove\" 移除 INTERNET 权限，" +
            "不具备任何网络访问能力，因此从技术上无法把你的内容发往外部。无广告、无账号体系、无后台数据回传。",
        "六、数据存储、保留与删除" to
            "卡片、草稿、主题与设置只存于本应用私有目录（Room 数据库 / SharedPreferences / DataStore）。" +
            "你可以随时在 App 内删除卡片、清空收件箱草稿；卸载应用即删除全部本机数据。" +
            "我们无法在设备之外访问这些数据，也不会长期保留原始短信或截图。",
        "七、你的权利" to
            "① 首次运行时，本政策以独立弹窗呈现，需你主动阅读并点击「同意并继续」，" +
            "本应用才会申请权限并开始处理上述信息；你可以点「不同意并退出」，App 随即退出，" +
            "不会申请任何权限、不会读取任何短信或通知。② 授权后可在系统设置中随时关闭单项权限。" +
            "③ 可随时在「我的 → 隐私政策」或「关于」页查看本政策全文。④ 政策更新时会以弹窗重新征求同意。",
        "八、未成年人保护" to
            "本应用不面向未满 14 周岁的儿童，也不会主动收集儿童个人信息。若监护人发现相关情况，" +
            "可通过上述邮箱联系我们处理。",
        "九、政策更新" to
            "本政策如有实质变更，会更新版本号并在应用内以弹窗重新征求你的同意；" +
            "未经你再次同意，不会扩大信息处理范围。当前版本 $VERSION，生效日期 $EFFECTIVE_DATE。"
    )
}

/** 独立成文的《隐私政策》全屏页。首次弹窗、「关于」页、「我的」页均可进入。 */
@Composable
fun PrivacyPolicyScreen(onBack: () -> Unit = {}) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 96.dp)
    ) {
        Row {
            TextButton(onClick = onBack) { Text("‹ 返回", fontSize = 15.sp) }
            Text(
                "隐私政策",
                style = MaterialTheme.typography.titleLarge,
                color = LocalTicketPalette.current.ink,
                modifier = Modifier.padding(start = 4.dp, top = 10.dp)
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "版本 ${PrivacyPolicyText.VERSION} · 生效日期 ${PrivacyPolicyText.EFFECTIVE_DATE}",
            style = MaterialTheme.typography.bodySmall,
            color = LocalTicketPalette.current.soft
        )
        Spacer(Modifier.height(12.dp))
        PolicyBody()
    }
}

/** 首次同意弹窗里点「查看完整《隐私政策》」时弹出的可滚动全文。 */
@Composable
fun PrivacyPolicyDialog(onDismiss: () -> Unit) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .heightIn(max = 560.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(LocalTicketPalette.current.paper)
                .padding(16.dp)
        ) {
            Text(
                "隐私政策",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = LocalTicketPalette.current.ink
            )
            Text(
                "版本 ${PrivacyPolicyText.VERSION} · 生效日期 ${PrivacyPolicyText.EFFECTIVE_DATE}",
                style = MaterialTheme.typography.bodySmall,
                color = LocalTicketPalette.current.soft
            )
            Spacer(Modifier.height(10.dp))
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
            ) {
                PolicyBody()
            }
            Spacer(Modifier.height(8.dp))
            Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                Text("我已阅读，返回")
            }
        }
    }
}

@Composable
private fun PolicyBody() {
    val ink = LocalTicketPalette.current.ink
    val soft = LocalTicketPalette.current.soft
    Text(
        PrivacyPolicyText.SUMMARY,
        style = MaterialTheme.typography.bodySmall,
        color = ink,
        lineHeight = 19.sp
    )
    Spacer(Modifier.height(14.dp))
    PrivacyPolicyText.SECTIONS.forEach { (title, body) ->
        Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = ink)
        Spacer(Modifier.height(4.dp))
        Text(body, style = MaterialTheme.typography.bodySmall, color = soft, lineHeight = 19.sp)
        Spacer(Modifier.height(12.dp))
    }
    PolicyList("权限清单", PrivacyPolicyText.PERMISSION_ITEMS)
    PolicyList("第三方组件清单", PrivacyPolicyText.SDK_ITEMS)
    Spacer(Modifier.height(8.dp))
    Text(
        "本应用由 ${PrivacyPolicyText.DEVELOPER} 开发并提供 · 联系邮箱：${PrivacyPolicyText.CONTACT_EMAIL}",
        style = MaterialTheme.typography.bodySmall,
        color = soft,
        lineHeight = 19.sp
    )
}

@Composable
private fun PolicyList(title: String, items: List<Pair<String, String>>) {
    val ink = LocalTicketPalette.current.ink
    val soft = LocalTicketPalette.current.soft
    Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = ink)
    Spacer(Modifier.height(6.dp))
    items.forEach { (name, desc) ->
        Text("· $name", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, color = ink)
        Text(desc, style = MaterialTheme.typography.bodySmall, color = soft, lineHeight = 19.sp)
        Spacer(Modifier.height(8.dp))
    }
    Spacer(Modifier.height(6.dp))
}
