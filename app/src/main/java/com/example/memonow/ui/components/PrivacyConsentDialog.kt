package com.example.memonow.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.memonow.theme.LocalTicketPalette

/**
 * 首次启动的《隐私政策》独立同意弹窗。
 *
 * 【设计决定 · 勿回退】合规要点：
 *  - 独立成文、首次运行显著提示、必须由用户主动点「同意」才进入 App；
 *    「不同意并退出」必须始终可用，不得默认勾选、不得静默视为同意。
 *  - 不设任何倒计时 / 强制等待：「同意并继续」从一开始就是激活态，用户随时可点。
 *    依据工信部《App 违法违规收集使用个人信息行为认定方法》，「强制等待」会被判定为
 *    变相强制阅读、干扰用户正常选择，属高频扣分项；改为在按钮上方加一行引导小字。
 *  - 参考 cookie-information/android-release 的 showPrivacyPopUpIfNeeded：由
 *    PrivacyPrefs 本地保存同意状态与政策版本，未同意 / 版本变更才弹。
 *  - 弹窗不可点外部或按返回键关闭，必须显式二选一，避免被绕过。
 *
 * 【未来版本待办 · 勿提前写入政策正文】若将来发布含「收费 / 会员」功能的版本，须在
 * 《隐私政策》中补一条：「在您开通会员时，App 需要临时调用网络权限向服务器校验支付凭证，
 * 仅传输必要的订单标识，不涉及您记录的任何本地卡片内容。」当前为纯单机免费版，不适用。
 */
@Composable
fun PrivacyConsentDialog(
    onAgree: () -> Unit,
    onDisagree: () -> Unit,
    onViewPolicy: () -> Unit
) {
    Dialog(
        onDismissRequest = { /* 必须显式选择，不响应外部点击 / 返回键 */ },
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .heightIn(max = 600.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(LocalTicketPalette.current.paper)
                .padding(20.dp)
        ) {
            Text(
                "隐私政策与用户协议",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = LocalTicketPalette.current.ink
            )
            Spacer(Modifier.height(10.dp))
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    "欢迎使用「暂记」。在开始使用前，请你阅读并主动选择是否同意《隐私政策》。",
                    style = MaterialTheme.typography.bodySmall,
                    color = LocalTicketPalette.current.ink,
                    lineHeight = 20.sp
                )
                Spacer(Modifier.height(10.dp))
                Bullet("暂记只在本机读取新快递短信、通知栏文字与你主动选择的截图，用来生成取件码等卡片。")
                Bullet("所有识别与数据都只存在你的手机里，不上传、不共享；应用已移除联网权限，不具备网络访问能力。")
                Bullet("未集成任何统计、广告、崩溃收集类第三方 SDK；设备端文字识别离线运行。")
                Bullet("敏感权限会在你同意之后、单独说明用途并再次征得你同意时才申请；拒绝不影响手动新建与粘贴识别。")
                Spacer(Modifier.height(10.dp))
                TextButton(onClick = onViewPolicy) {
                    Text("查看完整《隐私政策》 ›", fontSize = 14.sp)
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "请点击查看完整《隐私政策》后再作决定。",
                    style = MaterialTheme.typography.bodySmall,
                    color = LocalTicketPalette.current.soft,
                    lineHeight = 19.sp
                )
            }
            Spacer(Modifier.height(14.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = onDisagree,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("不同意并退出", fontSize = 13.sp)
                }
                Spacer(Modifier.width(10.dp))
                Button(
                    onClick = onAgree,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("同意并继续", fontSize = 13.sp)
                }
            }
        }
    }
}

/** 场景化告知文案：按 AppGallery 审核口径写清「权限名称 + 具体功能 + 用途 + 处理方式」。 */
object PermissionRationale {
    // 【合规 · 勿回退】首次申请的是 3 项运行时权限（见 MainActivity.requestRuntimePermissionsIfNeeded），
    // 告知范围必须与实际申请范围一致，逐条写明权限名称 + 具体功能 + 用途（AppGallery 审核口径）。
    const val RUNTIME_TITLE = "开启自动识别前的说明"
    const val RUNTIME_NAME = "接收短信 / 发送通知 / 读取图片（3 项运行时权限）"
    const val RUNTIME_PURPOSE = "为把短信、通知、截图里的小事整理成卡片，需要以下权限：\n" +
        "① 接收短信 RECEIVE_SMS：将读取新快递短信以生成卡片，仅本地处理——只在新短信到达那一刻" +
        "读取这一条正文，在本机识别取件码、地址、快递公司。\n" +
        "② 发送通知 POST_NOTIFICATIONS：用于草稿提示，以及「上屏」后在锁屏 / 通知栏常驻显示卡片。\n" +
        "③ 读取图片 READ_MEDIA_IMAGES：仅读取你主动选择的截图或分享进来的图片，做本机 OCR 生成草稿。"
    const val RUNTIME_SCOPE = "以上全部仅本机处理、不上传；不读历史短信库（无 READ_SMS）、不保存原始短信、不发送短信。" +
        "三项都可以拒绝，拒绝后 App 照常可用，只是对应自动识别失效；可在「系统设置 → 应用 → 暂记 → 权限」随时关闭。"

    const val NOTIFICATION_TITLE = "关于「通知读取权限」"
    const val NOTIFICATION_NAME = "通知使用权（需你在系统设置中手动开启）"
    const val NOTIFICATION_PURPOSE = "将读取通知栏里显示的文字：系统短信 App 的取件通知按与短信相同的规则直接入库，" +
        "其它快递 / 取餐等通知做成待确认草稿，你点「确认入库」后才会变成卡片，仅本地处理。"
    const val NOTIFICATION_SCOPE = "这项权限不在系统弹窗里申请，需要你到「设置 → 通知使用权」手动开启暂记。" +
        "不开启不影响短信实时识别与手动新建；随时可在系统设置里关闭。"
}

/**
 * 权限申请前的独立「场景化告知」弹窗。
 *
 * 【设计决定 · 勿回退】参考 liasica/harmonyos-skills 记录的 AppGallery 审核口径：
 * 申请敏感权限时须同步说明权限名称、服务具体功能、用途，且说明不应自动消失；
 * 以及 AndPermission / EasyPermissions / PermissionX 的成熟做法：
 * 先弹自定义说明框，用户主动点「同意 / 确认」后才继续触发系统权限弹窗或跳转设置页。
 * 这里用不会自动消失的 Dialog，且必须显式点「同意并继续」或「暂不」。
 */
@Composable
fun PermissionRationaleDialog(
    title: String,
    permissionName: String,
    purpose: String,
    scope: String,
    confirmLabel: String = "同意并继续",
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(LocalTicketPalette.current.paper)
                .padding(20.dp)
        ) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = LocalTicketPalette.current.ink
            )
            Spacer(Modifier.height(12.dp))
            Text(
                permissionName,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(6.dp))
            Text(
                purpose,
                style = MaterialTheme.typography.bodySmall,
                color = LocalTicketPalette.current.ink,
                lineHeight = 20.sp
            )
            Spacer(Modifier.height(8.dp))
            Text(
                scope,
                style = MaterialTheme.typography.bodySmall,
                color = LocalTicketPalette.current.soft,
                lineHeight = 19.sp
            )
            Spacer(Modifier.height(16.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("暂不", fontSize = 13.sp)
                }
                Spacer(Modifier.width(10.dp))
                Button(
                    onClick = onConfirm,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(confirmLabel, fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun Bullet(text: String) {
    Text(
        "· $text",
        style = MaterialTheme.typography.bodySmall,
        color = LocalTicketPalette.current.soft,
        lineHeight = 19.sp,
        modifier = Modifier.padding(bottom = 6.dp)
    )
}
