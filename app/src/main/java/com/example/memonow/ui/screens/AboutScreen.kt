package com.example.memonow.ui.screens

import com.example.memonow.BuildConfig
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.example.memonow.model.Card
import com.example.memonow.theme.LocalTicketPalette
import com.example.memonow.ui.viewmodel.AboutViewModel

/**
 * 「关于 暂记」页。
 * focusTypes = true 时把「16 类卡片」放到最前面，供「我的 → 卡片类型」直达。
 */
@Composable
fun AboutScreen(
    onBack: () -> Unit = {},
    focusTypes: Boolean = false,
    onOpenPolicy: () -> Unit = {},
    viewModel: AboutViewModel = hiltViewModel()
) {
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 96.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("‹ 返回", fontSize = 15.sp) }
            Spacer(Modifier.width(4.dp))
            Text(
                "关于 暂记",
                style = MaterialTheme.typography.titleLarge,
                color = LocalTicketPalette.current.ink
            )
        }
        Spacer(Modifier.height(10.dp))

        val intro: @Composable () -> Unit = {
            Section("这是什么") {
                Body(
                    "取件码、车次座位、取餐号、还款日、排队号、观影场次……这些「过一会儿就要用、用完就忘」的小事，" +
                        "总散落在短信、通知和截图里，要用时还得回头翻。"
                )
                Spacer(Modifier.height(9.dp))
                Body(
                    "暂记把它们收成一张张纸质票券：把文字粘进来、或从通知／截屏自动捕获，本机识别好类型和字段，" +
                        "到时间自己浮到锁屏和通知上，抬眼就能看见；办完一键收起，归档进「记录」。不打扰，不残留。"
                )
            }
        }

        val features: @Composable () -> Unit = {
            Section("它能做什么") {
                Feature("自动识别", "粘贴文字／通知／短信／截屏 → 本机识别类型与字段（取件码、地址、车次、金额…）。只填有把握的，识别不到就留空，不猜、不乱填")
                Feature("16 类卡片", "按取拿、出行、票务、约会、钱物 5 组，共 16 类，每类有对应字段；快递卡标题直接显示快递公司名")
                Feature("纸质票券", "暖白纸感界面，卡片做成电影票／车票的样子：存根、撕票线、编号与类别色条，一眼分清是什么事")
                Feature("到点上屏", "可设「到点自动／现在就上／不上屏」，到时自动出现在锁屏通知与桌面小组件；改了内容会同步刷新")
                Feature("三页自动归集", "「今天」＝今天到期或长期有效；「事项」＝未来到期，到当天自动进今天；「记录」＝已完成。按日期自动搬家")
                Feature("短信实时入库", "授予「接收短信」权限后，新快递短信到达即在本机解析取件码／地址／快递公司，直接生成卡片，不用点确认")
                Feature("收件箱草稿", "系统短信的取件通知按与短信相同的规则直接入库；其它通知／截屏自动捕获生成待确认草稿，点「确认入库」才变成卡片；与短信同文的通知不会重复出草稿")
                Feature("完整操作", "上屏、完成、延后展示、立即恢复、修改、删除；填错了点「修改」直接改")
                Feature("18 套配色", "暖白纸感为底，18 套独立设计的双字物名主题切换强调色，随选随换")
                Feature("隐私", "识别全在本机（正则＋设备端 OCR），数据只存本机，不上传、不采集、不发布；不读历史短信库。无广告、不收集个人信息数据")
            }
        }

        val types: @Composable () -> Unit = {
            Section("16 类卡片分别管什么") {
                Body("按生活场景分成 5 组，共 16 类。新建页的「选择类型」也按这个顺序分组展示。")
                Spacer(Modifier.height(10.dp))
                // 分组与顺序直接取领域模型的单一事实来源，避免文案与 UI 漂移
                Card.KIND_GROUPS.forEach { (group, kinds) ->
                    val names = kinds.joinToString("、") { Card.LABELS[it].orEmpty() }
                    val fields = kinds.joinToString("；") { k ->
                        "${Card.LABELS[k].orEmpty()}（${Card.FIELD_LABELS[k].orEmpty().joinToString("／")}）"
                    }
                    TypeGroup("$group · ${kinds.size} 类", names, fields)
                }
            }
        }

        val lockScreen: @Composable () -> Unit = {
            Section("关于「锁屏显示」") {
                Body(
                    "点卡片上的「上屏／锁屏显示」后，暂记发出的是一条常驻通知。安卓从 5.0 起取消了系统自带的锁屏小组件，" +
                        "所以锁屏上呈现信息靠的就是这条通知；桌面小组件是另一套机制，只能加到桌面。"
                )
                Spacer(Modifier.height(9.dp))
                SubTitle("通知栏能看到、锁屏看不到，通常是系统设置，按顺序检查：")
                Body("1. 系统设置 → 通知／锁屏通知 → 选「显示所有通知内容」")
                Body("2. 系统设置 → 应用 → 暂记 → 通知 → 该渠道：确认允许锁屏显示、重要度为「高」，别被归到「静默通知」")
                Body("3. 关闭勿扰／专注模式与省电后台限制")
                Body("4. 部分品牌还需单独开启「锁屏通知」「显示通知详情」")
                Spacer(Modifier.height(6.dp))
                Body("不同品牌菜单名称与路径略有差异，以上为通用路径，以你的机型为准（待确认）。")
                Spacer(Modifier.height(9.dp))
                Body(
                    "本版已把通知渠道重要度提升为「高」并重建渠道、显式设为锁屏公开可见，点击通知还能直接回到 App。" +
                        "升级安装后旧渠道会被清掉，重新点一次「上屏」即可。可先用下面的按钮自检。"
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = { viewModel.sendTestNotification() }) {
                        Text("发一条测试通知", fontSize = 13.sp)
                    }
                    OutlinedButton(onClick = { openNotificationSettings(context) }) {
                        Text("打开通知设置", fontSize = 13.sp)
                    }
                }
            }
        }

        val permissions: @Composable () -> Unit = {
            Section("需要的权限与为什么") {
                Body("暂记只用下面几项权限，都可以拒绝；拒绝后 App 照常可用，只是对应的自动识别失效。所有识别都在本机完成，不联网、不上传。")
                Spacer(Modifier.height(9.dp))
                Feature("接收短信 RECEIVE_SMS", "仅在新短信到达那一刻读取这一条正文，识别取件码并直接生成快递卡片。不读历史短信库（无 READ_SMS）、不保存原始短信、不发送短信。拒绝后退回通知栏识别。")
                Feature("小米 / Redmi 必看：通知类短信设为「始终允许」", "小米 / HyperOS 把短信权限拆成了独立开关，只授予「接收短信」还不够。请到 设置 → 应用设置 → 权限管理 → 暂记 → 其他权限，把「通知类短信」设为「始终允许」（不要选「仅使用时允许」），否则后台到达的快递短信读不到。路径因机型而异，以你的机型为准（待确认）。")
                Feature("通知使用权（需手动开启）", "读取通知栏里显示的文字：系统短信 App 的取件通知按与短信相同的规则直接入库，其它通知／截屏做成待确认草稿，点「确认入库」才成为卡片。这项不在弹窗里，要去系统「设置 → 通知使用权」手动开。")
                Feature("发送通知 POST_NOTIFICATIONS", "用于草稿提示和「上屏」的锁屏常驻通知。")
                Feature("读取图片 READ_MEDIA_IMAGES", "仅用于读取公共目录里的截图做本机 OCR，生成草稿。")
                Feature("开机启动 RECEIVE_BOOT_COMPLETED", "普通权限，自动授予，用于重启后重绘桌面小组件、恢复定时任务、重绑通知监听服务。")
            }
        }

        val backgroundSetup: @Composable () -> Unit = {
            Section("后台设置（保证一直显示）") {
                Body("短信到达由系统广播直接唤醒，安卓原生省电机制（Doze）对短信／电话有豁免，因此正常退出 App 后仍可识别。为了让「小组件常驻、到点上屏、跨天归集」在国产系统上同样稳定，建议：")
                Spacer(Modifier.height(6.dp))
                Body("本版通知栏不放任何常驻通知，靠系统机制保活：新短信由系统广播直接唤醒（不依赖 App 是否在后台），通知监听另有断线自愈 + 组件重绑 + 15 分钟自检。若个别机型仍漏抓，再按下面调整：")
                Spacer(Modifier.height(6.dp))
                Body("0. 小米 / Redmi 先确认「通知类短信」权限：设置 → 应用设置 → 权限管理 → 暂记 → 其他权限 →「通知类短信」设为「始终允许」，否则后台短信读不到")
                Body("1. 电池优化 / 省电策略设为「无限制」（最关键）。小米 / HyperOS：设置 → 应用设置 → 应用管理 → 暂记 → 省电策略 → 无限制")
                Body("2. 若你的机型仍会杀后台，可选开启自启动：设置 → 应用 → 暂记 → 自启动，或手机管家 → 自启动管理（多数机型本版保活已够，不必开）")
                Body("3. 不要点「强行停止」、不要用一键清理强杀：被强制停止后系统不再投递短信广播，直到手动打开一次 App")
                Spacer(Modifier.height(6.dp))
                Body("不同品牌菜单名称与路径略有差异，以上为通用路径，以你的机型为准（待确认）。")
                Spacer(Modifier.height(6.dp))
                Body("「我的 → 识别与权限 → 电池无限制」的「去设置」会优先打开小米「省电策略」页（能选「无限制」），打不开时回退到应用详情页。系统不允许 App 代设，最后一步须手动选「无限制」。")
            }
        }

        val privacy: @Composable () -> Unit = {
            Section("隐私") {
                Body(
                    "默认所有识别在本机完成（正则 + ML Kit 设备端 OCR／实体抽取）。" +
                        "本版申请「接收短信」(RECEIVE_SMS) 权限，只用于新短信到达时读取正文、识别取件码并自动加卡片；" +
                        "不读取历史短信库（无 READ_SMS）、不发送短信、不保存原始短信、不上传任何内容。" +
                        "系统短信 App 的取件通知按与短信相同的严格规则直接入库；其它通知与截屏自动生成的仍是待确认草稿，不点「确认入库」不会写进卡片。" +
                        "权限被拒绝时 App 照常可用，只是退回通知栏识别。" +
                        "无广告、不收集个人信息数据，本应用不会把任何内容发往外部网络。"
                )
            }
        }

        // 开发者信息、第三方 SDK 披露与政策入口（合规要求：名称 / 联系方式须与备案发布主体一致）
        val developer: @Composable () -> Unit = {
            Section("开发者与隐私政策") {
                Body("本应用由 玩ai的摄影师阿浩 开发并提供。")
                Spacer(Modifier.height(6.dp))
                Body("联系邮箱：wuaiwanyi@163.com")
                Spacer(Modifier.height(6.dp))
                Body("发布 / 备案时填写的开发者名称需与上述名称保持一致（待确认）。")
                Spacer(Modifier.height(9.dp))
                Body(
                    "本应用未集成任何统计、广告、崩溃收集、用户画像、账号登录或消息推送类第三方 SDK。" +
                        "文字识别使用 Google ML Kit 设备端 OCR（模型随包内置、离线运行，图片与结果不上传）；" +
                        "界面与本地存储使用 AndroidX / Jetpack、Kotlin、Hilt 等开源基础库。完整清单见《隐私政策》。"
                )
                Spacer(Modifier.height(10.dp))
                OutlinedButton(onClick = onOpenPolicy) {
                    Text("查看完整《隐私政策》", fontSize = 13.sp)
                }
                Spacer(Modifier.height(4.dp))
                Body("《隐私政策》版本 ${PrivacyPolicyText.VERSION} · 生效日期 ${PrivacyPolicyText.EFFECTIVE_DATE}。首次启动已通过独立弹窗单独征求你的同意，之后可随时查看。")
            }
        }

        // 直接调用 composable lambda；不能用 forEach（其 lambda 非 @Composable，会编译失败）
        if (focusTypes) {
            types(); Spacer(Modifier.height(6.dp))
            intro(); Spacer(Modifier.height(6.dp))
            features(); Spacer(Modifier.height(6.dp))
            lockScreen(); Spacer(Modifier.height(6.dp))
            permissions(); Spacer(Modifier.height(6.dp))
            backgroundSetup(); Spacer(Modifier.height(6.dp))
            privacy(); Spacer(Modifier.height(6.dp))
        } else {
            intro(); Spacer(Modifier.height(6.dp))
            features(); Spacer(Modifier.height(6.dp))
            types(); Spacer(Modifier.height(6.dp))
            lockScreen(); Spacer(Modifier.height(6.dp))
            permissions(); Spacer(Modifier.height(6.dp))
            backgroundSetup(); Spacer(Modifier.height(6.dp))
            privacy(); Spacer(Modifier.height(6.dp))
        }

        developer(); Spacer(Modifier.height(6.dp))

        Spacer(Modifier.height(10.dp))
        Text(
            "暂记 · 版本 ${BuildConfig.VERSION_NAME} · 数据仅存本机",
            style = MaterialTheme.typography.bodySmall,
            color = LocalTicketPalette.current.soft
        )
    }
}

private fun openNotificationSettings(context: Context) {
    val appSettings = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val detail = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
        .setData(Uri.parse("package:${context.packageName}"))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(appSettings) }
        .onFailure { runCatching { context.startActivity(detail) } }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 14.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(LocalTicketPalette.current.paper)
            .border(1.dp, LocalTicketPalette.current.line, RoundedCornerShape(16.dp))
            .padding(14.dp)
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = LocalTicketPalette.current.ink
        )
        Spacer(Modifier.height(9.dp))
        content()
    }
}

@Composable
private fun Body(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = LocalTicketPalette.current.soft,
        lineHeight = 19.sp
    )
}

@Composable
private fun SubTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        fontWeight = FontWeight.Bold,
        color = LocalTicketPalette.current.ink,
        lineHeight = 19.sp
    )
    Spacer(Modifier.height(4.dp))
}

@Composable
private fun Feature(name: String, desc: String) {
    Column(modifier = Modifier.padding(bottom = 9.dp)) {
        Text(
            name,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
            color = LocalTicketPalette.current.ink
        )
        Body(desc)
    }
}

@Composable
private fun TypeGroup(group: String, kinds: String, fields: String) {
    Column(modifier = Modifier.padding(bottom = 10.dp)) {
        Text(
            group,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        Spacer(Modifier.height(3.dp))
        Body(kinds)
        Body(fields)
    }
}
